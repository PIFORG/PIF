package com.pif.api.config;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Read-only schema check at startup: the tables and columns the platform relies on must exist in
 * the search path (schemas {@code platform} and {@code market}). Nothing is created or altered here:
 * Flyway owns schema creation and migration.
 */
@Component
public class DatabaseStartupChecks implements InitializingBean {

  private static final Logger log = LoggerFactory.getLogger(DatabaseStartupChecks.class);

  static final Map<String, Set<String>> REQUIRED_COLUMNS = Map.of(
      "users", Set.of("id", "email", "first_name", "last_name", "password_hash", "role", "experience_level",
          "email_verified", "email_verified_at", "status", "failed_login_count", "locked_until", "mfa_enabled",
          "mfa_verified_at", "mfa_secret_encrypted", "mfa_last_accepted_step", "security_version", "deleted_at",
          "created_at", "updated_at", "last_login_at", "last_active_at"),
      "user_preferences", Set.of("id", "user_id", "preferred_currency", "timezone", "chart_theme",
          "notify_email_security", "notify_market_digest", "training_difficulty", "reduce_motion", "high_contrast",
          "created_at", "updated_at"),
      "auth_sessions", Set.of("id", "user_id", "created_at", "last_seen_at", "expires_at", "revoked_at",
          "revoked_reason", "user_agent", "ip_digest", "device_label"),
      "auth_tokens", Set.of("id", "user_id", "session_id", "type", "token_hash", "expires_at", "used_at",
          "revoked_at", "replaced_by_id", "created_at"),
      "mfa_recovery_codes", Set.of("id", "user_id", "code_hash", "used_at", "created_at"),
      "audit_events", Set.of("id", "actor_user_id", "subject_user_id", "event_type", "outcome", "correlation_id",
          "context", "created_at"),
      "instruments", Set.of("id", "symbol", "name", "asset_class", "status"),
      "market_price_bars", Set.of("id"));

  private final JdbcClient jdbc;
  private final Environment env;

  public DatabaseStartupChecks(JdbcClient jdbc, Environment env) {
    this.jdbc = jdbc;
    this.env = env;
  }

  @Override
  public void afterPropertiesSet() {
    try {
      verifySchema();
    } catch (org.springframework.dao.DataAccessResourceFailureException e) {
      if ("production".equals(env.getProperty("APP_ENV"))) throw e;
      log.warn("Database unavailable at startup; database-backed requests will return 503 until it is reachable.");
    }
  }

  private void verifySchema() {
    Map<String, Set<String>> actual = new HashMap<>();
    jdbc.sql("SELECT table_name, column_name FROM information_schema.columns WHERE table_schema = ANY (current_schemas(false))")
        .query((rs, i) -> Map.entry(rs.getString(1), rs.getString(2)))
        .list()
        .forEach(e -> actual.computeIfAbsent(e.getKey(), k -> new HashSet<>()).add(e.getValue()));
    for (Map.Entry<String, Set<String>> table : REQUIRED_COLUMNS.entrySet()) {
      Set<String> columns = actual.getOrDefault(table.getKey(), Set.of());
      Set<String> missing = new HashSet<>(table.getValue());
      missing.removeAll(columns);
      if (!missing.isEmpty()) {
        throw new IllegalStateException("Schema mismatch on " + table.getKey() + ": missing columns " + missing);
      }
    }
    log.info("Schema check passed: {} core tables verified in platform and market.", REQUIRED_COLUMNS.size());
  }
}
