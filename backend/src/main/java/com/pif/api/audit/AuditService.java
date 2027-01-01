package com.pif.api.audit;

import com.pif.api.data.Db;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Append-only audit trail. Secret-bearing keys are dropped from the context recursively; a failed insert is logged and
 * never breaks the request. Each row is chained to the one before it (AuditChain); the database refuses UPDATE and
 * TRUNCATE, and DELETE before the one-year retention (migration V25).
 */
@Service
public class AuditService {

  private static final Logger log = LoggerFactory.getLogger(AuditService.class);

  private static final Set<String> SENSITIVE_KEYS = Set.of("password", "passwordhash", "token", "refreshtoken",
      "accesstoken", "secret", "mfasecret", "code", "recoverycode", "authorization", "cookie", "pepper",
      "encryptionkey");
  private static final List<String> SENSITIVE_FRAGMENTS = List.of("password", "secret", "token", "hash");

  public record Event(String eventType, String outcome, UUID actorUserId, UUID subjectUserId, String correlationId,
      Map<String, Object> context) {}

  /** Any constant: one lock for the whole chain, held until the writing transaction ends. */
  private static final long CHAIN_LOCK = 0x5049_4641_5544_4954L;

  private final JdbcClient jdbc;
  private final ObjectMapper mapper;
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private AuditChain chain;
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private org.springframework.transaction.PlatformTransactionManager txManager;
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.ops.JobJournal jobs;

  public AuditService(JdbcClient jdbc, ObjectMapper mapper) {
    this.jdbc = jdbc;
    this.mapper = mapper;
  }

  public void record(Event event) {
    try {
      append(event);
    } catch (RuntimeException e) {
      log.error("Failed to record audit event {}", event.eventType(), e);
    }
  }

  /**
   * The only writer of the journal, so that every row is chained. A failure is thrown: an action that may not happen
   * without its trace (a cash movement, {@link MoneyTrail}) is rolled back with it.
   */
  public void append(Event event) {
    Object context = event.context() == null ? null : sanitize(event.context());
    String correlationId = event.correlationId() != null ? event.correlationId() : MDC.get("correlationId");
    // An absent context is stored as the JSON literal null, not SQL NULL.
    String json = context == null ? "null" : mapper.writeValueAsString(context);
    if (chain != null && txManager != null) {
      // joins the caller's transaction if there is one: the row and its link commit or roll back with the action
      new org.springframework.transaction.support.TransactionTemplate(txManager)
          .executeWithoutResult(status -> insertChained(event, correlationId, json));
      return;
    }
    jdbc.sql("INSERT INTO audit_events (id, actor_user_id, subject_user_id, event_type, outcome, correlation_id, "
            + "context, created_at) VALUES (?, ?, ?, ?, ?::audit_outcome, ?, ?::jsonb, ?)")
        .params(Db.newId(), event.actorUserId(), event.subjectUserId(), event.eventType(), event.outcome(),
            correlationId, json, Db.ts(Db.now()))
        .update();
  }

  /** For a test that builds the service without Spring. */
  AuditService chained(AuditChain chain, org.springframework.transaction.PlatformTransactionManager txManager) {
    this.chain = chain;
    this.txManager = txManager;
    return this;
  }

  /**
   * Under one lock: read the last link, take the next number and PostgreSQL's own text of the context (the jsonb
   * form, which is what verification reads back), compute the link, insert.
   */
  private void insertChained(Event event, String correlationId, String json) {
    jdbc.sql("SELECT pg_advisory_xact_lock(?)").param(CHAIN_LOCK).query((rs, n) -> 1).single();
    String previous = jdbc.sql("SELECT link FROM audit_events WHERE link IS NOT NULL ORDER BY seq DESC LIMIT 1")
        .query(String.class).optional().orElse(chain.genesis());
    record Next(long seq, String context) {}
    Next next = jdbc.sql("SELECT nextval('platform.audit_events_seq') AS seq, CAST(? AS jsonb)::text AS ctx")
        .param(json).query((rs, n) -> new Next(rs.getLong("seq"), rs.getString("ctx"))).single();
    AuditChain.Row row = new AuditChain.Row(next.seq(), Db.newId(), event.actorUserId(), event.subjectUserId(),
        event.eventType(), event.outcome(), correlationId, next.context(), Db.now(), previous, null);
    String link = chain.link(previous, row);
    jdbc.sql("INSERT INTO audit_events (seq, id, actor_user_id, subject_user_id, event_type, outcome, correlation_id, "
            + "context, created_at, prev_link, link) VALUES (?, ?, ?, ?, ?, ?::audit_outcome, ?, ?::jsonb, ?, ?, ?)")
        .params(row.seq(), row.id(), row.actorUserId(), row.subjectUserId(), row.eventType(), row.outcome(),
            row.correlationId(), row.context(), Db.ts(row.createdAt()), previous, link)
        .update();
  }

