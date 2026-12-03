package com.pif.api.rooms;

import com.pif.api.learning.engine.Mastery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Procedural anti-adaptation scenario generator for Forecast rooms.
 * Same learner profile + different sessionSalt ⇒ different visible script.
 */
public final class ForecastScenarioBuilder {

  private ForecastScenarioBuilder() {}

  private static final List<String> ARCHETYPES = List.of(
      "MEAN_REVERSION_TRAP",
      "TREND_FAKEOUT",
      "CORRELATED_CRASH",
      "QUIET_GRIND",
      "NEWS_WHIPSAW",
      "RATE_SQUEEZE");

  private static final Map<String, String> ARCHETYPE_FR = Map.of(
      "MEAN_REVERSION_TRAP", "Piège de retour à la moyenne",
      "TREND_FAKEOUT", "Fausse rupture de tendance",
      "CORRELATED_CRASH", "Chute corrélée multi-actifs",
      "QUIET_GRIND", "Marché lent — erreur d'ennui",
      "NEWS_WHIPSAW", "Allers-retours sur flux d'infos",
      "RATE_SQUEEZE", "Stress de taux / duration");

  private static final Map<String, String> COMPETENCY_TO_BIAS = Map.of(
      "RISK_MANAGEMENT", "CORRELATED_CRASH",
      "DIVERSIFICATION", "CORRELATED_CRASH",
      "MARKET_UNDERSTANDING", "NEWS_WHIPSAW",
      "TRADING_EXECUTION", "TREND_FAKEOUT",
      "STRATEGIC_REASONING", "MEAN_REVERSION_TRAP");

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
    Random rng = new Random(stableSeed(userId, salt));
    String weak = weakestCompetency(mastery);
    String preferred = COMPETENCY_TO_BIAS.getOrDefault(weak, "QUIET_GRIND");
    // Anti-adaptation: 55% follow weak-competency bias, 45% forced alternate archetype
    String archetype;
    if (rng.nextDouble() < 0.55) {
      archetype = preferred;
    } else {
      List<String> alts = new ArrayList<>(ARCHETYPES);
      alts.remove(preferred);
      archetype = alts.get(rng.nextInt(alts.size()));
    }
    int horizonDays = 5 + rng.nextInt(10);
    double intensity = 0.6 + rng.nextDouble() * 0.8;
    int decoyNews = 1 + rng.nextInt(3);
    List<Map<String, Object>> events = scriptEvents(archetype, horizonDays, intensity, decoyNews, rng);
    List<String> symbols = pickSymbols(archetype, rng);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("engine", "PROCEDURAL_V1");
    m.put("sessionSalt", salt);
    m.put("archetype", archetype);
    m.put("archetypeLabel", ARCHETYPE_FR.getOrDefault(archetype, archetype));
    m.put("targetCompetency", weak);
    m.put("horizonDays", horizonDays);
    m.put("intensity", Math.round(intensity * 100.0) / 100.0);
    m.put("symbols", symbols);
    m.put("events", events);
    m.put("objectives", objectivesFor(archetype, weak));
    m.put("briefingFr", briefing(weak, horizonDays));
    m.put("debriefRubricFr", debriefRubric(archetype, weak));
    m.put("antiAdaptation", Map.of(
        "note", "Le script change à chaque session (sel + profil). Mémoriser un run ne suffit pas.",
        "variant", rng.nextInt(10_000)));
    m.put("profileSnapshot", profileSnap);
    return m;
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

  private static long stableSeed(UUID userId, String salt) {
    long h = userId == null ? 1L : userId.getMostSignificantBits() ^ userId.getLeastSignificantBits();
    h = 31 * h + salt.hashCode();
    return h == 0 ? 42L : h;
  }

  private static List<String> pickSymbols(String archetype, Random rng) {
    List<String> pool = new ArrayList<>(List.of("CTB", "TEK", "OLV", "ATL", "MDX", "SFX", "GOV"));
    int n = switch (archetype) {
      case "CORRELATED_CRASH", "RATE_SQUEEZE" -> 5;
      case "QUIET_GRIND" -> 3;
      default -> 4;
    };
    List<String> out = new ArrayList<>();
    while (out.size() < n && !pool.isEmpty()) {
      out.add(pool.remove(rng.nextInt(pool.size())));
    }
    return out;
  }

