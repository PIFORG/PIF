package com.pif.api.admin;

import com.pif.api.ai.AiService;
import com.pif.api.audit.AuditService;
import com.pif.api.challenges.ChallengeService;
import com.pif.api.data.Db;
import com.pif.api.learning.engine.MissionCatalog;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.NewsService;
import com.pif.api.security.AuthUser;
import com.pif.api.stress.StressService;
import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.security.StaffRole;
import com.pif.api.security.StaffRole.Permission;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import com.pif.api.market.MarketSessionControl;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Platform administration: catalogues plus real write operations (instrument halt, pedagogical news,
 * mission/AI/stress flags, simulation parameters, challenge creation). Writes are audited.
 */
@Service
public class AdminPlatformService {

  private final AiService ai;
  private final MarketSessionControl sessions;
  private final PlayerPerformance performance;
  private final com.pif.api.ops.OpsMonitor ops;
  private final com.pif.api.auth.AuthService auth;
  private final StressService stress;
  private final ChallengeService challenges;
  private final PlatformAdminStore store;
  private final AuditService audit;
  private final NewsService news;
  private final TradingRepository trading;
  private final JdbcClient jdbc;
  private final MarketDataWarehouseRepository warehouse;

  @Autowired
  public AdminPlatformService(AiService ai, StressService stress, ChallengeService challenges,
      PlatformAdminStore store, AuditService audit, NewsService news, MarketSessionControl sessions,
      com.pif.api.auth.AuthService auth, PlayerPerformance performance, com.pif.api.ops.OpsMonitor ops,
      @Autowired(required = false) TradingRepository trading,
      @Autowired(required = false) JdbcClient jdbc,
      @Autowired(required = false) MarketDataWarehouseRepository warehouse) {
    this.ai = ai;
    this.sessions = sessions;
    this.performance = performance;
    this.ops = ops;
    this.auth = auth;
    this.stress = stress;
    this.challenges = challenges;
    this.store = store;
    this.audit = audit;
    this.news = news;
    this.trading = trading;
    this.jdbc = jdbc;
    this.warehouse = warehouse;
  }

  /** Unit-test constructor without JDBC/trading. */
  AdminPlatformService(AiService ai, StressService stress, ChallengeService challenges, PlatformAdminStore store,
      AuditService audit, NewsService news) {
    this(ai, stress, challenges, store, audit, news, null, null, null, null, null, null, null);
  }

