package com.pif.api.privacy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

/** Export and erasure against a real PostgreSQL (throwaway database {@code pif_personal_data_test}). */
class PersonalDataDatabaseTest {

  private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
  private static ThrowawayDatabase db;
  private static JdbcClient jdbc;
  private static PersonalDataService service;

  @BeforeAll
  static void createDatabase() throws Exception {
    db = new ThrowawayDatabase("pif_personal_data_test");
    jdbc = db.jdbc;
    service = new PersonalDataService(jdbc);
  }

  @AfterAll
  static void dropDatabase() throws Exception {
    if (db != null) db.close();
  }

  private static final Timestamp T = Timestamp.from(NOW.minusSeconds(3600));

  /** A player with a little of everything: session, MFA secret, account with money, a resting order, Finboursa, comment. */
  private static UUID player(String email) {
    UUID u = UUID.randomUUID();
    UUID p = UUID.randomUUID();
    UUID conv = UUID.randomUUID();
    jdbc.sql("INSERT INTO users (id, email, first_name, last_name, password_hash, mfa_enabled, mfa_secret_encrypted, "
        + "last_login_at, created_at, updated_at) VALUES (?, ?, 'Amira', 'Ben Salah', '$argon2id$secret', true, "
        + "'MFA-CIPHERTEXT-X1', ?, ?, ?)").params(u, email, T, T, T).update();
    jdbc.sql("INSERT INTO auth_sessions (id, user_id, expires_at, user_agent, ip_digest) "
        + "VALUES (?, ?, ?, 'Firefox', 'IP-DIGEST-X1')").params(UUID.randomUUID(), u, T).update();
    jdbc.sql("INSERT INTO audit_events (id, actor_user_id, subject_user_id, event_type, outcome, context) "
        + "VALUES (?, ?, ?, 'CASH_MOVEMENT', 'SUCCESS', '{\"type\": \"DEPOSIT\", \"ipDigest\": \"IP-DIGEST-X2\"}')")
        .params(UUID.randomUUID(), u, u).update();
    jdbc.sql("INSERT INTO trading_portfolios (id, user_id, name, initial_capital_millimes, cash_millimes, "
        + "net_contributions_millimes, matched_through, updated_at) VALUES (?, ?, 'Principal', 10000000, 10000000, "
        + "10000000, ?, ?)").params(p, u, T, T).update();
    jdbc.sql("INSERT INTO portfolio_cash_entries (id, portfolio_id, type, amount_millimes, balance_after_millimes, "
        + "description, occurred_at, sequence) VALUES (?, ?, 'DEPOSIT', 10000000, 10000000, 'Dépôt', ?, 1)")
        .params(UUID.randomUUID(), p, T).update();
    jdbc.sql("INSERT INTO order_book_orders (id, symbol, user_id, portfolio_id, side, type, quantity, "
        + "limit_price_millimes) VALUES (?, 'SFBT', ?, ?, 'BUY', 'LIMIT', 10, 12000)")
        .params(UUID.randomUUID(), u, p).update();
    jdbc.sql("INSERT INTO echo_conversations (id, user_id, title) VALUES (?, ?, 'Mon budget')").params(conv, u)
        .update();
    jdbc.sql("INSERT INTO echo_messages (conversation_id, user_id, role, content) "
        + "VALUES (?, ?, 'USER', 'Je gagne 1 200 DT par mois')").params(conv, u).update();
    jdbc.sql("INSERT INTO story_comments (id, user_id, story_slug, body, status) "
        + "VALUES (?, ?, 'histoire-01', 'Très clair', 'VISIBLE')").params(UUID.randomUUID(), u).update();
    return u;
  }

  private static long count(String sql, UUID u) {
    return jdbc.sql(sql).param(u).query(Long.class).single();
  }

  @Test
  void theExportHoldsEverythingButTheSecrets() throws Exception {
    UUID u = player("export@test.local");
    Map<String, Object> doc = service.export(u, NOW);

    String json = new ObjectMapper().writeValueAsString(doc);
    assertTrue(json.contains("export@test.local"));
    assertTrue(json.contains("Je gagne 1 200 DT par mois"));
    assertTrue(json.contains("Très clair"));
    assertEquals(1, ((List<?>) doc.get("mouvementsEspeces")).size());
    assertEquals(1, ((List<?>) doc.get("carnetEntreJoueurs")).size());
    for (String secret : List.of("$argon2id$secret", "MFA-CIPHERTEXT-X1", "IP-DIGEST-X1", "IP-DIGEST-X2")) {
      assertFalse(json.contains(secret), secret + " ne doit pas sortir");
    }
    for (PersonalDataService.Section s : PersonalDataService.SECTIONS) {
      assertTrue(doc.containsKey(s.name()), s.name());
    }
  }

  @Test
  void erasureRemovesThePersonAndKeepsTheMoneyJournal() {
    UUID u = player("efface@test.local");
    UUID other = player("autre@test.local");

    Map<String, Integer> done = service.erase(u, NOW);

    assertEquals(1, done.get("ordresAnnules"));
    Map<String, Object> row = jdbc.sql("SELECT email::text AS email, first_name, last_name, status::text AS status, "
        + "password_hash, mfa_secret_encrypted, last_login_at FROM users WHERE id = ?").param(u).query().singleRow();
    assertEquals("deleted:" + u + "@invalid.local", row.get("email"));
    assertEquals(PersonalDataService.ERASED_NAME, row.get("first_name"));
    assertEquals("", row.get("last_name"));
    assertEquals("DELETED", row.get("status"));
    assertEquals("!", row.get("password_hash"));
    assertEquals(null, row.get("mfa_secret_encrypted"));
    assertEquals(null, row.get("last_login_at"));
    assertEquals(PersonalDataService.ERASED_NAME, PublicName.of((String) row.get("first_name"), ""));

    assertEquals(0, count("SELECT count(*) FROM auth_sessions WHERE user_id = ?", u));
    assertEquals(0, count("SELECT count(*) FROM echo_messages WHERE user_id = ?", u));
    assertEquals(0, count("SELECT count(*) FROM echo_conversations WHERE user_id = ?", u));
    assertEquals(0, count("SELECT count(*) FROM story_comments WHERE user_id = ?", u));
    assertEquals(1, count("SELECT count(*) FROM portfolio_cash_entries c JOIN trading_portfolios p "
        + "ON p.id = c.portfolio_id WHERE p.user_id = ?", u), "le journal d'argent (ajout seul) reste");
    assertEquals(0, count("SELECT count(*) FROM order_book_orders WHERE user_id = ? AND status = 'OPEN'", u),
        "un compte effacé ne traite plus");

    assertEquals(1, count("SELECT count(*) FROM echo_messages WHERE user_id = ?", other), "l'autre joueur intact");
    assertEquals(1, count("SELECT count(*) FROM order_book_orders WHERE user_id = ? AND status = 'OPEN'", other));
  }
}
