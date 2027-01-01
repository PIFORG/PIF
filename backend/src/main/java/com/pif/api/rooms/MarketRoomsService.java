package com.pif.api.rooms;

import com.pif.api.data.Db;
import com.pif.api.finance.Money;
import com.pif.api.learning.LearningRepository;
import com.pif.api.learning.engine.Mastery;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.rooms.MarketRoomsRepository.MemberRow;
import com.pif.api.rooms.MarketRoomsRepository.RoomRow;
import com.pif.api.rooms.RoomEconomy.Rules;
import com.pif.api.rooms.RoomValuation.Snapshot;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.PortfoliosService;
import com.pif.api.trading.TradingDtos;
import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRules;
import com.pif.api.web.ApiException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException; // used by insertReward paths / clarity
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MarketRoomsService {

  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(MarketRoomsService.class);

  private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  private static final SecureRandom RNG = new SecureRandom();
  private final MarketRoomsRepository rooms;
  private final TradingRepository trading;
  private final PortfoliosService portfolios;
  private final MarketDataWarehouseRepository warehouse;
  private final RoomValuation valuation;
  private final RoomEventHub hub;
  private final JdbcClient jdbc;
  private final Clock clock;
  private final TransactionTemplate tx;
  private final LearningRepository learningRepo;
  private final ForecastModelPort forecastModelPort;
  private final RoomClock roomClock;
  private final com.pif.api.market.LiveUsFeed live;
  /** A « Direct » room: the American shares at their real price, in dollars, on the real clock. */
  static final String DIRECT = "DIRECT";
  /** Keeps Archive and Forecast on a 20s beat while Arena can tick faster. */
  private final ConcurrentHashMap<UUID, Long> pacedAt = new ConcurrentHashMap<>();

  public MarketRoomsService(MarketRoomsRepository rooms, TradingRepository trading, PortfoliosService portfolios,
      MarketDataWarehouseRepository warehouse, RoomValuation valuation, RoomEventHub hub, JdbcClient jdbc,
      Clock clock, PlatformTransactionManager txManager, LearningRepository learningRepo, RoomClock roomClock,
      com.pif.api.market.LiveUsFeed live) {
    this.live = live;
    this.roomClock = roomClock;
    this.rooms = rooms;
    this.trading = trading;
    this.portfolios = portfolios;
    this.warehouse = warehouse;
    this.valuation = valuation;
    this.hub = hub;
    this.jdbc = jdbc;
    this.clock = clock;
    this.tx = new TransactionTemplate(txManager);
    this.tx.setTimeout(30);
    this.learningRepo = learningRepo;
    this.forecastModelPort = new ForecastModelPort.Noop();
  }

  public boolean available() {
    return rooms.tablesPresent();
  }

  public Map<String, Object> catalog(AuthUser user) {
    assertAvailable();
    List<Map<String, Object>> list = new ArrayList<>();
    Map<UUID, String> roles = rooms.activeRoles(user.id());
    for (RoomRow r : rooms.listVisible(user.id())) {
      Map<String, Object> summary = roomSummary(live(r));
      summary.put("member", roles.containsKey(r.id()));
      summary.put("host", r.hostUserId().equals(user.id()));
      list.add(summary);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("rooms", list);
    m.put("doors", doorsCatalog());
    m.put("crises", CrisisTimelineCatalog.catalogJson());
    m.put("onboarding", onboardingCopy());
    m.put("disclaimer",
        "Simulation pédagogique uniquement — aucun argent réel, aucun produit financier réel.");
    return m;
  }

  public Map<String, Object> doors() {
    assertAvailable();
    return Map.of("doors", doorsCatalog(), "crises", CrisisTimelineCatalog.catalogJson());
  }

  public Map<String, Object> create(AuthUser user, Map<String, Object> body) {
    assertAvailable();
    String roomKindRaw = text(body.get("roomKind"), text(
        body.get("rules") instanceof Map<?, ?> rm ? rm.get("roomKind") : null, "")).toUpperCase(Locale.ROOT);
    final String roomKind = roomKindRaw.isBlank() ? null : roomKindRaw;
    if (roomKind != null && !List.of("ARCHIVE", "ARENA", "FORECAST", DIRECT).contains(roomKind)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Salle inconnue : Archive, Arena, Forecast ou Direct.");
    }
    if (DIRECT.equals(roomKind) && !live.configured()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "LIVE_UNAVAILABLE",
          "La salle Direct a besoin des clés du flux américain (ALPACA_API_KEY_ID, ALPACA_API_SECRET_KEY).");
    }

    String title = text(body.get("title"), defaultTitle(roomKind));
    if (title.length() < 3 || title.length() > 80) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Titre de salle invalide (3–80 caractères).");
    }
    String description = text(body.get("description"), defaultDescription(roomKind));
    // Forecast trains one player on their own weakest competency: nobody else has a place in it.
    boolean solo = "FORECAST".equals(roomKind);
    String visibility = solo ? "PRIVATE" : text(body.get("visibility"), "PUBLIC").toUpperCase(Locale.ROOT);
    String mode = text(body.get("mode"), defaultMode(roomKind)).toUpperCase(Locale.ROOT);
    if (!List.of("PUBLIC", "PRIVATE").contains(visibility)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Visibilité invalide.");
    }
    if (!List.of("LEARNING", "COMPETITION", "CLASSROOM", "PRACTICE").contains(mode)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Mode de salle invalide.");
    }
    @SuppressWarnings("unchecked")
    Map<String, Object> rulesRaw = body.get("rules") instanceof Map<?, ?> map
        ? new LinkedHashMap<>((Map<String, Object>) map) : new LinkedHashMap<>();
    if (roomKind != null) rulesRaw.put("roomKind", roomKind);
    if (solo) rulesRaw.put("maxParticipants", 1);
    Rules rules = applyRoomKindPresets(user, roomKind, Rules.fromJson(rulesRaw), body);
    // Mode-calibrated conversion caps (centralised — not scattered constants).
    double modeCap = RoomEconomy.conversionCapForMode(mode);
    if (!rulesRaw.containsKey("maxConversionCapital")) {
      rules = rules.withConversionCap(modeCap);
    }
    // a « Direct » room is played alone or against others, each with his own portfolio: no committee
    boolean teamEnabled = !DIRECT.equals(roomKind) && !solo && (Boolean.TRUE.equals(body.get("teamEnabled"))
        || Boolean.TRUE.equals(rulesRaw.get("teamEnabled"))
        || "CLASSROOM".equals(mode)
        || ("LEARNING".equals(mode) && rules.maxParticipants() > 1 && Boolean.TRUE.equals(body.get("committee"))));
    int votesRequired = (int) Math.max(1, num(body.get("votesRequired"),
        num(rulesRaw.get("votesRequired"), teamEnabled ? 2 : 1)));
    if (teamEnabled) {
      rules = rules.withTeam(true, votesRequired);
    }
    if ("PRACTICE".equals(mode) && !rulesRaw.containsKey("maxConversionCapital")) {
      rules = rules.withConversionCap(10_000);
    }
    String marketScope = rules.marketScope() == null ? "FICTIONAL" : rules.marketScope().toUpperCase(Locale.ROOT);
    final LocalDate simClock;
    if (rules.simStartDate() != null && !rules.simStartDate().isBlank()) {
      simClock = LocalDate.parse(rules.simStartDate());
    } else if (rules.crisisEpisodeId() != null) {
      simClock = crisisStart(rules.crisisEpisodeId());
    } else {
      simClock = null;
    }
    Instant now = now();
    // An Archive episode replays BVMT sessions on the room's own clock, from the opening of its first session.
    final Instant anchor = roomKind != null && List.of("ARCHIVE", "ARENA", "FORECAST").contains(roomKind)
        && simClock != null
        ? roomClock.opening(simClock).orElse(null) : null;
    final LocalDate firstSession = anchor == null ? simClock : roomClock.sessionDate(anchor);
    final Instant portfolioTime = anchor == null ? now : anchor;
    final int sessionMinutes = anchor == null ? RoomClock.DESK_SESSION_MINUTES : sessionMinutes(body);
    Instant inviteExpires = "PRIVATE".equals(visibility) ? now.plus(Duration.ofDays(7)) : null;
    UUID roomId = Db.newId();
    String code = uniqueCode();
    String display = displayName(user);
    final String modeFinal = mode;
    final Rules rulesCommitted = rules;
    RoomRow room = tx.execute(status -> {
      try {
        RoomRow created = rooms.insertRoom(roomId, code, title, description, visibility, modeFinal, user.id(),
            writeJson(rulesCommitted.toJson()), marketScope, rulesCommitted.crisisEpisodeId(), firstSession,
            rulesCommitted.maxParticipants(), inviteExpires, now);
        if (anchor != null) {
          rooms.anchorClock(roomId, anchor, null, firstSession, now);
          rooms.setSessionMinutes(roomId, sessionMinutes);
        }
        UUID portfolioId = createRoomPortfolio(user.id(), code, rulesCommitted.initialCapitalMillimes(),
            portfolioTime, currencyOf(rulesCommitted));
        UUID hostMemberId = Db.newId();
        rooms.insertMember(hostMemberId, roomId, user.id(), "HOST", display, portfolioId, now);
        if (rulesCommitted.teamEnabled()) {
          UUID teamId = Db.newId();
          rooms.insertTeam(teamId, roomId, "Comité d'investissement", portfolioId, now);
          rooms.attachTeam(hostMemberId, teamId, portfolioId);
          rooms.updateFunctionRole(hostMemberId, "PORTFOLIO_MANAGER");
        }
        Map<String, Object> createdPayload = new LinkedHashMap<>();
        createdPayload.put("code", code);
        createdPayload.put("title", title);
        createdPayload.put("roomKind", roomKind);
        createdPayload.put("teamEnabled", rulesCommitted.teamEnabled());
        emit(roomId, "ROOM_CREATED", user.id(), createdPayload, now);
        return created;
      } catch (DuplicateKeyException e) {
        throw new ApiException(HttpStatus.CONFLICT, "ROOM_CODE_COLLISION", "Réessayez la création de salle.");
      }
    });
    return detail(user, room.id());
  }

  /** Real minutes per replayed session, one of {@link RoomClock#SESSION_MINUTES} (default 20). */
  private static int sessionMinutes(Map<String, Object> body) {
    Object raw = body.get("sessionMinutes");
    if (raw == null) return RoomClock.DEFAULT_SESSION_MINUTES;
    int m = (int) num(raw, RoomClock.DEFAULT_SESSION_MINUTES);
    if (!RoomClock.SESSION_MINUTES.contains(m)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Rythme de salle invalide : une séance dure 10 min, 20 min, 1 h ou 24 h.");
    }
    return m;
  }

  public Map<String, Object> join(AuthUser user, Map<String, Object> body) {
    assertAvailable();
    String code = text(body.get("code"), "").trim().toUpperCase(Locale.ROOT);
    UUID roomId = body.get("roomId") != null ? UUID.fromString(String.valueOf(body.get("roomId"))) : null;
    RoomRow room = roomId != null ? rooms.room(roomId).orElse(null) : rooms.roomByCode(code).orElse(null);
    if (room == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "Salle introuvable.");
    }
    if ("ENDED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_ENDED", "Cette salle est terminée.");
    }
    if ("PRIVATE".equals(room.visibility())) {
      if (code.isBlank() || !code.equalsIgnoreCase(room.code())) {
        throw new ApiException(HttpStatus.FORBIDDEN, "INVITE_REQUIRED",
            "Cette salle est privée. Utilisez le code d'invitation.");
      }
      if (room.inviteExpiresAt() != null && now().isAfter(room.inviteExpiresAt())) {
        throw new ApiException(HttpStatus.GONE, "INVITE_EXPIRED", "Le code d'invitation a expiré.");
      }
    }
    if (rooms.activeMember(room.id(), user.id()).isPresent()) {
      return detail(user, room.id());
    }
    if (rooms.activeMemberCount(room.id()) >= room.maxParticipants()) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_FULL", "La salle a atteint sa capacité maximale.");
    }
    Rules rules = rulesOf(room);
    Instant now = now();
    Instant roomNow = roomClock.at(room, rules.simEndDate(), now);
    Instant portfolioTime = roomNow == null ? now : roomNow;
    tx.executeWithoutResult(status -> {
      // checked again under the room's lock: two players joining at once cannot both take the last seat
      rooms.lockRoom(room.id());
      if (rooms.activeMember(room.id(), user.id()).isPresent()) return;
      if (rooms.activeMemberCount(room.id()) >= room.maxParticipants()) {
        throw new ApiException(HttpStatus.CONFLICT, "ROOM_FULL", "La salle a atteint sa capacité maximale.");
      }
      String role = "SPECTATOR".equalsIgnoreCase(text(body.get("role"), "PLAYER")) ? "SPECTATOR" : "PLAYER";
      UUID portfolioId;
      UUID teamId = null;
      if ("SPECTATOR".equals(role)) {
        portfolioId = null;
      } else if (rules.teamEnabled()) {
        var team = rooms.teamByRoom(room.id()).orElse(null);
        if (team == null) {
          portfolioId = createRoomPortfolio(user.id(), room.code(), rules.initialCapitalMillimes(), portfolioTime,
              currencyOf(rules));
          teamId = Db.newId();
          rooms.insertTeam(teamId, room.id(), "Comité d'investissement", portfolioId, now);
        } else {
          portfolioId = team.portfolioId();
          teamId = team.id();
        }
      } else {
        portfolioId = createRoomPortfolio(user.id(), room.code(), rules.initialCapitalMillimes(), portfolioTime,
            currencyOf(rules));
      }
      UUID memberId = Db.newId();
      rooms.insertMember(memberId, room.id(), user.id(), role, displayName(user), portfolioId, now);
      if (teamId != null) {
        rooms.attachTeam(memberId, teamId, portfolioId);
        String fn = text(body.get("functionRole"), "ANALYST").toUpperCase(Locale.ROOT);
        if (!List.of("ANALYST", "TRADER", "RISK_MANAGER", "PORTFOLIO_MANAGER").contains(fn)) {
          fn = "ANALYST";
        }
        rooms.updateFunctionRole(memberId, fn);
      }
      emit(room.id(), "MEMBER_JOINED", user.id(), Map.of("displayName", displayName(user), "role", role), now);
    });
    return detail(user, room.id());
  }

  public Map<String, Object> leave(AuthUser user, UUID roomId) {
    MemberRow member = requireMember(roomId, user.id());
    Instant now = now();
    rooms.leaveMember(member.id(), now);
    emit(roomId, "MEMBER_LEFT", user.id(), Map.of("displayName", member.displayName()), now);
    return Map.of("ok", true, "roomId", roomId.toString());
  }

  public Map<String, Object> detail(AuthUser user, UUID roomId) {
    assertAvailable();
    RoomRow room = requireRoom(roomId);
    MemberRow me = rooms.activeMember(roomId, user.id()).orElse(null);
    if (me == null && "PRIVATE".equals(room.visibility()) && !room.hostUserId().equals(user.id())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_MEMBER", "Vous n'êtes pas membre de cette salle privée.");
    }
    return roomDetail(room, me, user);
  }

  public Map<String, Object> start(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if (!"LOBBY".equals(room.status()) && !"PAUSED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "La salle ne peut pas démarrer dans cet état.");
    }
    Instant now = now();
    rooms.setActive(roomId, now, now);
    startClock(room, now);
    emit(roomId, "ROOM_STARTED", user.id(), Map.of("status", "ACTIVE"), now);
    Rules rules = rulesOf(room);
    if ("ARCHIVE".equalsIgnoreCase(rules.roomKind()) && room.simClockDate() != null) {
      emitHistoricalBriefIfAny(roomId, rules.crisisEpisodeId(), room.simClockDate().toString(), user.id());
    }
    return detail(user, roomId);
  }

  public Map<String, Object> pause(AuthUser user, UUID roomId) {
    requireHostOrFacilitator(roomId, user);
    Instant now = now();
    rooms.setPaused(roomId, now, now);
    emit(roomId, "ROOM_PAUSED", user.id(), Map.of("status", "PAUSED"), now);
    return detail(user, roomId);
  }

  public Map<String, Object> end(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    Instant now = now();
    List<Map<String, Object>> finalBoard = leaderboard(room, null);
    rooms.endRoom(roomId, now);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("status", "ENDED");
    payload.put("finalLeaderboard", finalBoard);
    payload.put("scoreExplanation", RoomEconomy.scoreExplanation());
    emit(roomId, "ROOM_ENDED", user.id(), payload, now);
    return detail(user, roomId);
  }

  public Map<String, Object> advanceClock(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Horloge avancée uniquement en session active.");
    }
    if ("FICTIONAL".equals(room.marketScope())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_HISTORICAL_CLOCK",
          "Cette salle utilise le simulateur fictif (pas d'horloge historique).");
    }
    Rules rules = rulesOf(room);
    Instant now = now();
    LocalDate next;
    if (room.clockAnchor() != null) {
      // The next session opens: the host skips the rest of this one (the market keeps its own pace otherwise).
      Instant opening = roomClock.nextOpening(roomClock.at(room, rules.simEndDate(), now), rules.simEndDate())
          .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "SIM_END_REACHED",
              "La dernière séance de l'épisode est en cours."));
      next = roomClock.sessionDate(opening);
      rooms.anchorClock(roomId, opening, now, next, now);
    } else {
      LocalDate current = room.simClockDate() == null ? LocalDate.now(clock) : room.simClockDate();
      next = current.plusDays(1);
      if (rules.simEndDate() != null && next.isAfter(LocalDate.parse(rules.simEndDate()))) {
        throw new ApiException(HttpStatus.CONFLICT, "SIM_END_REACHED",
            "La période historique de la salle est terminée.");
      }
      rooms.advanceClock(roomId, next, now);
    }
    Map<String, Object> clockPayload = new LinkedHashMap<>();
    clockPayload.put("simClockDate", next.toString());
    clockPayload.put("label", "Simulation sur données historiques");
    emit(roomId, "CLOCK_ADVANCED", user.id(), clockPayload, now);
    emitHistoricalBriefIfAny(roomId, rules.crisisEpisodeId(), next.toString(), user.id());
    return detail(user, roomId);
  }

  public Map<String, Object> archiveView(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    String episodeId = CrisisTimelineCatalog.normalizeId(rules.crisisEpisodeId());
    CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episodeId);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("roomKind", rules.roomKind());
    m.put("archiveMode", rules.archiveMode());
    m.put("crisisEpisodeId", surprise(room, rules) ? null : episodeId);
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    if (pack != null) {
      String clock = room.simClockDate() == null ? pack.start() : room.simClockDate().toString();
      boolean over = episodeOver(room, rules);
      m.put("episode", pack.revealed(clock, over, surprise(room, rules)));
      m.put("briefsRevealed", pack.briefsSeen(clock, over));
    } else {
      m.put("episode", null);
      m.put("briefsRevealed", List.of());
    }
    m.put("honestLabel", "Simulation sur données historiques — pas un marché en direct.");
    return m;
  }

  /** The episode has been played to its last session, or the host has ended the room: its story can be told. */
  private boolean episodeOver(RoomRow room, Rules rules) {
    return "ENDED".equals(room.status()) || (room.simClockDate() != null && rules.simEndDate() != null
        && !room.simClockDate().isBefore(LocalDate.parse(rules.simEndDate())));
  }

  /** An episode drawn at random keeps its name until the game is over. */
  private boolean surprise(RoomRow room, Rules rules) {
    return "RANDOM".equalsIgnoreCase(rules.archiveMode()) && !episodeOver(room, rules);
  }

  /** The share charted when the player has not chosen one: the largest bank of the main market. */
  private static final String ARCHIVE_DEFAULT_SYMBOL = "BIAT";

  public Map<String, Object> archiveReplay(AuthUser user, UUID roomId, String symbol) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    CrisisTimelineCatalog.EpisodePack pack =
        CrisisTimelineCatalog.get(CrisisTimelineCatalog.normalizeId(rules.crisisEpisodeId()));
    UUID viewer = viewerPortfolio(room, user);
    if (("ARENA".equalsIgnoreCase(rules.roomKind()) || "FORECAST".equalsIgnoreCase(rules.roomKind()))
        && room.clockAnchor() != null) {
      return arenaReplay(room, rules, symbol, viewer);
    }
    if (pack == null || room.clockAnchor() == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_EPISODE",
          "Cette salle ne rejoue pas d'épisode tunisien (salle créée avant le rejeu des séances).");
    }
    String requested = symbol == null || symbol.isBlank() ? ARCHIVE_DEFAULT_SYMBOL
        : symbol.trim().toUpperCase(Locale.ROOT);
    var instrument = trading.instrumentBySymbol(requested)
        .or(() -> trading.instrumentBySymbol(ARCHIVE_DEFAULT_SYMBOL))
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Titre introuvable."));
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    var shocks = RoomShock.footprints(rules.arenaState(), viewer).on(instrument.providerSymbol());
    var path = roomClock.path(instrument.providerSymbol(), LocalDate.parse(pack.start()), at, shocks);
    return ArchiveReplay.build(pack, room.simClockDate(), instrument.symbol(), path, surprise(room, rules),
        episodeOver(room, rules));
  }

  /**
   * An Arena room's chart: the share's sessions from a month (21 sessions) before the room's first one up to its
   * instant, displaced by the room's shocks, with a marker on each shock of that share.
   */
  private Map<String, Object> arenaReplay(RoomRow room, Rules rules, String symbol, UUID viewer) {
    String requested = symbol == null || symbol.isBlank() ? ARCHIVE_DEFAULT_SYMBOL
        : symbol.trim().toUpperCase(Locale.ROOT);
    var instrument = trading.instrumentBySymbol(requested)
        .or(() -> trading.instrumentBySymbol(ARCHIVE_DEFAULT_SYMBOL))
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Titre introuvable."));
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    LocalDate first = roomClock.sessionDate(room.clockAnchor());
    var shocks = RoomShock.footprints(rules.arenaState(), viewer).on(instrument.providerSymbol());
    var path = roomClock.path(instrument.providerSymbol(), roomClock.sessionsBefore(first, 21), at, shocks);
    List<Map<String, Object>> points = new ArrayList<>();
    double peak = 0;
    double maxDrawdown = 0;
    for (ArchiveReplay.Point p : path) {
      peak = Math.max(peak, p.close());
      if (peak > 0) maxDrawdown = Math.min(maxDrawdown, p.close() / peak - 1);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("date", p.session().toString());
      m.put("at", p.session() + "T15:00:00Z");
      m.put("mid", p.close());
      m.put("open", p.open());
      m.put("high", p.high());
      m.put("low", p.low());
      m.put("close", p.close());
      points.add(m);
    }
    List<Map<String, Object>> markers = new ArrayList<>();
    if (rules.arenaState() != null && rules.arenaState().get("shocks") instanceof List<?> list) {
      for (Object item : list) {
        if (!(item instanceof Map<?, ?> sh) || !RoomShock.aimsAt(sh, viewer)) continue;
        Object share = sh.get("share") != null ? sh.get("share") : sh.get("symbol");
        if (!instrument.providerSymbol().equals(String.valueOf(share))) continue;
        Instant when = Instant.parse(String.valueOf(sh.get("at")));
        double impact = ((Number) sh.get("impact")).doubleValue();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", String.valueOf(roomClock.sessionDate(when)));
        m.put("title", String.valueOf(sh.get("headline")));
        m.put("severity", Math.abs(impact) > com.pif.api.market.BvmtReplay.PROFILE.dynamicContinuous()
            ? "CRITICAL" : "HIGH");
        markers.add(m);
      }
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("symbol", instrument.symbol());
    out.put("source", "BVMT_REPLAY");
    out.put("from", path.isEmpty() ? null : path.get(0).session().toString());
    out.put("to", room.simClockDate() == null ? null : room.simClockDate().toString());
    out.put("points", points);
    out.put("shocks", markers);
    out.put("episodeTitle", "FORECAST".equalsIgnoreCase(rules.roomKind()) ? "Forecast" : "Arena");
    double last = path.isEmpty() ? 0 : path.get(path.size() - 1).close();
    out.put("drawdownFromPeakPct", peak > 0 ? Math.round((last / peak - 1) * 1_000.0) / 10.0 : 0.0);
    out.put("maxDrawdownPct", Math.round(maxDrawdown * 1_000.0) / 10.0);
    out.put("disclaimer", "FORECAST".equalsIgnoreCase(rules.roomKind())
        ? "Séances tunisiennes réelles, déplacées par le phénomène du scénario et les nouvelles de la salle (fiction pédagogique)."
        : "Séances tunisiennes réelles, déplacées par les chocs de la salle (fiction pédagogique).");
    return out;
  }

  public Map<String, Object> advanceToNextShock(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Démarrez la salle avant d’avancer jusqu’au choc.");
    }
    Rules rules = rulesOf(room);
    if ("FICTIONAL".equals(room.marketScope())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_HISTORICAL_CLOCK",
          "Les chocs datés existent dans la salle Archive.");
    }
    String episodeId = CrisisTimelineCatalog.normalizeId(rules.crisisEpisodeId());
    CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episodeId);
    if (pack == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_EPISODE", "Aucun épisode historique sur cette salle.");
    }
    LocalDate current = room.simClockDate() == null ? LocalDate.parse(pack.start()) : room.simClockDate();
    CrisisTimelineCatalog.Brief next = null;
    for (CrisisTimelineCatalog.Brief b : pack.briefs()) {
      if (b.isNews() && LocalDate.parse(b.date()).isAfter(current)) {
        next = b;
        break;
      }
    }
    if (next == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_NEXT_SHOCK",
          "Aucun autre événement daté à venir. Passez à la séance suivante.");
    }
    LocalDate target = LocalDate.parse(next.date());
    if (rules.simEndDate() != null && target.isAfter(LocalDate.parse(rules.simEndDate()))) {
      target = LocalDate.parse(rules.simEndDate());
    }
    Instant now = now();
    target = jumpClock(room, rules, target, now);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("simClockDate", target.toString());
    payload.put("label", "Saut au prochain choc historique");
    payload.put("shock", next.dayJson());
    emit(roomId, "CLOCK_ADVANCED", user.id(), payload, now);
    emitHistoricalBriefIfAny(roomId, episodeId, target.toString(), user.id());
    return detail(user, roomId);
  }

  /** One action: start the archive if needed and jump the clock to the trough brief. */
  public Map<String, Object> revealTrough(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if ("ENDED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_ENDED", "Cette salle est terminée.");
    }
    Rules rules = rulesOf(room);
    if ("FICTIONAL".equals(room.marketScope())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_HISTORICAL_CLOCK",
          "Le creux historique se révèle dans une salle Archive.");
    }
    String episodeId = CrisisTimelineCatalog.normalizeId(
        rules.crisisEpisodeId() != null ? rules.crisisEpisodeId() : CrisisTimelineCatalog.DEFAULT_EPISODE);
    CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episodeId);
    if (pack == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_EPISODE", "Aucun épisode historique sur cette salle.");
    }
    CrisisTimelineCatalog.Brief trough = null;
    for (CrisisTimelineCatalog.Brief b : pack.briefs()) {
      String title = b.titleFr().toLowerCase(Locale.ROOT);
      if ("CRITICAL".equals(b.severity()) && (title.contains("creux") || title.contains("trough"))) trough = b;
    }
    if (trough == null) {
      for (CrisisTimelineCatalog.Brief b : pack.briefs()) {
        if ("CRITICAL".equals(b.severity())) trough = b;
      }
    }
    if (trough == null && !pack.briefs().isEmpty()) trough = pack.briefs().get(pack.briefs().size() - 1);
    if (trough == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_TROUGH", "Cet épisode n’a pas de creux daté.");
    }
    LocalDate target = LocalDate.parse(trough.date());
    if (rules.simEndDate() != null && target.isAfter(LocalDate.parse(rules.simEndDate()))) {
      target = LocalDate.parse(rules.simEndDate());
    }
    Instant now = now();
    if ("LOBBY".equals(room.status()) || "PAUSED".equals(room.status())) {
      rooms.setActive(roomId, now, now);
      startClock(room, now);
      room = requireRoom(roomId);
      emit(roomId, "ROOM_STARTED", user.id(), Map.of("status", "ACTIVE"), now);
    }
    target = jumpClock(room, rules, target, now);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("simClockDate", target.toString());
    payload.put("label", "Saut au creux de l’épisode");
    emit(roomId, "CLOCK_ADVANCED", user.id(), payload, now);
    for (CrisisTimelineCatalog.Brief b : pack.briefs()) {
      LocalDate d = LocalDate.parse(b.date());
      if (!d.isAfter(target)) emitHistoricalBriefIfAny(roomId, episodeId, d.toString(), user.id());
    }
    return detail(user, roomId);
  }

  public Map<String, Object> forecastView(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("roomKind", rules.roomKind());
    m.put("scenario", forecastVisible(room, rules));
    m.put("finished", forecastFinished(room, rules));
    m.put("engineNote", "Séances tunisiennes rejouées par le moteur du bureau ; le phénomène du scénario est mesuré "
        + "(taille, après-choc) et visé sur votre compétence la plus faible.");
    return m;
  }

  public Map<String, Object> forecastDebrief(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    Map<String, Object> scenario = rules.forecastScenario();
    if (scenario == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_FORECAST", "Cette salle n'a pas de scénario Forecast.");
    }
    if (!forecastFinished(room, rules)) {
      // the debrief names the scenario: read during the game, it would be the answer
      throw new ApiException(HttpStatus.CONFLICT, "SCENARIO_RUNNING",
          "Le débrief s'ouvre quand le scénario est terminé : à sa dernière séance, ou quand vous terminez la salle.");
    }
    boolean chasedNews = Boolean.TRUE.equals(body.get("chasedFirstNews"));
    boolean sizedOk = !Boolean.FALSE.equals(body.get("sizedForDrawdown"));
    double selfScore = num(body.get("selfScore"), 50);
    Map<String, Object> debrief = new LinkedHashMap<>();
    debrief.put("rubric", scenario.get("debriefRubricFr"));
    debrief.put("archetype", scenario.get("archetype"));
    debrief.put("targetCompetency", scenario.get("targetCompetency"));
    debrief.put("chasedFirstNews", chasedNews);
    debrief.put("sizedForDrawdown", sizedOk);
    debrief.put("selfScore", selfScore);
    debrief.put("coachingFr", forecastCoaching(chasedNews, sizedOk, scenario));
    Instant now = now();
    emit(roomId, "FORECAST_DEBRIEF", user.id(), debrief, now);
    if (sizedOk && !chasedNews) {
      try {
        award(user, roomId, "RISK_PRACTICE", "forecast-" + text(scenario.get("sessionSalt"), room.code()));
      } catch (ApiException ignored) {
        // already claimed or tables diverge — debrief still valid
      }
    }
    Map<String, Object> out = detail(user, roomId);
    out.put("debrief", debrief);
    out.put("memberId", member.id().toString());
    return out;
  }

  /**
   * The host triggers a shock now (the game master's lever): same law as the automatic shocks (share among the
   * continuous ones, measured size and direction), at the room's instant.
   */
  public Map<String, Object> tickArenaAgent(AuthUser user, UUID roomId) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    Rules rules = rulesOf(room);
    if (!"ARENA".equalsIgnoreCase(rules.roomKind()) || room.clockAnchor() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "AGENT_DISABLED",
          "Les chocs n'existent que dans les salles Arena sur séances tunisiennes.");
    }
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Démarrez la salle avant de lancer un choc.");
    }
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    Map<String, Object> event = shock(room, rules, at, RoomShock.nextAt(rules.arenaState()), user.id(), "HOST");
    if (event == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_SHARE", "Aucune action en continu sur cette séance.");
    }
    return Map.of("ok", true, "perturbation", event, "agentTickIndex", rulesOf(requireRoom(roomId)).agentTickIndex());
  }

  // ------------------------------------------------------------------ game master's crash and players' review

  /** The portfolio whose market a user sees in this room (null for a visitor). */
  private UUID viewerPortfolio(RoomRow room, AuthUser user) {
    return user == null ? null
        : rooms.activeMember(room.id(), user.id()).map(MemberRow::portfolioId).orElse(null);
  }

  private boolean moderates(RoomRow room, AuthUser user) {
    if (room.hostUserId().equals(user.id())) return true;
    return rooms.activeMember(room.id(), user.id()).map(m -> List.of("HOST", "FACILITATOR").contains(m.role()))
        .orElse(false);
  }

  /**
   * Room events a user may see: a crash aimed at some players is shown to them and to the game master only; a
   * fictional player's massive order is told as the user's declared level allows (MassiveOrder).
   */
  private List<Map<String, Object>> visibleEvents(RoomRow room, AuthUser user, List<Map<String, Object>> events) {
    if (moderates(room, user)) return events;
    List<Map<String, Object>> out = new ArrayList<>();
    for (Map<String, Object> e : events) {
      Map<String, Object> seen = eventFor(user, e);
      if (seen != null) out.add(seen);
    }
    return out;
  }

  /** The view of the room's events a stream subscriber gets: the same rule as {@link #visibleEvents}. */
  public java.util.function.UnaryOperator<Map<String, Object>> eventView(AuthUser user, UUID roomId) {
    RoomRow room = requireRoom(roomId);
    if (moderates(room, user)) return e -> e;
    return e -> eventFor(user, e);
  }

  /** One event as a (non-moderating) user sees it, or null when it is not for them. */
  private Map<String, Object> eventFor(AuthUser user, Map<String, Object> e) {
    Object raw = e.get("payload");
    String text = raw instanceof Map<?, ?> ? null : String.valueOf(raw);
    if (text != null && !text.contains("\"audienceUserIds\"") && !text.contains("\"byLevel\"")) return e;
    Map<String, Object> payload;
    try {
      payload = raw instanceof Map<?, ?> m ? castMap(m)
          : castMap(new com.fasterxml.jackson.databind.ObjectMapper().readValue(text, Map.class));
    } catch (com.fasterxml.jackson.core.JsonProcessingException ignored) {
      return e; // unreadable payload: shown as is
    }
    Map<String, Object> seen = payloadFor(user, payload);
    if (seen == null) return null;
    if (seen == payload) return e;
    Map<String, Object> out = new LinkedHashMap<>(e);
    out.put("payload", seen);
    return out;
  }

  /**
   * A payload (an event's, or a stored shock) as a non-moderating user sees it: null when it aims at other players;
   * a massive order rewritten with the texts of the user's level, without what that level is not told.
   */
  static Map<String, Object> payloadFor(AuthUser user, Map<String, Object> payload) {
    if (payload.get("audienceUserIds") instanceof List<?> audience && !audience.contains(user.id().toString())) {
      return null;
    }
    if (!(payload.get("byLevel") instanceof Map<?, ?> levels)) return payload;
    String level = MassiveOrder.level(user.user() == null ? null : user.user().experienceLevel());
    Map<String, Object> out = new LinkedHashMap<>(payload);
    out.remove("byLevel");
    if (levels.get(level) instanceof Map<?, ?> t) {
      out.put("headline", t.get("headline"));
      out.put("body", t.get("body"));
      if (!Boolean.TRUE.equals(t.get("sideShown"))) {
        // neither the side nor the size it implies: the price shows the rest
        for (String k : List.of("side", "shockPct", "moves", "impact", "quantity", "expectedPct")) out.remove(k);
      }
      if (!"BEGINNER".equals(level)) out.remove("quantity");
    }
    out.put("level", level);
    return out;
  }

  /** The room's stored state as a non-moderating user sees it (its shocks filtered by {@link #payloadFor}). */
  private static Map<String, Object> arenaStateFor(AuthUser user, Map<String, Object> state) {
    if (state == null || !(state.get("shocks") instanceof List<?> shocks)) return state;
    Map<String, Object> out = new LinkedHashMap<>(state);
    List<Object> seen = new ArrayList<>();
    for (Object o : shocks) {
      if (!(o instanceof Map<?, ?> sh)) continue;
      if (sh.get("portfolios") != null && sh.get("crashId") == null && sh.get("orderId") == null) {
        seen.add(o);
        continue;
      }
      Map<String, Object> v = payloadFor(user, castMap(sh));
      if (v != null) seen.add(v);
    }
    out.put("shocks", seen);
    return out;
  }

  /** What the game master can choose: measured sizes and bounds, and the players to aim at. */
  private Map<String, Object> gameMasterOptions(RoomRow room) {
    Map<String, Object> m = new LinkedHashMap<>(GameMasterCrash.options());
    m.put("massiveOrder", MassiveOrder.options());
    m.put("available", room.clockAnchor() != null);
    m.put("players", rooms.activeMembers(room.id()).stream().map(x -> {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("memberId", x.id().toString());
      row.put("displayName", x.displayName());
      row.put("role", x.role());
      return row;
    }).toList());
    return m;
  }

  /**
   * The game master's crash, now in room time: on one share ({@code scope} SHARE, {@code symbol}), on one sector
   * (SECTOR, {@code sector}: each of its shares by its measured β against the sector) or on the market
   * (MARKET: each share by its measured β), a fall of {@code fallPct} within the measured bounds, for everyone or
   * for the members listed in {@code memberIds}.
   */
  /**
   * The circuit-breaker suspensions (art. 3.7) of the room's state, decided again from {@code from} on: those that
   * began before stay, the later ones are read again on the index over the crashes' windows. Every player sees the
   * room's market, except the players a crash aimed at, whose market is their own (their suspensions too).
   */
  private Map<String, Object> withHalts(Map<String, Object> state, Instant from) {
    Map<String, Object> out = new LinkedHashMap<>(state);
    List<Object> halts = new ArrayList<>();
    if (state.get("halts") instanceof List<?> list) {
      for (Object o : list) {
        if (o instanceof Map<?, ?> h && Instant.parse(String.valueOf(h.get("at"))).isBefore(from)) halts.add(o);
      }
    }
    out.put("halts", new ArrayList<>(halts));
    Instant to = from;
    if (state.get("crashes") instanceof List<?> crashes) {
      for (Object o : crashes) {
        if (o instanceof Map<?, ?> c && c.get("windowEnd") != null) {
          Instant end = Instant.parse(String.valueOf(c.get("windowEnd")));
          if (end.isAfter(to)) to = end;
          // a market crash's after-shock goes on for some sessions: it can stop the market again
          if ("MARKET".equals(c.get("scope")) && c.get("fallPct") instanceof Number f) {
            Instant after = RoomClock.dayStart(Instant.parse(String.valueOf(c.get("at")))).plusMillis(
                (AfterShock.marketSessions(f.doubleValue() / 100, com.pif.api.market.BvmtReplay.PROFILE.staticContinuous())
                    + 1L) * 24 * 3_600_000L);
            if (after.isAfter(to)) to = after;
          }
          if ("SECTOR".equals(c.get("scope")) && c.get("afterSessions") instanceof Number n) {
            Instant after = RoomClock.dayStart(Instant.parse(String.valueOf(c.get("at"))))
                .plusMillis((n.longValue() + 1L) * 24 * 3_600_000L);
            if (after.isAfter(to)) to = after;
          }
        }
      }
    }
    java.util.Set<String> own = new java.util.TreeSet<>();
    if (state.get("shocks") instanceof List<?> shocks) {
      for (Object o : shocks) {
        if (o instanceof Map<?, ?> sh && sh.get("portfolios") instanceof List<?> ps) ps.forEach(x -> own.add(String.valueOf(x)));
      }
    }
    for (CircuitBreaker.Halt h : roomClock.breaches(from, to, RoomShock.byShare(out, null), RoomShock.halts(out, null))) {
      halts.add(haltJson(h, null, own.isEmpty() ? null : List.copyOf(own)));
    }
    for (String p : own) {
      UUID id = UUID.fromString(p);
      for (CircuitBreaker.Halt h : roomClock.breaches(from, to, RoomShock.byShare(out, id), RoomShock.halts(out, id))) {
        halts.add(haltJson(h, List.of(p), null));
      }
    }
    out.put("halts", halts);
    return out;
  }

  private static Map<String, Object> haltJson(CircuitBreaker.Halt h, List<String> portfolios, List<String> excludes) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("level", h.level());
    m.put("at", h.at().toString());
    m.put("until", h.until().toString());
    m.put("indexPct", Math.round(h.indexPct() * 100) / 100.0);
    if (portfolios != null) m.put("portfolios", portfolios);
    if (excludes != null) m.put("excludes", excludes);
    return m;
  }

  /** The room's index and circuit breaker as a portfolio sees them at room time {@code at}. */
  private Map<String, Object> roomIndex(Map<String, Object> state, UUID viewer, Instant at) {
    Map<String, Object> m = new LinkedHashMap<>();
    RoomShock.RoomShocks view = RoomShock.footprints(state, viewer);
    roomClock.indexMove(at, view).ifPresent(x -> m.put("movePct", Math.round(Math.expm1(x) * 10_000) / 100.0));
    List<Map<String, Object>> past = new ArrayList<>();
    for (CircuitBreaker.Halt h : RoomShock.halts(state, viewer)) {
      if (h.at().isAfter(at)) continue;
      Map<String, Object> j = haltJson(h, null, null);
      boolean active = at.isBefore(h.until());
      j.put("active", active);
      past.add(j);
      if (active) m.put("suspended", j);
    }
    m.put("halts", past);
    return m;
  }

  public Map<String, Object> crash(AuthUser user, UUID roomId, Map<String, Object> body) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Démarrez la salle avant de lancer un crash.");
    }
    if (room.clockAnchor() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_ROOM_CLOCK",
          "Le crash du meneur s'applique aux salles qui rejouent des séances tunisiennes (Archive, Arena, Forecast).");
    }
    Rules rules = rulesOf(room);
    String scope = text(body.get("scope"), "MARKET").toUpperCase(Locale.ROOT);
    if (!List.of("SHARE", "SECTOR", "MARKET").contains(scope)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CRASH",
          "Portée du crash : un titre, un secteur ou le marché.");
    }
    String sector = "SECTOR".equals(scope) ? text(body.get("sector"), "").trim() : null;
    if (sector != null && !GameMasterCrash.sectors().containsKey(sector)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SECTOR",
          "Secteur inconnu de la classification officielle.");
    }
    double fallPct = num(body.get("fallPct"), 0);
    double max = GameMasterCrash.maxFall(scope, sector);
    if (!(fallPct > 0) || fallPct / 100 > max + 1e-9) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CRASH_SIZE", switch (scope) {
        case "MARKET" -> "Ampleur hors bornes : un crash de marché va de 0 à 14,5 %, la pire baisse mesurée du marché "
            + "(krach COVID, 2020).";
        case "SECTOR" -> "Ampleur hors bornes : un crash du secteur " + sector + " va de 0 à " + pct(
            Math.round(max * 1000) / 10.0) + " %, la pire baisse mesurée de son indice.";
        default -> "Ampleur hors bornes : un crash sur un titre va de 0 à 87,4 %, la pire baisse mesurée d'une action "
            + "(SERVICOM, 2022).";
      });
    }
    List<MemberRow> members = rooms.activeMembers(roomId);
    List<String> wanted = new ArrayList<>();
    if (body.get("memberIds") instanceof List<?> ids) ids.forEach(id -> wanted.add(String.valueOf(id)));
    List<MemberRow> targets = members.stream().filter(m -> wanted.contains(m.id().toString())).toList();
    if (targets.size() != wanted.size()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TARGET", "Joueur visé introuvable dans la salle.");
    }
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    // the shares hit and their move, one per share (a share listed by its ticker and its ISIN counts once)
    Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> hit;
    String label = null;
    if ("SHARE".equals(scope)) {
      String symbol = text(body.get("symbol"), "").trim().toUpperCase(Locale.ROOT);
      var instrument = trading.instrumentBySymbol(symbol).orElseThrow(() ->
          new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Titre introuvable."));
      if (instrument.fictional() || !roomClock.quoted(instrument.providerSymbol(), at)) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_IN_EPISODE",
            "Ce titre n'est pas coté sur la séance de la salle.");
      }
      hit = new java.util.TreeMap<>(Map.of(instrument.providerSymbol(), instrument));
      label = instrument.name() == null || instrument.name().isBlank() ? instrument.symbol() : instrument.name();
    } else if ("SECTOR".equals(scope)) {
      hit = marketHit(at);
      hit.keySet().removeIf(provider -> !sector.equals(GameMasterCrash.sector(provider)));
      if (hit.isEmpty()) {
        throw new ApiException(HttpStatus.CONFLICT, "NO_SHARE",
            "Aucune action du secteur " + sector + " n'est cotée sur la séance de la salle.");
      }
      label = sector;
    } else {
      hit = marketHit(at);
    }
    String crashId = UUID.randomUUID().toString().substring(0, 8);
    Map<String, Object> out = applyCrash(room, rules, scope, fallPct, hit, at, targets, user.id(), crashId, label,
        "Exercice du meneur de jeu");
    if (out == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_SHARE", "Aucune action ne réagit à ce crash sur la séance.");
    }
    return out;
  }

  /**
   * A fictional player's massive order, now in room time: {@code symbol}, {@code side} BUY or SELL, {@code multiple}
   * R of the share's mean daily volume (at most {@value MassiveOrder#MAX_MULTIPLE}), for everyone or the members
   * listed in {@code memberIds}. It goes through the room's latent book like a player's order (MassiveOrder).
   */
  public Map<String, Object> massiveOrder(AuthUser user, UUID roomId, Map<String, Object> body) {
    RoomRow room = requireHostOrFacilitator(roomId, user);
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Démarrez la salle avant de passer un ordre massif.");
    }
    if (room.clockAnchor() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NO_ROOM_CLOCK",
          "Les ordres massifs s'appliquent aux salles qui rejouent des séances tunisiennes (Archive, Arena, Forecast).");
    }
    Rules rules = rulesOf(room);
    String side = text(body.get("side"), "").trim().toUpperCase(Locale.ROOT);
    if (!List.of("BUY", "SELL").contains(side)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SIDE", "Sens de l'ordre : achat ou vente.");
    }
    double multiple = num(body.get("multiple"), 0);
    if (!(multiple > 0) || multiple > MassiveOrder.MAX_MULTIPLE + 1e-9) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ORDER_SIZE",
          "Taille hors bornes : de 0 à 20 fois le volume moyen, la dernière tranche où la loi en racine carrée est "
              + "vérifiée sur le marché tunisien.");
    }
    List<MemberRow> members = rooms.activeMembers(roomId);
    List<String> wanted = new ArrayList<>();
    if (body.get("memberIds") instanceof List<?> ids) ids.forEach(id -> wanted.add(String.valueOf(id)));
    List<MemberRow> targets = members.stream().filter(m -> wanted.contains(m.id().toString())).toList();
    if (targets.size() != wanted.size()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TARGET", "Joueur visé introuvable dans la salle.");
    }
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    String symbol = text(body.get("symbol"), "").trim().toUpperCase(Locale.ROOT);
    var instrument = trading.instrumentBySymbol(symbol).orElseThrow(() ->
        new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Titre introuvable."));
    String provider = instrument.providerSymbol();
    if (instrument.fictional() || !roomClock.continuous(provider, at)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_CONTINUOUS",
          "Ordre massif : un titre du marché continu, coté à cet instant de la salle (la loi a été vérifiée sur ces "
              + "titres).");
    }
    double volume = roomClock.meanVolume(provider, at);
    double kappa = roomClock.kappa(provider, at);
    if (!(volume > 0) || !(kappa > 0)) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_VOLUME", "Pas de volume mesuré pour ce titre à cette séance.");
    }
    boolean buy = "BUY".equals(side);
    long quantity = Math.max(1, Math.round(multiple * volume));
    double impact = MassiveOrder.impact(kappa, quantity, buy);
    double sigma = kappa * Math.sqrt(volume);
    String name = instrument.name() == null || instrument.name().isBlank() ? instrument.symbol() : instrument.name();
    String orderId = UUID.randomUUID().toString().substring(0, 8);
    List<String> portfolioIds = targets.isEmpty() ? null : targets.stream().map(MemberRow::portfolioId)
        .filter(java.util.Objects::nonNull).map(UUID::toString).distinct().toList();
    String headline = "Ordre massif fictif " + (buy ? "à l'achat" : "à la vente") + " sur " + name + " : "
        + MassiveOrder.number(multiple, 1) + " × le volume moyen";
    Map<String, Map<String, Object>> byLevel = MassiveOrder.byLevel(name, buy, multiple, quantity, sigma, impact);
    String told = "Exercice du meneur de jeu. Un joueur fictif " + (buy ? "achète " : "vend ")
        + String.format(Locale.FRANCE, "%,d", quantity).replace('\u202f', ' ') + " titres, "
        + MassiveOrder.number(multiple, 1) + " fois le volume moyen des 21 dernières séances : σ × √R ≈ "
        + (buy ? "+" : "−") + MassiveOrder.number(Math.abs(impact) * 100, 1) + " % dans la limite des seuils, "
        + "puis 2/3 de l'impact à la clôture et 1/3 après 50 séances.";

    Map<String, Object> shock = new LinkedHashMap<>();
    shock.put("at", at.toString());
    shock.put("symbol", instrument.symbol());
    shock.put("share", provider);
    shock.put("impact", impact);
    shock.put("decay", com.pif.api.market.BvmtReplay.Decay.TRADE.name());
    shock.put("limit", roomClock.staticLimit(provider, at));
    if (Math.abs(impact) > com.pif.api.market.BvmtReplay.PROFILE.dynamicContinuous()) {
      shock.put("reservedUntil", at.plusMillis(com.pif.api.market.BvmtReplay.PROFILE.reservationMs()).toString());
    }
    shock.put("orderId", orderId);
    shock.put("side", side);
    shock.put("multiple", multiple);
    shock.put("quantity", quantity);
    shock.put("headline", headline);
    shock.put("body", told);
    shock.put("byLevel", byLevel);
    shock.put("verification", "SIMULATED");
    if (portfolioIds != null) shock.put("portfolios", portfolioIds);
    Map<String, Object> next = withHalts(RoomShock.append(rules.arenaState(), shock, null), at);
    rooms.updateRulesJson(room.id(), writeJson(rules.withArena(rules.agentTickIndex(), next).toJson()), now());

    double shockPct = Math.round(impact * 10_000.0) / 100.0;
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("perturbationId", "order#" + orderId);
    event.put("type", "MASSIVE_ORDER");
    event.put("headline", headline);
    event.put("body", told);
    event.put("byLevel", byLevel);
    event.put("verification", "SIMULATED");
    event.put("fiction", true);
    event.put("disclaimer", "Joueur fictif de la salle : ce n'est pas un ordre réel.");
    event.put("side", side);
    event.put("quantity", quantity);
    event.put("multiple", multiple);
    event.put("shockPct", shockPct);
    event.put("symbols", List.of(instrument.symbol()));
    event.put("moves", List.of(Map.of("symbol", instrument.symbol(), "shockPct", shockPct)));
    event.put("roomTime", at.toString());
    if (!targets.isEmpty()) {
      event.put("audienceUserIds", targets.stream().map(t -> t.userId().toString()).toList());
      event.put("audienceMemberIds", targets.stream().map(t -> t.id().toString()).toList());
      event.put("targets", targets.stream().map(MemberRow::displayName).toList());
    }
    emit(room.id(), "MASSIVE_ORDER", user.id(), event, now());
    Map<String, Object> order = new LinkedHashMap<>();
    order.put("orderId", orderId);
    order.put("at", at.toString());
    order.put("symbol", instrument.symbol());
    order.put("side", side);
    order.put("multiple", multiple);
    order.put("quantity", quantity);
    order.put("meanVolume", Math.round(volume));
    order.put("sigmaPct", Math.round(sigma * 10_000) / 100.0);
    order.put("impactPct", shockPct);
    return Map.of("ok", true, "order", order, "perturbation", event);
  }

  /** Every share quoted on the session at {@code at}, one per share (a share listed twice counts once). */
  private Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> marketHit(Instant at) {
    Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> hit = new java.util.TreeMap<>();
    for (var i : trading.instruments()) {
      if (i.fictional() || !roomClock.quoted(i.providerSymbol(), at)) continue;
      hit.merge(i.providerSymbol(), i, (a, b) -> a.symbol().equals(a.providerSymbol()) ? b : a);
    }
    return hit;
  }

  /**
   * Records a crash of {@code fallPct} at {@code at} on the shares {@code hit} (a share: −fall; a sector, named by
   * {@code shareLabel}: each of its shares by β^S / β̄^S; the market: each share by β / β̄), recomputes the circuit breaker's halts and emits the room event. {@code origin}: who sets it (the game
   * master, a Forecast scenario). Returns the crash and its event, or null when no share reacts.
   */
  private Map<String, Object> applyCrash(RoomRow room, Rules rules, String scope, double fallPct,
      Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> hit, Instant at, List<MemberRow> targets,
      UUID actor, String crashId, String shareLabel, String origin) {
    double fall = fallPct / 100;
    List<String> portfolioIds = targets.isEmpty() ? null : targets.stream().map(MemberRow::portfolioId)
        .filter(java.util.Objects::nonNull).map(UUID::toString).distinct().toList();
    List<Map<String, Object>> stored = new ArrayList<>();
    List<Map<String, Object>> moves = new ArrayList<>();
    int sessions = 1;
    String headline = switch (scope) {
      case "SHARE" -> "Krach sur " + shareLabel + " : −" + pct(fallPct) + " %";
      case "SECTOR" -> "Krach du secteur " + shareLabel + " : −" + pct(fallPct) + " %";
      default -> "Krach du marché : −" + pct(fallPct) + " %";
    };
    Map<String, Double> sectorImpacts = "SECTOR".equals(scope)
        ? GameMasterCrash.sectorImpacts(hit.keySet(), fall) : Map.of();
    int afterSessions = 0;
    for (var e : hit.entrySet()) {
      String provider = e.getKey();
      double impact = switch (scope) {
        case "SHARE" -> -fall;
        case "SECTOR" -> sectorImpacts.getOrDefault(provider, 0.0);
        default -> GameMasterCrash.marketImpact(GameMasterCrash.beta(provider), fall);
      };
      if (impact == 0) continue;
      Instant reservedUntil = roomClock.continuous(provider, at)
          && Math.abs(impact) > com.pif.api.market.BvmtReplay.PROFILE.dynamicContinuous()
          ? at.plusMillis(com.pif.api.market.BvmtReplay.PROFILE.reservationMs()) : null;
      sessions = Math.max(sessions, GameMasterCrash.sessionsToReach(impact, roomClock.staticLimit(provider, at)));
      afterSessions = Math.max(afterSessions, AfterShock.shareSessions(impact, roomClock.staticLimit(provider, at)));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("at", at.toString());
      m.put("symbol", e.getValue().symbol());
      m.put("share", provider);
      m.put("impact", impact);
      m.put("decay", com.pif.api.market.BvmtReplay.Decay.PERMANENT.name());
      m.put("limit", roomClock.staticLimit(provider, at));
      if (reservedUntil != null) m.put("reservedUntil", reservedUntil.toString());
      m.put("crashId", crashId);
      m.put("headline", headline);
      m.put("verification", "SIMULATED");
      if (portfolioIds != null) m.put("portfolios", portfolioIds);
      stored.add(m);
      moves.add(Map.of("symbol", e.getValue().symbol(), "shockPct", Math.round(impact * 10_000.0) / 100.0));
    }
    if (stored.isEmpty()) return null;
    // The window of the review: the crash session, the sessions the fall takes, and the next one (a BVMT jump is
    // fully in the price one session later: 103 % of it, jump-aftermath.py).
    Instant windowEnd = RoomClock.dayStart(at).plusMillis((sessions + 1L) * 24 * 3_600_000L);

    Map<String, Object> crash = new LinkedHashMap<>();
    crash.put("crashId", crashId);
    crash.put("at", at.toString());
    crash.put("scope", scope);
    if ("SHARE".equals(scope)) crash.put("symbol", stored.get(0).get("symbol"));
    if ("SECTOR".equals(scope)) {
      crash.put("sector", shareLabel);
      // its shares' after-shock (the share law) can still move the room's index: the circuit breaker reads it
      crash.put("afterSessions", afterSessions);
    }
    crash.put("fallPct", fallPct);
    crash.put("headline", headline);
    crash.put("shares", stored.size());
    crash.put("sessionsToReach", sessions);
    crash.put("windowEnd", windowEnd.toString());
    crash.put("targets", targets.stream().map(MemberRow::displayName).toList());
    if (portfolioIds != null) crash.put("portfolios", portfolioIds);
    Map<String, Object> next = withHalts(RoomShock.appendAll(rules.arenaState(), stored, crash), at);
    rooms.updateRulesJson(room.id(), writeJson(rules.withArena(rules.agentTickIndex(), next).toJson()), now());

    Map<String, Object> event = new LinkedHashMap<>();
    event.put("perturbationId", "crash#" + crashId);
    event.put("type", "CRASH");
    event.put("headline", headline);
    event.put("body", "MARKET".equals(scope)
        ? origin + ". Chaque action baisse selon sa sensibilité mesurée au marché (β × M) : "
            + "les plus liées au marché baissent le plus."
            + (sessions > 1 ? " Au-delà du seuil statique, la baisse se poursuit sur " + sessions + " séances." : "")
            + " Ensuite le marché reste plus agité quelques séances (demi-vie mesurée : 2,3 séances)."
        : "SECTOR".equals(scope)
        ? origin + ". L'indice du secteur " + shareLabel + " baisse de " + pct(fallPct) + " % : chacune de ses "
            + stored.size() + " actions selon sa sensibilité mesurée au secteur (β × M) ; le reste du marché ne "
            + "bouge pas." + (sessions > 1 ? " Au-delà du seuil statique, la baisse se poursuit sur " + sessions
            + " séances." : "") + " Ensuite le secteur reste plus agité une ou deux séances (demi-vie mesurée : "
            + "1,1 séance)."
        : origin + ". Le titre est réservé dès qu'il franchit ± 2 %"
            + (sessions > 1 ? " ; au-delà du seuil statique, la baisse se poursuit sur " + sessions + " séances." : ".")
            + " Ensuite le titre reste plus agité une ou deux séances (demi-vie mesurée : 1,1 séance).");
    event.put("verification", "SIMULATED");
    event.put("fiction", true);
    event.put("disclaimer", origin + " : ce n'est pas une information réelle.");
    event.put("shockPct", -fallPct);
    event.put("symbols", moves.stream().map(x -> x.get("symbol")).toList());
    event.put("moves", moves);
    event.put("roomTime", at.toString());
    if (!targets.isEmpty()) {
      event.put("audienceUserIds", targets.stream().map(t -> t.userId().toString()).toList());
      event.put("audienceMemberIds", targets.stream().map(t -> t.id().toString()).toList());
      event.put("targets", targets.stream().map(MemberRow::displayName).toList());
    }
    emit(room.id(), "GAME_MASTER_CRASH", actor, event, now());
    return Map.of("ok", true, "crash", crash, "perturbation", event);
  }

  private static String pct(double v) {
    String t = Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf((long) Math.rint(v)) : String.valueOf(v);
    return t.replace('.', ',');
  }

  /**
   * The players' review: for every move of the room (the game master's crashes and the news shocks), what each player
   * held when it hit, what it took from them, what they did until the end of its window, and what that reaction
   * was worth at the end of the window. The game master sees every player; a player sees only themself.
   */
  public Map<String, Object> review(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    Instant now = roomClock.at(room, rules.simEndDate(), now());
    boolean moderator = moderates(room, user);
    List<MemberRow> players = rooms.activeMembers(roomId).stream()
        .filter(m -> moderator || m.userId().equals(user.id()))
        .filter(m -> m.portfolioId() != null).toList();
    Map<String, String> providerOf = new HashMap<>();
    for (var i : trading.instruments()) providerOf.put(i.symbol(), i.providerSymbol());

    // the moves: one per crash (its shares together), one per news shock
    Map<String, Object> state = rules.arenaState();
    Map<String, Map<String, Object>> crashes = new LinkedHashMap<>();
    if (state != null && state.get("crashes") instanceof List<?> l) {
      for (Object o : l) if (o instanceof Map<?, ?> c) crashes.put(String.valueOf(c.get("crashId")), castMap(c));
    }
    record Move(String id, String kind, Instant at, Instant windowEnd, String headline, String verification,
        Map<String, Double> impacts, Map<?, ?> sample) {}
    List<Move> moveList = new ArrayList<>();
    Map<String, Map<String, Double>> crashImpacts = new LinkedHashMap<>();
    Map<String, Map<?, ?>> crashSample = new HashMap<>();
    if (state != null && state.get("shocks") instanceof List<?> l) {
      for (Object o : l) {
        if (!(o instanceof Map<?, ?> sh) || sh.get("impact") == null) continue;
        String share = String.valueOf(sh.get("share") != null ? sh.get("share") : sh.get("symbol"));
        double impact = ((Number) sh.get("impact")).doubleValue();
        if (sh.get("crashId") != null) {
          String id = String.valueOf(sh.get("crashId"));
          crashImpacts.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(share, impact);
          crashSample.putIfAbsent(id, sh);
          continue;
        }
        Instant at = Instant.parse(String.valueOf(sh.get("at")));
        if (sh.get("orderId") != null) {
          // a fictional player's massive order: its session and the next one, like a news shock
          moveList.add(new Move("order#" + sh.get("orderId"), "ORDER", at,
              RoomClock.dayStart(at).plusMillis(2L * 24 * 3_600_000L), String.valueOf(sh.get("headline")),
              "SIMULATED", Map.of(share, impact), sh));
          continue;
        }
        // a news shock: its session and the next one (the jump is in the price one session later)
        moveList.add(new Move(String.valueOf(sh.get("perturbationId") != null ? sh.get("perturbationId") : sh.get("at")),
            "NEWS", at, RoomClock.dayStart(at).plusMillis(2L * 24 * 3_600_000L), String.valueOf(sh.get("headline")),
            sh.get("verification") != null ? String.valueOf(sh.get("verification"))
                // a news item whose move fades over a year is a false one
                : "ONE_YEAR".equals(String.valueOf(sh.get("decay"))) ? "FALSE" : "UNVERIFIED",
            Map.of(share, impact), sh));
      }
    }
    for (var e : crashImpacts.entrySet()) {
      Map<String, Object> c = crashes.getOrDefault(e.getKey(), Map.of());
      Map<?, ?> sample = crashSample.get(e.getKey());
      Instant at = Instant.parse(String.valueOf(sample.get("at")));
      Instant end = c.get("windowEnd") == null ? RoomClock.dayStart(at).plusMillis(2L * 24 * 3_600_000L)
          : Instant.parse(String.valueOf(c.get("windowEnd")));
      moveList.add(new Move("crash#" + e.getKey(), "CRASH", at, end, String.valueOf(sample.get("headline")),
          "SIMULATED", e.getValue(), sample));
    }
    moveList.sort(java.util.Comparator.comparing(Move::at).reversed());
    if (moveList.size() > 30) moveList = moveList.subList(0, 30);

    Map<UUID, List<GameMasterCrash.Fill>> fillsOf = new HashMap<>();
    List<Map<String, Object>> out = new ArrayList<>();
    for (Move mv : moveList) {
      Instant end = mv.windowEnd().isBefore(now) ? mv.windowEnd() : now;
      List<Map<String, Object>> rows = new ArrayList<>();
      for (MemberRow pl : players) {
        if (!RoomShock.aimsAt(mv.sample(), pl.portfolioId())) continue;
        List<GameMasterCrash.Fill> fills = fillsOf.computeIfAbsent(pl.portfolioId(), pid ->
            trading.executionsOldestFirst(pid).stream().map(x -> new GameMasterCrash.Fill(
                providerOf.getOrDefault(x.symbol(), x.symbol()), x.side(), x.quantity(), x.price() / 1000.0,
                x.executedAt())).toList());
        // prices only for the shares this player held or traded
        RoomShock.RoomShocks seen = RoomShock.footprints(state, pl.portfolioId());
        Map<String, Double> before = new HashMap<>();
        Map<String, Double> after = new HashMap<>();
        for (GameMasterCrash.Fill f : fills) {
          String share = f.symbol();
          if (!mv.impacts().containsKey(share) || before.containsKey(share) || f.at().isAfter(end)) continue;
          List<com.pif.api.market.BvmtReplay.Footprint> prior = seen.on(share).stream()
              .filter(fp -> fp.at().isBefore(mv.at())).toList();
          roomClock.mid(share, mv.at().minusMillis(1), prior).ifPresent(v -> before.put(share, v));
          roomClock.mid(share, end, seen.on(share)).ifPresent(v -> after.put(share, v));
        }
        Map<String, Object> row = new LinkedHashMap<>(GameMasterCrash.review(mv.at(), end, mv.impacts(), before,
            after, fills, "FALSE".equals(mv.verification())));
        row.put("displayName", pl.displayName());
        row.put("memberId", pl.id().toString());
        rows.add(row);
      }
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", mv.id());
      m.put("kind", mv.kind());
      m.put("at", mv.at().toString());
      m.put("session", String.valueOf(roomClock.sessionDate(mv.at())));
      m.put("windowEnd", mv.windowEnd().toString());
      m.put("windowOpen", now.isBefore(mv.windowEnd()));
      m.put("headline", mv.headline());
      m.put("verification", mv.verification());
      m.put("shares", mv.impacts().size());
      m.put("players", rows);
      out.add(m);
    }
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("moves", out);
    result.put("allPlayers", moderator);
    result.put("method", "Exposition et coup du choc : positions détenues juste avant, au cours d'avant. "
        + "Effet de la réaction : ordres passés entre le choc et la fin de sa fenêtre, comparés au cours de fin de "
        + "fenêtre (positif : la réaction a rapporté). Fenêtre : la séance du choc, les séances que prend la baisse "
        + "au-delà du seuil, puis une séance (un saut de cours est acquis à 103 % une séance plus tard).");
    return result;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> castMap(Map<?, ?> m) {
    return (Map<String, Object>) m;
  }

  /**
   * Shares that can take a shock at {@code at}: quoted on the session and traded continuously. One per share: a
   * share listed twice in the catalogue (by its ticker and by its ISIN) is one candidate, so its chance is not
   * doubled; the ticker players know is kept.
   */
  private List<RoomShock.Candidate> shockCandidates(Instant at) {
    Map<String, RoomShock.Candidate> byShare = new java.util.TreeMap<>();
    for (var i : trading.instruments()) {
      if (i.fictional() || !roomClock.continuous(i.providerSymbol(), at)) continue;
      RoomShock.Candidate c = new RoomShock.Candidate(i.symbol(), i.providerSymbol(), i.name());
      byShare.merge(i.providerSymbol(), c, (a, b) -> a.symbol().equals(a.providerSymbol()) ? b : a);
    }
    return new ArrayList<>(byShare.values());
  }

  /**
   * Draws and records shock number agentTickIndex + 1 at room time {@code at}: the share's displacement (with its
   * reservation if it crosses the dynamic threshold) and its news. {@code next}: the arrival kept for the automatic
   * process. Returns the room event, or null when no share trades continuously.
   */
  private Map<String, Object> shock(RoomRow room, Rules rules, Instant at, Instant next, UUID actor, String trigger) {
    List<RoomShock.Candidate> candidates = shockCandidates(at);
    if (candidates.isEmpty()) return null;
    String salt = rules.sessionSalt() == null ? room.code() : rules.sessionSalt();
    int index = rules.agentTickIndex() + 1;
    RoomShock.Draw d = RoomShock.draw(salt, index, at, candidates);
    Instant reservedUntil = RoomShock.reserves(d.impact())
        ? at.plusMillis(com.pif.api.market.BvmtReplay.PROFILE.reservationMs()) : null;
    String name = candidates.stream().filter(c -> c.symbol().equals(d.symbol())).findFirst()
        .map(RoomShock.Candidate::name).orElse(null);
    Map<String, Object> entry = new LinkedHashMap<>(RoomShock.stored(d, name, index, reservedUntil));
    // the share's static threshold: a larger move takes several sessions, each one a jump for the after-shock
    entry.put("limit", roomClock.staticLimit(d.providerSymbol(), d.at()));
    Map<String, Object> state = RoomShock.append(rules.arenaState(), entry, next);
    rooms.updateRulesJson(room.id(), writeJson(rules.withArena(index, state).toJson()), now());
    Map<String, Object> event = RoomShock.event(d, name, index, reservedUntil, trigger);
    injectArenaPerturbation(room.id(), event, actor);
    return event;
  }

  /** Background pulse for active rooms: Arena shocks, Archive clock, Forecast reveal. */
  public void pulseArenas() {
    if (!available()) return;
    List<MarketRoomsRepository.RoomRow> active;
    try {
      active = rooms.activeRooms();
    } catch (Exception e) {
      return;
    }
    for (MarketRoomsRepository.RoomRow room : active) {
      Rules rules = rulesOf(room);
      String kind = rules.roomKind() == null ? "" : rules.roomKind().toUpperCase(Locale.ROOT);
      try {
        switch (kind) {
          case "ARENA" -> pulseArena(room, rules);
          case "ARCHIVE" -> pulseArchive(room, rules);
          case "FORECAST" -> pulseForecast(room, rules);
          default -> {
            if (rules.agentEnabled()) pulseArena(room, rules);
          }
        }
      } catch (Exception ignored) {
        // a single room must not stop the pulse
      }
    }
  }

  /**
   * Automatic shocks of an Arena room: a Poisson process in room time, one arrival after another, each drawn with the
   * room's seed. A pulse catches up with the arrivals due by now (at most a few, after a restart).
   */
  private void pulseArena(MarketRoomsRepository.RoomRow room, Rules rules) {
    if (room.clockAnchor() == null || room.clockAnchoredAt() == null) return;
    recordSession(room, rules);
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    String salt = rules.sessionSalt() == null ? room.code() : rules.sessionSalt();
    Instant next = RoomShock.nextAt(rules.arenaState());
    if (next == null) {
      next = RoomShock.nextArrival(salt, rules.agentTickIndex() + 1, at, shockCandidates(at).size());
      if (next == null) return;
      rooms.updateRulesJson(room.id(), writeJson(rules.withArena(rules.agentTickIndex(),
          RoomShock.append(rules.arenaState(), null, next)).toJson()), now());
      return;
    }
    for (int guard = 0; guard < 5 && !next.isAfter(at); guard++) {
      Rules live = rulesOf(requireRoom(room.id()));
      int candidates = shockCandidates(next).size();
      Instant after = RoomShock.nextArrival(salt, live.agentTickIndex() + 2, next, Math.max(1, candidates));
      shock(room, live, next, after, null, "POISSON");
      next = after;
    }
  }

  private boolean pace(UUID roomId, long minGapMs) {
    long nowMs = System.currentTimeMillis();
    Long prev = pacedAt.get(roomId);
    if (prev != null && nowMs - prev < minGapMs) return false;
    pacedAt.put(roomId, nowMs);
    return true;
  }

  private void pulseArchive(MarketRoomsRepository.RoomRow room, Rules rules) {
    if (!pace(room.id(), 20_000)) return;
    if (room.clockAnchor() != null) {
      recordSession(room, rules);
      return;
    }
    pulseUnanchoredArchive(room, rules);
  }

  /**
   * The room clock runs by itself: a pulse only records a new session (the stored date, a CLOCK_ADVANCED event) and
   * reveals the episode's dated briefs up to it.
   */
  private void recordSession(MarketRoomsRepository.RoomRow room, Rules rules) {
    {
      LocalDate live = live(room).simClockDate();
      if (live == null || live.equals(room.simClockDate())) return;
      Instant now = now();
      rooms.advanceClock(room.id(), live, now);
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("simClockDate", live.toString());
      payload.put("label", "Nouvelle séance tunisienne");
      payload.put("trigger", "SESSION");
      emit(room.id(), "CLOCK_ADVANCED", null, payload, now);
      for (CrisisTimelineCatalog.Brief b : CrisisTimelineCatalog.newsOnOrBefore(rules.crisisEpisodeId(), live.toString())) {
        if (room.simClockDate() == null || LocalDate.parse(b.date()).isAfter(room.simClockDate())) {
          emitHistoricalBriefIfAny(room.id(), rules.crisisEpisodeId(), b.date(), null);
        }
      }
    }
  }

  /** Rooms dated before the room clock: one replayed day per pulse. */
  private void pulseUnanchoredArchive(MarketRoomsRepository.RoomRow room, Rules rules) {
    if (rules.simEndDate() == null || rules.simEndDate().isBlank()) return;
    LocalDate end = LocalDate.parse(rules.simEndDate());
    LocalDate current = room.simClockDate() == null
        ? (rules.simStartDate() == null ? end : LocalDate.parse(rules.simStartDate()))
        : room.simClockDate();
    LocalDate next = current.plusDays(1);
    if (next.isAfter(end)) return;
    Instant now = now();
    rooms.advanceClock(room.id(), next, now);
    Map<String, Object> clockPayload = new LinkedHashMap<>();
    clockPayload.put("simClockDate", next.toString());
    clockPayload.put("label", "Horloge Archive — le passé se révèle");
    clockPayload.put("trigger", "PULSE");
    String episodeId = rules.crisisEpisodeId();
    emit(room.id(), "CLOCK_ADVANCED", null, clockPayload, now);
    emitHistoricalBriefIfAny(room.id(), episodeId, next.toString(), null);
  }

  /**
   * A Forecast room on BVMT sessions: the Arena pulse (the session's record, the measured flow of news), then the
   * scenario's phenomenon once the room's clock reaches it, then the reveal of the session's scenario events.
   */
  private void pulseForecast(MarketRoomsRepository.RoomRow room, Rules rules) {
    Map<String, Object> scenario = rules.forecastScenario();
    if (scenario == null) return;
    if (room.clockAnchor() == null) {
      pulseUnanchoredForecast(room, rules, scenario);
      return;
    }
    pulseArena(room, rules);
    RoomRow current = requireRoom(room.id());
    Rules live = rulesOf(current);
    Instant at = roomClock.at(current, live.simEndDate(), now());
    if (at == null) return;
    applyForecastScript(current, live, scenario, at);
    live = rulesOf(requireRoom(room.id()));
    Map<String, Object> visible = forecastVisible(current, live);
    int day = visible.get("revealedDay") instanceof Number n ? n.intValue() : 1;
    int shown = visible.get("events") instanceof List<?> l ? l.size() : 0;
    Map<String, Object> state = live.arenaState() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(live.arenaState());
    int knownDay = state.get("forecastSession") instanceof Number n ? n.intValue() : 0;
    int knownShown = state.get("forecastShown") instanceof Number n ? n.intValue() : 0;
    if (day == knownDay && shown == knownShown) return;
    state.put("forecastSession", day);
    state.put("forecastShown", shown);
    rooms.updateRulesJson(room.id(), writeJson(live.withArena(live.agentTickIndex(), state).toJson()), now());
    List<Object> fresh = visible.get("events") instanceof List<?> l ? new ArrayList<>(l.subList(Math.min(knownShown, l.size()), l.size())) : List.of();
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("revealedDay", day);
    payload.put("horizonDays", horizonOf(scenario));
    payload.put("events", fresh);
    payload.put("fiction", true);
    emit(room.id(), "FORECAST_DAY", null, payload, now());
  }

  /** Whether the scenario has been played to its end (or the room ended): only then is it named. */
  private boolean forecastFinished(RoomRow room, Rules rules) {
    Map<String, Object> visible = forecastVisible(room, rules);
    return visible != null && visible.containsKey("archetype");
  }

  /** The scenario as the players may see it at the room's instant. */
  private Map<String, Object> forecastVisible(RoomRow room, Rules rules) {
    Map<String, Object> scenario = rules.forecastScenario();
    if (scenario == null) return null;
    int horizon = horizonOf(scenario);
    Instant at = roomClock.at(room, rules.simEndDate(), now());
    if (room.clockAnchor() == null || at == null) {
      int tick = Math.max(1, rules.agentTickIndex());
      return ForecastScenarioBuilder.visible(scenario, tick, "ENDED".equals(room.status()) || tick >= horizon);
    }
    int day = Math.min(horizon,
        ForecastScenarioBuilder.sessionOf(ForecastScenarioBuilder.startOf(scenario, room.clockAnchor()), at));
    Instant end = roomClock.endOf(rules.simEndDate());
    boolean unlock = "ENDED".equals(room.status()) || (end != null && !at.isBefore(end));
    return ForecastScenarioBuilder.visible(scenario, day, at, unlock);
  }

  /** Whether the scenario's phenomenon {@code id} is already in the room's state. */
  private static boolean forecastApplied(Map<String, Object> state, String id) {
    if (state == null) return false;
    for (String key : List.of("crashes", "shocks")) {
      if (!(state.get(key) instanceof List<?> l)) continue;
      for (Object o : l) {
        if (o instanceof Map<?, ?> m && (id.equals(m.get("crashId")) || id.equals(m.get("perturbationId")))) {
          return true;
        }
      }
    }
    return false;
  }

  /**
   * The scenario's phenomenon, applied at its own instant once the room's clock has passed it (like an Arena
   * arrival): a market crash (the game master's, every share by β / β̄) or a share's jump with its news.
   */
  @SuppressWarnings("unchecked")
  private void applyForecastScript(RoomRow room, Rules rules, Map<String, Object> scenario, Instant at) {
    if (!(scenario.get("script") instanceof Map<?, ?> raw)) return;
    Map<String, Object> script = (Map<String, Object>) raw;
    if (script.get("at") == null) return;
    Instant when = Instant.parse(String.valueOf(script.get("at")));
    if (when.isAfter(at)) return;
    String id = "forecast-" + (rules.sessionSalt() == null ? room.code() : rules.sessionSalt());
    if (forecastApplied(rules.arenaState(), id)) return;
    switch (String.valueOf(script.get("kind"))) {
      case "MARKET_CRASH" -> {
        var hit = marketHit(when);
        if (!hit.isEmpty()) {
          applyCrash(room, rules, "MARKET", num(script.get("fallPct"), 0), hit, when, List.of(), null, id, null,
              "Scénario Forecast");
        }
      }
      case "SHARE_SHOCK" -> {
        List<RoomShock.Candidate> candidates = shockCandidates(when);
        if (candidates.isEmpty()) return;
        RoomShock.Candidate c = candidates.get(new java.util.SplittableRandom(id.hashCode()).nextInt(candidates.size()));
        RoomShock.Template news = RoomShock.template(String.valueOf(script.get("templateId")));
        RoomShock.Draw d = new RoomShock.Draw(when, c.symbol(), c.providerSymbol(), num(script.get("impact"), 0), news);
        Instant reservedUntil = RoomShock.reserves(d.impact())
            ? when.plusMillis(com.pif.api.market.BvmtReplay.PROFILE.reservationMs()) : null;
        Map<String, Object> entry = new LinkedHashMap<>(RoomShock.stored(d, c.name(), 0, reservedUntil));
        entry.put("perturbationId", id);
        entry.put("limit", roomClock.staticLimit(c.providerSymbol(), when));
        Map<String, Object> state = RoomShock.append(rules.arenaState(), entry, RoomShock.nextAt(rules.arenaState()));
        rooms.updateRulesJson(room.id(), writeJson(rules.withArena(rules.agentTickIndex(), state).toJson()), now());
        Map<String, Object> event = RoomShock.event(d, c.name(), 0, reservedUntil, "FORECAST");
        event.put("perturbationId", id);
        event.put("disclaimer", "Scénario Forecast : ce n'est pas une information réelle sur cette société.");
        injectArenaPerturbation(room.id(), event, null);
      }
      default -> { }
    }
  }

  /** A Forecast room created before the replay of BVMT sessions: its scripted days are only revealed. */
  private void pulseUnanchoredForecast(MarketRoomsRepository.RoomRow room, Rules rules, Map<String, Object> scenario) {
    if (!pace(room.id(), 20_000)) return;
    int horizon = horizonOf(scenario);
    int current = Math.max(1, rules.agentTickIndex());
    if (current >= horizon) return;
    int next = current + 1;
    rooms.updateRulesJson(room.id(), writeJson(rules.withAgentTick(next).toJson()), now());
    List<Map<String, Object>> dayEvents = eventsOnDay(scenario, next);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("revealedDay", next);
    payload.put("horizonDays", horizon);
    payload.put("events", dayEvents);
    payload.put("fiction", true);
    emit(room.id(), "FORECAST_DAY", null, payload, now());
  }

  private static int horizonOf(Map<String, Object> scenario) {
    Object raw = scenario.get("horizonDays");
    if (raw instanceof Number n) return Math.max(1, n.intValue());
    return 8;
  }

  private static List<Map<String, Object>> eventsOnDay(Map<String, Object> scenario, int day) {
    List<Map<String, Object>> out = new ArrayList<>();
    Object raw = scenario.get("events");
    if (!(raw instanceof List<?> events)) return out;
    for (Object item : events) {
      if (!(item instanceof Map<?, ?> event)) continue;
      Object d = event.get("day");
      if (!(d instanceof Number n) || n.intValue() != day) continue;
      Map<String, Object> row = new LinkedHashMap<>();
      event.forEach((k, v) -> row.put(String.valueOf(k), v));
      out.add(row);
    }
    return out;
  }

  public Map<String, Object> state(AuthUser user, UUID roomId, long sinceSeq) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("roomId", roomId.toString());
    m.put("status", room.status());
    m.put("eventSeq", room.eventSeq());
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    m.put("events", visibleEvents(room, user, rooms.eventsSince(roomId, sinceSeq)));
    m.put("members", rooms.activeMembers(roomId).stream().map(this::memberPublic).toList());
    m.put("leaderboard", leaderboard(room, user));
    Instant at = roomClock.at(room, rulesOf(room).simEndDate(), now());
    if (at != null) {
      // The room's own market: every replayed share at the room's instant (DT), as its orders would see it.
      Map<String, Object> quotes = new LinkedHashMap<>();
      // and each one's change since the session's reference price (the previous close as the room left it)
      Map<String, Object> changes = new LinkedHashMap<>();
      var shocks = RoomShock.footprints(rulesOf(room).arenaState(), viewerPortfolio(room, user));
      for (var i : trading.instruments()) {
        if (i.fictional() || !roomClock.replays(i.providerSymbol())) continue;
        var fp = shocks.on(i.providerSymbol());
        roomClock.mid(i.providerSymbol(), at, fp).ifPresent(mid -> {
          quotes.put(i.symbol(), mid);
          double ref = roomClock.reference(i.providerSymbol(), at, fp);
          if (ref > 0) changes.put(i.symbol(), Math.round((mid / ref - 1) * 10_000) / 100.0);
        });
      }
      m.put("roomChangesPct", changes);
      m.put("roomTime", at.toString());
      m.put("roomQuotes", quotes);
      m.put("roomIndex", roomIndex(rulesOf(room).arenaState(), viewerPortfolio(room, user), at));
    }
    return m;
  }

  /**
   * Turns a mission passed on the platform into points, once per room. Only a mission can be asked for: its result is
   * read in the learning journal. The other sources had nothing to verify, so a player could have asked for them again
   * and again, then turned the points into capital.
   */
  public Map<String, Object> awardLearning(AuthUser user, UUID roomId, Map<String, Object> body) {
    String kind = text(body.get("sourceKind"), "").toUpperCase(Locale.ROOT);
    if (!"MISSION".equals(kind)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Seule une mission réussie donne des points dans une salle.");
    }
    return award(user, roomId, kind, text(body.get("sourceRef"), "").trim());
  }

  private Map<String, Object> award(AuthUser user, UUID roomId, String sourceKind, String sourceRef) {
    requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    if ("ENDED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_ENDED", "Salle terminée.");
    }
    if (sourceRef.length() < 2 || sourceRef.length() > 100) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Référence de progression invalide.");
    }
    // Verified pedagogical result → PMF. Never accept client-supplied point totals.
    VerifiedLearning verified = verifyLearningReward(user.id(), sourceKind, sourceRef, room.mode());
    int points = verified.pmf();
    if (points <= 0) {
      throw new ApiException(HttpStatus.CONFLICT, "PROGRESS_NOT_VERIFIED",
          "Aucun résultat pédagogique vérifié pour cette récompense.");
    }
    Instant now = now();
    Boolean awarded = tx.execute(status -> {
      MemberRow fresh = rooms.activeMemberForUpdate(roomId, user.id()).orElseThrow();
      if (!rooms.insertReward(roomId, fresh.id(), sourceKind, sourceRef, points)) {
        return false;
      }
      int newPoints = fresh.learningPoints() + points;
      int newConvertible = fresh.convertiblePoints() + points;
      String level = RoomEconomy.levelFromPoints(newPoints);
      boolean unlock = fresh.tradingLocked() && newPoints >= rulesOf(room).minLearningPointsForCredit();
      rooms.updateEconomy(fresh.id(), newPoints, newConvertible, fresh.creditDebtMillimes(),
          fresh.creditDrawnMillimes(), fresh.convertedCapitalMillimes(),
          unlock ? false : fresh.tradingLocked(), unlock ? null : fresh.lockReason(), level,
          fresh.lastConversionAt());
      rooms.insertLedger(roomId, fresh.id(), "LEARNING_REWARD", 0, points, null, null, newPoints,
          "reward:" + sourceKind + ":" + sourceRef,
          "Mission réussie : + " + points + " points", now);
      return true;
    });
    if (Boolean.FALSE.equals(awarded)) {
      throw new ApiException(HttpStatus.CONFLICT, "REWARD_ALREADY_CLAIMED",
          "Cette récompense a déjà été obtenue dans cette salle.");
    }
    emit(roomId, "POINTS_AWARDED", user.id(), Map.of(
        "points", points, "pmf", points, "sourceKind", sourceKind, "verified", true), now);
    return detail(user, roomId);
  }

  /**
   * A « Direct » room keeps a fixed dollar capital: points and credit are counted in dinars (the rate of a point is
   * set in DT), and converting them to dollars would need an exchange rate the game does not model.
   */
  private void requireNotDirect(RoomRow room) {
    if (DIRECT.equalsIgnoreCase(rulesOf(room).roomKind())) {
      throw new ApiException(HttpStatus.CONFLICT, "NOT_IN_DIRECT",
          "La salle Direct garde un capital fixe en dollars : pas de conversion de points ni de crédit.");
    }
  }

  public Map<String, Object> convertPoints(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    requireRoomOpen(room);
    requireNotDirect(room);
    if (member.portfolioId() == null) {
      throw new ApiException(HttpStatus.FORBIDDEN, "SPECTATOR_ONLY", "Les spectateurs ne convertissent pas de points.");
    }
    Rules rules = rulesOf(room);
    int points = (int) Math.floor(num(body.get("points"), 0));
    String idem = text(body.get("idempotencyKey"), "").trim();
    if (idem.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "idempotencyKey requis.");
    }
    var existing = rooms.ledgerByIdempotency(roomId, idem);
    if (existing.isPresent()) {
      return Map.of("idempotentReplay", true, "ledger", existing.get(), "room", detail(user, roomId));
    }
    // Spend convertible eligibility — never erase lifetime learning_points / PMF mastery.
    if (points <= 0 || points > member.convertiblePoints()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "INSUFFICIENT_POINTS",
          "Points convertibles insuffisants : il vous en reste " + member.convertiblePoints() + ".");
    }
    if (member.lastConversionAt() != null
        && Duration.between(member.lastConversionAt(), now()).toHours() < rules.conversionCooldownHours()) {
      throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CONVERSION_COOLDOWN",
          "Une seule conversion toutes les " + rules.conversionCooldownHours() + " h : patientez.");
    }
    long capital = RoomEconomy.conversionCapitalMillimes(rules, points);
    if (capital <= 0) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "CONVERSION_TOO_SMALL", "Montant converti trop faible.");
    }
    if (member.convertedCapitalMillimes() + capital > rules.maxConversionMillimes()) {
      throw new ApiException(HttpStatus.CONFLICT, "CONVERSION_CAP",
          "Plafond de conversion de la salle atteint (" + rules.maxConversionCapital() + " DT).");
    }
    Instant now = now();
    try {
      tx.executeWithoutResult(status -> {
        MemberRow fresh = rooms.activeMemberForUpdate(roomId, user.id()).orElseThrow();
        if (points > fresh.convertiblePoints()) {
          throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_POINTS", "Points convertibles insuffisants : une autre conversion vient de passer.");
        }
        if (fresh.convertedCapitalMillimes() + capital > rules.maxConversionMillimes()) {
          throw new ApiException(HttpStatus.CONFLICT, "CONVERSION_CAP",
              "Plafond de conversion de la salle atteint (" + rules.maxConversionCapital() + " DT).");
        }
        int remainingConvertible = fresh.convertiblePoints() - points;
        long converted = fresh.convertedCapitalMillimes() + capital;
        // Mastery points stay; only convertible eligibility is consumed.
        // a room portfolio is reached through its room, on the room's clock (as an order is)
        withRoomClock(room, fresh.portfolioId(), () -> portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("DEPOSIT", Money.fromAmount(capital), portfolioVersion(fresh.portfolioId()))));
        rooms.updateEconomy(fresh.id(), fresh.learningPoints(), remainingConvertible,
            fresh.creditDebtMillimes(), fresh.creditDrawnMillimes(), converted, false, null,
            fresh.pedagogicalLevel(), now);
        rooms.insertLedger(roomId, fresh.id(), "POINT_CONVERSION", capital, -points,
            null, null, fresh.learningPoints(), idem,
            "Points convertis en capital fictif (1 point = " + rules.pointsToCapitalRate() + " DT)", now);
      });
    } catch (DataIntegrityViolationException dup) {
      var replayed = rooms.ledgerByIdempotency(roomId, idem);
      if (replayed.isPresent()) {
        return Map.of("idempotentReplay", true, "ledger", replayed.get(), "room", detail(user, roomId));
      }
      throw dup;
    }
    emit(roomId, "POINTS_CONVERTED", user.id(), Map.of(
        "points", points, "pmf", points, "capital", Money.fromAmount(capital),
        "dtPerPmf", rules.pointsToCapitalRate()), now);
    return detail(user, roomId);
  }

  public Map<String, Object> creditPreview(AuthUser user, UUID roomId) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    // creditCeilingMillimes already nets lifetime draws — do not subtract outstanding debt again.
    long available = RoomEconomy.creditCeilingMillimes(rules, member.learningPoints(), member.creditDrawnMillimes());
    long maxOutstanding = (long) Math.round(rules.initialCapitalMillimes() * (rules.maxCreditOutstandingPct() / 100.0));
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("availableCredit", Money.fromAmount(available));
    m.put("ceiling", Money.fromAmount(available + member.creditDrawnMillimes()));
    m.put("maxOutstanding", Money.fromAmount(maxOutstanding));
    m.put("currentDebt", Money.fromAmount(member.creditDebtMillimes()));
    m.put("drawnLifetime", Money.fromAmount(member.creditDrawnMillimes()));
    m.put("minLearningPoints", rules.minLearningPointsForCredit());
    m.put("learningPoints", member.learningPoints());
    m.put("eligible", available > 0 && !member.tradingLocked());
    m.put("disclaimer", "Crédit entièrement fictif. Ce n'est ni un prêt réel ni un gain.");
    return m;
  }

  public Map<String, Object> requestCredit(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    requireRoomOpen(room);
    requireNotDirect(room);
    if (member.portfolioId() == null) {
      throw new ApiException(HttpStatus.FORBIDDEN, "SPECTATOR_ONLY", "Les spectateurs ne demandent pas de crédit.");
    }
    if (member.tradingLocked()) {
      throw new ApiException(HttpStatus.CONFLICT, "CREDIT_LOCKED",
          "Plafond atteint. Remboursez votre dette ou gagnez des points via les formations.");
    }
    Rules rules = rulesOf(room);
    double amount = num(body.get("amount"), 0);
    String idem = text(body.get("idempotencyKey"), "").trim();
    if (idem.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "idempotencyKey requis.");
    }
    var existing = rooms.ledgerByIdempotency(roomId, idem);
    if (existing.isPresent()) {
      return Map.of("idempotentReplay", true, "ledger", existing.get(), "room", detail(user, roomId));
    }
    long ask = (long) Money.toAmount(amount);
    if (ask <= 0) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Montant de crédit invalide.");
    }
    long capacity = RoomEconomy.creditCeilingMillimes(rules, member.learningPoints(), member.creditDrawnMillimes());
    if (ask > capacity) {
      throw new ApiException(HttpStatus.CONFLICT, "CREDIT_DENIED",
          "Crédit refusé : capacité restante " + Money.fromAmount(capacity)
              + ". Augmentez vos points pédagogiques ou remboursez votre dette fictive.");
    }
    Instant now = now();
    try {
      tx.executeWithoutResult(status -> {
        MemberRow fresh = rooms.activeMemberForUpdate(roomId, user.id()).orElseThrow();
        long left = RoomEconomy.creditCeilingMillimes(rules, fresh.learningPoints(), fresh.creditDrawnMillimes());
        if (ask > left) {
          throw new ApiException(HttpStatus.CONFLICT, "CREDIT_DENIED",
              "Crédit refusé : capacité restante " + Money.fromAmount(left) + ".");
        }
        long debt = fresh.creditDebtMillimes() + ask;
        long drawn = fresh.creditDrawnMillimes() + ask;
        // a room portfolio is reached through its room, on the room's clock (as an order is)
        withRoomClock(room, fresh.portfolioId(), () -> portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("DEPOSIT", Money.fromAmount(ask), portfolioVersion(fresh.portfolioId()))));
        boolean lock = debt >= (long) Math.round(rules.initialCapitalMillimes() * (rules.maxCreditOutstandingPct() / 100.0));
        rooms.updateEconomy(fresh.id(), fresh.learningPoints(), fresh.convertiblePoints(), debt, drawn,
            fresh.convertedCapitalMillimes(), lock, lock ? "Plafond de financement fictif atteint." : null,
            fresh.pedagogicalLevel(), fresh.lastConversionAt());
        rooms.insertLedger(roomId, fresh.id(), "CREDIT_DRAW", ask, 0, null, debt, fresh.learningPoints(), idem,
            "Crédit virtuel accordé", now);
      });
    } catch (DataIntegrityViolationException dup) {
      var replayed = rooms.ledgerByIdempotency(roomId, idem);
      if (replayed.isPresent()) {
        return Map.of("idempotentReplay", true, "ledger", replayed.get(), "room", detail(user, roomId));
      }
      throw dup;
    }
    emit(roomId, "CREDIT_GRANTED", user.id(), Map.of("amount", amount), now);
    return detail(user, roomId);
  }

  public Map<String, Object> repayCredit(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    if (!List.of("ACTIVE", "PAUSED").contains(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATE", "Remboursement impossible dans cet état.");
    }
    double amount = num(body.get("amount"), 0);
    String idem = text(body.get("idempotencyKey"), "").trim();
    if (idem.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "idempotencyKey requis.");
    }
    var existing = rooms.ledgerByIdempotency(roomId, idem);
    if (existing.isPresent()) {
      return Map.of("idempotentReplay", true, "ledger", existing.get(), "room", detail(user, roomId));
    }
    long repay = (long) Money.toAmount(amount);
    if (repay <= 0 || repay > member.creditDebtMillimes()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Montant de remboursement invalide.");
    }
    Instant now = now();
    try {
      tx.executeWithoutResult(status -> {
        MemberRow fresh = rooms.activeMemberForUpdate(roomId, user.id()).orElseThrow();
        // a room portfolio is reached through its room, on the room's clock (as an order is)
        withRoomClock(room, fresh.portfolioId(), () -> portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("WITHDRAWAL", Money.fromAmount(repay), portfolioVersion(fresh.portfolioId()))));
        if (repay > fresh.creditDebtMillimes()) {
          throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Montant de remboursement invalide.");
        }
        long debt = fresh.creditDebtMillimes() - repay;
        rooms.updateEconomy(fresh.id(), fresh.learningPoints(), fresh.convertiblePoints(), debt,
            fresh.creditDrawnMillimes(), fresh.convertedCapitalMillimes(), false, null,
            fresh.pedagogicalLevel(), fresh.lastConversionAt());
        rooms.insertLedger(roomId, fresh.id(), "CREDIT_REPAY", -repay, 0, null, debt, fresh.learningPoints(), idem,
            "Remboursement de crédit virtuel", now);
      });
    } catch (DataIntegrityViolationException dup) {
      var replayed = rooms.ledgerByIdempotency(roomId, idem);
      if (replayed.isPresent()) {
        return Map.of("idempotentReplay", true, "ledger", replayed.get(), "room", detail(user, roomId));
      }
      throw dup;
    }
    emit(roomId, "CREDIT_REPAID", user.id(), Map.of("amount", amount), now);
    return detail(user, roomId);
  }

  /**
   * An episode room trades only the BVMT shares replayed on its dates: a fictional share has no price in 2022, and
   * a share listed after the episode did not exist yet.
   */
  private void requireEpisodeInstrument(RoomRow room, String symbol) {
    if (room.clockAnchor() == null || symbol == null) return;
    boolean replayed = trading.instrumentBySymbol(symbol.trim().toUpperCase(Locale.ROOT))
        .filter(i -> !i.fictional() && roomClock.replays(i.providerSymbol()))
        .flatMap(i -> roomClock.mid(i.providerSymbol(), roomClock.at(room, rulesOf(room).simEndDate(), now())))
        .isPresent();
    if (!replayed) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_IN_EPISODE",
          "Ce titre n'était pas coté en Tunisie pendant cet épisode : seules les actions rejouées se négocient ici.");
    }
  }

  /**
   * A « Direct » room trades the 31 American shares at their real price, by market orders, while New York is in
   * session (Conception: a resting order would have to be watched on the live feed; the room does not do it).
   */
  private void requireDirectOrder(RoomRow room, TradingDtos.OrderTerms terms) {
    if (!DIRECT.equalsIgnoreCase(rulesOf(room).roomKind())) return;
    String symbol = terms.symbol() == null ? "" : terms.symbol().trim().toUpperCase(Locale.ROOT);
    if (!live.supports(symbol)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_IN_DIRECT",
          "La salle Direct négocie 30 grandes valeurs américaines et SPY, au cours réel.");
    }
    if (!"MARKET".equalsIgnoreCase(terms.type())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "MARKET_ORDERS_ONLY",
          "La salle Direct n'accepte que des ordres au marché, exécutés au cours réel du moment.");
    }
    var marketClock = live.marketClock().orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
        "LIVE_UNAVAILABLE", "Horloge du marché américain injoignable."));
    if (!marketClock.open()) {
      String opens = marketClock.nextOpen() == null ? "" : " Réouverture le " + java.time.format.DateTimeFormatter
          .ofPattern("dd/MM 'à' HH'h'mm").format(marketClock.nextOpen().atZone(java.time.ZoneId.of("Africa/Tunis")))
          + " (heure de Tunis).";
      throw new ApiException(HttpStatus.CONFLICT, "MARKET_CLOSED", "Le marché américain est fermé." + opens);
    }
  }

  public Map<String, Object> previewOrder(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    TradingDtos.OrderTerms terms = TradingDtos.previewOrder(body);
    requireEpisodeInstrument(room, terms.symbol());
    requireDirectOrder(room, terms);
    return withRoomClock(room, member.portfolioId(), () -> portfolios.preview(user, member.portfolioId(), terms));
  }

  public Map<String, Object> submitOrder(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    Rules rules = rulesOf(room);
    if (rules.teamEnabled()) {
      // Collective book: direct tickets only for host / portfolio manager, else approved decision.
      boolean privileged = "HOST".equals(member.role())
          || "PORTFOLIO_MANAGER".equalsIgnoreCase(member.functionRole());
      UUID decisionId = body.get("decisionId") == null ? null
          : UUID.fromString(String.valueOf(body.get("decisionId")));
      if (!privileged) {
        if (decisionId == null) {
          throw new ApiException(HttpStatus.FORBIDDEN, "DECISION_REQUIRED",
              "En mode comité, proposez une transaction puis obtenez les votes avant exécution.");
        }
        return executeDecision(user, roomId, decisionId);
      }
    }
    TradingDtos.SubmitOrder dto = TradingDtos.submitOrder(body);
    requireEpisodeInstrument(room, dto.terms().symbol());
    requireDirectOrder(room, dto.terms());
    requireNotLocked(member, dto.terms().side());
    Map<String, Object> result = withRoomClock(room, member.portfolioId(), () -> portfolios.submit(user, member.portfolioId(), dto));
    emit(roomId, "ORDER_EVENT", user.id(), orderEvent(rules, member, dto.terms()), now());
    maybeLockAfterTrade(room, user.id());
    return result;
  }

  /** The portfolio's orders in this room, newest first; the resting ones are matched up to the room's clock first. */
  public Map<String, Object> orders(AuthUser user, UUID roomId) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    return withRoomClock(room, member.portfolioId(),
        () -> portfolios.orders(user, member.portfolioId(), new TradingDtos.OrderListQuery(null, 50)));
  }

  /** Cancels a resting order, as at the desk: also while quotation is suspended (art. 3.7) or the room paused. */
  public Map<String, Object> cancelOrder(AuthUser user, UUID roomId, UUID orderId) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomOpen(room);
    if (rulesOf(room).teamEnabled() && !handlesTeamOrders(member)) {
      throw new ApiException(HttpStatus.FORBIDDEN, "EXECUTE_FORBIDDEN",
          "Seuls l'hôte, le responsable de portefeuille et le trader annulent un ordre du comité.");
    }
    Map<String, Object> result = withRoomClock(room, member.portfolioId(),
        () -> portfolios.cancel(user, member.portfolioId(), orderId, orderId.toString()));
    emit(roomId, "ORDER_CANCELLED", user.id(), Map.of("displayName", member.displayName()), now());
    return result;
  }

  /** The members who act on the committee's portfolio: its host, its portfolio manager and its trader. */
  private static boolean handlesTeamOrders(MemberRow member) {
    String fn = member.functionRole() == null ? "" : member.functionRole().toUpperCase(Locale.ROOT);
    return "HOST".equals(member.role()) || "PORTFOLIO_MANAGER".equals(fn) || "TRADER".equals(fn);
  }

  /**
   * What the room hears of an order. In a committee everyone answers for the same portfolio; between competitors an
   * order is anonymous, as on a real market: neither the share nor the side is told.
   */
  private static Map<String, Object> orderEvent(Rules rules, MemberRow member, TradingDtos.OrderTerms terms) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("displayName", member.displayName());
    if (rules.teamEnabled()) {
      m.put("symbol", terms.symbol());
      m.put("side", terms.side());
    }
    return m;
  }

  private void requireNotLocked(MemberRow member, String side) {
    if (member.tradingLocked() && "BUY".equalsIgnoreCase(side)) {
      throw new ApiException(HttpStatus.CONFLICT, "TRADING_LIMITED",
          "Votre capital et votre crédit fictifs ne permettent plus d'acheter. Vous pouvez vendre, rembourser votre "
              + "dette ou gagner des points en réussissant une mission.");
    }
  }

  public Map<String, Object> proposeDecision(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    Rules rules = rulesOf(room);
    if (!rules.teamEnabled()) {
      throw new ApiException(HttpStatus.CONFLICT, "TEAM_DISABLED",
          "Cette salle n'a pas de comité : chacun y tient son propre portefeuille.");
    }
    String symbol = text(body.get("symbol"), "").trim().toUpperCase(Locale.ROOT);
    String side = text(body.get("side"), "").trim().toUpperCase(Locale.ROOT);
    String orderType = text(body.get("type"), "MARKET").trim().toUpperCase(Locale.ROOT);
    String rationale = text(body.get("rationale"), "").trim();
    String riskNote = text(body.get("riskNote"), "").trim();
    int qty = (int) Math.floor(num(body.get("quantity"), 0));
    Double limit = body.get("limitPrice") == null ? null : num(body.get("limitPrice"), 0);
    if (symbol.length() < 1 || (!"BUY".equals(side) && !"SELL".equals(side)) || qty < 1) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Proposition invalide : une action, un sens et une quantité d'au moins 1.");
    }
    // the ticket's own rules, before the committee votes on an order the room would refuse
    Map<String, Object> asked = new LinkedHashMap<>(Map.of("symbol", symbol, "side", side, "type", orderType,
        "quantity", qty));
    if (limit != null) asked.put("limitPrice", limit);
    TradingDtos.OrderTerms terms = TradingDtos.previewOrder(asked);
    if (!List.of("MARKET", "LIMIT").contains(terms.type())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Le comité vote un ordre au marché ou un ordre à cours limité.");
    }
    requireEpisodeInstrument(room, symbol);
    if (rationale.length() < 10) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Justifiez la proposition (10 caractères minimum).");
    }
    UUID teamId = member.teamId() != null ? member.teamId()
        : rooms.teamByRoom(roomId).map(MarketRoomsRepository.TeamRow::id).orElse(null);
    Instant now = now();
    UUID id = Db.newId();
    rooms.insertDecision(id, roomId, teamId, member.id(), symbol, side, orderType, qty, limit,
        rationale, riskNote.isBlank() ? null : riskNote, rules.votesRequired(), now);
    emit(roomId, "DECISION_PROPOSED", user.id(), Map.of(
        "decisionId", id.toString(), "symbol", symbol, "side", side, "quantity", qty), now);
    return Map.of("decision", decisionJson(rooms.decision(id).orElseThrow()), "room", detail(user, roomId));
  }

  public Map<String, Object> voteDecision(AuthUser user, UUID roomId, UUID decisionId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    var decision = rooms.decision(decisionId).orElseThrow(
        () -> new ApiException(HttpStatus.NOT_FOUND, "DECISION_NOT_FOUND", "Proposition introuvable."));
    if (!decision.roomId().equals(roomId)) {
      throw new ApiException(HttpStatus.NOT_FOUND, "DECISION_NOT_FOUND", "Proposition introuvable.");
    }
    if (!"PROPOSED".equals(decision.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "DECISION_CLOSED", "Cette proposition n'est plus ouverte.");
    }
    String vote = text(body.get("vote"), "").trim().toUpperCase(Locale.ROOT);
    if (!List.of("FOR", "AGAINST", "ABSTAIN").contains(vote)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Vote attendu : pour, contre ou abstention.");
    }
    Instant now = now();
    String voteNote = body.get("note") == null ? null : text(body.get("note"), "").trim();
    if (voteNote != null && voteNote.isEmpty()) voteNote = null;
    if (!rooms.insertVote(decisionId, member.id(), vote, voteNote, now)) {
      throw new ApiException(HttpStatus.CONFLICT, "ALREADY_VOTED", "Vous avez déjà voté.");
    }
    rooms.refreshDecisionVotes(decisionId);
    var refreshed = rooms.decision(decisionId).orElseThrow();
    if (refreshed.votesFor() >= refreshed.votesRequired()) {
      rooms.updateDecisionStatus(decisionId, "APPROVED", null, now);
      emit(roomId, "DECISION_APPROVED", user.id(), Map.of("decisionId", decisionId.toString()), now);
    } else if (refreshed.votesAgainst() >= refreshed.votesRequired()) {
      rooms.updateDecisionStatus(decisionId, "REJECTED", null, now);
      emit(roomId, "DECISION_REJECTED", user.id(), Map.of("decisionId", decisionId.toString()), now);
    } else {
      emit(roomId, "DECISION_VOTE", user.id(), Map.of("decisionId", decisionId.toString(), "vote", vote), now);
    }
    return Map.of("decision", decisionJson(rooms.decision(decisionId).orElseThrow()), "room", detail(user, roomId));
  }

  public Map<String, Object> executeDecision(AuthUser user, UUID roomId, UUID decisionId) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    var decision = rooms.decision(decisionId).orElseThrow(
        () -> new ApiException(HttpStatus.NOT_FOUND, "DECISION_NOT_FOUND", "Proposition introuvable."));
    if (!decision.roomId().equals(roomId)) {
      throw new ApiException(HttpStatus.NOT_FOUND, "DECISION_NOT_FOUND", "Proposition introuvable.");
    }
    // Risk managers / analysts may not execute; trader, PM, host may. Checked before anything is written.
    String fn = member.functionRole() == null ? "" : member.functionRole();
    if (!"HOST".equals(member.role())
        && !"TRADER".equals(fn)
        && !"PORTFOLIO_MANAGER".equals(fn)
        && !member.id().equals(decision.proposerMemberId())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "EXECUTE_FORBIDDEN",
          "Seul un trader, un responsable de portefeuille ou le proposant peut exécuter.");
    }
    if (!"APPROVED".equals(decision.status()) && !"PROPOSED".equals(decision.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "DECISION_NOT_EXECUTABLE",
          "EXECUTED".equals(decision.status()) ? "Cette proposition a déjà été transmise au marché."
              : "Cette proposition a été rejetée par le vote.");
    }
    if ("PROPOSED".equals(decision.status())) {
      rooms.refreshDecisionVotes(decisionId);
      decision = rooms.decision(decisionId).orElseThrow();
      if (decision.votesFor() < decision.votesRequired()) {
        throw new ApiException(HttpStatus.CONFLICT, "VOTES_INSUFFICIENT",
            "Votes insuffisants (" + decision.votesFor() + "/" + decision.votesRequired() + ").");
      }
      rooms.updateDecisionStatus(decisionId, "APPROVED", null, now());
    }
    Map<String, Object> terms = new LinkedHashMap<>();
    terms.put("symbol", decision.symbol());
    terms.put("side", decision.side());
    terms.put("type", decision.orderType());
    terms.put("quantity", decision.quantity());
    if (decision.limitPrice() != null) terms.put("limitPrice", decision.limitPrice());
    requireNotLocked(member, decision.side());
    requireEpisodeInstrument(room, decision.symbol());
    TradingDtos.OrderTerms preview = TradingDtos.previewOrder(terms);
    Instant now = now();
    // Priced and sent in the same room instant, as the ticket does in two steps. An order the desk would refuse is not
    // sent: the decision stays approved, and can be executed once the reason is gone.
    Map<String, Object> result = withRoomClock(room, member.portfolioId(), () -> {
      Map<String, Object> priced = portfolios.preview(user, member.portfolioId(), preview);
      if (priced.get("rejection") instanceof Map<?, ?> refusal) {
        throw new ApiException(HttpStatus.CONFLICT, "ORDER_REFUSED", String.valueOf(refusal.get("message")));
      }
      terms.put("clientOrderId", "room-decision-" + decisionId);
      terms.put("expectedVersion", priced.get("portfolioVersion"));
      terms.put("quoteAsOf", ((Map<?, ?>) priced.get("quote")).get("asOf"));
      return portfolios.submit(user, member.portfolioId(), TradingDtos.submitOrder(terms));
    });
    Object orderId = result.get("order") instanceof Map<?, ?> o ? o.get("id") : null;
    UUID executedId = orderId == null ? null : UUID.fromString(String.valueOf(orderId));
    rooms.updateDecisionStatus(decisionId, "EXECUTED", executedId, now);
    emit(roomId, "DECISION_EXECUTED", user.id(), Map.of(
        "decisionId", decisionId.toString(), "symbol", decision.symbol()), now);
    maybeLockAfterTrade(room, user.id());
    Map<String, Object> out = new LinkedHashMap<>(result);
    out.put("decision", decisionJson(rooms.decision(decisionId).orElseThrow()));
    return out;
  }

  public Map<String, Object> listDecisions(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    return Map.of("decisions", rooms.decisionsForRoom(roomId).stream().map(this::decisionJson).toList());
  }

  public Map<String, Object> assignFacilitator(AuthUser user, UUID roomId, Map<String, Object> body) {
    requireHostOrFacilitator(roomId, user);
    UUID targetUserId = UUID.fromString(String.valueOf(body.get("userId")));
    MemberRow target = rooms.activeMember(roomId, targetUserId).orElseThrow(
        () -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "Participant introuvable."));
    rooms.updateMemberRole(target.id(), "FACILITATOR");
    emit(roomId, "FACILITATOR_ASSIGNED", user.id(), Map.of("userId", targetUserId.toString()), now());
    return detail(user, roomId);
  }

  public Map<String, Object> assignFunctionRole(AuthUser user, UUID roomId, Map<String, Object> body) {
    requireHostOrFacilitator(roomId, user);
    UUID targetUserId = UUID.fromString(String.valueOf(body.get("userId")));
    String fn = text(body.get("functionRole"), "").toUpperCase(Locale.ROOT);
    if (!List.of("ANALYST", "TRADER", "RISK_MANAGER", "PORTFOLIO_MANAGER").contains(fn)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Rôle fonctionnel invalide.");
    }
    MemberRow target = rooms.activeMember(roomId, targetUserId).orElseThrow(
        () -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "Participant introuvable."));
    rooms.updateFunctionRole(target.id(), fn);
    emit(roomId, "FUNCTION_ROLE_ASSIGNED", user.id(), Map.of(
        "userId", targetUserId.toString(), "functionRole", fn), now());
    return detail(user, roomId);
  }

  private Map<String, Object> decisionJson(MarketRoomsRepository.DecisionRow d) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", d.id().toString());
    m.put("symbol", d.symbol());
    m.put("side", d.side());
    m.put("type", d.orderType());
    m.put("quantity", d.quantity());
    m.put("limitPrice", d.limitPrice());
    m.put("rationale", d.rationale());
    m.put("riskNote", d.riskNote());
    m.put("status", d.status());
    m.put("votesFor", d.votesFor());
    m.put("votesAgainst", d.votesAgainst());
    m.put("votesRequired", d.votesRequired());
    m.put("proposerMemberId", d.proposerMemberId().toString());
    m.put("createdAt", d.createdAt().toString());
    m.put("resolvedAt", d.resolvedAt() == null ? null : d.resolvedAt().toString());
    return m;
  }

  public Map<String, Object> portfolio(AuthUser user, UUID roomId) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    Map<String, Object> summary = withRoomClock(room, member.portfolioId(), () -> portfolios.get(user, member.portfolioId()));
    Snapshot snap = valuation.value(room, member, now());
    Map<String, Object> m = new LinkedHashMap<>(summary);
    m.put("roomContext", true);
    m.put("learningPoints", member.learningPoints());
    m.put("convertiblePoints", member.convertiblePoints());
    m.put("pmf", member.learningPoints());
    m.put("creditDebt", Money.fromAmount(member.creditDebtMillimes()));
    m.put("convertedCapital", Money.fromAmount(member.convertedCapitalMillimes()));
    m.put("tradingLocked", member.tradingLocked());
    m.put("lockReason", member.lockReason());
    m.put("teamEnabled", rulesOf(room).teamEnabled());
    m.put("functionRole", member.functionRole());
    m.put("markToMarket", valuation.toJson(snap));
    m.put("netWorth", snap.netWorth());
    m.put("grossEquity", snap.grossEquity());
    m.put("tradingReturnPct", snap.tradingReturnPct());
    m.put("timeWeightedReturnPct", snap.timeWeightedReturnPct());
    m.put("twrCalculable", snap.twrCalculable());
    m.put("performanceReturnPct", snap.twrCalculable() ? snap.performanceReturnPct() : null);
    if (snap.returnUnavailableReason() != null) {
      m.put("returnUnavailableReason", snap.returnUnavailableReason());
      m.put("returnDisplay", "rendement non calculable");
    }
    m.put("equity", snap.grossEquity());
    m.put("positionsValue", snap.positionsMarketValue());
    if (!snap.valuationComplete()) {
      m.put("valuationWarning",
          "Certains cours manquent à cet instant de la salle : la valeur affichée n'est pas exacte.");
    }
    return m;
  }

  public Map<String, Object> postMessage(AuthUser user, UUID roomId, Map<String, Object> body) {
    requireMember(roomId, user.id());
    String text = text(body.get("body"), "").trim();
    if (text.length() < 1 || text.length() > 500) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Message invalide (1–500 caractères).");
    }
    Instant now = now();
    if (rooms.messagesLastMinute(roomId, user.id(), now.minusSeconds(60)) >= 20) {
      throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CHAT_RATE_LIMIT",
          "Trop de messages. Patientez une minute.");
    }
    UUID id = Db.newId();
    rooms.insertMessage(id, roomId, user.id(), text, now);
    Map<String, Object> msg = Map.of(
        "id", id.toString(),
        "senderUserId", user.id().toString(),
        "senderName", displayName(user),
        "body", text,
        "at", now.toString(),
        "status", "SENT");
    emit(roomId, "CHAT_MESSAGE", user.id(), msg, now);
    return msg;
  }

  public Map<String, Object> messages(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    List<Map<String, Object>> items = new ArrayList<>(rooms.recentMessages(roomId, 80));
    java.util.Collections.reverse(items);
    return Map.of("messages", items);
  }

  public Map<String, Object> marketSnapshot(AuthUser user, UUID roomId) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("marketScope", room.marketScope());
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    boolean direct = DIRECT.equalsIgnoreCase(rulesOf(room).roomKind());
    m.put("dataKind", direct ? "LIVE" : "FICTIONAL".equals(room.marketScope()) ? "FICTIONAL" : "HISTORICAL");
    m.put("label", direct ? "Cours américains réels (dernière transaction), ordres simulés"
        : "FICTIONAL".equals(room.marketScope())
        ? "Simulateur fictif pédagogique"
        : "Simulation sur données historiques (pas un marché en direct)");
    m.put("crisisEpisodeId", surprise(room, rulesOf(room)) ? null : room.crisisEpisodeId());
    if (!"FICTIONAL".equals(room.marketScope()) && room.simClockDate() != null && warehouse.tablesPresent()) {
      m.put("asOfPolicy", "ONLY_OBSERVATIONS_ON_OR_BEFORE_SIM_CLOCK");
      m.put("hint", "Aucun cours postérieur à " + room.simClockDate() + " n'est révélé.");
    }
    return m;
  }

  // ---------- helpers ----------

  private void maybeLockAfterTrade(RoomRow room, UUID userId) {
    Rules rules = rulesOf(room);
    Boolean limited = tx.execute(status -> {
      MemberRow member = rooms.activeMemberForUpdate(room.id(), userId).orElse(null);
      if (member == null || member.portfolioId() == null) return false;
      long cash = trading.portfolio(member.portfolioId()).cash();
      if (cash > 0 || member.creditDebtMillimes() < (long) Math.round(
          rules.initialCapitalMillimes() * (rules.maxCreditOutstandingPct() / 100.0))) {
        return false;
      }
      rooms.updateEconomy(member.id(), member.learningPoints(), member.convertiblePoints(),
          member.creditDebtMillimes(), member.creditDrawnMillimes(), member.convertedCapitalMillimes(), true,
          "Capital disponible insuffisant et plafond de crédit atteint. Formez-vous ou remboursez.",
          member.pedagogicalLevel(), member.lastConversionAt());
      return true;
    });
    if (Boolean.TRUE.equals(limited)) {
      emit(room.id(), "TRADING_LIMITED", userId, Map.of("reason", "capital_credit_cap"), now());
    }
  }

  /** The ranking; the row of {@code viewer} (null: nobody) carries {@code me}. */
  private List<Map<String, Object>> leaderboard(RoomRow room, AuthUser viewer) {
    List<Map<String, Object>> rows = new ArrayList<>();
    Instant now = now();
    boolean anyIncomplete = false;
    boolean anyTwrMissing = false;
    Map<UUID, com.pif.api.trading.RiskAdjusted.Score> scores = new java.util.HashMap<>();
    Map<Map<String, Object>, com.pif.api.trading.RiskAdjusted.Score> scoreOfRow = new java.util.IdentityHashMap<>();
    for (MemberRow m : rooms.activeMembers(room.id())) {
      if (m.portfolioId() == null) continue;
      // An absent member's resting orders are matched up to the room's clock before he is valued (a team portfolio
      // once); the same pass reads the Sharpe ratio the room is ranked on.
      if (!scores.containsKey(m.portfolioId())) scores.put(m.portfolioId(), catchUp(room, m.portfolioId()));
      com.pif.api.trading.RiskAdjusted.Score risk = scores.get(m.portfolioId());
      Snapshot snap = valuation.value(room, m, now);
      if (!snap.valuationComplete()) anyIncomplete = true;
      if (!snap.twrCalculable()) anyTwrMissing = true;
      // the measured maximum drawdown of the session returns; the old proxy (current loss) only without it
      double drawdownProxy = snap.unrealizedPnl() < 0
          ? Math.abs(snap.unrealizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0
          : 0.0;
      if (snap.realizedPnl() < 0) {
        drawdownProxy = Math.max(drawdownProxy,
            Math.abs(snap.realizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0);
      }
      if (risk != null && risk.maxDrawdownPct() != null) drawdownProxy = risk.maxDrawdownPct();
      int missionsDone = rooms.countMissionRewards(m.id());
      double coop = cooperationScore(room, m);
      // IPG performance uses TWR when calculable; otherwise diagnostic trading return (flagged provisional).
      double perfForIpg = snap.performanceReturnPct();
      Map<String, Object> breakdown = RoomEconomy.ipgBreakdown(
          perfForIpg, drawdownProxy, m.learningPoints(), missionsDone, m.tradingLocked(), coop);
      double ipg = ((Number) breakdown.get("ipg")).doubleValue();
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("displayName", m.displayName());
      if (viewer != null && m.userId().equals(viewer.id())) row.put("me", true);
      row.put("level", m.pedagogicalLevel());
      row.put("learningPoints", m.learningPoints());
      row.put("convertiblePoints", m.convertiblePoints());
      row.put("missionsCompleted", missionsDone);
      row.put("grossEquity", snap.grossEquity());
      row.put("netWorth", snap.netWorth());
      row.put("equity", snap.netWorth());
      row.put("tradingReturnPct", Math.round(snap.tradingReturnPct() * 10.0) / 10.0);
      row.put("timeWeightedReturnPct", snap.timeWeightedReturnPct());
      row.put("twrCalculable", snap.twrCalculable());
      if (snap.twrCalculable()) {
        row.put("financialReturnPct", snap.timeWeightedReturnPct());
        row.put("returnDisplay", snap.timeWeightedReturnPct() + " %");
      } else {
        row.put("financialReturnPct", null);
        row.put("returnDisplay", "rendement non calculable");
        row.put("returnUnavailableReason", snap.returnUnavailableReason());
      }
      row.put("creditDebt", snap.creditDebt());
      row.put("externalCapital", snap.externalCapital());
      row.put("unrealizedPnl", snap.unrealizedPnl());
      row.put("valuationComplete", snap.valuationComplete());
      boolean reliable = snap.valuationComplete() && snap.twrCalculable();
      row.put("ipg", snap.valuationComplete() ? ipg : null);
      row.put("score", snap.valuationComplete() ? ipg : null);
      row.put("ipgBreakdown", snap.valuationComplete() ? breakdown : null);
      row.put("scoreProvisional", !reliable);
      row.put("rankingReliable", reliable);
      row.put("tradingLocked", m.tradingLocked());
      row.put("functionRole", m.functionRole());
      row.put("sharpe", risk == null ? null : risk.sharpe());
      row.put("riskAdjusted", risk == null ? null : risk.toJson());
      scoreOfRow.put(row, risk);
      if (!snap.valuationComplete()) {
        row.put("scoreNote",
            "Bilan non fiable : des cours manquent, ou les devises diffèrent.");
      } else if (!snap.twrCalculable()) {
        row.put("scoreNote",
            "Bilan provisoire : le rendement n'est pas encore calculable.");
      }
      rows.add(row);
    }
    // The room is ranked on the Sharpe ratio (RiskAdjusted): ranked members first, then by Sharpe, then by return. The
    // IPG stays as a teaching summary with its own order (ipgRank), not as the performance ranking.
    List<Map<String, Object>> byIpg = new ArrayList<>(rows);
    byIpg.sort((a, b) -> Double.compare(
        b.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY,
        a.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY));
    for (int i = 0; i < byIpg.size(); i++) byIpg.get(i).put("ipgRank", i + 1);
    rows.sort((a, b) -> {
      int c = com.pif.api.trading.RiskAdjusted.compare(scoreOfRow.get(a), scoreOfRow.get(b));
      if (c != 0) return c;
      return Double.compare(b.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY,
          a.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY);
    });
    int rank = 1;
    for (Map<String, Object> r : rows) {
      com.pif.api.trading.RiskAdjusted.Score s = scoreOfRow.get(r);
      r.put("rank", s != null && s.ranked() ? rank++ : null);
      if (s == null || !s.ranked()) {
        r.put("rankNote", s == null ? "Ratio de Sharpe indisponible." : s.reason());
      }
    }
    // Secondary pure financial ranking — only when every ranked member has a calculable TWR.
    if (!anyTwrMissing) {
      List<Map<String, Object>> byFinance = new ArrayList<>(rows);
      byFinance.sort((a, b) -> Double.compare(
          b.get("financialReturnPct") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY,
          a.get("financialReturnPct") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY));
      int finRank = 1;
      // on the rows themselves: two players may bear the same name
      for (Map<String, Object> r : byFinance) r.put("financialRank", finRank++);
    } else {
      for (Map<String, Object> r : rows) {
        r.put("financialRank", null);
        r.put("financialRankingBlocked", true);
        r.putIfAbsent("financialRankingNote",
            "Classement financier non publié : rendement non calculable pour au moins un participant.");
      }
    }
    if (anyIncomplete) {
      for (Map<String, Object> r : rows) {
        r.putIfAbsent("rankingDisclaimer",
            "Classement partiellement provisoire : certains cours manquent à l'horloge de simulation.");
      }
    }
    return rows;
  }

  private double cooperationScore(RoomRow room, MemberRow m) {
    Rules rules = rulesOf(room);
    if (!rules.teamEnabled()) {
      // Solo: proxy from discipline + having claimed at least one reward with rationale path.
      int rewards = rooms.countMissionRewards(m.id());
      return clamp(55 + rewards * 8.0 + (m.learningPoints() > 0 ? 10 : 0), 0, 100);
    }
    try {
      Integer votes = jdbc.sql("""
          SELECT COUNT(*)::int FROM market_room_decision_votes v
          JOIN market_room_decisions d ON d.id = v.decision_id
          WHERE v.member_id = ? AND d.room_id = ?
          """).params(m.id(), room.id()).query(Integer.class).single();
      Integer proposed = jdbc.sql("""
          SELECT COUNT(*)::int FROM market_room_decisions WHERE proposer_member_id = ? AND room_id = ?
          """).params(m.id(), room.id()).query(Integer.class).single();
      return clamp(40 + (votes == null ? 0 : votes) * 12.0 + (proposed == null ? 0 : proposed) * 10.0, 0, 100);
    } catch (Exception e) {
      return 60;
    }
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  /**
   * Matches a member's resting orders up to the room's clock and returns his risk-adjusted standing; a failure leaves
   * the stored state, valued as before, and no Sharpe ratio (the member is listed unranked).
   */
  private com.pif.api.trading.RiskAdjusted.Score catchUp(RoomRow room, UUID portfolioId) {
    try {
      return withRoomClock(room, portfolioId, () -> portfolios.catchUpRoomPortfolio(portfolioId));
    } catch (RuntimeException e) {
      log.warn("Room {}: resting orders of portfolio {} not caught up ({})", room.id(), portfolioId, e.toString());
      return null;
    }
  }

  private <T> T withRoomClock(RoomRow room, UUID portfolioId, java.util.function.Supplier<T> action) {
    try {
      Instant roomNow = roomClock.at(room, rulesOf(room).simEndDate(), now());
      if (roomNow != null) RoomQuoteContext.setNow(roomNow);
      if (room.simClockDate() != null && !"FICTIONAL".equalsIgnoreCase(room.marketScope())) {
        RoomQuoteContext.setAsOf(room.simClockDate());
      }
      RoomQuoteContext.setShocks(RoomShock.footprints(rulesOf(room).arenaState(), portfolioId));
      RoomQuoteContext.setPortfolio(portfolioId);
      RoomQuoteContext.setLive(DIRECT.equalsIgnoreCase(rulesOf(room).roomKind()));
      return action.get();
    } finally {
      RoomQuoteContext.clear();
    }
  }

  /** The currency of a room's portfolios: dollars in a « Direct » room (American shares), dinars elsewhere. */
  private static String currencyOf(Rules rules) {
    return DIRECT.equalsIgnoreCase(rules.roomKind()) ? "USD" : "TND";
  }

  private UUID createRoomPortfolio(UUID userId, String code, long capitalMillimes, Instant now, String currency) {
    UUID portfolioId = Db.newId();
    String name = "Salle " + code;
    try {
      trading.insertPortfolio(portfolioId, userId, name, capitalMillimes,
          TradingRules.DEFAULT_MAX_POSITION_WEIGHT_PCT, currency, "CTO", now);
    } catch (DuplicateKeyException e) {
      name = "Salle " + code + " · " + now.toEpochMilli();
      trading.insertPortfolio(portfolioId, userId, name, capitalMillimes,
          TradingRules.DEFAULT_MAX_POSITION_WEIGHT_PCT, currency, "CTO", now);
    }
    trading.insertCashEntry(portfolioId, 1, "DEPOSIT", capitalMillimes, null,
        "Capital fictif de salle", now);
    trading.insertSnapshot(new TradingRepository.NewSnapshot(portfolioId, "OPENING", 0, 0, 0, capitalMillimes,
        capitalMillimes, now));
    return portfolioId;
  }

  private int portfolioVersion(UUID portfolioId) {
    return trading.portfolio(portfolioId).version();
  }

  private record VerifiedLearning(int pmf, double score, double max, String difficulty) {}

  /**
   * Server-side verification of pedagogical results. Never trusts Angular for the PMF amount.
   * COMPETITION rooms only accept MISSION/QUIZ with a verified assessment (common-path fairness).
   */
  private VerifiedLearning verifyLearningReward(UUID userId, String sourceKind, String sourceRef, String mode) {
    boolean competition = "COMPETITION".equalsIgnoreCase(mode);
    return switch (sourceKind) {
      case "MISSION" -> {
        AssessmentScore a = loadBestAssessment(userId, sourceRef);
        if (a == null || !a.passed()) {
          throw new ApiException(HttpStatus.CONFLICT, "PROGRESS_NOT_VERIFIED",
              "Réussissez d'abord cette mission : ses points se demandent ensuite ici.");
        }
        double diff = RoomEconomy.difficultyCoefficient(a.levelHint());
        int pmf = RoomEconomy.computePmf(a.total(), 100.0, diff);
        // Floor so a thin pass still awards something pedagogical.
        pmf = Math.max(pmf, 25);
        yield new VerifiedLearning(pmf, a.total(), 100.0, a.levelHint());
      }
      case "RISK_PRACTICE" -> {
        if (competition) {
          throw new ApiException(HttpStatus.FORBIDDEN, "COMPETITION_COMMON_QUIZ_ONLY",
              "En compétition, seules les missions réussies donnent des points.");
        }
        yield new VerifiedLearning(30, 60, 100, "BEGINNER");
      }
      default -> throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Type de récompense invalide.");
    };
  }

  private record AssessmentScore(double total, boolean passed, String levelHint) {}

  private AssessmentScore loadBestAssessment(UUID userId, String slug) {
    try {
      return jdbc.sql("""
          SELECT a.total, a.passed, s.mission_slug
          FROM learning_assessments a
          JOIN learning_sessions s ON s.id = a.session_id
          WHERE s.user_id = ? AND s.mission_slug = ?
          ORDER BY a.total DESC NULLS LAST, a.created_at DESC
          LIMIT 1
          """)
          .params(userId, slug)
          .query((rs, n) -> new AssessmentScore(
              rs.getDouble("total"),
              rs.getBoolean("passed"),
              levelHintFromSlug(rs.getString("mission_slug"))))
          .optional()
          .orElse(null);
    } catch (Exception e) {
      return null;
    }
  }

  /** The missions this member has passed and not yet turned into points in the room. */
  private List<Map<String, Object>> claimableMissions(MemberRow member) {
    List<String> done = rooms.rewardedMissions(member.id());
    return jdbc.sql("""
        SELECT DISTINCT s.mission_slug FROM learning_assessments a
        JOIN learning_sessions s ON s.id = a.session_id
        WHERE s.user_id = ? AND a.passed ORDER BY 1
        """).param(member.userId()).query(String.class).list().stream().filter(slug -> !done.contains(slug))
        .map(slug -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("slug", slug);
          m.put("title", com.pif.api.learning.LearningFr.missionTitle(slug, slug));
          return m;
        }).toList();
  }

  private static String levelHintFromSlug(String slug) {
    if (slug == null) return "BEGINNER";
    // Rough mapping aligned with MarketQuest tiers.
    if (slug.contains("crash") || slug.contains("liquidity") || slug.contains("overconfident")) {
      return "ADVANCED";
    }
    if (slug.contains("shock") || slug.contains("sector") || slug.contains("diversif")
        || slug.contains("interest") || slug.contains("breaking")) {
      return "INTERMEDIATE";
    }
    return "BEGINNER";
  }

  private boolean missionCompleted(UUID userId, String slug) {
    AssessmentScore a = loadBestAssessment(userId, slug);
    return a != null && a.passed();
  }

  private void emit(UUID roomId, String type, UUID actor, Map<String, Object> payload, Instant now) {
    long seq = rooms.nextEventSeq(roomId);
    rooms.insertEvent(roomId, seq, type, actor, writeJson(payload), now);
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("seq", seq);
    event.put("type", type);
    event.put("actorUserId", actor == null ? null : actor.toString());
    event.put("payload", payload);
    event.put("at", now.toString());
    hub.publish(roomId, type, event);
  }

  private Map<String, Object> roomDetail(RoomRow room, MemberRow me, AuthUser user) {
    Rules rules = rulesOf(room);
    Map<String, Object> m = roomSummary(room);
    Map<String, Object> publicRules = new LinkedHashMap<>(rules.toJson());
    // The seed replays the whole draw (shocks, scenario) and the engine's state dates what is to come (next shock,
    // suspensions already computed): nobody receives them, the host plays too.
    publicRules.remove("sessionSalt");
    if (publicRules.get("arenaState") instanceof Map<?, ?> st) {
      Map<String, Object> seen = moderates(room, user) ? castMap(st) : arenaStateFor(user, castMap(st));
      publicRules.put("arenaState", Map.of("shocks", seen.getOrDefault("shocks", List.of())));
    }
    if (!episodeOver(room, rules) && "ARCHIVE".equalsIgnoreCase(rules.roomKind())) {
      publicRules.remove("simEndDate");
      if (surprise(room, rules)) publicRules.remove("crisisEpisodeId");
    }
    if ("FORECAST".equalsIgnoreCase(rules.roomKind()) && rules.forecastScenario() != null) {
      Map<String, Object> visible = forecastVisible(room, rules);
      publicRules.put("forecastScenario", visible);
      m.put("forecast", visible);
    }
    m.put("rules", publicRules);
    m.put("members", rooms.activeMembers(room.id()).stream().map(this::memberPublic).toList());
    m.put("leaderboard", leaderboard(room, user));
    m.put("scoreExplanation", RoomEconomy.scoreExplanation());
    m.put("you", me == null ? null : memberPrivate(me, room));
    m.put("isHost", room.hostUserId().equals(user.id()));
    m.put("canModerate", me != null && List.of("HOST", "FACILITATOR").contains(me.role()));
    if (me != null && List.of("HOST", "FACILITATOR").contains(me.role())) m.put("gameMaster", gameMasterOptions(room));
    m.put("teamEnabled", rules.teamEnabled());
    m.put("decisions", rules.teamEnabled()
        ? rooms.decisionsForRoom(room.id()).stream().map(this::decisionJson).toList()
        : List.of());
    rooms.teamByRoom(room.id()).ifPresent(t -> m.put("team", Map.of(
        "id", t.id().toString(),
        "name", t.name(),
        "portfolioId", t.portfolioId().toString())));
    m.put("market", marketSnapshot(user, room.id()));
    if ("ARCHIVE".equalsIgnoreCase(rules.roomKind())) {
      m.put("archive", archiveView(user, room.id()));
    }
    m.put("voice", Map.of(
        "available", false,
        "reason",
        "Communication vocale de salle non déployée (pas d'infrastructure WebRTC/SFU dans ce stack). "
            + "Le chat texte est opérationnel. Micro désactivé par défaut."));
    m.put("recoveryHints", List.of(
        "Réussissez une mission, puis demandez ses points dans la salle.",
        "Convertir des points ne les efface pas de votre total : 1 point = " + rules.pointsToCapitalRate() + " DT.",
        "Remboursez votre dette fictive pour retrouver du crédit.",
        "En comité : proposez, votez, puis exécutez."));
    return m;
  }

  private Map<String, Object> roomSummary(RoomRow room) {
    Rules rules = rulesOf(room);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", room.id().toString());
    m.put("code", room.code());
    m.put("title", room.title());
    m.put("description", room.description());
    m.put("visibility", room.visibility());
    m.put("mode", room.mode());
    m.put("status", room.status());
    m.put("marketScope", room.marketScope());
    m.put("crisisEpisodeId", surprise(room, rules) ? null : room.crisisEpisodeId());
    m.put("teamEnabled", rules.teamEnabled());
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    m.put("roomKind", rules.roomKind());
    m.put("archiveMode", rules.archiveMode());
    if (room.clockAnchor() != null) {
      m.put("sessionMinutes", room.sessionMinutes() == null ? RoomClock.DESK_SESSION_MINUTES : room.sessionMinutes());
    }
    m.put("agentEnabled", rules.agentEnabled());
    m.put("participantCount", rooms.activeMemberCount(room.id()));
    m.put("maxParticipants", room.maxParticipants());
    m.put("eventSeq", room.eventSeq());
    m.put("createdAt", room.createdAt().toString());
    return m;
  }

  private Map<String, Object> memberPublic(MemberRow m) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("displayName", m.displayName());
    row.put("role", m.role());
    row.put("functionRole", m.functionRole());
    row.put("level", m.pedagogicalLevel());
    row.put("learningPoints", m.learningPoints());
    row.put("convertiblePoints", m.convertiblePoints());
    row.put("pmf", m.learningPoints());
    row.put("tradingLocked", m.tradingLocked());
    row.put("joinedAt", m.joinedAt().toString());
    return row;
  }

  private Map<String, Object> memberPrivate(MemberRow m, RoomRow room) {
    Map<String, Object> row = memberPublic(m);
    row.put("memberId", m.id().toString());
    row.put("portfolioId", m.portfolioId() == null ? null : m.portfolioId().toString());
    row.put("teamId", m.teamId() == null ? null : m.teamId().toString());
    row.put("creditDebt", Money.fromAmount(m.creditDebtMillimes()));
    row.put("creditDrawn", Money.fromAmount(m.creditDrawnMillimes()));
    row.put("convertedCapital", Money.fromAmount(m.convertedCapitalMillimes()));
    row.put("lockReason", m.lockReason());
    row.put("claimableMissions", claimableMissions(m));
    Rules rules = rulesOf(room);
    row.put("dtPerPmf", rules.pointsToCapitalRate());
    row.put("maxConversionCapital", rules.maxConversionCapital());
    row.put("convertibleCapitalEstimate",
        Money.fromAmount(RoomEconomy.conversionCapitalMillimes(rules, m.convertiblePoints())));
    if (m.portfolioId() != null) {
      Snapshot snap = valuation.value(room, m, now());
      row.put("netWorth", snap.netWorth());
      row.put("grossEquity", snap.grossEquity());
      row.put("tradingReturnPct", snap.tradingReturnPct());
      row.put("timeWeightedReturnPct", snap.timeWeightedReturnPct());
      row.put("twrCalculable", snap.twrCalculable());
      if (!snap.twrCalculable()) {
        row.put("returnDisplay", "rendement non calculable");
        row.put("returnUnavailableReason", snap.returnUnavailableReason());
      }
      row.put("valuationComplete", snap.valuationComplete());
      int missionsDone = rooms.countMissionRewards(m.id());
      double coop = cooperationScore(room, m);
      // same measures as the ranking: Sharpe ratio, and the measured maximum drawdown in the IPG
      com.pif.api.trading.RiskAdjusted.Score risk = catchUp(room, m.portfolioId());
      double dd = snap.unrealizedPnl() < 0
          ? Math.abs(snap.unrealizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0 : 0.0;
      if (risk != null && risk.maxDrawdownPct() != null) dd = risk.maxDrawdownPct();
      Map<String, Object> breakdown = RoomEconomy.ipgBreakdown(
          snap.performanceReturnPct(), dd, m.learningPoints(), missionsDone, m.tradingLocked(), coop);
      row.put("ipg", snap.valuationComplete() ? breakdown.get("ipg") : null);
      row.put("ipgBreakdown", snap.valuationComplete() ? breakdown : null);
      row.put("sharpe", risk == null ? null : risk.sharpe());
      row.put("riskAdjusted", risk == null ? null : risk.toJson());
    }
    return row;
  }

  private Map<String, Object> onboardingCopy() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("steps", List.of(
        "Choisissez une porte : Archive, Arena, Forecast ou Direct.",
        "Recevez un capital fictif — ce n'est pas de l'argent réel.",
        "Archive : une crise passée. Arena : contre d'autres joueurs. Forecast : seul, sur votre point faible. Direct : les États-Unis au cours réel.",
        "Gagnez des points en réussissant des missions.",
        "Demandez un crédit virtuel seulement si les règles le permettent."));
    m.put("threeBalances", List.of(
        Map.of("id", "capital", "label", "Capital fictif", "hint", "Pour trader dans la simulation"),
        Map.of("id", "points", "label", "Points d'apprentissage", "hint", "Récompensent l'apprentissage, pas la spéculation"),
        Map.of("id", "credit", "label", "Crédit virtuel", "hint", "Emprunt fictif = dette, jamais un gain")));
    return m;
  }

  private List<Map<String, Object>> doorsCatalog() {
    List<Map<String, Object>> doors = new ArrayList<>();
    doors.add(Map.of(
        "id", "ARCHIVE",
        "title", "Archive",
        "subtitle", "Revivre une crise passée",
        "promise", "Revivez une crise sur les vraies séances tunisiennes, ou tirez-en une au hasard.",
        "durationHint", "Séances tunisiennes réelles · mêmes règles que le bureau",
        "accent", "archive"));
    doors.add(Map.of(
        "id", "ARENA",
        "title", "Arena",
        "subtitle", "Multijoueur sous chocs mesurés",
        "promise", "Affrontez d'autres joueurs sur de vraies séances tunisiennes, entre chocs, rumeurs et fausses nouvelles.",
        "durationHint", "Séances tunisiennes réelles · chocs à la fréquence mesurée",
        "accent", "arena"));
    doors.add(Map.of(
        "id", "FORECAST",
        "title", "Forecast",
        "subtitle", "Scénario sur votre point faible",
        "promise", "De vraies séances tunisiennes et un phénomène mesuré, choisi selon votre profil : différent à chaque partie.",
        "durationHint", "Entraînement solo · séances tunisiennes réelles",
        "accent", "forecast"));
    doors.add(Map.of(
        "id", DIRECT,
        "title", "Direct",
        "subtitle", "Les États-Unis en temps réel",
        "promise", "Négociez 30 grandes valeurs américaines et SPY au cours réel du moment, en dollars, contre d'autres "
            + "joueurs. Vos ordres ne déplacent pas le vrai marché.",
        "durationHint", "Séance américaine : 15 h 30 à 22 h en Tunisie (14 h 30 à 21 h l'été américain) · rejeu américain hors séance",
        "accent", "direct"));
    return doors;
  }

  private Rules applyRoomKindPresets(AuthUser user, String roomKind, Rules base, Map<String, Object> body) {
    String salt = text(body.get("sessionSalt"), UUID.randomUUID().toString().replace("-", "").substring(0, 12));
    if (roomKind == null) {
      return base.withOverrides(base.marketScope(), base.crisisEpisodeId(), base.simStartDate(), base.simEndDate(),
          null, null, base.agentEnabled(), base.sessionSalt() == null ? salt : base.sessionSalt(),
          base.forecastScenario());
    }
    return switch (roomKind) {
      case "ARCHIVE" -> {
        String archiveMode = text(body.get("archiveMode"),
            text(base.archiveMode(), "EPISODE")).toUpperCase(Locale.ROOT);
        String episode;
        if ("RANDOM".equals(archiveMode)) {
          episode = CrisisTimelineCatalog.randomEpisodeId(null, salt);
        } else if ("EPISODE".equals(archiveMode) || archiveMode.isBlank()) {
          episode = CrisisTimelineCatalog.normalizeId(text(body.get("crisisEpisodeId"), base.crisisEpisodeId()));
          if (episode == null || CrisisTimelineCatalog.get(episode) == null) {
            episode = CrisisTimelineCatalog.DEFAULT_EPISODE;
          }
          archiveMode = "EPISODE";
        } else if (archiveMode.startsWith("EPISODE:") || CrisisTimelineCatalog.get(archiveMode) != null) {
          episode = CrisisTimelineCatalog.normalizeId(
              archiveMode.startsWith("EPISODE:") ? archiveMode.substring(8) : archiveMode);
          archiveMode = "EPISODE";
        } else {
          episode = CrisisTimelineCatalog.normalizeId(text(body.get("crisisEpisodeId"), base.crisisEpisodeId()));
          if (episode == null || CrisisTimelineCatalog.get(episode) == null) {
            episode = CrisisTimelineCatalog.DEFAULT_EPISODE;
          }
          archiveMode = "EPISODE";
        }
        if (CrisisTimelineCatalog.get(episode) == null) episode = CrisisTimelineCatalog.DEFAULT_EPISODE;
        CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episode);
        String start = pack.start();
        String end = pack.end();
        yield base.withOverrides("HISTORICAL", episode, start, end, "ARCHIVE", archiveMode, false, salt, null);
      }
      case "ARENA" -> {
        // Real BVMT sessions from a session drawn with the room's seed; shocks at the measured frequency.
        var start = roomClock.arenaStart(salt);
        var end = roomClock.lastSession();
        yield start.isPresent() && end.isPresent()
            ? base.withOverrides("HISTORICAL", null, start.get().toString(), end.get().toString(), "ARENA", null, true,
                salt, null)
            : base.withOverrides("FICTIONAL", null, null, null, "ARENA", null, true, salt, null);
      }
      case "FORECAST" -> {
        List<Mastery.CompetencyMastery> mastery = List.of();
        try {
          mastery = Mastery.computeMastery(learningRepo.observations(user.id()));
        } catch (Exception ignored) {
          // learning tables may be absent in some envs
        }
        Map<String, Object> scenario = ForecastScenarioBuilder.build(user.id(), mastery, salt, forecastModelPort);
        // Real BVMT sessions: a start drawn with the room's seed (in a calm stretch for a quiet scenario), long
        // enough for the scenario; the phenomenon is dated on the room's clock.
        int horizon = horizonOf(scenario);
        var start = roomClock.forecastStart(salt, horizon, Boolean.TRUE.equals(scenario.get("calm")));
        var open = start.flatMap(roomClock::opening);
        if (open.isEmpty()) {
          yield base.withOverrides("FICTIONAL", null, null, null, "FORECAST", null, false, salt, scenario)
              .withAgentTick(1);
        }
        scenario = withMandate(ForecastScenarioBuilder.anchored(scenario, open.get()), open.get(), salt);
        String end = roomClock.sessionsAfter(start.get(), horizon - 1).toString();
        yield base.withOverrides("HISTORICAL", null, start.get().toString(), end, "FORECAST", null, false, salt,
            scenario);
      }
      case DIRECT -> base.withOverrides("US", null, null, null, DIRECT, null, false, salt, null);
      default -> base;
    };
  }

  /**
   * The mandate of an execution scenario: a share quoted by fixing on the first session (the BVMT's own class of
   * illiquid shares; any quoted share if none), drawn with the room's seed, and V shares to buy, V its mean daily
   * volume over the 21 sessions before.
   */
  @SuppressWarnings("unchecked")
  private Map<String, Object> withMandate(Map<String, Object> scenario, Instant open, String salt) {
    if (!(scenario.get("script") instanceof Map<?, ?> raw) || !"MANDATE".equals(raw.get("kind"))) return scenario;
    Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> fixing = new java.util.TreeMap<>();
    Map<String, com.pif.api.trading.TradingRepository.InstrumentRow> quoted = new java.util.TreeMap<>();
    for (var i : trading.instruments()) {
      if (i.fictional() || !roomClock.quoted(i.providerSymbol(), open)) continue;
      quoted.merge(i.providerSymbol(), i, (a, b) -> a.symbol().equals(a.providerSymbol()) ? b : a);
      if (!roomClock.continuous(i.providerSymbol(), open)) {
        fixing.merge(i.providerSymbol(), i, (a, b) -> a.symbol().equals(a.providerSymbol()) ? b : a);
      }
    }
    var pool = new ArrayList<>((fixing.isEmpty() ? quoted : fixing).values());
    if (pool.isEmpty()) return scenario;
    var share = pool.get(new java.util.SplittableRandom(("mandate:" + salt).hashCode()).nextInt(pool.size()));
    long quantity = Math.max(1, Math.round(roomClock.meanVolume(share.providerSymbol(), open)));
    String name = share.name() == null || share.name().isBlank() ? share.symbol() : share.name();
    Map<String, Object> out = new LinkedHashMap<>(scenario);
    Map<String, Object> script = new LinkedHashMap<>((Map<String, Object>) raw);
    script.put("symbol", share.symbol());
    script.put("share", share.providerSymbol());
    script.put("quantity", quantity);
    out.put("script", script);
    out.put("symbols", List.of(share.symbol()));
    List<Map<String, Object>> events = new ArrayList<>();
    for (Object o : (List<Object>) scenario.getOrDefault("events", List.of())) {
      Map<String, Object> e = new LinkedHashMap<>((Map<String, Object>) o);
      if ("MANDATE".equals(e.get("type"))) {
        e.put("body", "Un client vous confie l'achat de " + quantity + " actions " + name + " (" + share.symbol()
            + "), à exécuter avant la fin de la séance " + ForecastScenarioBuilder.MANDATE_SESSIONS + ". C'est le "
            + "volume moyen d'une séance de ce titre (21 dernières séances)"
            + (fixing.isEmpty() ? "." : " ; il cote au fixing, la catégorie des titres peu liquides."));
        e.put("symbol", share.symbol());
        e.put("quantity", quantity);
      }
      events.add(e);
    }
    out.put("events", events);
    return out;
  }

  private static String defaultTitle(String roomKind) {
    if (DIRECT.equals(roomKind)) return "Direct — États-Unis en temps réel";
    if ("ARCHIVE".equals(roomKind)) return "Archive — crise historique";
    if ("ARENA".equals(roomKind)) return "Arena — duel sous perturbations";
    if ("FORECAST".equals(roomKind)) return "Forecast — entraînement";
    return "Salle de marché";
  }

  private static String defaultDescription(String roomKind) {
    if (DIRECT.equals(roomKind)) {
      return "30 grandes valeurs américaines et SPY au cours réel (dernière transaction), en dollars.";
    }
    if ("ARCHIVE".equals(roomKind)) return "Simulation historique pédagogique (données passées, pas un live).";
    if ("ARENA".equals(roomKind)) return "Compétition sur séances tunisiennes réelles, avec chocs et rumeurs à la fréquence mesurée.";
    if ("FORECAST".equals(roomKind)) {
      return "Entraînement solo sur séances tunisiennes réelles : un phénomène mesuré, visé sur votre compétence la plus faible.";
    }
    return "Simulation collaborative fictive.";
  }

  private static String defaultMode(String roomKind) {
    if ("ARENA".equals(roomKind) || DIRECT.equals(roomKind)) return "COMPETITION";
    if ("FORECAST".equals(roomKind)) return "PRACTICE";
    return "LEARNING";
  }

  private void injectArenaPerturbation(UUID roomId, Map<String, Object> perturbation, UUID actorId) {
    Instant now = now();
    String type = switch (String.valueOf(perturbation.getOrDefault("type", "RUMOR"))) {
      case "FAKE_NEWS" -> "ARENA_FAKE_NEWS";
      case "SHOCK" -> "ARENA_SHOCK";
      case "CIRCUIT_HINT" -> "ARENA_CIRCUIT";
      case "QUIET" -> "ARENA_QUIET";
      default -> "ARENA_RUMOR";
    };
    emit(roomId, type, actorId, perturbation, now);
  }

  private void emitHistoricalBriefIfAny(UUID roomId, String episodeId, String isoDate, UUID actorId) {
    CrisisTimelineCatalog.Brief brief = CrisisTimelineCatalog.briefExactlyOn(episodeId, isoDate);
    if (brief == null || !brief.isNews()) return;
    Map<String, Object> payload = new LinkedHashMap<>(brief.dayJson());
    payload.put("fiction", false);
    payload.put("disclaimer", "Événement passé, daté et sourcé : ce n'est pas une information du jour.");
    emit(roomId, "HISTORICAL_BRIEF", actorId, payload, now());
  }

  private static String forecastCoaching(boolean chasedNews, boolean sizedOk, Map<String, Object> scenario) {
    StringBuilder sb = new StringBuilder();
    if (chasedNews) {
      sb.append("Vous avez suivi la première nouvelle sans la vérifier : elle peut être fausse. ");
    } else {
      sb.append("Vous n'avez pas couru après la première nouvelle. ");
    }
    if (!sizedOk) {
      sb.append("Réduisez la taille de vos positions : le but est de tenir dans le scénario « ")
          .append(scenario.getOrDefault("archetypeLabel", "?"))
          .append(" ». ");
    } else {
      sb.append("La taille de vos positions tenait compte d'une baisse. ");
    }
    sb.append(scenario.getOrDefault("debriefRubricFr", ""));
    return sb.toString().trim();
  }

  private LocalDate crisisStart(String episodeId) {
    String id = CrisisTimelineCatalog.normalizeId(episodeId);
    CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(id);
    if (pack != null) return LocalDate.parse(pack.start());
    try {
      return jdbc.sql("SELECT start_date FROM market_crisis_episodes WHERE id = ?")
          .param(id).query(LocalDate.class).optional().orElse(LocalDate.parse(CrisisTimelineCatalog.get(CrisisTimelineCatalog.DEFAULT_EPISODE).start()));
    } catch (Exception e) {
      return LocalDate.parse(CrisisTimelineCatalog.get(CrisisTimelineCatalog.DEFAULT_EPISODE).start());
    }
  }

  @SuppressWarnings("unchecked")
  private Rules rulesOf(RoomRow room) {
    try {
      Map<String, Object> raw = new com.fasterxml.jackson.databind.ObjectMapper()
          .readValue(room.rulesJson(), Map.class);
      return Rules.fromJson(raw);
    } catch (Exception e) {
      return Rules.defaults();
    }
  }

  private RoomRow requireRoom(UUID id) {
    return live(rooms.room(id).orElseThrow(() ->
        new ApiException(HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "Salle introuvable.")));
  }

  /** A room replaying BVMT sessions shows the session its clock has reached now. */
  private RoomRow live(RoomRow room) {
    if (room.clockAnchor() == null) return room;
    Instant at = roomClock.at(room, rulesOf(room).simEndDate(), now());
    LocalDate date = roomClock.sessionDate(at);
    return date == null ? room : room.withSimClockDate(date);
  }

  /** Starts a BVMT room clock the first time the room starts (it then never stops: the market keeps its pace). */
  private void startClock(RoomRow room, Instant now) {
    if (room.clockAnchor() != null && room.clockAnchoredAt() == null) {
      rooms.anchorClock(room.id(), room.clockAnchor(), now, roomClock.sessionDate(room.clockAnchor()), now);
    }
  }

  /**
   * Moves the room clock to the opening of the first session on or after {@code target}, forward only (an executed
   * order cannot be undone). Returns the session date reached.
   */
  private LocalDate jumpClock(RoomRow room, Rules rules, LocalDate target, Instant now) {
    if (room.clockAnchor() == null) {
      rooms.advanceClock(room.id(), target, now);
      return target;
    }
    Instant current = roomClock.at(room, rules.simEndDate(), now);
    Instant opening = roomClock.opening(target).orElse(null);
    if (opening == null || !opening.isAfter(current)) {
      throw new ApiException(HttpStatus.CONFLICT, "CLOCK_ALREADY_PAST",
          "La séance du " + target + " est déjà commencée ou passée : le temps de la salle ne recule pas.");
    }
    LocalDate date = roomClock.sessionDate(opening);
    rooms.anchorClock(room.id(), opening, room.clockAnchoredAt() == null ? null : now, date, now);
    return date;
  }

  private MemberRow requireMember(UUID roomId, UUID userId) {
    return rooms.activeMember(roomId, userId).orElseThrow(() ->
        new ApiException(HttpStatus.FORBIDDEN, "NOT_A_MEMBER", "Rejoignez la salle pour continuer."));
  }

  private MemberRow requireTradingMember(UUID roomId, AuthUser user) {
    MemberRow m = requireMember(roomId, user.id());
    if (m.portfolioId() == null || "SPECTATOR".equals(m.role())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "SPECTATOR_ONLY",
          "Les spectateurs consultent sans trader.");
    }
    return m;
  }

  private RoomRow requireHostOrFacilitator(UUID roomId, AuthUser user) {
    RoomRow room = requireRoom(roomId);
    MemberRow m = rooms.activeMember(roomId, user.id()).orElse(null);
    if (room.hostUserId().equals(user.id())) return room;
    if (m != null && "FACILITATOR".equals(m.role())) return room;
    throw new ApiException(HttpStatus.FORBIDDEN, "HOST_REQUIRED", "Action réservée à l'hôte ou à l'animateur.");
  }

  private void requireMemberOrPublic(UUID roomId, AuthUser user) {
    RoomRow room = requireRoom(roomId);
    if ("PUBLIC".equals(room.visibility())) return;
    requireMember(roomId, user.id());
  }

  private void requireRoomActive(RoomRow room) {
    if (!"ACTIVE".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_NOT_ACTIVE",
          "La simulation n'est pas active. Attendez le démarrage par l'hôte.");
    }
  }

  private void requireRoomOpen(RoomRow room) {
    if ("ENDED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_ENDED", "Cette salle est terminée.");
    }
  }

  private void assertAvailable() {
    if (!rooms.tablesPresent()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ROOMS_UNAVAILABLE",
          "Le module Salles n'est pas encore migré sur cette base.");
    }
  }

  private String uniqueCode() {
    for (int i = 0; i < 8; i++) {
      StringBuilder sb = new StringBuilder(6);
      for (int c = 0; c < 6; c++) sb.append(CODE_ALPHABET.charAt(RNG.nextInt(CODE_ALPHABET.length())));
      String code = sb.toString();
      if (rooms.roomByCode(code).isEmpty()) return code;
    }
    throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "CODE_GEN_FAILED", "Impossible de générer un code.");
  }

  /** The name other members see: first name and initial, never the e-mail address. */
  private String displayName(AuthUser user) {
    return com.pif.api.privacy.PublicName.of(user.user().firstName(), user.user().lastName());
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  private static String text(Object v, String fallback) {
    return v == null ? fallback : String.valueOf(v).trim();
  }

  private static double num(Object v, double fallback) {
    if (v instanceof Number n) return n.doubleValue();
    if (v instanceof String s) {
      try {
        return Double.parseDouble(s);
      } catch (NumberFormatException e) {
        return fallback;
      }
    }
    return fallback;
  }

  private static String writeJson(Map<String, Object> map) {
    try {
      return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(map);
    } catch (Exception e) {
      return "{}";
    }
  }
}