  /** The role must hold the permission and the account be active (StaffRole). */
  private static void assertCan(AuthUser actor, Permission permission) {
    if (!StaffRole.can(actor.user().role(), permission) || !"ACTIVE".equals(actor.user().status())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN",
          com.pif.api.web.Messages.get("forbidden.admin_required"));
    }
  }

  private void audit(AuthUser actor, String type, Map<String, Object> context) {
    audit.record(new AuditService.Event(type, "SUCCESS", actor.user().id(), null, null, context));
  }

  private static void wrapPersist(Runnable action) {
    try {
      action.run();
    } catch (IllegalStateException e) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_SCHEMA_OUTDATED",
          com.pif.api.web.Messages.get("global.schema_outdated"));
    }
  }

  private static boolean wrapPersistBool(java.util.function.BooleanSupplier action) {
    try {
      return action.getAsBoolean();
    } catch (IllegalStateException e) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_SCHEMA_OUTDATED",
          com.pif.api.web.Messages.get("global.schema_outdated"));
    }
  }

  public Map<String, Object> supervision(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("title", "Supervision de la plateforme");
    body.put("modules", List.of(
        Map.of("id", "users", "label", "Utilisateurs et audit", "status", "LIVE_WRITES"),
        Map.of("id", "markets", "label", "Instruments et provenance", "status", "LIVE_WRITES"),
        Map.of("id", "learning", "label", "Missions pédagogiques", "status", "LIVE_WRITES"),
        Map.of("id", "ai", "label", "Modèles IA", "status", "LIVE_WRITES"),
        Map.of("id", "stress", "label", "Scénarios bancaires", "status", "LIVE_WRITES"),
        Map.of("id", "challenges", "label", "Défis virtuels", "status", "LIVE_WRITES"),
        Map.of("id", "news", "label", "Fil d'actualités (réelles et pédagogiques)", "status", "LIVE_WRITES"),
        Map.of("id", "warehouse", "label", "Données de marché", "status", "LIVE"),
        Map.of("id", "sim", "label", "Paramètres de simulation", "status", "LIVE_WRITES"),
        Map.of("id", "actuarial", "label", "Actuariat", "status", "LIVE")));
    body.put("note",
        "L'administration agit sur les instruments, les actualités, les missions, les modèles, les scénarios, les défis "
            + "et les séances ; chaque décision est écrite dans le journal d'audit.");
    body.put("stats", globalStats());
    body.put("simulation", store.simulationParams());
    if (warehouse != null && warehouse.tablesPresent()) {
      body.put("marketWarehouse", warehouse.coverageSummary());
    }
    return body;
  }

  private Map<String, Object> globalStats() {
    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("adminNews", store.newsItems().size());
    stats.put("disabledFlags", store.flagsSnapshot().values().stream().filter(PlatformAdminStore.DISABLED::equals).count());
    if (jdbc == null) {
      stats.put("persistence", "IN_MEMORY");
      return stats;
    }
    try {
      stats.put("users", jdbc.sql("SELECT COUNT(*) FROM users").query(Long.class).single());
      stats.put("learningSessions", jdbc.sql("SELECT COUNT(*) FROM learning_sessions").query(Long.class).single());
      stats.put("portfolios", jdbc.sql("SELECT COUNT(*) FROM trading_portfolios").query(Long.class).single());
      stats.put("realInstruments",
          jdbc.sql("SELECT COUNT(*) FROM instruments WHERE fictional = false").query(Long.class).single());
      stats.put("persistence", "POSTGRESQL");
    } catch (DataAccessException e) {
      stats.put("persistence", "PARTIAL");
      stats.put("persistenceNote", "Certaines tables de statistiques sont indisponibles.");
    }
    return stats;
  }

  public Map<String, Object> markets(AuthUser actor) {
    return markets(actor, null);
  }

  /** Instruments, sources and imports; {@code query} narrows the instruments by symbol or name. */
  public Map<String, Object> markets(AuthUser actor, String query) {
    assertCan(actor, Permission.VIEW_GAME);
    String wanted = query == null ? "" : query.trim().toLowerCase(java.util.Locale.ROOT);
    List<Map<String, Object>> instruments = new ArrayList<>();
    if (trading != null) {
      try {
        for (InstrumentRow i : trading.instruments()) {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("symbol", i.symbol());
          row.put("name", i.name());
          row.put("sector", i.sector());
          row.put("assetClass", i.assetClass());
          row.put("status", i.status());
          row.put("lotSize", i.lotSize());
          row.put("currency", i.quoteCurrency());
          row.put("providerId", i.providerId());
          row.put("fictional", i.fictional());
          row.put("provenance", i.fictional() ? "FICTIONAL" : "HISTORICAL");
          row.put("operatorHalted", haltedByOperator(i.symbol()));
          instruments.add(row);
        }
      } catch (DataAccessException e) {
        // catalogue unavailable: an empty table, never an invented one
      }
    }
    long historicalCount = instruments.stream().filter(r -> Boolean.FALSE.equals(r.get("fictional"))).count();
    long fictionalCount = instruments.size() - historicalCount;
    // Admin table: the instruments in the game first, then the others; a search reaches every instrument.
    List<Map<String, Object>> listed = instruments.stream()
        .filter(r -> wanted.isEmpty() || matches(r, wanted))
        .sorted(java.util.Comparator.comparingInt(AdminPlatformService::listRank))
        .limit(LISTED).toList();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("instruments", listed);
    body.put("instrumentCount", instruments.size());
    body.put("fictionalCount", fictionalCount);
    body.put("historicalCount", historicalCount);
    body.put("activeCount", instruments.stream().filter(r -> "ACTIVE".equals(r.get("status"))).count());
    body.put("instrumentsListed", listed.size());
    body.put("writable", trading != null);
    body.put("actions", List.of("HALT", "RESUME"));
    body.put("description",
        "Instruments des séances réelles rejouées de Tunisie, de France et des États-Unis. Les titres sans donnée utilisable et les "
            + "anciens titres fictifs restent suspendus.");
    if (warehouse != null && warehouse.tablesPresent()) {
      body.put("warehouse", warehouse.coverageSummary());
      if (jdbc != null) {
        try {
          body.put("importBatches", jdbc.sql("""
              SELECT id::text AS id, source_id, status, rows_read, rows_inserted, rows_updated, rows_rejected,
                     started_at, finished_at
              FROM market_import_batches ORDER BY started_at DESC LIMIT 20
              """).query((rs, n) -> {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("id", rs.getString("id"));
                b.put("sourceId", rs.getString("source_id"));
                b.put("status", rs.getString("status"));
                b.put("rowsRead", rs.getObject("rows_read"));
                b.put("rowsInserted", rs.getObject("rows_inserted"));
                b.put("rowsUpdated", rs.getObject("rows_updated"));
                b.put("rowsRejected", rs.getObject("rows_rejected"));
                b.put("startedAt", rs.getTimestamp("started_at") == null ? null
                    : rs.getTimestamp("started_at").toInstant().toString());
                b.put("finishedAt", rs.getTimestamp("finished_at") == null ? null
                    : rs.getTimestamp("finished_at").toInstant().toString());
                return b;
              }).list());
          body.put("sources", jdbc.sql("""
              SELECT id, name, kind, market, license_note, homepage_url FROM market_data_sources ORDER BY id
              """).query((rs, n) -> {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("id", rs.getString("id"));
                s.put("name", rs.getString("name"));
                s.put("kind", rs.getString("kind"));
                s.put("market", rs.getString("market"));
                s.put("licenseNotes", rs.getString("license_note"));
                s.put("homepageUrl", rs.getString("homepage_url"));
                return s;
              }).list());
        } catch (DataAccessException e) {
          body.put("importBatches", List.of());
        }
      }
    }
    return body;
  }

  public Map<String, Object> setInstrumentStatus(AuthUser actor, String symbol, String status) {
    assertCan(actor, Permission.MANAGE_REFERENCE_DATA);
    if (symbol == null || symbol.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Symbole requis.");
    }
    if (!"ACTIVE".equals(status) && !"HALTED".equals(status)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Statut invalide (ACTIVE ou HALTED).");
    }
    if (trading == null) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "TRADING_UNAVAILABLE",
          "Le référentiel d'instruments n'est pas disponible.");
    }
    String code = symbol.trim().toUpperCase();
    boolean resume = "ACTIVE".equals(status);
    // An instrument is also out of the game when it has no usable data or is a retired fictional one: only a halt
    // decided here can be lifted here.
    if (resume && !haltedByOperator(code)) {
      throw new ApiException(HttpStatus.CONFLICT, "INSTRUMENT_NOT_RESUMABLE",
          "Ce titre n'a pas été suspendu par l'administration : il est hors du jeu faute de données utilisables.");
    }
    int updated;
    try {
      if (!resume) {
        InstrumentRow row = trading.instrumentBySymbol(code).orElseThrow(() ->
            new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Instrument introuvable."));
        if (!"ACTIVE".equals(row.status())) {
          throw new ApiException(HttpStatus.CONFLICT, "INSTRUMENT_ALREADY_HALTED", "Ce titre est déjà suspendu.");
        }
        // written first: a halt whose origin was lost could never be lifted
        wrapPersist(() -> store.setFlag(PlatformAdminStore.FLAG_INSTRUMENT_PREFIX + code, PlatformAdminStore.DISABLED));
      }
      updated = trading.updateInstrumentStatus(code, status);
    } catch (DataAccessException e) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DATABASE_SCHEMA_OUTDATED",
          com.pif.api.web.Messages.get("global.schema_outdated"));
    }
    if (updated == 0) {
      throw new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Instrument introuvable.");
    }
    if (resume) wrapPersist(() -> store.setFlag(PlatformAdminStore.FLAG_INSTRUMENT_PREFIX + code, null));
    audit(actor, "ADMIN_INSTRUMENT_STATUS", Map.of("symbol", code, "status", status));
    return Map.of("symbol", code, "status", status, "updated", true);
  }

  /** How many instruments the admin table shows at once. */
  private static final int LISTED = 60;

  private boolean haltedByOperator(String symbol) {
    return store.isDisabled(PlatformAdminStore.FLAG_INSTRUMENT_PREFIX + symbol);
  }

  private static boolean matches(Map<String, Object> row, String wanted) {
    return String.valueOf(row.get("symbol")).toLowerCase(java.util.Locale.ROOT).contains(wanted)
        || String.valueOf(row.get("name")).toLowerCase(java.util.Locale.ROOT).contains(wanted);
  }

  /** Halted by a decision made here, then in the game, then out of the game, then fictional. */
  private static int listRank(Map<String, Object> row) {
    if (Boolean.TRUE.equals(row.get("operatorHalted"))) return 0;
    if (!Boolean.FALSE.equals(row.get("fictional"))) return 3;
    return "ACTIVE".equals(row.get("status")) ? 1 : 2;
  }

  public Map<String, Object> learning(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    List<Map<String, Object>> missions = MissionCatalog.MISSIONS.stream().map(m -> {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("slug", m.slug());
      row.put("title", m.title());
      row.put("level", m.level());
      String availability = m.availability();
      boolean disabled = store.isDisabled(PlatformAdminStore.FLAG_MISSION_PREFIX + m.slug());
      row.put("availability", availability);
      row.put("adminDisabled", disabled);
      row.put("effectiveAvailability", disabled ? "DISABLED_BY_ADMIN" : availability);
      row.put("order", m.order());
      return row;
    }).toList();
    long implemented = missions.stream().filter(m -> "IMPLEMENTED".equals(m.get("availability"))).count();
    long configured = missions.stream().filter(m -> "CONFIGURED".equals(m.get("availability"))).count();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("missions", missions);
    body.put("stats", Map.of("total", missions.size(), "implemented", implemented, "configured", configured,
        "adminDisabled", missions.stream().filter(m -> Boolean.TRUE.equals(m.get("adminDisabled"))).count()));
    body.put("progression", learningProgression());
    return body;
  }

  private Map<String, Object> learningProgression() {
    Map<String, Object> prog = new LinkedHashMap<>();
    if (jdbc == null) {
      prog.put("available", false);
      return prog;
    }
    try {
      prog.put("available", true);
      prog.put("sessions", jdbc.sql("SELECT COUNT(*) FROM learning_sessions").query(Long.class).single());
      prog.put("completed", jdbc.sql(
          "SELECT COUNT(*) FROM learning_sessions WHERE status::text = 'COMPLETED'")
          .query(Long.class).single());
    } catch (DataAccessException e) {
      prog.put("available", false);
      prog.put("note", "Tables learning_sessions indisponibles sur cette base.");
    }
    return prog;
  }

  public Map<String, Object> setMissionDisabled(AuthUser actor, String slug, boolean disabled) {
    assertCan(actor, Permission.RUN_GAME);
    if (slug == null || slug.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Mission à préciser.");
    }
    boolean known = MissionCatalog.MISSIONS.stream().anyMatch(m -> m.slug().equals(slug));
    if (!known) {
      throw new ApiException(HttpStatus.NOT_FOUND, "MISSION_NOT_FOUND", "Mission introuvable.");
    }
    String key = PlatformAdminStore.FLAG_MISSION_PREFIX + slug;
    wrapPersist(() -> store.setFlag(key, disabled ? PlatformAdminStore.DISABLED : PlatformAdminStore.ENABLED));
    audit(actor, "ADMIN_MISSION_FLAG", Map.of("slug", slug, "disabled", disabled));
    return Map.of("slug", slug, "adminDisabled", disabled);
  }

  public Map<String, Object> aiModels(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>(ai.overview());
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> models = (List<Map<String, Object>>) body.get("models");
    List<Map<String, Object>> enriched = new ArrayList<>();
    if (models != null) {
      for (Map<String, Object> m : models) {
        Map<String, Object> row = new LinkedHashMap<>(m);
        String id = String.valueOf(m.get("id"));
        row.put("adminDisabled", store.isDisabled(PlatformAdminStore.FLAG_AI_PREFIX + id));
        enriched.add(row);
      }
    }
    body.put("models", enriched);
    return body;
  }

  public Map<String, Object> setAiModelDisabled(AuthUser actor, String modelId, boolean disabled) {
    assertCan(actor, Permission.MANAGE_MODELS);
    if (modelId == null || modelId.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Identifiant de modèle requis.");
    }
    wrapPersist(() -> store.setFlag(PlatformAdminStore.FLAG_AI_PREFIX + modelId,
        disabled ? PlatformAdminStore.DISABLED : PlatformAdminStore.ENABLED));
    audit(actor, "ADMIN_AI_MODEL_FLAG", Map.of("modelId", modelId, "disabled", disabled));
    return Map.of("modelId", modelId, "adminDisabled", disabled);
  }

  public Map<String, Object> stressCatalog(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>(stress.catalog());
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> presets = (List<Map<String, Object>>) body.get("presets");
    if (presets != null) {
      List<Map<String, Object>> enriched = new ArrayList<>();
      for (Map<String, Object> p : presets) {
        Map<String, Object> row = new LinkedHashMap<>(p);
        String id = String.valueOf(p.get("id"));
        row.put("adminDisabled", store.isDisabled(PlatformAdminStore.FLAG_STRESS_PREFIX + id));
        enriched.add(row);
      }
      body.put("presets", enriched);
    }
    return body;
  }

  public Map<String, Object> setStressPresetDisabled(AuthUser actor, String presetId, boolean disabled) {
    assertCan(actor, Permission.RUN_GAME);
    if (presetId == null || presetId.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Identifiant de scénario requis.");
    }
    wrapPersist(() -> store.setFlag(PlatformAdminStore.FLAG_STRESS_PREFIX + presetId,
        disabled ? PlatformAdminStore.DISABLED : PlatformAdminStore.ENABLED));
    audit(actor, "ADMIN_STRESS_PRESET_FLAG", Map.of("presetId", presetId, "disabled", disabled));
    return Map.of("presetId", presetId, "adminDisabled", disabled);
  }

  public Map<String, Object> challengeStats(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    return challenges.list();
  }

  public Map<String, Object> createChallenge(AuthUser actor, String title, String description, Double capital) {
    assertCan(actor, Permission.RUN_GAME);
    Map<String, Object> created = challenges.create(actor, title, description, capital);
    audit(actor, "ADMIN_CHALLENGE_CREATE", Map.of("id", created.get("id"), "title", created.get("title")));
    return created;
  }

  public Map<String, Object> news(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    return news.feed();
  }

  public Map<String, Object> publishNews(AuthUser actor, String title, String summary, String symbol, String sector) {
    assertCan(actor, Permission.RUN_GAME);
    if (title == null || title.trim().length() < 8 || title.trim().length() > 160) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Titre invalide : entre 8 et 160 caractères.");
    }
    String id = "admin-news-" + UUID.randomUUID().toString().substring(0, 8);
    Instant at = Db.now();
    Map<String, Object> item = PlatformAdminStore.newsItem(id, title.trim(),
        summary == null || summary.isBlank()
            ? "Actualité pédagogique publiée par l'administration."
            : summary.trim(),
        symbol == null || symbol.isBlank() ? null : symbol.trim().toUpperCase(),
        sector, at);
    wrapPersist(() -> store.putNews(item));
    audit(actor, "ADMIN_NEWS_PUBLISH", Map.of("id", id, "title", title.trim()));
    return item;
  }

  public Map<String, Object> deleteNews(AuthUser actor, String id) {
    assertCan(actor, Permission.RUN_GAME);
    if (id == null || !id.startsWith("admin-news-")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Seules les actualités publiées par l'administration peuvent être retirées.");
    }
    boolean deleted = wrapPersistBool(() -> store.removeNews(id));
    if (!deleted) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NEWS_NOT_FOUND", "Actualité introuvable.");
    }
    audit(actor, "ADMIN_NEWS_DELETE", Map.of("id", id));
    return Map.of("id", id, "deleted", true);
  }

  public Map<String, Object> simulationParams(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>(store.simulationParams());
    body.put("note", "Le fil d'actualités peut être mis en pause. La profondeur du carnet n'est pas réglable : "
        + "elle est calibrée sur les séances mesurées.");
    body.put("markets", sessions == null ? List.of() : sessions.status(Db.now()));
    return body;
  }

  public Map<String, Object> updateSimulationParams(AuthUser actor, Boolean newsPaused) {
    assertCan(actor, Permission.RUN_GAME);
    Map<String, Object> current = store.simulationParams();
    boolean paused = newsPaused != null ? newsPaused : Boolean.TRUE.equals(current.get("newsPaused"));
    wrapPersist(() -> store.setSimulationParams(paused));
    Map<String, Object> updated = store.simulationParams();
    updated.put("updatedAt", Db.now().toString());
    audit(actor, "ADMIN_SIM_PARAMS", Map.of("newsPaused", paused));
    return updated;
  }

  /** Background work, data freshness and alerts (see OpsMonitor): reading it changes nothing. */
  public Map<String, Object> operations(AuthUser actor) {
    assertCan(actor, Permission.VIEW_OPERATIONS);
    if (ops == null) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OPS_UNAVAILABLE", "Supervision indisponible.");
    return ops.snapshot(Db.now());
  }

  /** Players' performance, read-only and under pseudonyms (see PlayerPerformance). */
  public Map<String, Object> players(AuthUser actor) {
    assertCan(actor, Permission.VIEW_PLAYERS);
    List<Map<String, Object>> rows = performance.rows();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("asOf", Db.iso(Db.now()));
    body.put("players", rows);
    body.put("method", List.of(
        "Les joueurs apparaissent sous pseudonyme : la performance n'a pas besoin de l'identité (RGPD, art. 25).",
        "Valeur : dernière valorisation enregistrée (ouverture, apport ou retrait, après chaque transaction), avec sa "
            + "date ; consulter ce tableau ne rejoue ni ne modifie aucun portefeuille.",
        "Rendement pondéré dans le temps : les apports et retraits ne comptent pas comme performance.",
        "Perte maximale : plus forte baisse depuis un sommet, sur les mêmes valorisations enregistrées.",
        "Gain : dernière valeur moins les apports nets ; les montants sont dans la devise du portefeuille."));
    return body;
  }

  /** CSV export of the same table, written to the audit log (an export leaves the platform). */
  public String playersCsv(AuthUser actor) {
    assertCan(actor, Permission.VIEW_PLAYERS);
    List<Map<String, Object>> rows = performance.rows();
    audit(actor, "ADMIN_PLAYERS_EXPORT", Map.of("rows", rows.size()));
    return PlayerPerformance.csv(rows);
  }

  /** State of the three replayed markets and the latest decisions, with their reason and author. */
  public Map<String, Object> marketSessions(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("markets", sessions.status(Db.now()));
    body.put("history", sessions.history(30).stream().map(e -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("market", e.market());
      m.put("action", e.action());
      m.put("reason", e.reason());
      m.put("actorId", e.actorId().toString());
      m.put("at", Db.iso(e.at()));
      return m;
    }).toList());
    body.put("rules", List.of(
        "Imposé : la Bourse fixe la séance (règlement général de la BVMT, art. 87) et suspend le marché sur un "
            + "risque technique, d'information ou de cours (loi 94-117, art. 68-4°).",
        "Conception : seuls les trois marchés rejoués se ferment ; la salle « Direct » suit les cours réels "
            + "américains, qu'aucun opérateur de la plateforme ne peut arrêter.",
        "Pendant la fermeture, aucun ordre n'est accepté et les ordres en attente ne s'exécutent pas ; les "
            + "annulations restent possibles."));
    return body;
  }

  /**
   * Closes or reopens a replayed market. Re-authentication first (a market-wide decision), then an append-only
   * event with the reason the players will read, and an audit entry.
   */
  public Map<String, Object> decideMarketSession(AuthUser actor, String market, AdminDtos.SessionDecision body,
      com.pif.api.auth.AuthService.ClientMeta meta) {
    assertCan(actor, Permission.RUN_GAME);
    if (!MarketSessionControl.MARKETS.contains(market)) {
      throw new ApiException(HttpStatus.NOT_FOUND, "MARKET_NOT_FOUND", "Marché inconnu : TN, FR ou US.");
    }
    auth.assertStepUp(actor.user(), body.password(), body.totpCode(), null, null, meta);
    MarketSessionControl.Event e;
    try {
      e = sessions.record(market, body.action(), body.reason(), actor.user().id(), Db.now());
    } catch (IllegalStateException conflict) {
      throw new ApiException(HttpStatus.CONFLICT, conflict.getMessage(), "CLOSE".equals(body.action())
          ? "Ce marché est déjà fermé." : "Ce marché est déjà ouvert.");
    }
    audit(actor, "CLOSE".equals(e.action()) ? "ADMIN_MARKET_CLOSE" : "ADMIN_MARKET_OPEN",
        Map.of("market", market, "reason", e.reason(), "eventId", e.id().toString()));
    return marketSessions(actor);
  }

  public Map<String, Object> actuarial(AuthUser actor) {
    assertCan(actor, Permission.VIEW_GAME);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("title", "Supervision actuarielle");
    body.put("modules", List.of(
        Map.of("id", "pricing", "label", "Tarification fréquence / coût", "status", "LIVE"),
        Map.of("id", "aggregate", "label", "Pertes agrégées Panjer / Monte Carlo", "status", "LIVE"),
        Map.of("id", "reserving", "label", "Provisionnement Chain-Ladder / BF / IBNR", "status", "LIVE"),
        Map.of("id", "capital-alm", "label", "Capital économique / actif-passif", "status", "LIVE")));
    body.put("note",
        "Tarification, provisionnement, capital économique et gestion actif-passif sont en service "
            + "(usage pédagogique, non réglementaire).");
    return body;
  }

  /** Used by AI/stress consumers to honour admin disable flags. */
  public boolean isAiModelDisabled(String modelId) {
    return store.isDisabled(PlatformAdminStore.FLAG_AI_PREFIX + modelId);
  }

  public boolean isStressPresetDisabled(String presetId) {
    return store.isDisabled(PlatformAdminStore.FLAG_STRESS_PREFIX + presetId);
  }

  public boolean isMissionDisabled(String slug) {
    return store.isDisabled(PlatformAdminStore.FLAG_MISSION_PREFIX + slug);
  }
}