  /** Replays the whole chain; empty when the journal cannot be read (no database, schema before V25). */
  public java.util.Optional<AuditChain.Verification> verifyChain() {
    if (chain == null || jdbc == null) return java.util.Optional.empty();
    try {
      List<AuditChain.Row> rows = jdbc.sql("SELECT seq, id, actor_user_id, subject_user_id, event_type, "
              + "outcome::text AS outcome, correlation_id, context::text AS context, created_at, prev_link, link "
              + "FROM audit_events ORDER BY seq")
          .query((rs, n) -> new AuditChain.Row(rs.getLong("seq"), rs.getObject("id", UUID.class),
              rs.getObject("actor_user_id", UUID.class), rs.getObject("subject_user_id", UUID.class),
              rs.getString("event_type"), rs.getString("outcome"), rs.getString("correlation_id"),
              rs.getString("context"), Db.instant(rs, "created_at"), rs.getString("prev_link"), rs.getString("link")))
          .list();
      return java.util.Optional.of(chain.verify(rows));
    } catch (org.springframework.dao.DataAccessException e) {
      log.warn("Audit chain unreadable: {}", e.getMessage());
      return java.util.Optional.empty();
    }
  }

  /**
   * Every night at 23:45 (server time): the chain is replayed, and its head (number, short tag) is written to the job
   * journal, so that rows removed from the end show as a head that went backwards.
   */
  @org.springframework.scheduling.annotation.Scheduled(cron = "${AUDIT_CHAIN_CRON:0 45 23 * * *}")
  public void nightlyCheck() {
    if (jobs == null) return;
    jobs.run("AUDIT_CHAIN_CHECK", "SCHEDULED", null, () -> {
      AuditChain.Verification v = verifyChain()
          .orElseThrow(() -> new IllegalStateException("journal d'audit illisible"));
      Map<String, Object> detail = new LinkedHashMap<>();
      detail.put("headSeq", v.headSeq());
      detail.put("headTag", v.headTag());
      String message = v.rows() + " lignes, " + v.linked() + " chaînées, tête n° " + v.headSeq()
          + (v.intact() ? ", chaîne intacte" : ", " + v.broken().size() + " rupture(s)");
      return new com.pif.api.ops.JobJournal.Outcome(v.intact() ? "SUCCESS" : "PARTIAL", (long) v.rows(),
          null, (long) v.broken().size(), message, detail);
    });
  }

  static Object sanitize(Object value) {
    if (value instanceof Map<?, ?> map) {
      Map<String, Object> out = new LinkedHashMap<>();
      map.forEach((k, v) -> {
        String key = String.valueOf(k);
        if (!isSensitive(key)) out.put(key, sanitize(v));
      });
      return out;
    }
    if (value instanceof List<?> list) {
      List<Object> out = new ArrayList<>();
      list.forEach(v -> out.add(sanitize(v)));
      return out;
    }
    if (value instanceof UUID uuid) return uuid.toString();
    return value;
  }

  private static boolean isSensitive(String key) {
    String lower = key.toLowerCase(java.util.Locale.ROOT);
    if (SENSITIVE_KEYS.contains(lower)) return true;
    return SENSITIVE_FRAGMENTS.stream().anyMatch(lower::contains);
  }
}
