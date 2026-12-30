package com.pif.api.challenges;

import com.pif.api.data.Db;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.RiskAdjusted;
import com.pif.api.web.ApiException;
import jakarta.annotation.PostConstruct;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Virtual trading challenges with fair starting capital and ranking.
 *
 * <p>The score is never told by the player. Joining opens a dedicated account with exactly the challenge's capital;
 * submitting reads that account on the server and freezes the result once. The ranking is the Sharpe ratio of the
 * account's session returns net of deposits and withdrawals ({@link RiskAdjusted}): an all-in bet does not win a short
 * contest, and a deposit cannot lift the score. Submission opens after {@link RiskAdjusted#MIN_SESSIONS} completed
 * sessions. Nobody can type a number into the ranking (Conception; what counts is what the server valued).
 */
@Service
public class ChallengeService {

  private static final Logger log = LoggerFactory.getLogger(ChallengeService.class);

  public record Challenge(String id, String title, String description, double startingCapital, String createdBy,
      Instant createdAt, boolean open) {}

  /** {@code score}: the frozen Sharpe ratio; {@code metrics}: the frozen risk-adjusted detail (null before submission). */
  public record Entry(String userId, String displayName, Double score, Double finalEquity, Instant joinedAt,
      Instant submittedAt, UUID accountId, RiskAdjusted.Score metrics) {

    public Entry(String userId, String displayName, Double score, Double finalEquity, Instant joinedAt,
        Instant submittedAt, UUID accountId) {
      this(userId, displayName, score, finalEquity, joinedAt, submittedAt, accountId, null);
    }
  }

  /** A challenge account name: the challenge's title, within the 60 characters of an account name. */
  static String accountName(Challenge c) {
    String name = "Défi : " + c.title();
    return name.length() <= 60 ? name : name.substring(0, 60);
  }

  /**
   * The challenge that comes with the platform. Its text lives here, so an older row of the base shows today's wording:
   * it only announces what the server applies, the ranking rule.
   */
  private static final String STARTER_ID = "challenge-demo-diversify";
  private static final String STARTER_TITLE = "Défi diversification";
  private static final String STARTER_TEXT = "Partez de 100 000 DT fictifs et obtenez le meilleur ratio de Sharpe : le "
      + "rendement rapporté au risque pris. Répartir entre plusieurs secteurs réduit le risque, donc aide au classement.";

  private final ConcurrentHashMap<String, Challenge> challenges = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, ConcurrentHashMap<String, Entry>> entries = new ConcurrentHashMap<>();
  private final JdbcClient jdbc;
  private final ChallengeAccounts accounts;
  private volatile Boolean schemaReady;

  @Autowired
  public ChallengeService(@Autowired(required = false) JdbcClient jdbc, ChallengeAccounts accounts) {
    this.jdbc = jdbc;
    this.accounts = accounts;
  }

  /** Unit-test constructor: in memory, with the given accounts. */
  public ChallengeService(ChallengeAccounts accounts) {
    this.jdbc = null;
    this.accounts = accounts;
    seedDemoIfEmpty();
  }

  /** Unit-test constructor without accounts (listing and creation only). */
  public ChallengeService() {
    this(null);
  }

  @PostConstruct
  public void init() {
    reload();
    seedDemoIfEmpty();
  }

  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    resetSchemaProbe();
    reload();
    seedDemoIfEmpty();
  }

  public synchronized void reload() {
    challenges.clear();
    entries.clear();
    if (!schemaReady()) {
      log.info("Challenges: in-memory only (platform_challenges missing).");
      return;
    }
    jdbc.sql("SELECT id, title, description, starting_capital, created_by, created_at, open FROM platform_challenges")
        .query((rs, i) -> {
          boolean starter = STARTER_ID.equals(rs.getString("id")) && "system".equals(rs.getString("created_by"));
          Challenge c = new Challenge(
              rs.getString("id"),
              starter ? STARTER_TITLE : rs.getString("title"),
              starter ? STARTER_TEXT : rs.getString("description"),
              rs.getDouble("starting_capital"),
              rs.getString("created_by"),
              rs.getTimestamp("created_at").toInstant(),
              rs.getBoolean("open"));
          challenges.put(c.id(), c);
          entries.put(c.id(), new ConcurrentHashMap<>());
          return null;
        }).list();
    jdbc.sql("SELECT challenge_id, user_id, display_name, score, final_equity, joined_at, submitted_at, "
            + "account_id, metrics::text AS metrics FROM platform_challenge_entries")
        .query((rs, i) -> {
          String cid = rs.getString("challenge_id");
          ConcurrentHashMap<String, Entry> map = entries.computeIfAbsent(cid, k -> new ConcurrentHashMap<>());
          Double score = (Double) rs.getObject("score");
          Double equity = (Double) rs.getObject("final_equity");
          Timestamp submitted = rs.getTimestamp("submitted_at");
          map.put(rs.getString("user_id"), new Entry(
              rs.getString("user_id"),
              rs.getString("display_name"),
              score,
              equity,
              rs.getTimestamp("joined_at").toInstant(),
              submitted == null ? null : submitted.toInstant(),
              (UUID) rs.getObject("account_id"),
              readMetrics(rs.getString("metrics"))));
          return null;
        }).list();
    log.info("Challenges reloaded: {} challenges.", challenges.size());
  }

  public boolean durable() {
    return schemaReady();
  }

  private boolean schemaReady() {
    if (jdbc == null) return false;
    Boolean cached = schemaReady;
    if (Boolean.TRUE.equals(cached)) return true;
    try {
      Integer n = jdbc.sql(
          "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ANY (current_schemas(false)) "
              + "AND table_name = 'platform_challenges'")
          .query(Integer.class).single();
      boolean ok = n != null && n == 1;
      schemaReady = ok ? true : false;
      return ok;
    } catch (DataAccessException e) {
      log.debug("platform_challenges schema probe deferred: {}", e.getMessage());
      schemaReady = null;
      return false;
    }
  }

  public void resetSchemaProbe() {
    schemaReady = null;
  }

  private void seedDemoIfEmpty() {
    if (!challenges.isEmpty()) return;
    Challenge seed = new Challenge(STARTER_ID, STARTER_TITLE, STARTER_TEXT,
        100_000, "system", Instant.parse("2026-11-15T12:00:00Z"), true);
    challenges.put(seed.id(), seed);
    entries.put(seed.id(), new ConcurrentHashMap<>());
    if (schemaReady()) persistChallenge(seed);
  }

  public Map<String, Object> list() {
    List<Map<String, Object>> items = challenges.values().stream()
        .sorted(Comparator.comparing(Challenge::createdAt).reversed())
        .map(this::challengeView)
        .toList();
    return Map.of("challenges", items, "note",
        "Chaque participant reçoit un compte dédié avec le même capital fictif : personne ne part avec un avantage.");
  }

  public Map<String, Object> create(AuthUser user, String title, String description, Double capital) {
    if (!com.pif.api.security.StaffRole.can(user.user().role(), com.pif.api.security.StaffRole.Permission.RUN_GAME)) {
      throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Seuls l'animateur et l'administrateur créent un défi.");
    }
    String t = title == null ? "" : title.trim();
    if (t.length() < 3 || t.length() > 80) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Titre invalide (3 à 80 caractères).");
    }
    double start = capital == null ? 100_000 : capital;
    if (start < 10_000 || start > 1_000_000) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Capital de départ entre 10 000 et 1 000 000 DT.");
    }
    String id = "challenge-" + UUID.randomUUID().toString().substring(0, 8);
    Challenge c = new Challenge(id, t, description == null || description.isBlank()
        ? "Le même capital fictif pour tous ; le meilleur ratio de Sharpe l'emporte."
        : description.trim(), start, user.user().id().toString(), Instant.now(), true);
    if (schemaReady()) persistChallenge(c);
    challenges.put(id, c);
    entries.put(id, new ConcurrentHashMap<>());
    return challengeView(c);
  }

  /** Joins once: the server opens the challenge account, with the challenge's capital and nothing else. */
  public Map<String, Object> join(AuthUser user, String challengeId) {
    Challenge c = require(challengeId);
    if (!c.open()) throw new ApiException(HttpStatus.CONFLICT, "CLOSED", "Ce défi est fermé.");
    if (accounts == null) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "UNAVAILABLE", "Les comptes de défi sont indisponibles.");
    }
    String uid = user.user().id().toString();
    entries.get(c.id()).computeIfAbsent(uid, id -> {
      UUID account = accounts.open(user, accountName(c), c.startingCapital());
      Entry entry = new Entry(uid, com.pif.api.privacy.PublicName.of(user.user().firstName(), user.user().lastName()),
          null, null, Instant.now(), null, account);
      if (schemaReady()) persistEntry(c.id(), entry);
      return entry;
    });
    return detail(user, challengeId);
  }

  /** Freezes the player's result, read on the server from the challenge account. Once only. */
  public Map<String, Object> submit(AuthUser user, String challengeId) {
    Challenge c = require(challengeId);
    String uid = user.user().id().toString();
    ConcurrentHashMap<String, Entry> map = entries.get(c.id());
    synchronized (map) {
      Entry existing = map.get(uid);
      if (existing == null || existing.accountId() == null) {
        throw new ApiException(HttpStatus.CONFLICT, "NOT_JOINED", "Rejoignez le défi avant de soumettre.");
      }
      if (existing.submittedAt() != null) {
        throw new ApiException(HttpStatus.CONFLICT, "ALREADY_SUBMITTED", "Votre résultat est déjà enregistré.");
      }
      ChallengeAccounts.Result r = accounts.result(user, existing.accountId());
      RiskAdjusted.Score risk = r.risk();
      if (risk == null || !risk.ranked()) {
        throw new ApiException(HttpStatus.CONFLICT, "NOT_ENOUGH_SESSIONS",
            risk == null || risk.reason() == null
                ? "Le résultat ne peut pas encore être mesuré : revenez après quelques séances."
                : "Trop tôt pour soumettre. " + risk.reason());
      }
      Entry updated = new Entry(uid, existing.displayName(), risk.sharpe(), r.equity(), existing.joinedAt(),
          Instant.now(), existing.accountId(), risk);
      if (schemaReady()) persistEntry(c.id(), updated);
      map.put(uid, updated);
    }
    return detail(user, challengeId);
  }

  /** The ranking, plus where the asking player stands (their account, whether they have submitted). */
  public Map<String, Object> detail(AuthUser user, String challengeId) {
    Map<String, Object> body = detail(challengeId, user == null ? null : user.user().id().toString());
    Entry mine = user == null ? null
        : entries.getOrDefault(challengeId, new ConcurrentHashMap<>()).get(user.user().id().toString());
    Map<String, Object> me = new LinkedHashMap<>();
    me.put("joined", mine != null);
    me.put("accountId", mine == null || mine.accountId() == null ? null : mine.accountId().toString());
    me.put("submitted", mine != null && mine.submittedAt() != null);
    if (mine != null && mine.accountId() != null && mine.submittedAt() == null) me.put("progress", progress(user, mine));
    body.put("me", me);
    return body;
  }

  /** The account's standing now, as submission would read it; null when it cannot be valued at this moment. */
  private Map<String, Object> progress(AuthUser user, Entry mine) {
    try {
      ChallengeAccounts.Result r = accounts.result(user, mine.accountId());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("equity", r.equity());
      m.put("contributions", r.contributions());
      m.put("metrics", r.risk() == null ? null : r.risk().toJson());
      return m;
    } catch (ApiException e) {
      log.debug("Challenge account not valued: {}", e.getMessage());
      return null;
    }
  }

  public Map<String, Object> detail(String challengeId) {
    return detail(challengeId, null);
  }

  /** {@code viewerId}: the row of this player carries {@code me}. */
  private Map<String, Object> detail(String challengeId, String viewerId) {
    Challenge c = require(challengeId);
    List<Map<String, Object>> ranking = entries.getOrDefault(c.id(), new ConcurrentHashMap<>()).values().stream()
        .filter(e -> e.score() != null)
        .sorted((a, b) -> a.metrics() != null && b.metrics() != null ? RiskAdjusted.compare(a.metrics(), b.metrics())
            : Double.compare(b.score(), a.score()))
        .map(e -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("displayName", e.displayName());
          if (e.userId().equals(viewerId)) row.put("me", true);
          row.put("sharpe", e.score());
          row.put("metrics", e.metrics() == null ? null : e.metrics().toJson());
          row.put("finalEquity", e.finalEquity());
          row.put("submittedAt", e.submittedAt() == null ? null : e.submittedAt().toString());
          return row;
        })
        .toList();
    Map<String, Object> body = new LinkedHashMap<>(challengeView(c));
    body.put("ranking", ranking);
    body.put("participants", entries.getOrDefault(c.id(), new ConcurrentHashMap<>()).size());
    body.put("scoreRule", "Classement au ratio de Sharpe : rendement moyen par séance ÷ son écart-type, annualisé, "
        + "sur les rendements du compte du défi hors apports et retraits, lus par le serveur au moment de la soumission. "
        + "Tout miser sur un titre augmente le risque autant que le gain espéré : ça ne paie pas. Soumission possible "
        + "après " + RiskAdjusted.MIN_SESSIONS + " séances terminées ; une seule soumission.");
    body.put("minSessions", RiskAdjusted.MIN_SESSIONS);
    return body;
  }

  private void persistChallenge(Challenge c) {
    jdbc.sql("INSERT INTO platform_challenges (id, title, description, starting_capital, created_by, created_at, open) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?) "
            + "ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, description = EXCLUDED.description, "
            + "starting_capital = EXCLUDED.starting_capital, open = EXCLUDED.open")
        .params(c.id(), c.title(), c.description(), c.startingCapital(), c.createdBy(),
            Timestamp.from(c.createdAt()), c.open())
        .update();
  }

  private void persistEntry(String challengeId, Entry e) {
    jdbc.sql("INSERT INTO platform_challenge_entries "
            + "(challenge_id, user_id, display_name, score, final_equity, joined_at, submitted_at, account_id, metrics) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb)) "
            + "ON CONFLICT (challenge_id, user_id) DO UPDATE SET display_name = EXCLUDED.display_name, "
            + "score = EXCLUDED.score, final_equity = EXCLUDED.final_equity, submitted_at = EXCLUDED.submitted_at, "
            + "metrics = EXCLUDED.metrics")
        .params(challengeId, e.userId(), e.displayName(), e.score(), e.finalEquity(),
            Timestamp.from(e.joinedAt()),
            e.submittedAt() == null ? null : Timestamp.from(e.submittedAt()), e.accountId(),
            e.metrics() == null ? null : writeMetrics(e.metrics()))
        .update();
  }

  private static String writeMetrics(RiskAdjusted.Score s) {
    try {
      return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(s.toJson());
    } catch (Exception e) {
      return null;
    }
  }

  private static RiskAdjusted.Score readMetrics(String text) {
    if (text == null || text.isBlank()) return null;
    try {
      return RiskAdjusted.Score.fromJson(new com.fasterxml.jackson.databind.ObjectMapper().readValue(text, Map.class));
    } catch (Exception e) {
      return null;
    }
  }

  private Challenge require(String id) {
    Challenge c = challenges.get(id);
    if (c == null) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Défi introuvable.");
    return c;
  }

  private Map<String, Object> challengeView(Challenge c) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", c.id());
    m.put("title", c.title());
    m.put("description", c.description());
    m.put("startingCapital", c.startingCapital());
    m.put("open", c.open());
    m.put("createdAt", c.createdAt().toString());
    m.put("currency", "TND");
    return m;
  }
}