package com.pif.api.ops;

import com.pif.api.data.Db;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Makes background work visible: every run of a job is written to {@code job_runs} with its trigger, duration,
 * status, volumes and a short message. The journal never stops the job: if it cannot be written, the job's own result
 * stands and the failure goes to the server log.
 *
 * <p>Messages carry no personal data: an exception is reduced to its type and a truncated message.
 */
@Service
public class JobJournal {

  private static final Logger log = LoggerFactory.getLogger(JobJournal.class);

  /** What a job reports when it ends. */
  public record Outcome(String status, Long read, Long written, Long rejected, String message,
      Map<String, Object> detail) {
    public Outcome(String status, Long read, Long written, Long rejected, String message) {
      this(status, read, written, rejected, message, null);
    }

    public static Outcome success(String message) {
      return new Outcome("SUCCESS", null, null, null, message);
    }

    public static Outcome counted(long read, long written, long rejected, String message) {
      return new Outcome(rejected > 0 ? "PARTIAL" : "SUCCESS", read, written, rejected, message);
    }
  }

  public record Run(UUID id, String job, String trigger, UUID actorId, Instant startedAt, Instant finishedAt,
      String status, Long read, Long written, Long rejected, String message, Map<String, Object> detail) {}

  private final JdbcClient jdbc;
  private final tools.jackson.databind.ObjectMapper mapper;

  public JobJournal(JdbcClient jdbc, tools.jackson.databind.ObjectMapper mapper) {
    this.jdbc = jdbc;
    this.mapper = mapper;
  }

  /** Runs {@code work}, records how it ended, and rethrows nothing: a scheduled job must not kill its scheduler. */
  public Outcome run(String job, String trigger, UUID actorId, Supplier<Outcome> work) {
    Instant start = Db.now();
    Outcome outcome;
    try {
      outcome = work.get();
    } catch (RuntimeException e) {
      outcome = new Outcome("FAILURE", null, null, null, describe(e));
      log.warn("Job {} failed: {}", job, outcome.message());
    }
    record(new Run(Db.newId(), job, trigger, actorId, start, Db.now(), outcome.status(), outcome.read(),
        outcome.written(), outcome.rejected(), outcome.message(), outcome.detail()));
    return outcome;
  }

  static String describe(Throwable e) {
    Throwable root = e;
    while (root.getCause() != null && root.getCause() != root) root = root.getCause();
    String text = root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
    return text.length() > 300 ? text.substring(0, 300) + "…" : text;
  }

  private void record(Run r) {
    try {
      jdbc.sql("""
          INSERT INTO job_runs (id, job, trigger, actor_id, started_at, finished_at, status, rows_read, rows_written,
                                rows_rejected, message, detail)
          VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb)
          """)
          .params(r.id(), r.job(), r.trigger(), r.actorId(), Db.ts(r.startedAt()), Db.ts(r.finishedAt()), r.status(),
              r.read(), r.written(), r.rejected(), r.message() == null ? null
                  : r.message().length() > 500 ? r.message().substring(0, 500) : r.message(),
              r.detail() == null ? null : mapper.writeValueAsString(r.detail()))
          .update();
    } catch (DataAccessException e) {
      log.warn("Job journal unavailable, run of {} not recorded: {}", r.job(), e.getMessage());
    }
  }

  /** Latest runs, newest first. */
  public List<Run> recent(int limit) {
    try {
      return jdbc.sql("""
          SELECT id, job, trigger, actor_id, started_at, finished_at, status, rows_read, rows_written, rows_rejected,
                 message, detail::text AS detail
          FROM job_runs ORDER BY finished_at DESC LIMIT ?
          """).param(limit).query((rs, n) -> new Run(rs.getObject("id", UUID.class), rs.getString("job"),
              rs.getString("trigger"), rs.getObject("actor_id", UUID.class),
              rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("finished_at").toInstant(),
              rs.getString("status"), (Long) rs.getObject("rows_read"), (Long) rs.getObject("rows_written"),
              (Long) rs.getObject("rows_rejected"), rs.getString("message"), detail(rs.getString("detail")))).list();
    } catch (DataAccessException e) {
      return List.of();
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> detail(String json) {
    if (json == null) return null;
    try {
      return mapper.readValue(json, Map.class);
    } catch (RuntimeException e) {
      return null;
    }
  }

  public static Map<String, Object> json(Run r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("job", r.job());
    m.put("trigger", r.trigger());
    m.put("startedAt", Db.iso(r.startedAt()));
    m.put("durationMs", r.finishedAt().toEpochMilli() - r.startedAt().toEpochMilli());
    m.put("status", r.status());
    m.put("read", r.read());
    m.put("written", r.written());
    m.put("rejected", r.rejected());
    m.put("message", r.message());
    return m;
  }
}
