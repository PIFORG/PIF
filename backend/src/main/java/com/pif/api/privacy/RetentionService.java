package com.pif.api.privacy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Retention limits of the personal data that only serve security. Data are kept « dans la limite nécessaire » to
 * their purpose (loi 2004-63 art. 11 ; RGPD art. 5.1.e), and the retention period is part of what users are told
 * (loi 2004-63 art. 31). Periods follow the CNIL recommendation on logging (délibération n° 2021-122 du 14 octobre
 * 2021 : traces de connexion conservées de six mois à un an).
 *
 * <ul>
 *   <li>Sessions (browser label, peppered hash of the IP address) and their refresh tokens: six months after the end
 *       of the session (expiry or revocation), the minimum of the CNIL range: a session older than that no longer
 *       helps to investigate an account takeover the user would report.</li>
 *   <li>One-time tokens and used recovery codes: same six months after expiry or use (hashed, useless once spent).</li>
 *   <li>Security journal ({@code audit_events}) and job journal ({@code job_runs}, which names the administrator of a
 *       manual run): one year, the maximum of the standard CNIL range.</li>
 * </ul>
 *
 * The money journal (cash entries, bank statement) is not personal data of this kind: it is the record of the game's
 * accounts, append-only, and stays.
 */
@Service
public class RetentionService {

  public static final Duration CONNECTION_TRACES = Duration.ofDays(183);
  public static final Duration SECURITY_JOURNAL = Duration.ofDays(365);

  private static final Logger log = LoggerFactory.getLogger(RetentionService.class);

  private final JdbcClient jdbc;
  private final Clock clock;

  public RetentionService(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Transactional
  public Map<String, Object> run() {
    Instant now = clock.instant();
    Timestamp traces = Timestamp.from(now.minus(CONNECTION_TRACES));
    Timestamp journal = Timestamp.from(now.minus(SECURITY_JOURNAL));
    Map<String, Object> m = new LinkedHashMap<>();
    // tokens first: those of a deleted session go with it (ON DELETE CASCADE), the others are counted here
    m.put("tokens", jdbc.sql("DELETE FROM auth_tokens WHERE COALESCE(used_at, revoked_at, expires_at) < ?")
        .param(traces).update());
    m.put("sessions", jdbc.sql("DELETE FROM auth_sessions WHERE COALESCE(revoked_at, expires_at) < ?")
        .param(traces).update());
    m.put("recoveryCodes", jdbc.sql("DELETE FROM mfa_recovery_codes WHERE used_at < ?").param(traces).update());
    m.put("auditEvents", jdbc.sql("DELETE FROM audit_events WHERE created_at < ?").param(journal).update());
    // the job journal names the administrator of a manual run: kept as long as the security journal
    m.put("jobRuns", jdbc.sql("DELETE FROM job_runs WHERE finished_at < ?").param(journal).update());
    return m;
  }

  /** Every night at 03:15 (server time). */
  @Scheduled(cron = "${PRIVACY_RETENTION_CRON:0 15 3 * * *}")
  public void nightly() {
    if (jobs == null) {
      log.info("Durées de conservation appliquées : {}", run());
      return;
    }
    jobs.run("PRIVACY_RETENTION", "SCHEDULED", null, () -> {
      Map<String, Object> purged = run();
      long total = purged.values().stream().filter(v -> v instanceof Number).mapToLong(v -> ((Number) v).longValue())
          .sum();
      log.info("Durées de conservation appliquées : {}", purged);
      return new com.pif.api.ops.JobJournal.Outcome("SUCCESS", null, total, null, "lignes supprimées : " + purged);
    });
  }
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.ops.JobJournal jobs;

}
