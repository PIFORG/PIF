package com.pif.api.privacy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The user's rights over their own data (loi 2004-63 art. 32 et 40 : consulter, obtenir copie, faire effacer ;
 * RGPD art. 15, 17 et 20).
 *
 * <ul>
 *   <li><b>Export</b>: everything the platform holds about the player, one JSON document, table by table. Secrets
 *       are left out (password hash, encrypted MFA secret, token and code hashes, peppered IP digest): they are
 *       unreadable by design and would only help an attacker who got hold of the file.</li>
 *   <li><b>Erasure</b>: done at once, in one transaction. What identifies or describes the person is deleted
 *       (sessions, preferences, Finboursa conversations, comments, chat messages, learning history, watchlist) and the
 *       account row keeps no name, e-mail, secret or date of activity. The game's money journal (orders, cash entries,
 *       bank statement) is append-only and shared with other players (their trades have this player as
 *       counterparty), so it stays, attached to the anonymous row: once nothing links it to a person it is no longer
 *       personal data (RGPD considérant 26). The security journal follows its own one-year limit
 *       ({@link RetentionService}).</li>
 * </ul>
 */
@Service
public class PersonalDataService {

  /** What other players see in place of an erased player's name, everywhere. */
  public static final String ERASED_NAME = "Joueur supprimé";

  static final Set<String> SECRETS = Set.of("password_hash", "mfa_secret_encrypted", "mfa_pending_secret_encrypted",
      "mfa_secret_key_version", "mfa_last_accepted_step", "token_hash", "code_hash", "ip_digest");

  private static final String MINE = "(SELECT id FROM trading_portfolios WHERE user_id = :u)";
  private static final String MY_SESSIONS = "(SELECT id FROM learning_sessions WHERE user_id = :u)";

