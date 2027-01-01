package com.pif.api.rooms;

import com.pif.api.learning.engine.Mastery;
import com.pif.api.market.BvmtReplay;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * The scenario of a Forecast room: real BVMT sessions replayed by the desk's engine, and one phenomenon aimed at the
 * player's weakest competency, applied to the prices by the same engine as Arena and the game master. Every size is
 * drawn from a measured distribution; the choices that are teaching design (when the phenomenon comes, how often the
 * scenario follows the weakness) are named as such below.
 *
 * <ul>
 *   <li>CORRELATED_CRASH: a market crash (each share falls by β / β̄ × M, the circuit breaker and the after-shock of
 *   the index's GJR-GARCH apply). M is one of the measured falls of the index: drawdowns of at least 4 % within 40
 *   sessions, 2018-2026 (calibrate.py, step 9, {@code crash_events}).</li>
 *   <li>MEAN_REVERSION_TRAP: one share falls on a confirmed warning, by a jump drawn from the measured law of BVMT
 *   jumps ({@link RoomShock}); measured, a jump does not reverse (103 % of it after 5 sessions), so buying the dip on
 *   the rebounds of the after-shock is the trap.</li>
 *   <li>NEWS_WHIPSAW: one share moves on false news (measured jump law and direction), denied the next session; the
 *   price of false news comes back only over about a year (Kogan, Moskowitz and Niessner 2023).</li>
 *   <li>ILLIQUID_EXECUTION: a client mandate to buy V shares of a share quoted by fixing, V its mean daily volume
 *   over 21 sessions; buying V at once moves the marginal price by κ√V = Y·σ, one daily standard deviation.</li>
 *   <li>QUIET_GRIND: a stretch of sessions the Hamilton model puts in the calm regime, with nothing scripted.</li>
 * </ul>
 * The measured flow of news (Arena's Poisson law, false news included) runs in every Forecast room: it is the noise
 * the player must not over-trade. Same learner profile + different session salt ⇒ a different scenario.
 */
public final class ForecastScenarioBuilder {

  private ForecastScenarioBuilder() {}

  static final List<String> ARCHETYPES = List.of(
      "CORRELATED_CRASH", "MEAN_REVERSION_TRAP", "NEWS_WHIPSAW", "ILLIQUID_EXECUTION", "QUIET_GRIND");

  private static final Map<String, String> ARCHETYPE_FR = Map.of(
      "CORRELATED_CRASH", "Chute corrélée du marché",
      "MEAN_REVERSION_TRAP", "Piège du rebond",
      "NEWS_WHIPSAW", "Rumeur puis démenti",
      "ILLIQUID_EXECUTION", "Exécution sur un titre peu liquide",
      "QUIET_GRIND", "Marché calme : l'erreur d'ennui");

  private static final Map<String, String> COMPETENCY_TO_BIAS = Map.of(
      "RISK_MANAGEMENT", "CORRELATED_CRASH",
      "DIVERSIFICATION", "CORRELATED_CRASH",
      "MARKET_UNDERSTANDING", "NEWS_WHIPSAW",
      "TRADING_EXECUTION", "ILLIQUID_EXECUTION",
      "STRATEGIC_REASONING", "MEAN_REVERSION_TRAP");

  /** Conception (anti-adaptation): the scenario aims at the weakest competency 55 % of the time, else another one. */
  static final double FOLLOW_WEAKNESS = 0.55;
  /** Measured falls of the index (peak → trough, at least 4 % within 40 sessions), 2018-2026. */
  static final double[] MARKET_FALLS = {0.0570, 0.0585, 0.0404, 0.0479, 0.0456, 0.0902, 0.0510, 0.0452, 0.0527,
      0.0863, 0.0625};
  /** Conception: the phenomenon comes in the first BVMT week, after at least one session to take positions. */
  static final int FIRST_TRIGGER_SESSION = 2;
  static final int LAST_TRIGGER_SESSION = 5;
  /** Conception: a calm stretch of two BVMT weeks; a mandate due within one week; the denial one session later. */
  static final int QUIET_SESSIONS = 10;
  static final int MANDATE_SESSIONS = 5;
  static final int DENIAL_SESSIONS = 1;

  private static final long DAY_MS = RoomShock.Footprints.DAY_MS;

  public static Map<String, Object> build(
      UUID userId,
      List<Mastery.CompetencyMastery> mastery,
      String sessionSalt,
      ForecastModelPort modelPort) {
    String salt = sessionSalt == null || sessionSalt.isBlank()
        ? UUID.randomUUID().toString().replace("-", "").substring(0, 12)
        : sessionSalt;
    Map<String, Object> profileSnap = profileSnapshot(mastery);
    if (modelPort != null) {
      Map<String, Object> ml = modelPort.maybeGenerate(userId, profileSnap, salt);
      if (ml != null && !ml.isEmpty()) {
        ml.putIfAbsent("engine", "ML_PORT");
        ml.put("sessionSalt", salt);
        return ml;
      }
    }
    return procedural(userId, mastery, salt, profileSnap);
  }

  private static Map<String, Object> procedural(
      UUID userId, List<Mastery.CompetencyMastery> mastery, String salt, Map<String, Object> profileSnap) {
    SplittableRandom rng = new SplittableRandom(stableSeed(userId, salt));
    String weak = weakestCompetency(mastery);
    String preferred = COMPETENCY_TO_BIAS.getOrDefault(weak, "QUIET_GRIND");
    String archetype;
    if (rng.nextDouble() < FOLLOW_WEAKNESS) {
      archetype = preferred;
    } else {
      List<String> alts = new ArrayList<>(ARCHETYPES);
      alts.remove(preferred);
      archetype = alts.get(rng.nextInt(alts.size()));
    }
    int trigger = FIRST_TRIGGER_SESSION + rng.nextInt(LAST_TRIGGER_SESSION - FIRST_TRIGGER_SESSION + 1);
    double fraction = rng.nextDouble();
    double limit = BvmtReplay.PROFILE.staticContinuous();

    Map<String, Object> script = new LinkedHashMap<>();
    List<Map<String, Object>> events = new ArrayList<>();
    events.add(event(1, "BRIEF", "Séances tunisiennes rejouées",
        "Les cours sont ceux des vraies séances tunisiennes, rejouées par le moteur du bureau (seuils, réservation, "
            + "fixing). Le scénario n'est pas annoncé : il se révèle séance après séance.", null));
    int horizon;
    switch (archetype) {
      case "CORRELATED_CRASH" -> {
        double fall = MARKET_FALLS[rng.nextInt(MARKET_FALLS.length)];
        script.put("kind", "MARKET_CRASH");
        script.put("fallPct", Math.round(fall * 1000) / 10.0);
        horizon = trigger - 1 + AfterShock.marketSessions(fall, limit);
        events.add(event(trigger, "SHOCK", "Choc de marché",
            "Le marché baisse de " + pct(fall * 100) + " %, l'ampleur d'une baisse mesurée de l'indice tunisien. Chaque "
                + "action baisse selon son β : la diversification entre actions ne protège pas d'un choc commun.",
            null));
      }
      case "MEAN_REVERSION_TRAP" -> {
        double size = RoomShock.absQuantile(rng.nextDouble());
        script.put("kind", "SHARE_SHOCK");
        script.put("templateId", "news-warning");
        script.put("impact", Math.expm1(-size));
        horizon = trigger - 1 + AfterShock.shareSessions(Math.expm1(-size), limit);
        events.add(event(trigger, "SHOCK", "Décrochage confirmé",
            "Un titre décroche sur un avertissement de la société. Ses séances suivantes seront agitées : chaque "
                + "rebond n'est pas un retour au prix d'avant.", null));
      }
      case "NEWS_WHIPSAW" -> {
        boolean down = rng.nextDouble() < RoomShock.NEGATIVE_SHARE;
        double size = RoomShock.absQuantile(rng.nextDouble());
        List<RoomShock.Template> fakes = RoomShock.TEMPLATES.stream()
            .filter(t -> "FAKE_NEWS".equals(t.type()) && t.up() != down).toList();
        RoomShock.Template news = fakes.get(rng.nextInt(fakes.size()));
        double impact = Math.expm1(down ? -size : size);
        script.put("kind", "SHARE_SHOCK");
        script.put("templateId", news.id());
        script.put("impact", impact);
        horizon = Math.max(trigger + DENIAL_SESSIONS, trigger - 1 + AfterShock.shareSessions(impact, limit));
        events.add(event(trigger, "RUMOR", "Information non vérifiée",
            "Une information circule sur un titre et le cours réagit tout de suite. Aucune source primaire.", null));
        events.add(event(trigger + DENIAL_SESSIONS, "DENIAL", "Démenti officiel",
            "La société dément. Mesuré sur les fausses nouvelles (Kogan, Moskowitz et Niessner 2023) : leur effet "
                + "sur le cours ne s'efface qu'en un an environ. Le démenti ne ramène pas le prix.", null));
      }
      case "ILLIQUID_EXECUTION" -> {
        script.put("kind", "MANDATE");
        trigger = 1;
        fraction = 0;
        horizon = MANDATE_SESSIONS;
        events.add(event(1, "MANDATE", "Mandat client",
            "Un client vous confie un achat à exécuter avant la fin de la séance " + MANDATE_SESSIONS + ".", null));
      }
      default -> {
        script.put("kind", "NONE");
        horizon = QUIET_SESSIONS;
        events.add(event(Math.max(2, horizon / 2), "DRIFT", "Rien de neuf",
            "Le marché avance sans nouvelle majeure. Le risque est de sur-trader par ennui : chaque ordre paie la "
                + "fourchette et son impact.", null));
      }
    }
    script.put("session", trigger);
    script.put("fraction", fraction);

    Map<String, Object> m = new LinkedHashMap<>();
    m.put("engine", "BVMT_REPLAY_V2");
    m.put("sessionSalt", salt);
    m.put("archetype", archetype);
    m.put("archetypeLabel", ARCHETYPE_FR.getOrDefault(archetype, archetype));
    m.put("targetCompetency", weak);
    m.put("horizonDays", horizon);
    m.put("calm", "QUIET_GRIND".equals(archetype));
    m.put("script", script);
    m.put("symbols", List.of());
    m.put("events", events);
    m.put("objectives", objectivesFor(archetype, weak));
    m.put("briefingFr", briefing(weak, horizon));
    m.put("debriefRubricFr", debriefRubric(archetype, weak));
    m.put("antiAdaptation", Map.of(
        "note", "Le scénario change à chaque partie (sel + profil) : la date rejouée, le phénomène, sa séance et sa "
            + "taille. Mémoriser une partie ne suffit pas.",
        "variant", rng.nextInt(10_000)));
    m.put("profileSnapshot", profileSnap);
    return m;
  }

  /**
   * Dates the scenario on the room's clock: {@code anchor} is the opening of its first session. Each event gets its
   * instant (the phenomenon's at its drawn moment of the session, the others at the opening of theirs).
   */
  @SuppressWarnings("unchecked")
  public static Map<String, Object> anchored(Map<String, Object> scenario, Instant anchor) {
    Map<String, Object> out = new LinkedHashMap<>(scenario);
    Map<String, Object> script = new LinkedHashMap<>((Map<String, Object>) scenario.getOrDefault("script", Map.of()));
    int session = script.get("session") instanceof Number n ? n.intValue() : 1;
    double fraction = script.get("fraction") instanceof Number f ? f.doubleValue() : 0;
    Instant trigger = anchor.plusMillis((session - 1L) * DAY_MS + Math.round(fraction * DAY_MS));
    script.put("at", trigger.toString());
    out.put("script", script);
    out.put("startsAt", anchor.toString());
    List<Map<String, Object>> events = new ArrayList<>();
    for (Object o : (List<Object>) scenario.getOrDefault("events", List.of())) {
      Map<String, Object> e = new LinkedHashMap<>((Map<String, Object>) o);
      int day = e.get("day") instanceof Number n ? n.intValue() : 1;
      Instant at = day == session && !"BRIEF".equals(e.get("type")) && !"MANDATE".equals(e.get("type"))
          ? trigger : anchor.plusMillis((day - 1L) * DAY_MS);
      if ("DENIAL".equals(e.get("type"))) at = trigger.plusMillis(DENIAL_SESSIONS * DAY_MS);
      e.put("at", at.toString());
      events.add(e);
    }
    events.sort(Comparator.comparing(e -> String.valueOf(e.get("at"))));
    out.put("events", events);
    return out;
  }

  /** The opening of the scenario's first session (the room's clock may since have been moved forward). */
  public static Instant startOf(Map<String, Object> scenario, Instant fallback) {
    Object v = scenario == null ? null : scenario.get("startsAt");
    return v == null ? fallback : Instant.parse(String.valueOf(v));
  }

  /** The session of the room (1 = its first) at room instant {@code at}. */
  public static int sessionOf(Instant anchor, Instant at) {
    return (int) Math.floorDiv(at.toEpochMilli() - anchor.toEpochMilli(), DAY_MS) + 1;
  }

  private static Map<String, Object> profileSnapshot(List<Mastery.CompetencyMastery> mastery) {
    Map<String, Object> m = new LinkedHashMap<>();
    List<Map<String, Object>> comps = new ArrayList<>();
    if (mastery != null) {
      for (Mastery.CompetencyMastery c : mastery) comps.add(c.toJson());
    }
    m.put("competencies", comps);
    m.put("weakest", weakestCompetency(mastery));
    return m;
  }

  private static String weakestCompetency(List<Mastery.CompetencyMastery> mastery) {
    if (mastery == null || mastery.isEmpty()) return "RISK_MANAGEMENT";
    return mastery.stream()
        .filter(c -> c.score() != null)
        .min(Comparator.comparingDouble(Mastery.CompetencyMastery::score))
        .map(Mastery.CompetencyMastery::competency)
        .orElse("RISK_MANAGEMENT");
  }

  static long stableSeed(UUID userId, String salt) {
    long h = userId == null ? 1L : userId.getMostSignificantBits() ^ userId.getLeastSignificantBits();
    h = 31 * h + salt.hashCode();
    return h == 0 ? 42L : h;
  }

  private static Map<String, Object> event(int day, String type, String title, String body, Double movePct) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("day", day);
    m.put("type", type);
    m.put("title", title);
    m.put("body", body);
    if (movePct != null) m.put("movePct", movePct);
    return m;
  }

  private static String pct(double v) {
    return String.format(java.util.Locale.FRANCE, "%.1f", v);
  }

  /** Objectives that name the phenomenon to come: shown with the debrief, not before. */
  private static final List<String> TELLING_OBJECTIVES = List.of("beta", "knife");

  private static List<Map<String, Object>> objectivesFor(String archetype, String competency) {
    List<Map<String, Object>> o = new ArrayList<>();
    o.add(Map.of("id", "size", "label",
        "Dimensionner pour survivre à une baisse du marché de 4 à 9 % (baisses mesurées de l'indice, 2018-2026)"));
    o.add(Map.of("id", "wait", "label", "Vérifier la source d'une nouvelle avant de la traiter"));
    o.add(Map.of("id", "competency", "label", "Travailler : " + competencyFr(competency)));
    switch (archetype) {
      case "CORRELATED_CRASH" -> o.add(Map.of("id", "beta", "label",
          "Connaître le β de ses lignes : dans un krach, chaque action baisse de β / β̄ × M"));
      case "ILLIQUID_EXECUTION" -> o.add(Map.of("id", "split", "label",
          "Exécuter le mandat en plusieurs ordres : le coût d'impact croît comme √Q"));
      case "MEAN_REVERSION_TRAP" -> o.add(Map.of("id", "knife", "label",
          "Ne pas acheter un rebond sur la seule idée d'un retour au prix d'avant"));
      default -> { }
    }
    return o;
  }

  private static String competencyFr(String competency) {
    return com.pif.api.learning.LearningFr.competencyLabel(competency, competency).toLowerCase(java.util.Locale.FRENCH);
  }

  private static String briefing(String weak, int horizon) {
    return horizon + " séances tunisiennes rejouées. Le type de marché n'est pas annoncé : il se révèle "
        + "séance après séance. Compétence travaillée : " + competencyFr(weak)
        + ". Une autre partie rejouera d'autres séances, avec un autre phénomène.";
  }

  /**
   * Learner-facing scenario at room instant {@code at} (null: by session only). The events still to come, the script
   * and the scenario's name stay on the server until the run is finished or the answer is unlocked.
   */
  public static Map<String, Object> visible(Map<String, Object> scenario, int revealedDay, Instant at,
      boolean unlockAnswer) {
    if (scenario == null || scenario.isEmpty()) return scenario;
    int revealed = Math.max(1, revealedDay);
    Map<String, Object> copy = new LinkedHashMap<>(scenario);
    List<Map<String, Object>> shown = new ArrayList<>();
    Object raw = scenario.get("events");
    if (raw instanceof List<?> events) {
      for (Object item : events) {
        if (!(item instanceof Map<?, ?> event)) continue;
        int day = event.get("day") instanceof Number n ? n.intValue() : 1;
        if (day > revealed) continue;
        if (!unlockAnswer && at != null && event.get("at") != null
            && Instant.parse(String.valueOf(event.get("at"))).isAfter(at)) continue;
        Map<String, Object> row = new LinkedHashMap<>();
        event.forEach((k, v) -> row.put(String.valueOf(k), v));
        shown.add(row);
      }
    }
    copy.put("events", shown);
    copy.put("revealedDay", Math.min(revealed, scenario.get("horizonDays") instanceof Number h ? h.intValue() : revealed));
    if (!unlockAnswer) {
      copy.remove("archetype");
      copy.remove("archetypeLabel");
      copy.remove("debriefRubricFr");
      copy.remove("profileSnapshot");
      copy.remove("script");
      copy.remove("calm");
      // the seed rebuilds the whole scenario, and the variant hints at it
      copy.remove("sessionSalt");
      copy.remove("antiAdaptation");
      if (copy.get("objectives") instanceof List<?> objectives) {
        copy.put("objectives", objectives.stream()
            .filter(o -> !(o instanceof Map<?, ?> m && TELLING_OBJECTIVES.contains(String.valueOf(m.get("id"))))).toList());
      }
    }
    return copy;
  }

  public static Map<String, Object> visible(Map<String, Object> scenario, int revealedDay, boolean unlockAnswer) {
    return visible(scenario, revealedDay, null, unlockAnswer);
  }

  private static String debriefRubric(String archetype, String weak) {
    String measured = switch (archetype) {
      case "CORRELATED_CRASH" -> "Dans un krach, toutes les actions baissent ensemble selon leur β : seule la taille "
          + "des positions et la liquidité protègent.";
      case "MEAN_REVERSION_TRAP" -> "Mesuré sur 552 sauts de cours en Tunisie : un saut ne se résorbe pas (103 % encore là après "
          + "5 séances). Les rebonds suivants étaient l'après-choc, pas un retour.";
      case "NEWS_WHIPSAW" -> "La nouvelle était fausse ; son effet sur le cours ne s'efface qu'en un an environ. "
          + "Acheter ou vendre sur la rumeur laisse à un prix que les faits ne justifient pas.";
      case "ILLIQUID_EXECUTION" -> "Acheter d'un coup le volume moyen d'une séance déplace le prix marginal d'environ "
          + "un écart-type quotidien (loi en racine carrée, Y = 1).";
      default -> "Le marché était calme (régime de Hamilton) : chaque ordre sans raison a payé la fourchette.";
    };
    return "Debrief : (1) avez-vous respecté la taille de position ? (2) avez-vous traité la première nouvelle sans "
        + "la vérifier ? (3) le scénario « " + ARCHETYPE_FR.getOrDefault(archetype, archetype)
        + " » a-t-il exposé la compétence « " + competencyFr(weak) + " » ? " + measured + " Le P&L seul ne note pas la partie.";
  }
}
