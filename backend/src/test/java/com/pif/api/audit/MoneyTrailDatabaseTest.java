package com.pif.api.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.privacy.ThrowawayDatabase;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** The trace of a cash movement is a link of the journal like any other row. Throwaway database, never {@code pif}. */
class MoneyTrailDatabaseTest {

  private static ThrowawayDatabase db;
  private static AuditService audit;
  private static MoneyTrail trail;
  private static TransactionTemplate tx;
  private static JdbcClient jdbc;

  @BeforeAll
  static void createDatabase() throws Exception {
    db = new ThrowawayDatabase("pif_money_trail_test");
    var source = new DriverManagerDataSource(db.url(), db.user(), db.password());
    var manager = new DataSourceTransactionManager(source);
    jdbc = JdbcClient.create(source);
    tx = new TransactionTemplate(manager);
    audit = new AuditService(jdbc, JsonMapper.builder().build())
        .chained(new AuditChain("k".repeat(32).getBytes(StandardCharsets.UTF_8)), manager);
    trail = new MoneyTrail(null, audit);
  }

  @AfterAll
  static void dropDatabase() throws Exception {
    if (db != null) db.close();
  }

  private static MoneyTrail.Movement dividend(UUID holder) {
    return new MoneyTrail.Movement(UUID.randomUUID(), holder, "TND", "DIVIDEND", 1_243_569L, UUID.randomUUID(), null,
        Instant.parse("2026-12-28T00:00:00Z"));
  }

  private static long rows() {
    return jdbc.sql("SELECT count(*) FROM audit_events").query(Long.class).single();
  }

  @Test
  void aCashMovementIsChainedCommitsWithItsActionAndNeverPassesWithoutItsTrace() {
    UUID holder = UUID.randomUUID();
    Timestamp now = Timestamp.from(Instant.now());
    jdbc.sql("INSERT INTO users (id, email, first_name, last_name, password_hash, created_at, updated_at) "
        + "VALUES (?, ?, 'Amira', 'Ben Salah', 'x', ?, ?)").params(holder, holder + "@test.local", now, now).update();

    audit.record(new AuditService.Event("LOGIN_SUCCESS", "SUCCESS", holder, holder, null, Map.of()));
    tx.executeWithoutResult(s -> trail.record(dividend(holder)));
    audit.record(new AuditService.Event("LOGOUT", "SUCCESS", holder, holder, null, null));

    var v = audit.verifyChain().orElseThrow();
    assertThat(v.broken()).isEmpty();
    assertThat(v.linked()).isEqualTo(3);
    assertThat(v.headTag()).isNotNull();

    // rolled back with the movement
    tx.executeWithoutResult(s -> {
      trail.record(dividend(holder));
      s.setRollbackOnly();
    });
    assertThat(rows()).isEqualTo(3);

    // a trace that cannot be written stops the movement (unknown holder: refused by the foreign key)
    assertThatThrownBy(() -> tx.executeWithoutResult(s -> trail.record(dividend(UUID.randomUUID()))))
        .isInstanceOf(org.springframework.dao.DataAccessException.class);

    audit.record(new AuditService.Event("LOGIN_SUCCESS", "SUCCESS", holder, holder, null, Map.of()));
    assertThat(audit.verifyChain().orElseThrow().intact()).isTrue();
  }
}