  /** Every table that holds data about one player, in the order of the export. */
  static final List<Section> SECTIONS = List.of(
      new Section("compte", "SELECT * FROM users WHERE id = :u"),
      new Section("preferences", "SELECT * FROM user_preferences WHERE user_id = :u"),
      new Section("sessions", "SELECT * FROM auth_sessions WHERE user_id = :u ORDER BY created_at"),
      new Section("journalDeSecurite",
          // the address digest of a money trace is left out, like every other address digest
          "SELECT id, actor_user_id, subject_user_id, event_type, outcome, correlation_id, "
              + "context - 'ipDigest' AS context, created_at FROM audit_events "
              + "WHERE actor_user_id = :u OR subject_user_id = :u ORDER BY created_at"),
      new Section("comptesTitres", "SELECT * FROM trading_portfolios WHERE user_id = :u ORDER BY created_at"),
      new Section("ordres", "SELECT * FROM trading_orders WHERE portfolio_id IN " + MINE + " ORDER BY created_at"),
      new Section("executions", "SELECT * FROM trading_executions WHERE portfolio_id IN " + MINE),
      new Section("positions", "SELECT * FROM portfolio_positions WHERE portfolio_id IN " + MINE),
      new Section("mouvementsEspeces",
          "SELECT * FROM portfolio_cash_entries WHERE portfolio_id IN " + MINE + " ORDER BY created_at"),
      new Section("valorisations", "SELECT * FROM portfolio_valuation_snapshots WHERE portfolio_id IN " + MINE),
      new Section("carnetEntreJoueurs", "SELECT * FROM order_book_orders WHERE user_id = :u ORDER BY created_at"),
      new Section("options", "SELECT * FROM option_positions WHERE portfolio_id IN " + MINE),
      new Section("optionsTransactions", "SELECT * FROM option_trades WHERE portfolio_id IN " + MINE),
      new Section("turbos", "SELECT * FROM turbo_positions WHERE portfolio_id IN " + MINE),
      new Section("turbosTransactions", "SELECT * FROM turbo_trades WHERE portfolio_id IN " + MINE),
      new Section("turbosAlertes", "SELECT * FROM turbo_alerts WHERE portfolio_id IN " + MINE),
      new Section("banqueComptes", "SELECT * FROM bank.accounts WHERE holder_id = :u"),
      new Section("banqueReleve", "SELECT e.* FROM bank.entries e JOIN bank.accounts a ON a.id = e.account_id "
          + "WHERE a.holder_id = :u ORDER BY e.account_id, e.seq"),
      new Section("listeDeSurveillance", "SELECT * FROM watchlist_items WHERE user_id = :u"),
      new Section("salles", "SELECT * FROM market_room_members WHERE user_id = :u"),
      new Section("sallesMessages", "SELECT * FROM market_room_messages WHERE sender_user_id = :u ORDER BY created_at"),
      new Section("defis", "SELECT * FROM platform_challenge_entries WHERE user_id = CAST(:u AS text)"),
      new Section("finStoriesProgression", "SELECT * FROM story_progress WHERE user_id = :u"),
      new Section("finStoriesJaime", "SELECT * FROM story_likes WHERE user_id = :u"),
      new Section("finStoriesCommentaires", "SELECT * FROM story_comments WHERE user_id = :u ORDER BY created_at"),
      new Section("apprentissageSessions", "SELECT * FROM learning_sessions WHERE user_id = :u ORDER BY started_at"),
      new Section("apprentissageEvenements",
          "SELECT * FROM learning_events WHERE session_id IN " + MY_SESSIONS),
      new Section("apprentissageCommandes",
          "SELECT * FROM learning_commands WHERE session_id IN " + MY_SESSIONS),
      new Section("apprentissageEvaluations", "SELECT * FROM learning_assessments WHERE user_id = :u"),
      new Section("competences", "SELECT * FROM competency_observations WHERE user_id = :u"),
      new Section("mentor", "SELECT * FROM mentor_interactions WHERE user_id = :u"),
      new Section("echoPreferences", "SELECT * FROM echo_preferences WHERE user_id = :u"),
      new Section("echoConversations", "SELECT * FROM echo_conversations WHERE user_id = :u ORDER BY created_at"),
      new Section("echoMessages", "SELECT * FROM echo_messages WHERE user_id = :u ORDER BY created_at"),
      new Section("echoDecisions", "SELECT * FROM echo_decisions WHERE user_id = :u"),
      new Section("echoAlertes", "SELECT * FROM echo_alerts WHERE user_id = :u"),
      new Section("actuariatScenarios", "SELECT * FROM actuarial_scenarios WHERE user_id = :u"),
      new Section("actuariatSimulations", "SELECT * FROM actuarial_simulation_runs WHERE user_id = :u"),
      new Section("actuariatProvisionnement", "SELECT * FROM actuarial_reserving_runs WHERE user_id = :u"),
      new Section("diagnosticEtat", "SELECT * FROM user_onboarding WHERE user_id = :u"),
      new Section("diagnosticEvaluations",
          "SELECT * FROM onboarding_assessments WHERE user_id = :u ORDER BY started_at"),
      new Section("diagnosticReponses", "SELECT * FROM onboarding_answers WHERE assessment_id IN "
          + "(SELECT id FROM onboarding_assessments WHERE user_id = :u) ORDER BY assessment_id, step_index"),
      new Section("parrainageCode", "SELECT code, created_at FROM referral_codes WHERE user_id = :u"),
      new Section("parrainageMonParrain",
          "SELECT created_at, qualified_at FROM referrals WHERE referee_id = :u"),
      new Section("parrainageMesFilleuls",
          "SELECT created_at, qualified_at, reward_points FROM referrals WHERE referrer_id = :u ORDER BY created_at"));

  /** Deleted outright at erasure: data that describe the person and that nobody else's game depends on. */
  static final List<String> ERASED = List.of(
      "DELETE FROM auth_tokens WHERE user_id = :u",
      "DELETE FROM auth_sessions WHERE user_id = :u",
      "DELETE FROM mfa_recovery_codes WHERE user_id = :u",
      "DELETE FROM user_preferences WHERE user_id = :u",
      "DELETE FROM watchlist_items WHERE user_id = :u",
      "DELETE FROM story_comments WHERE user_id = :u",
      "DELETE FROM story_likes WHERE user_id = :u",
      "DELETE FROM story_progress WHERE user_id = :u",
      "DELETE FROM learning_sessions WHERE user_id = :u",
      "DELETE FROM learning_assessments WHERE user_id = :u",
      "DELETE FROM competency_observations WHERE user_id = :u",
      "DELETE FROM mentor_interactions WHERE user_id = :u",
      "DELETE FROM echo_messages WHERE user_id = :u",
      "DELETE FROM echo_conversations WHERE user_id = :u",
      "DELETE FROM echo_decisions WHERE user_id = :u",
      "DELETE FROM echo_alerts WHERE user_id = :u",
      "DELETE FROM echo_preferences WHERE user_id = :u",
      "DELETE FROM actuarial_simulation_runs WHERE user_id = :u",
      "DELETE FROM actuarial_reserving_runs WHERE user_id = :u",
      "DELETE FROM actuarial_scenarios WHERE user_id = :u",
      "DELETE FROM market_room_messages WHERE sender_user_id = :u",
      // l'état d'abord : il référence les évaluations
      "DELETE FROM user_onboarding WHERE user_id = :u",
      "DELETE FROM onboarding_assessments WHERE user_id = :u",
      "DELETE FROM referrals WHERE referee_id = :u OR referrer_id = :u",
      "DELETE FROM referral_codes WHERE user_id = :u");

