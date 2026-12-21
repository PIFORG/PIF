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
  /** Keeps Archive and Forecast on a 20s beat while Arena can tick faster. */
  private final ConcurrentHashMap<UUID, Long> pacedAt = new ConcurrentHashMap<>();

  public MarketRoomsService(MarketRoomsRepository rooms, TradingRepository trading, PortfoliosService portfolios,
      MarketDataWarehouseRepository warehouse, RoomValuation valuation, RoomEventHub hub, JdbcClient jdbc,
      Clock clock, PlatformTransactionManager txManager, LearningRepository learningRepo) {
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
    for (RoomRow r : rooms.listVisible(user.id())) {
      list.add(roomSummary(r));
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
    if (roomKind != null && !List.of("ARCHIVE", "ARENA", "FORECAST").contains(roomKind)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "roomKind invalide (ARCHIVE, ARENA ou FORECAST).");
    }

    String title = text(body.get("title"), defaultTitle(roomKind));
    if (title.length() < 3 || title.length() > 80) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Titre de salle invalide (3–80 caractères).");
    }
    String description = text(body.get("description"), defaultDescription(roomKind));
    String visibility = text(body.get("visibility"), "PUBLIC").toUpperCase(Locale.ROOT);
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
    Rules rules = applyRoomKindPresets(user, roomKind, Rules.fromJson(rulesRaw), body);
    // Mode-calibrated conversion caps (centralised — not scattered constants).
    double modeCap = RoomEconomy.conversionCapForMode(mode);
    if (!rulesRaw.containsKey("maxConversionCapital")) {
      rules = rules.withConversionCap(modeCap);
    }
    boolean teamEnabled = Boolean.TRUE.equals(body.get("teamEnabled"))
        || Boolean.TRUE.equals(rulesRaw.get("teamEnabled"))
        || "CLASSROOM".equals(mode)
        || ("LEARNING".equals(mode) && rules.maxParticipants() > 1 && Boolean.TRUE.equals(body.get("committee")));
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
    Instant inviteExpires = "PRIVATE".equals(visibility) ? now.plus(Duration.ofDays(7)) : null;
    UUID roomId = Db.newId();
    String code = uniqueCode();
    String display = displayName(user);
    final String modeFinal = mode;
    final Rules rulesCommitted = rules;
    RoomRow room = tx.execute(status -> {
      try {
        RoomRow created = rooms.insertRoom(roomId, code, title, description, visibility, modeFinal, user.id(),
            writeJson(rulesCommitted.toJson()), marketScope, rulesCommitted.crisisEpisodeId(), simClock,
            rulesCommitted.maxParticipants(), inviteExpires, now);
        UUID portfolioId = createRoomPortfolio(user.id(), code, rulesCommitted.initialCapitalMillimes(), now);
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
    tx.executeWithoutResult(status -> {
      String role = "SPECTATOR".equalsIgnoreCase(text(body.get("role"), "PLAYER")) ? "SPECTATOR" : "PLAYER";
      UUID portfolioId;
      UUID teamId = null;
      if ("SPECTATOR".equals(role)) {
        portfolioId = null;
      } else if (rules.teamEnabled()) {
        var team = rooms.teamByRoom(room.id()).orElse(null);
        if (team == null) {
          portfolioId = createRoomPortfolio(user.id(), room.code(), rules.initialCapitalMillimes(), now);
          teamId = Db.newId();
          rooms.insertTeam(teamId, room.id(), "Comité d'investissement", portfolioId, now);
        } else {
          portfolioId = team.portfolioId();
          teamId = team.id();
        }
      } else {
        portfolioId = createRoomPortfolio(user.id(), room.code(), rules.initialCapitalMillimes(), now);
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
    if (rules.agentEnabled() || "ARENA".equalsIgnoreCase(rules.roomKind())) {
      RoomRow fresh = requireRoom(room.id());
      Rules live = rulesOf(fresh);
      commitArenaShock(fresh, live, live.agentTickIndex(), null,
          ArenaPerturbationAgent.onJoin(
              live.sessionSalt() == null ? fresh.code() : live.sessionSalt(), displayName(user)),
          user.id(), "MEMBER_JOIN");
    }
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
    emit(roomId, "ROOM_STARTED", user.id(), Map.of("status", "ACTIVE"), now);
    Rules rules = rulesOf(room);
    if ("ARCHIVE".equalsIgnoreCase(rules.roomKind()) && room.simClockDate() != null) {
      emitHistoricalBriefIfAny(roomId, rules.crisisEpisodeId(), room.simClockDate().toString(), user.id());
    }
    if (rules.agentEnabled() || "ARENA".equalsIgnoreCase(rules.roomKind())) {
      tickArenaAgent(user, roomId, false);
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
    List<Map<String, Object>> finalBoard = leaderboard(room);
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
    LocalDate current = room.simClockDate() == null ? LocalDate.now(clock) : room.simClockDate();
    LocalDate next = current.plusDays(1);
    if (rules.simEndDate() != null && next.isAfter(LocalDate.parse(rules.simEndDate()))) {
      throw new ApiException(HttpStatus.CONFLICT, "SIM_END_REACHED",
          "La période historique de la salle est terminée.");
    }
    Instant now = now();
    rooms.advanceClock(roomId, next, now);
    Map<String, Object> clockPayload = new LinkedHashMap<>();
    clockPayload.put("simClockDate", next.toString());
    clockPayload.put("label", "Simulation sur données historiques");
    CrisisTimelineCatalog.Phase phase = CrisisTimelineCatalog.phaseForDate(rules.crisisEpisodeId(), next.toString());
    if (phase != null) clockPayload.put("phase", phase.toJson());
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
    m.put("crisisEpisodeId", episodeId);
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    if (pack != null) {
      m.put("episode", pack.toJson());
      String clock = room.simClockDate() == null ? pack.start() : room.simClockDate().toString();
      CrisisTimelineCatalog.Phase phase = CrisisTimelineCatalog.phaseForDate(episodeId, clock);
      m.put("currentPhase", phase == null ? null : phase.toJson());
      m.put("briefsRevealed", CrisisTimelineCatalog.briefsOnOrBefore(episodeId, clock).stream()
          .map(CrisisTimelineCatalog.Brief::toJson).toList());
    } else {
      m.put("episode", null);
      m.put("currentPhase", null);
      m.put("briefsRevealed", List.of());
    }
    m.put("honestLabel", "Simulation sur données historiques — pas un marché en direct.");
    return m;
  }

  public Map<String, Object> archiveReplay(AuthUser user, UUID roomId, String symbol) {
    requireMemberOrPublic(roomId, user);
    RoomRow room = requireRoom(roomId);
    Rules rules = rulesOf(room);
    String episodeId = CrisisTimelineCatalog.normalizeId(
        rules.crisisEpisodeId() != null ? rules.crisisEpisodeId() : "COVID_2020");
    CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episodeId);
    if (pack == null) pack = CrisisTimelineCatalog.get("COVID_2020");
    LocalDate from = LocalDate.parse(pack.start());
    LocalDate clock = room.simClockDate() == null ? from : room.simClockDate();
    LocalDate end = LocalDate.parse(pack.end());
    LocalDate to = clock.isAfter(end) ? end : clock;
    String requested = symbol == null || symbol.isBlank() ? null : symbol.trim().toUpperCase(Locale.ROOT);
    List<com.pif.api.market.MarketDataWarehouseRepository.Bar> bars = List.of();
    String resolved = requested == null ? "SPX" : requested;
    if (warehouse.tablesPresent()) {
      List<String> candidates = new ArrayList<>();
      if (requested != null && !requested.startsWith("BV")) candidates.add(requested);
      candidates.addAll(List.of("SPX", "^spx", "SPY", "spy.us", "^gspc"));
      for (String candidate : candidates) {
        var src = warehouse.resolveSourceSymbol(candidate, candidate);
        if (src.isEmpty()) continue;
        var found = warehouse.barsBetween(src.get(), from, to);
        if (found.size() >= 2) {
          bars = found;
          resolved = candidate.startsWith("^") ? "SPX" : candidate.toUpperCase(Locale.ROOT);
          break;
        }
      }
    }
    return ArchiveReplay.build(pack, to, resolved, bars.isEmpty() ? "REFERENCE" : "WAREHOUSE", bars);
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
      if (LocalDate.parse(b.date()).isAfter(current)) {
        next = b;
        break;
      }
    }
    if (next == null) {
      throw new ApiException(HttpStatus.CONFLICT, "NO_NEXT_SHOCK", "Tous les chocs de l’épisode sont déjà révélés.");
    }
    LocalDate target = LocalDate.parse(next.date());
    if (rules.simEndDate() != null && target.isAfter(LocalDate.parse(rules.simEndDate()))) {
      target = LocalDate.parse(rules.simEndDate());
    }
    Instant now = now();
    rooms.advanceClock(roomId, target, now);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("simClockDate", target.toString());
    payload.put("label", "Saut au prochain choc historique");
    payload.put("shock", next.toJson());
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
        rules.crisisEpisodeId() != null ? rules.crisisEpisodeId() : "COVID_2020");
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
      emit(roomId, "ROOM_STARTED", user.id(), Map.of("status", "ACTIVE"), now);
    }
    rooms.advanceClock(roomId, target, now);
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("simClockDate", target.toString());
    payload.put("label", "Saut au creux de l’épisode");
    payload.put("shock", trough.toJson());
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
    Map<String, Object> scenario = rules.forecastScenario();
    int tick = Math.max(1, rules.agentTickIndex());
    boolean unlock = scenario != null && ("ENDED".equals(room.status()) || tick >= horizonOf(scenario));
    m.put("scenario", scenario == null ? null : ForecastScenarioBuilder.visible(scenario, tick, unlock));
    m.put("sessionSalt", rules.sessionSalt());
    m.put("engineNote",
        "Générateur procédural anti-adaptation (profil Learning). Port ML réservé pour plus tard.");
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
        awardLearning(user, roomId, Map.of("sourceKind", "RISK_PRACTICE", "sourceRef",
            "forecast-" + text(scenario.get("sessionSalt"), room.code())));
      } catch (ApiException ignored) {
        // already claimed or tables diverge — debrief still valid
      }
    }
    Map<String, Object> out = detail(user, roomId);
    out.put("debrief", debrief);
    out.put("memberId", member.id().toString());
    return out;
  }

  public Map<String, Object> tickArenaAgent(AuthUser user, UUID roomId) {
    return tickArenaAgent(user, roomId, true);
  }

  private Map<String, Object> tickArenaAgent(AuthUser user, UUID roomId, boolean requireHost) {
    RoomRow room = requireRoom(roomId);
    if (requireHost) requireHostOrFacilitator(roomId, user);
    else requireMemberOrPublic(roomId, user);
    Rules rules = rulesOf(room);
    if (!rules.agentEnabled() && !"ARENA".equalsIgnoreCase(rules.roomKind())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "AGENT_DISABLED",
          "L'agent de perturbation n'est actif que dans les salles Arena.");
    }
    if (!"ACTIVE".equals(room.status()) && requireHost) {
      // allow internal start-hook even right after setActive; external ticks need ACTIVE
    }
    String salt = rules.sessionSalt() == null ? room.code() : rules.sessionSalt();
    int nextTick = rules.agentTickIndex() + 1;
    Map<String, Object> perturbation = ArenaPerturbationAgent.pick(salt, nextTick);
    long delayMs = ArenaPerturbationAgent.nextDelaySeconds(salt, nextTick) * 1000L;
    commitArenaShock(room, rules, nextTick, now().toEpochMilli() + delayMs, perturbation, user.id(), "TICK");
    return Map.of("ok", true, "perturbation", perturbation, "agentTickIndex", nextTick);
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

  private void pulseArena(MarketRoomsRepository.RoomRow room, Rules rules) {
    if (!rules.agentEnabled() && !"ARENA".equalsIgnoreCase(rules.roomKind())) return;
    long nowMs = now().toEpochMilli();
    long due = ArenaBook.nextPulseAt(rules.arenaState());
    if (due > nowMs) return;
    String salt = rules.sessionSalt() == null ? room.code() : rules.sessionSalt();
    int nextTick = rules.agentTickIndex() + 1;
    Map<String, Object> perturbation = ArenaPerturbationAgent.pick(salt, nextTick);
    long delayMs = ArenaPerturbationAgent.nextDelaySeconds(salt, nextTick) * 1000L;
    commitArenaShock(room, rules, nextTick, nowMs + delayMs, perturbation, null, "PULSE");
  }

  private void commitArenaShock(
      RoomRow room, Rules rules, int tick, Long nextPulseAt, Map<String, Object> perturbation, UUID actor, String trigger) {
    perturbation.put("trigger", trigger);
    Map<String, Object> state = ArenaBook.advance(rules.arenaState(), perturbation, nextPulseAt);
    rooms.updateRulesJson(room.id(), writeJson(rules.withArena(tick, state).toJson()), now());
    injectArenaPerturbation(room.id(), perturbation, actor);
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
    CrisisTimelineCatalog.Phase phase = CrisisTimelineCatalog.phaseForDate(episodeId, next.toString());
    if (phase != null) clockPayload.put("phase", phase.toJson());
    emit(room.id(), "CLOCK_ADVANCED", null, clockPayload, now);
    emitHistoricalBriefIfAny(room.id(), episodeId, next.toString(), null);
  }

  private void pulseForecast(MarketRoomsRepository.RoomRow room, Rules rules) {
    if (!pace(room.id(), 20_000)) return;
    Map<String, Object> scenario = rules.forecastScenario();
    if (scenario == null) return;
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
    m.put("events", rooms.eventsSince(roomId, sinceSeq));
    m.put("members", rooms.activeMembers(roomId).stream().map(this::memberPublic).toList());
    m.put("leaderboard", leaderboard(room));
    return m;
  }

  public Map<String, Object> awardLearning(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    if ("ENDED".equals(room.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "ROOM_ENDED", "Salle terminée.");
    }
    String sourceKind = text(body.get("sourceKind"), "").toUpperCase(Locale.ROOT);
    String sourceRef = text(body.get("sourceRef"), "").trim();
    if (!List.of("MISSION", "QUIZ", "CHALLENGE", "RISK_PRACTICE", "TUTORIAL").contains(sourceKind)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Type de récompense invalide.");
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
      if (!rooms.insertReward(roomId, member.id(), sourceKind, sourceRef, points)) {
        return false;
      }
      int newPoints = member.learningPoints() + points;
      int newConvertible = member.convertiblePoints() + points;
      String level = RoomEconomy.levelFromPoints(newPoints);
      boolean unlock = member.tradingLocked() && newPoints >= rulesOf(room).minLearningPointsForCredit();
      rooms.updateEconomy(member.id(), newPoints, newConvertible, member.creditDebtMillimes(),
          member.creditDrawnMillimes(), member.convertedCapitalMillimes(),
          unlock ? false : member.tradingLocked(), unlock ? null : member.lockReason(), level,
          member.lastConversionAt());
      rooms.insertLedger(roomId, member.id(), "LEARNING_REWARD", 0, points, null, null, newPoints,
          "reward:" + sourceKind + ":" + sourceRef,
          "PMF +" + points + " (maîtrise conservée; éligibilité convertible +" + points + ")", now);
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

  public Map<String, Object> convertPoints(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireMember(roomId, user.id());
    RoomRow room = requireRoom(roomId);
    requireRoomOpen(room);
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
          "PMF convertibles insuffisants (maîtrise = " + member.learningPoints()
              + ", éligibles = " + member.convertiblePoints() + ").");
    }
    if (member.lastConversionAt() != null
        && Duration.between(member.lastConversionAt(), now()).toHours() < rules.conversionCooldownHours()) {
      throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CONVERSION_COOLDOWN",
          "Patientez avant une nouvelle conversion de points (anti-exploitation).");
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
        MemberRow fresh = rooms.activeMember(roomId, user.id()).orElseThrow();
        if (points > fresh.convertiblePoints()) {
          throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_POINTS", "Éligibilité convertible concurrente.");
        }
        int remainingConvertible = fresh.convertiblePoints() - points;
        long converted = fresh.convertedCapitalMillimes() + capital;
        // Mastery points stay; only convertible eligibility is consumed.
        portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("DEPOSIT", Money.fromAmount(capital), portfolioVersion(fresh.portfolioId())));
        rooms.updateEconomy(fresh.id(), fresh.learningPoints(), remainingConvertible,
            fresh.creditDebtMillimes(), fresh.creditDrawnMillimes(), converted, false, null,
            fresh.pedagogicalLevel(), now);
        rooms.insertLedger(roomId, fresh.id(), "POINT_CONVERSION", capital, -points,
            null, null, fresh.learningPoints(), idem,
            "Conversion PMF → capital fictif (1 PMF = " + rules.pointsToCapitalRate()
                + " DT ; maîtrise conservée)", now);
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
        MemberRow fresh = rooms.activeMember(roomId, user.id()).orElseThrow();
        long debt = fresh.creditDebtMillimes() + ask;
        long drawn = fresh.creditDrawnMillimes() + ask;
        portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("DEPOSIT", Money.fromAmount(ask), portfolioVersion(fresh.portfolioId())));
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
        MemberRow fresh = rooms.activeMember(roomId, user.id()).orElseThrow();
        portfolios.cashFlow(user, fresh.portfolioId(),
            new TradingDtos.CashFlow("WITHDRAWAL", Money.fromAmount(repay), portfolioVersion(fresh.portfolioId())));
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

  public Map<String, Object> previewOrder(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    TradingDtos.OrderTerms terms = TradingDtos.previewOrder(body);
    return withRoomClock(room, () -> portfolios.preview(user, member.portfolioId(), terms));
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
    if (member.tradingLocked() && "BUY".equalsIgnoreCase(dto.terms().side())) {
      throw new ApiException(HttpStatus.CONFLICT, "TRADING_LIMITED",
          "Votre capital/crédit fictif ne permet plus d'ouvrir de nouvelles positions. "
              + "Vous pouvez vendre, rembourser, suivre une formation ou convertir des points autorisés.");
    }
    Map<String, Object> result = withRoomClock(room, () -> portfolios.submit(user, member.portfolioId(), dto));
    emit(roomId, "ORDER_EVENT", user.id(), Map.of(
        "symbol", dto.terms().symbol(),
        "side", dto.terms().side(),
        "displayName", member.displayName()), now());
    maybeLockAfterTrade(room, user.id());
    return result;
  }

  public Map<String, Object> proposeDecision(AuthUser user, UUID roomId, Map<String, Object> body) {
    MemberRow member = requireTradingMember(roomId, user);
    RoomRow room = requireRoom(roomId);
    requireRoomActive(room);
    Rules rules = rulesOf(room);
    if (!rules.teamEnabled()) {
      throw new ApiException(HttpStatus.CONFLICT, "TEAM_DISABLED",
          "Les propositions de comité nécessitent teamEnabled sur la salle.");
    }
    String symbol = text(body.get("symbol"), "").trim().toUpperCase(Locale.ROOT);
    String side = text(body.get("side"), "").trim().toUpperCase(Locale.ROOT);
    String orderType = text(body.get("type"), "MARKET").trim().toUpperCase(Locale.ROOT);
    String rationale = text(body.get("rationale"), "").trim();
    String riskNote = text(body.get("riskNote"), "").trim();
    int qty = (int) Math.floor(num(body.get("quantity"), 0));
    Double limit = body.get("limitPrice") == null ? null : num(body.get("limitPrice"), 0);
    if (symbol.length() < 1 || (!"BUY".equals(side) && !"SELL".equals(side)) || qty < 1) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Proposition invalide.");
    }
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
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Vote invalide (FOR/AGAINST/ABSTAIN).");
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
    if (!"APPROVED".equals(decision.status()) && !"PROPOSED".equals(decision.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "DECISION_NOT_EXECUTABLE",
          "Statut actuel : " + decision.status());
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
    // Risk managers / analysts may not execute; trader, PM, host may.
    String fn = member.functionRole() == null ? "" : member.functionRole();
    if (!"HOST".equals(member.role())
        && !"TRADER".equals(fn)
        && !"PORTFOLIO_MANAGER".equals(fn)
        && !member.id().equals(decision.proposerMemberId())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "EXECUTE_FORBIDDEN",
          "Seul un trader, un responsable de portefeuille ou le proposant peut exécuter.");
    }
    Map<String, Object> terms = new LinkedHashMap<>();
    terms.put("symbol", decision.symbol());
    terms.put("side", decision.side());
    terms.put("type", decision.orderType());
    terms.put("quantity", decision.quantity());
    if (decision.limitPrice() != null) terms.put("limitPrice", decision.limitPrice());
    terms.put("clientOrderId", "room-decision-" + decisionId);
    TradingDtos.SubmitOrder dto = TradingDtos.submitOrder(terms);
    Instant now = now();
    Map<String, Object> result = withRoomClock(room, () -> portfolios.submit(user, member.portfolioId(), dto));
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
    Map<String, Object> summary = withRoomClock(room, () -> portfolios.get(user, member.portfolioId()));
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
          "Certains cours sont indisponibles à l'horloge de simulation — la valorisation n'est pas exacte.");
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
    m.put("dataKind", "FICTIONAL".equals(room.marketScope()) ? "FICTIONAL" : "HISTORICAL");
    m.put("label", "FICTIONAL".equals(room.marketScope())
        ? "Simulateur fictif pédagogique"
        : "Simulation sur données historiques (pas un marché en direct)");
    m.put("crisisEpisodeId", room.crisisEpisodeId());
    if (!"FICTIONAL".equals(room.marketScope()) && room.simClockDate() != null && warehouse.tablesPresent()) {
      m.put("asOfPolicy", "ONLY_OBSERVATIONS_ON_OR_BEFORE_SIM_CLOCK");
      m.put("hint", "Aucun cours postérieur à " + room.simClockDate() + " n'est révélé.");
    }
    return m;
  }

  // ---------- helpers ----------

  private void maybeLockAfterTrade(RoomRow room, UUID userId) {
    MemberRow member = rooms.activeMember(room.id(), userId).orElse(null);
    if (member == null || member.portfolioId() == null) return;
    Rules rules = rulesOf(room);
    var pf = trading.portfolio(member.portfolioId());
    long cash = pf.cash();
    if (cash <= 0 && member.creditDebtMillimes() >= (long) Math.round(
        rules.initialCapitalMillimes() * (rules.maxCreditOutstandingPct() / 100.0))) {
      rooms.updateEconomy(member.id(), member.learningPoints(), member.convertiblePoints(),
          member.creditDebtMillimes(), member.creditDrawnMillimes(), member.convertedCapitalMillimes(), true,
          "Capital disponible insuffisant et plafond de crédit atteint. Formez-vous ou remboursez.",
          member.pedagogicalLevel(), member.lastConversionAt());
      emit(room.id(), "TRADING_LIMITED", userId, Map.of("reason", "capital_credit_cap"), now());
    }
  }

  private List<Map<String, Object>> leaderboard(RoomRow room) {
    List<Map<String, Object>> rows = new ArrayList<>();
    Instant now = now();
    boolean anyIncomplete = false;
    boolean anyTwrMissing = false;
    for (MemberRow m : rooms.activeMembers(room.id())) {
      if (m.portfolioId() == null) continue;
      Snapshot snap = valuation.value(room, m, now);
      if (!snap.valuationComplete()) anyIncomplete = true;
      if (!snap.twrCalculable()) anyTwrMissing = true;
      double drawdownProxy = snap.unrealizedPnl() < 0
          ? Math.abs(snap.unrealizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0
          : 0.0;
      if (snap.realizedPnl() < 0) {
        drawdownProxy = Math.max(drawdownProxy,
            Math.abs(snap.realizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0);
      }
      int missionsDone = rooms.countMissionRewards(m.id());
      double coop = cooperationScore(room, m);
      // IPG performance uses TWR when calculable; otherwise diagnostic trading return (flagged provisional).
      double perfForIpg = snap.performanceReturnPct();
      Map<String, Object> breakdown = RoomEconomy.ipgBreakdown(
          perfForIpg, drawdownProxy, m.learningPoints(), missionsDone, m.tradingLocked(), coop);
      double ipg = ((Number) breakdown.get("ipg")).doubleValue();
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("displayName", m.displayName());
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
      if (!snap.valuationComplete()) {
        row.put("scoreNote",
            "IPG non publié comme fiable — cours manquants ou devises hétérogènes.");
      } else if (!snap.twrCalculable()) {
        row.put("scoreNote",
            "IPG provisoire — TWR non calculable ; classement financier non publié.");
      }
      rows.add(row);
    }
    rows.sort((a, b) -> {
      Double sa = a.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY;
      Double sb = b.get("ipg") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY;
      return Double.compare(sb, sa);
    });
    int rank = 1;
    for (Map<String, Object> r : rows) r.put("rank", rank++);
    // Secondary pure financial ranking — only when every ranked member has a calculable TWR.
    if (!anyTwrMissing) {
      List<Map<String, Object>> byFinance = new ArrayList<>(rows);
      byFinance.sort((a, b) -> Double.compare(
          b.get("financialReturnPct") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY,
          a.get("financialReturnPct") instanceof Number n ? n.doubleValue() : Double.NEGATIVE_INFINITY));
      int finRank = 1;
      Map<String, Integer> finRanks = new LinkedHashMap<>();
      for (Map<String, Object> r : byFinance) {
        finRanks.put(String.valueOf(r.get("displayName")), finRank++);
      }
      for (Map<String, Object> r : rows) {
        r.put("financialRank", finRanks.get(String.valueOf(r.get("displayName"))));
      }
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

  private <T> T withRoomClock(RoomRow room, java.util.function.Supplier<T> action) {
    try {
      if (room.simClockDate() != null && !"FICTIONAL".equalsIgnoreCase(room.marketScope())) {
        RoomQuoteContext.setAsOf(room.simClockDate());
      }
      RoomQuoteContext.setMarks(ArenaBook.multipliers(rulesOf(room).arenaState()));
      return action.get();
    } finally {
      RoomQuoteContext.clear();
    }
  }

  private UUID createRoomPortfolio(UUID userId, String code, long capitalMillimes, Instant now) {
    UUID portfolioId = Db.newId();
    String name = "Salle " + code;
    try {
      trading.insertPortfolio(portfolioId, userId, name, capitalMillimes,
          TradingRules.DEFAULT_MAX_POSITION_WEIGHT_PCT, now);
    } catch (DuplicateKeyException e) {
      name = "Salle " + code + " · " + now.toEpochMilli();
      trading.insertPortfolio(portfolioId, userId, name, capitalMillimes,
          TradingRules.DEFAULT_MAX_POSITION_WEIGHT_PCT, now);
    }
    trading.insertCashEntry(portfolioId, 1, "DEPOSIT", capitalMillimes, capitalMillimes, null,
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
      case "MISSION", "QUIZ" -> {
        AssessmentScore a = loadBestAssessment(userId, sourceRef);
        if (a == null || !a.passed()) {
          throw new ApiException(HttpStatus.CONFLICT, "PROGRESS_NOT_VERIFIED",
              "Terminez réellement la mission ou l'évaluation avant de réclamer les PMF.");
        }
        double diff = RoomEconomy.difficultyCoefficient(a.levelHint());
        int pmf = RoomEconomy.computePmf(a.total(), 100.0, diff);
        // Floor so a thin pass still awards something pedagogical.
        pmf = Math.max(pmf, "MISSION".equals(sourceKind) ? 25 : 15);
        yield new VerifiedLearning(pmf, a.total(), 100.0, a.levelHint());
      }
      case "CHALLENGE" -> {
        if (competition) {
          throw new ApiException(HttpStatus.FORBIDDEN, "COMPETITION_COMMON_QUIZ_ONLY",
              "En compétition, seuls les quiz/missions communs validés financent le capital.");
        }
        yield new VerifiedLearning(35, 70, 100, "INTERMEDIATE");
      }
      case "RISK_PRACTICE" -> {
        if (competition) {
          throw new ApiException(HttpStatus.FORBIDDEN, "COMPETITION_COMMON_QUIZ_ONLY",
              "En compétition, seuls les quiz/missions communs validés financent le capital.");
        }
        yield new VerifiedLearning(30, 60, 100, "BEGINNER");
      }
      default -> { // TUTORIAL
        if (competition) {
          throw new ApiException(HttpStatus.FORBIDDEN, "COMPETITION_COMMON_QUIZ_ONLY",
              "En compétition, le tutoriel ne finance pas le capital de manche.");
        }
        yield new VerifiedLearning(15, 50, 100, "BEGINNER");
      }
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
    if ("FORECAST".equalsIgnoreCase(rules.roomKind()) && rules.forecastScenario() != null) {
      boolean unlock = "ENDED".equals(room.status())
          || rules.agentTickIndex() >= horizonOf(rules.forecastScenario());
      Map<String, Object> visible = ForecastScenarioBuilder.visible(
          rules.forecastScenario(), Math.max(1, rules.agentTickIndex()), unlock);
      publicRules.put("forecastScenario", visible);
      m.put("forecast", visible);
    }
    m.put("rules", publicRules);
    m.put("members", rooms.activeMembers(room.id()).stream().map(this::memberPublic).toList());
    m.put("leaderboard", leaderboard(room));
    m.put("scoreExplanation", RoomEconomy.scoreExplanation());
    m.put("you", me == null ? null : memberPrivate(me, room));
    m.put("isHost", room.hostUserId().equals(user.id()));
    m.put("canModerate", me != null && List.of("HOST", "FACILITATOR").contains(me.role()));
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
        "Terminez une mission MarketQuest (évaluation réussie) puis réclamez des PMF dans la salle.",
        "Les PMF de maîtrise restent ; seule l'éligibilité convertible est consommée (1 PMF = "
            + rules.pointsToCapitalRate() + " DT).",
        "Remboursez votre dette virtuelle pour débloquer le financement.",
        "En comité : proposez → votez → exécutez via le moteur existant."));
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
    m.put("crisisEpisodeId", room.crisisEpisodeId());
    m.put("simClockDate", room.simClockDate() == null ? null : room.simClockDate().toString());
    m.put("roomKind", rules.roomKind());
    m.put("archiveMode", rules.archiveMode());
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
      double dd = snap.unrealizedPnl() < 0
          ? Math.abs(snap.unrealizedPnl() / Math.max(1.0, snap.initialCapital())) * 100.0 : 0.0;
      Map<String, Object> breakdown = RoomEconomy.ipgBreakdown(
          snap.performanceReturnPct(), dd, m.learningPoints(), missionsDone, m.tradingLocked(), coop);
      row.put("ipg", snap.valuationComplete() ? breakdown.get("ipg") : null);
      row.put("ipgBreakdown", snap.valuationComplete() ? breakdown : null);
    }
    return row;
  }

  private Map<String, Object> onboardingCopy() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("steps", List.of(
        "Choisissez une porte : Archive, Arena ou Forecast.",
        "Recevez un capital fictif — ce n'est pas de l'argent réel.",
        "Archive = crises historiques · Arena = multi + agent · Forecast = scénario unique.",
        "Gagnez des points en terminant missions et quiz.",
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
        "subtitle", "Time machine des krachs",
        "promise", "Rejouez le COVID 2020 ou tirez une crise historique au hasard.",
        "durationHint", "Session guidée · horloge jour par jour",
        "accent", "archive"));
    doors.add(Map.of(
        "id", "ARENA",
        "title", "Arena",
        "subtitle", "Multijoueur sous perturbations",
        "promise", "Affrontez d'autres joueurs pendant qu'un agent injecte fake news et chocs.",
        "durationHint", "Compétition live · fiction pédagogique",
        "accent", "arena"));
    doors.add(Map.of(
        "id", "FORECAST",
        "title", "Forecast",
        "subtitle", "Stratégies anti-adaptation",
        "promise", "Un scénario généré depuis votre profil — différent à chaque run.",
        "durationHint", "Entraînement solo · générateur procédural",
        "accent", "forecast"));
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
            text(base.archiveMode(), "COVID")).toUpperCase(Locale.ROOT);
        String episode;
        if ("RANDOM".equals(archiveMode)) {
          episode = CrisisTimelineCatalog.randomEpisodeId(null);
        } else if ("COVID".equals(archiveMode) || archiveMode.isBlank()) {
          episode = "COVID_2020";
          archiveMode = "COVID";
        } else if (archiveMode.startsWith("EPISODE:") || CrisisTimelineCatalog.get(archiveMode) != null) {
          episode = CrisisTimelineCatalog.normalizeId(
              archiveMode.startsWith("EPISODE:") ? archiveMode.substring(8) : archiveMode);
          archiveMode = "EPISODE";
        } else {
          episode = CrisisTimelineCatalog.normalizeId(text(body.get("crisisEpisodeId"), base.crisisEpisodeId()));
          if (episode == null) episode = "COVID_2020";
          archiveMode = "COVID".equals(episode) || "COVID_2020".equals(episode) ? "COVID" : "EPISODE";
        }
        CrisisTimelineCatalog.EpisodePack pack = CrisisTimelineCatalog.get(episode);
        String start = pack != null ? pack.start() : "2020-02-19";
        String end = pack != null ? pack.end() : "2020-04-30";
        yield base.withOverrides("HISTORICAL", episode, start, end, "ARCHIVE", archiveMode, false, salt, null);
      }
      case "ARENA" -> base.withOverrides("FICTIONAL", null, null, null, "ARENA", null, true, salt, null);
      case "FORECAST" -> {
        List<Mastery.CompetencyMastery> mastery = List.of();
        try {
          mastery = Mastery.computeMastery(learningRepo.observations(user.id()));
        } catch (Exception ignored) {
          // learning tables may be absent in some envs
        }
        Map<String, Object> scenario = ForecastScenarioBuilder.build(user.id(), mastery, salt, forecastModelPort);
        yield base.withOverrides("FICTIONAL", null, null, null, "FORECAST", null, false, salt, scenario)
            .withAgentTick(1);
      }
      default -> base;
    };
  }

  private static String defaultTitle(String roomKind) {
    if ("ARCHIVE".equals(roomKind)) return "Archive — crise historique";
    if ("ARENA".equals(roomKind)) return "Arena — duel sous perturbations";
    if ("FORECAST".equals(roomKind)) return "Forecast — run stratégique";
    return "Salle de marché";
  }

  private static String defaultDescription(String roomKind) {
    if ("ARCHIVE".equals(roomKind)) return "Simulation historique pédagogique (données passées, pas un live).";
    if ("ARENA".equals(roomKind)) return "Compétition fictive avec agent de perturbations.";
    if ("FORECAST".equals(roomKind)) return "Entraînement procédural anti-adaptation à partir du profil.";
    return "Simulation collaborative fictive.";
  }

  private static String defaultMode(String roomKind) {
    if ("ARENA".equals(roomKind)) return "COMPETITION";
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
    if (brief == null) return;
    Map<String, Object> payload = new LinkedHashMap<>(brief.toJson());
    payload.put("fiction", false);
    payload.put("disclaimer", "Brief historique pédagogique — reconstitution, pas un flux live.");
    emit(roomId, "HISTORICAL_BRIEF", actorId, payload, now());
  }

  private static String forecastCoaching(boolean chasedNews, boolean sizedOk, Map<String, Object> scenario) {
    StringBuilder sb = new StringBuilder();
    if (chasedNews) {
      sb.append("Vous avez couru après la première news — le générateur place souvent un leurre. ");
    } else {
      sb.append("Bonne retenue sur le premier flux. ");
    }
    if (!sizedOk) {
      sb.append("Recalibrez la taille : l'objectif est de survivre au scénario « ")
          .append(scenario.getOrDefault("archetypeLabel", "?"))
          .append(" ». ");
    } else {
      sb.append("Dimensionnement cohérent avec un drawdown adverse. ");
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
          .param(id).query(LocalDate.class).optional().orElse(LocalDate.of(2020, 2, 20));
    } catch (Exception e) {
      return LocalDate.of(2020, 2, 20);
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
    return rooms.room(id).orElseThrow(() ->
        new ApiException(HttpStatus.NOT_FOUND, "ROOM_NOT_FOUND", "Salle introuvable."));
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

  private String displayName(AuthUser user) {
    String first = user.user().firstName() == null ? "" : user.user().firstName().trim();
    String last = user.user().lastName() == null ? "" : user.user().lastName().trim();
    String full = (first + " " + last).trim();
    return full.isEmpty() ? user.user().email() : full;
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
