package com.pif.api.referral;

import com.pif.api.audit.AuditService;
import com.pif.api.data.Db;
import com.pif.api.security.AuthUser;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Parrainage. Le filleul saisit le code de son parrain à l'inscription. Le parrain reçoit {@link #REWARD_POINTS}
 * points d'apprentissage quand son filleul a vérifié son adresse et terminé une première mission, pour au plus
 * {@link #MAX_REWARDED} filleuls (Conception : la récompense suit un apprentissage réel, et le plafond borne l'intérêt
 * de créer de faux comptes).
 *
 * <p>Ces points sont honorifiques : ni capital, ni PMF de salle, ni effet sur un classement. Le parrain ne voit de ses
 * filleuls que le prénom, la date d'inscription et l'état « en attente » ou « qualifié » (minimisation, RGPD art. 5).
 */
@Service
public class ReferralService {

  public static final int REWARD_POINTS = 20;
  public static final int MAX_REWARDED = 10;

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  @Autowired(required = false)
  private AuditService audit;

  public ReferralService(JdbcClient jdbc, TransactionTemplate tx) {
    this.jdbc = jdbc;
    this.tx = tx;
  }

  private static OffsetDateTime utc(Instant i) {
    return OffsetDateTime.ofInstant(i, ZoneOffset.UTC);
  }

  /** Le parrain d'un code valide, s'il existe un compte actif derrière. */
  public Optional<UUID> referrerFor(String code) {
    if (!ReferralCodes.isValid(code)) return Optional.empty();
    return jdbc.sql("""
            SELECT c.user_id FROM referral_codes c JOIN users u ON u.id = c.user_id
            WHERE c.code = ? AND u.status = 'ACTIVE' AND u.deleted_at IS NULL
            """)
        .param(code).query(UUID.class).optional();
  }

  /** Appelé dans la transaction qui crée le compte du filleul. */
  public void link(UUID referrerId, UUID refereeId, Instant now) {
    jdbc.sql("INSERT INTO referrals (referee_id, referrer_id, created_at) VALUES (?, ?, ?)")
        .params(refereeId, referrerId, utc(now)).update();
  }

  public Map<String, Object> mine(AuthUser user) {
    UUID userId = user.user().id();
    String code = ensureCode(userId);
    qualify(userId);
    List<Map<String, Object>> referrals = jdbc.sql("""
            SELECT u.first_name, r.created_at, r.qualified_at, r.reward_points
            FROM referrals r JOIN users u ON u.id = r.referee_id
            WHERE r.referrer_id = ? ORDER BY r.created_at DESC LIMIT 50
            """)
        .param(userId)
        .query((rs, i) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("firstName", rs.getString("first_name"));
          m.put("joinedAt", Db.iso(rs.getObject("created_at", OffsetDateTime.class).toInstant()));
          OffsetDateTime q = rs.getObject("qualified_at", OffsetDateTime.class);
          m.put("status", q == null ? "PENDING" : "QUALIFIED");
          m.put("qualifiedAt", q == null ? null : Db.iso(q.toInstant()));
          m.put("points", rs.getInt("reward_points"));
          return m;
        })
        .list();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("code", code);
    out.put("points", referrals.stream().mapToInt(r -> (Integer) r.get("points")).sum());
    out.put("rewardPoints", REWARD_POINTS);
    out.put("maxRewarded", MAX_REWARDED);
    out.put("referrals", referrals);
    return out;
  }

  private String ensureCode(UUID userId) {
    for (int attempt = 0; attempt < 5; attempt++) {
      Optional<String> existing = jdbc.sql("SELECT code FROM referral_codes WHERE user_id = ?")
          .param(userId).query(String.class).optional();
      if (existing.isPresent()) return existing.get();
      try {
        jdbc.sql("INSERT INTO referral_codes (user_id, code) VALUES (?, ?) ON CONFLICT (user_id) DO NOTHING")
            .params(userId, ReferralCodes.generate()).update();
      } catch (DuplicateKeyException e) {
        // Le code tiré existe déjà chez un autre compte (probabilité ~10^-12) : on en tire un autre.
      }
    }
    throw new IllegalStateException("Impossible d'attribuer un code de parrainage");
  }

  /** Qualifie les filleuls qui remplissent les conditions ; points tant que le plafond n'est pas atteint. */
  int qualify(UUID referrerId) {
    Integer awarded = tx.execute(status -> {
      List<UUID> ready = jdbc.sql("""
              SELECT r.referee_id FROM referrals r JOIN users u ON u.id = r.referee_id
              WHERE r.referrer_id = ? AND r.qualified_at IS NULL
                AND u.email_verified AND u.status = 'ACTIVE' AND u.deleted_at IS NULL
                AND EXISTS (SELECT 1 FROM learning_sessions s
                            WHERE s.user_id = r.referee_id AND s.kind = 'MISSION' AND s.status = 'COMPLETED')
              ORDER BY r.created_at
              FOR UPDATE OF r
              """)
          .param(referrerId).query(UUID.class).list();
      if (ready.isEmpty()) return 0;
      int rewarded = jdbc.sql("SELECT count(*) FROM referrals WHERE referrer_id = ? AND reward_points > 0")
          .param(referrerId).query(Integer.class).single();
      int points = 0;
      Instant now = Db.now();
      for (UUID referee : ready) {
        int p = rewarded < MAX_REWARDED ? REWARD_POINTS : 0;
        if (p > 0) rewarded++;
        points += p;
        jdbc.sql("UPDATE referrals SET qualified_at = ?, reward_points = ? WHERE referee_id = ? AND qualified_at IS NULL")
            .params(utc(now), p, referee).update();
      }
      return points;
    });
    int points = awarded == null ? 0 : awarded;
    if (points > 0 && audit != null) {
      audit.record(new AuditService.Event("REFERRAL_REWARDED", "SUCCESS", null, referrerId, null,
          Map.of("points", points)));
    }
    return points;
  }
}