  record Section(String name, String sql) {}

  private final JdbcClient jdbc;

  public PersonalDataService(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(readOnly = true)
  public Map<String, Object> export(UUID userId, Instant at) {
    Map<String, Object> doc = new LinkedHashMap<>();
    doc.put("exporteLe", at.toString());
    doc.put("note", "Toutes les données que la plateforme garde sur vous. Sont omis les secrets illisibles par "
        + "construction : empreinte du mot de passe, secret de double authentification chiffré, empreintes des jetons, "
        + "des codes de secours et de l'adresse IP.");
    for (Section s : SECTIONS) {
      List<Map<String, Object>> rows = jdbc.sql(s.sql()).param("u", userId).query().listOfRows();
      List<Map<String, Object>> clean = new ArrayList<>(rows.size());
      for (Map<String, Object> row : rows) {
        Map<String, Object> out = new LinkedHashMap<>();
        row.forEach((k, v) -> {
          if (!SECRETS.contains(k)) out.put(k, plain(v));
        });
        clean.add(out);
      }
      doc.put(s.name(), clean);
    }
    return doc;
  }

  /**
   * Erases the player's personal data. Their working orders are cancelled first, so an erased account never trades
   * again; the account row stays as an anonymous shell because the money journal (append-only) points to it.
   */
  @Transactional
  public Map<String, Integer> erase(UUID userId, Instant now) {
    Timestamp ts = Timestamp.from(now);
    Map<String, Integer> done = new LinkedHashMap<>();
    done.put("ordresAnnules", jdbc.sql("UPDATE trading_orders SET status = 'CANCELLED'::trading_order_status, "
            + "status_reason = 'ACCOUNT_DELETED', updated_at = :t WHERE portfolio_id IN " + MINE
            + " AND status IN ('OPEN'::trading_order_status, 'PARTIALLY_FILLED'::trading_order_status)")
        .param("u", userId).param("t", ts).update()
        + jdbc.sql("UPDATE order_book_orders SET status = 'CANCELLED', status_reason = 'ACCOUNT_DELETED', "
            + "updated_at = :t WHERE user_id = :u AND status IN ('OPEN', 'PARTIAL')")
        .param("u", userId).param("t", ts).update());
    int deleted = 0;
    for (String sql : ERASED) deleted += jdbc.sql(sql).param("u", userId).update();
    done.put("lignesEffacees", deleted);
    jdbc.sql("UPDATE market_room_members SET display_name = :n, left_at = COALESCE(left_at, :t) WHERE user_id = :u")
        .param("n", ERASED_NAME).param("t", ts).param("u", userId).update();
    jdbc.sql("UPDATE market_room_events SET payload_json = jsonb_set(payload_json, '{displayName}', to_jsonb(CAST(:n "
            + "AS text))) WHERE actor_user_id = :u AND payload_json ->> 'displayName' IS NOT NULL")
        .param("n", ERASED_NAME).param("u", userId).update();
    jdbc.sql("UPDATE platform_challenge_entries SET display_name = :n WHERE user_id = CAST(:u AS text)")
        .param("n", ERASED_NAME).param("u", userId).update();
    jdbc.sql("""
        UPDATE users SET status = 'DELETED'::user_status, deleted_at = :t, email = :e,
          first_name = :n, last_name = '', password_hash = '!', email_verified_at = NULL,
          password_changed_at = NULL, failed_login_count = 0, locked_until = NULL,
          mfa_enabled = false, mfa_verified_at = NULL, mfa_secret_encrypted = NULL, mfa_secret_key_version = NULL,
          mfa_pending_secret_encrypted = NULL, mfa_pending_created_at = NULL, mfa_last_accepted_step = NULL,
          last_login_at = NULL, last_active_at = NULL, security_version = security_version + 1, updated_at = :t
        WHERE id = :u""")
        .param("t", ts).param("e", "deleted:" + userId + "@invalid.local").param("n", ERASED_NAME)
        .param("u", userId).update();
    return done;
  }

  private static Object plain(Object v) {
    if (v instanceof Timestamp t) return t.toInstant().toString();
    if (v instanceof java.sql.Date d) return d.toString();
    if (v != null && v.getClass().getName().startsWith("org.postgresql.")) return v.toString(); // jsonb, citext
    if (v instanceof java.sql.Array a) {
      try {
        return a.getArray();
      } catch (java.sql.SQLException e) {
        return String.valueOf(a);
      }
    }
    return v;
  }
}