  private static List<Map<String, Object>> scriptEvents(
      String archetype, int horizon, double intensity, int decoys, Random rng) {
    List<Map<String, Object>> ev = new ArrayList<>();
    int mainDay = Math.max(2, Math.min(horizon - 1, 2 + rng.nextInt(Math.max(1, horizon - 2))));
    ev.add(event(1, "BRIEF", "Contexte initial",
        "Session Forecast générée pour votre profil. Les flux suivants sont fictionnels et variables.",
        0));
    for (int i = 0; i < decoys; i++) {
      int d = 1 + rng.nextInt(Math.max(1, mainDay));
      ev.add(event(d, "DECOY_NEWS", "Bruit de marché #" + (i + 1),
          "Signal ambigu — peut être un leurre. Ne sur-tradez pas la première rumeur.",
          (rng.nextDouble() - 0.5) * 1.5 * intensity));
    }
    switch (archetype) {
      case "MEAN_REVERSION_TRAP" -> {
        ev.add(event(mainDay, "TRAP", "Rebond « trop beau »",
            "Le prix revient vite. Les stop trop serrés se font prendre avant la vraie extension.",
            2.0 * intensity));
        ev.add(event(Math.min(horizon, mainDay + 2), "EXTENSION", "Extension contre le consensus",
            "Le mouvement continue contre les mean-reverters impatient.",
            -2.5 * intensity));
      }
      case "TREND_FAKEOUT" -> {
        ev.add(event(mainDay, "BREAKOUT", "Cassure trompeuse",
            "Breakout volume faible. Les chaseurs entrent — puis le prix revient dans le range.",
            1.8 * intensity));
        ev.add(event(Math.min(horizon, mainDay + 1), "FAIL", "Échec de cassure",
            "Retour sous le niveau. Discipline > FOMO.",
            -2.2 * intensity));
      }
      case "CORRELATED_CRASH" -> ev.add(event(mainDay, "SHOCK", "Choc corrélé",
          "Plusieurs lignes baissent ensemble. La « diversification » de façade disparaît.",
          -4.0 * intensity));
      case "QUIET_GRIND" -> ev.add(event(Math.max(3, horizon / 2), "DRIFT", "Dérive lente",
          "Peu de news. Le risque est le sur-trading par ennui.",
          (rng.nextDouble() - 0.5) * intensity));
      case "NEWS_WHIPSAW" -> {
        ev.add(event(mainDay, "NEWS_POS", "Titre positif",
            "Headline haussière. Réagir en 30 secondes est souvent trop tôt.",
            2.0 * intensity));
        ev.add(event(Math.min(horizon, mainDay + 1), "NEWS_NEG", "Démenti / pivot",
            "Le titre s'inverse. Calibration de confiance mise à l'épreuve.",
            -2.8 * intensity));
      }
      default -> { // RATE_SQUEEZE
        ev.add(event(mainDay, "RATE", "Stress de taux simulé",
            "Les actifs sensibles à la duration souffrent ; le cash et le court terme résistent mieux.",
            -3.0 * intensity));
      }
    }
    ev.sort(Comparator.comparingInt(a -> ((Number) a.get("day")).intValue()));
    return ev;
  }

  private static Map<String, Object> event(int day, String type, String title, String body, double moveHintPct) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("day", day);
    m.put("type", type);
    m.put("title", title);
    m.put("body", body);
    m.put("moveHintPct", Math.round(moveHintPct * 10.0) / 10.0);
    return m;
  }

  private static List<Map<String, Object>> objectivesFor(String archetype, String competency) {
    List<Map<String, Object>> o = new ArrayList<>();
    o.add(Map.of("id", "size", "label", "Dimensionner pour survivre à un move adverse de 5–8 %"));
    o.add(Map.of("id", "wait", "label", "Ne pas traiter la première rumeur sans plan"));
    o.add(Map.of("id", "competency", "label", "Travailler : " + competency.replace('_', ' ')));
    if ("CORRELATED_CRASH".equals(archetype) || "RATE_SQUEEZE".equals(archetype)) {
      o.add(Map.of("id", "diversify", "label", "Éviter une concentration > 40 % sur un même facteur"));
    }
    return o;
  }

  private static String briefing(String weak, int horizon) {
    return "Brief Forecast. Horizon ~"
        + horizon
        + " jours. Le type de marché n'est pas annoncé : le script se révèle un jour à la fois. "
        + "Cible pédagogique : "
        + weak.replace('_', ' ')
        + ". Un autre sel produira un autre chemin.";
  }

  /**
   * Learner-facing scenario. Future days and the archetype name stay on the server
   * until the run is finished or the answer is unlocked.
   */
  public static Map<String, Object> visible(Map<String, Object> scenario, int revealedDay, boolean unlockAnswer) {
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
        Map<String, Object> row = new LinkedHashMap<>();
        event.forEach((k, v) -> row.put(String.valueOf(k), v));
        shown.add(row);
      }
    }
    copy.put("events", shown);
    copy.put("revealedDay", revealed);
    if (!unlockAnswer) {
      copy.remove("archetype");
      copy.remove("archetypeLabel");
      copy.remove("debriefRubricFr");
      copy.remove("profileSnapshot");
    }
    return copy;
  }

  private static String debriefRubric(String archetype, String weak) {
    return "Debrief : (1) avez-vous respecté la taille de position ? (2) avez-vous chase la première news ? "
        + "(3) le scénario « "
        + ARCHETYPE_FR.getOrDefault(archetype, archetype)
        + " » a-t-il exposé la compétence "
        + weak
        + " ? Le P&L seul ne note pas la session.";
  }
}
