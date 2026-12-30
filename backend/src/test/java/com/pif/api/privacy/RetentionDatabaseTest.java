package com.pif.api.privacy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Retention limits against a real PostgreSQL: a throwaway database {@code pif_retention_test} is created, migrated
 * with the project's own Flyway scripts (V14 included), and dropped at the end. {@code pif} is never touched.
 */
class RetentionDatabaseTest {

  private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
  private static ThrowawayDatabase db;
  private static JdbcClient jdbc;

  @BeforeAll
  static void createDatabase() throws Exception {
    db = new ThrowawayDatabase("pif_retention_test");
    jdbc = db.jdbc;
  }

  @AfterAll
  static void dropDatabase() throws Exception {
    if (db != null) db.close();
  }

  private static Timestamp ago(long days) {
    return Timestamp.from(NOW.minus(Duration.ofDays(days)));
  }

  private static UUID player() {
    UUID id = UUID.randomUUID();
    jdbc.sql("INSERT INTO users (id, email, first_name, last_name, password_hash, created_at, updated_at) "
        + "VALUES (?, ?, 'Amira', 'Ben Salah', 'x', ?, ?)").params(id, id + "@test.local", ago(400), ago(400)).update();
    return id;
  }

  private static UUID session(UUID u, Timestamp expires, Timestamp revoked) {
    UUID id = UUID.randomUUID();
    jdbc.sql("INSERT INTO auth_sessions (id, user_id, created_at, expires_at, revoked_at, user_agent, ip_digest) "
        + "VALUES (?, ?, ?, ?, ?, 'Firefox', 'digest')").params(id, u, ago(400), expires, revoked).update();
    jdbc.sql("INSERT INTO auth_tokens (id, user_id, session_id, type, token_hash, expires_at) "
        + "VALUES (?, ?, ?, 'REFRESH_TOKEN', ?, ?)").params(UUID.randomUUID(), u, id, "h" + id, expires).update();
    return id;
  }

  private static long count(String table) {
    return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
  }

  @Test
  void securityTracesGoAfterTheirRetentionPeriodAndNothingElse() {
    UUID u = player();
    session(u, ago(200), null);          // expired 200 days ago: past six months, purged
    session(u, ago(400), ago(190));      // revoked 190 days ago: purged
    session(u, ago(100), null);          // expired 100 days ago: kept
    session(u, ago(-20), null);          // live: kept
    jdbc.sql("INSERT INTO auth_tokens (id, user_id, type, token_hash, expires_at, used_at) "
        + "VALUES (?, ?, 'PASSWORD_RESET', 'reset-old', ?, ?)").params(UUID.randomUUID(), u, ago(300), ago(300))
        .update();
    jdbc.sql("INSERT INTO mfa_recovery_codes (id, user_id, code_hash, used_at) VALUES (?, ?, 'c1', ?), "
        + "(?, ?, 'c2', NULL)").params(UUID.randomUUID(), u, ago(250), UUID.randomUUID(), u).update();
    jdbc.sql("INSERT INTO audit_events (id, actor_user_id, event_type, outcome, created_at) "
        + "VALUES (?, ?, 'LOGIN_SUCCESS', 'SUCCESS', ?), (?, ?, 'LOGIN_SUCCESS', 'SUCCESS', ?)")
        .params(UUID.randomUUID(), u, ago(400), UUID.randomUUID(), u, ago(300)).update();

    Map<String, Object> purged = new RetentionService(jdbc, Clock.fixed(NOW, ZoneOffset.UTC)).run();

    assertEquals(2, count("auth_sessions"));
    assertEquals(2, count("auth_tokens"), "les jetons des sessions gardées restent");
    assertEquals(1, count("mfa_recovery_codes"), "un code non utilisé reste");
    assertEquals(1, count("audit_events"), "le journal garde un an");
    assertEquals(1L, ((Number) purged.get("auditEvents")).longValue());
    assertEquals(1, count("users"), "le compte lui-même n'est pas touché");
  }

  @Test
  void theNamesShownToOtherPlayersFollowThePublicRule() {
    assertEquals("Amira B.", jdbc.sql("SELECT platform.public_name('Amira', 'ben salah')").query(String.class)
        .single());
    assertEquals("Joueur", jdbc.sql("SELECT platform.public_name(NULL, ' ')").query(String.class).single());
    assertEquals(PublicName.of("Amira", null), jdbc.sql("SELECT platform.public_name('Amira', NULL)")
        .query(String.class).single());
  }
}
