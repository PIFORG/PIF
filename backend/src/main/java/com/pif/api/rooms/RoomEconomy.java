package com.pif.api.rooms;

import com.pif.api.finance.Money;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Deterministic pedagogical economy for Market Rooms.
 * Three distinct balances: fictional capital, PMF (mastery points), virtual credit debt.
 * Conversion spends <em>convertible</em> PMF eligibility — lifetime learning points are never erased.
 */
public final class RoomEconomy {

  private RoomEconomy() {}

  /** Difficulty coefficients for PMF awards. */
  public static final double DIFF_BEGINNER = 1.00;
  public static final double DIFF_INTERMEDIATE = 1.20;
  public static final double DIFF_ADVANCED = 1.50;

  /** Default: 1 PMF → 5 DT virtuels (stored in {@link Rules#pointsToCapitalRate}). */
  public static final double DEFAULT_DT_PER_PMF = 5.0;

  public record Rules(
      double initialCapital,
      /** DT virtuels crédités par PMF converti (calibrage centralisé). */
      double pointsToCapitalRate,
      double maxConversionCapital,
      int conversionCooldownHours,
      double baseCreditLimitPct,
      double maxCreditOutstandingPct,
      int minLearningPointsForCredit,
      int maxParticipants,
      int durationMinutes,
      String marketScope,
      String crisisEpisodeId,
      String simStartDate,
      String simEndDate,
      String roomKind,
      String archiveMode,
      boolean agentEnabled,
      String sessionSalt,
      Map<String, Object> forecastScenario,
      int agentTickIndex,
      Map<String, Object> arenaState,
      /** When true, members share one team portfolio and trade via decisions. */
      boolean teamEnabled,
      int votesRequired) {

    public static Rules defaults() {
      return new Rules(
          100_000,
          DEFAULT_DT_PER_PMF,
          10_000,
          1,
          20.0,
          50.0,
          50,
          12,
          90,
          "FICTIONAL",
          null,
          null,
          null,
          null,
          null,
          false,
          null,
          null,
          0,
          null,
          false,
          1);
    }

    @SuppressWarnings("unchecked")
    public static Rules fromJson(Map<String, Object> raw) {
      Rules d = defaults();
      if (raw == null || raw.isEmpty()) return d;
      Map<String, Object> forecast = null;
      if (raw.get("forecastScenario") instanceof Map<?, ?> fm) {
        forecast = (Map<String, Object>) fm;
      }
      Map<String, Object> arena = null;
      if (raw.get("arenaState") instanceof Map<?, ?> am) {
        arena = (Map<String, Object>) am;
      }
      // Backward-compat: old rooms stored rate as "points per DT unit" (~10). Values ≥ 8 are treated as that old unit.
      double rawRate = num(raw.get("pointsToCapitalRate"), d.pointsToCapitalRate());
      double dtPerPmf = rawRate >= 8.0 ? DEFAULT_DT_PER_PMF : rawRate;
      return new Rules(
          num(raw.get("initialCapital"), d.initialCapital()),
          dtPerPmf,
          num(raw.get("maxConversionCapital"), d.maxConversionCapital()),
          (int) num(raw.get("conversionCooldownHours"), d.conversionCooldownHours()),
          num(raw.get("baseCreditLimitPct"), d.baseCreditLimitPct()),
          num(raw.get("maxCreditOutstandingPct"), d.maxCreditOutstandingPct()),
          (int) num(raw.get("minLearningPointsForCredit"), d.minLearningPointsForCredit()),
          (int) num(raw.get("maxParticipants"), d.maxParticipants()),
          (int) num(raw.get("durationMinutes"), d.durationMinutes()),
          str(raw.get("marketScope"), d.marketScope()),
          str(raw.get("crisisEpisodeId"), d.crisisEpisodeId()),
          str(raw.get("simStartDate"), d.simStartDate()),
          str(raw.get("simEndDate"), d.simEndDate()),
          str(raw.get("roomKind"), d.roomKind()),
          str(raw.get("archiveMode"), d.archiveMode()),
          bool(raw.get("agentEnabled"), d.agentEnabled()),
          str(raw.get("sessionSalt"), d.sessionSalt()),
          forecast,
          (int) num(raw.get("agentTickIndex"), d.agentTickIndex()),
          arena,
          bool(raw.get("teamEnabled"), d.teamEnabled()),
          Math.max(1, (int) num(raw.get("votesRequired"), d.votesRequired())));
    }

    public Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("initialCapital", initialCapital);
      m.put("pointsToCapitalRate", pointsToCapitalRate);
      m.put("dtPerPmf", pointsToCapitalRate);
      m.put("maxConversionCapital", maxConversionCapital);
      m.put("conversionCooldownHours", conversionCooldownHours);
      m.put("baseCreditLimitPct", baseCreditLimitPct);
      m.put("maxCreditOutstandingPct", maxCreditOutstandingPct);
      m.put("minLearningPointsForCredit", minLearningPointsForCredit);
      m.put("maxParticipants", maxParticipants);
      m.put("durationMinutes", durationMinutes);
      m.put("marketScope", marketScope);
      m.put("crisisEpisodeId", crisisEpisodeId);
      m.put("simStartDate", simStartDate);
      m.put("simEndDate", simEndDate);
      if (roomKind != null) m.put("roomKind", roomKind);
      if (archiveMode != null) m.put("archiveMode", archiveMode);
      m.put("agentEnabled", agentEnabled);
      if (sessionSalt != null) m.put("sessionSalt", sessionSalt);
      if (forecastScenario != null) m.put("forecastScenario", forecastScenario);
      m.put("agentTickIndex", agentTickIndex);
      if (arenaState != null && !arenaState.isEmpty()) m.put("arenaState", arenaState);
      m.put("teamEnabled", teamEnabled);
      m.put("votesRequired", votesRequired);
      m.put("disclaimer",
          "Capital, points et crédit sont fictifs : aucune transaction réelle. "
              + "1 point = " + pointsToCapitalRate + " DT fictifs (règle de la salle).");
      return m;
    }

    public Rules withAgentTick(int tick) {
      return new Rules(
          initialCapital, pointsToCapitalRate, maxConversionCapital, conversionCooldownHours,
          baseCreditLimitPct, maxCreditOutstandingPct, minLearningPointsForCredit, maxParticipants,
          durationMinutes, marketScope, crisisEpisodeId, simStartDate, simEndDate, roomKind,
          archiveMode, agentEnabled, sessionSalt, forecastScenario, tick, arenaState,
          teamEnabled, votesRequired);
    }

    public Rules withOverrides(
        String marketScope,
        String crisisEpisodeId,
        String simStartDate,
        String simEndDate,
        String roomKind,
        String archiveMode,
        boolean agentEnabled,
        String sessionSalt,
        Map<String, Object> forecastScenario) {
      return new Rules(
          initialCapital, pointsToCapitalRate, maxConversionCapital, conversionCooldownHours,
          baseCreditLimitPct, maxCreditOutstandingPct, minLearningPointsForCredit, maxParticipants,
          durationMinutes, marketScope, crisisEpisodeId, simStartDate, simEndDate, roomKind,
          archiveMode, agentEnabled, sessionSalt, forecastScenario, agentTickIndex, arenaState,
          teamEnabled, votesRequired);
    }

    public Rules withArena(int tick, Map<String, Object> arenaState) {
      return new Rules(
          initialCapital, pointsToCapitalRate, maxConversionCapital, conversionCooldownHours,
          baseCreditLimitPct, maxCreditOutstandingPct, minLearningPointsForCredit, maxParticipants,
          durationMinutes, marketScope, crisisEpisodeId, simStartDate, simEndDate, roomKind,
          archiveMode, agentEnabled, sessionSalt, forecastScenario, tick, arenaState,
          teamEnabled, votesRequired);
    }

    public Rules withTeam(boolean enabled, int votesRequired) {
      return new Rules(
          initialCapital, pointsToCapitalRate, maxConversionCapital, conversionCooldownHours,
          baseCreditLimitPct, maxCreditOutstandingPct, minLearningPointsForCredit, maxParticipants,
          durationMinutes, marketScope, crisisEpisodeId, simStartDate, simEndDate, roomKind,
          archiveMode, agentEnabled, sessionSalt, forecastScenario, agentTickIndex, arenaState,
          enabled, Math.max(1, votesRequired));
    }

    public Rules withConversionCap(double maxConversionCapital) {
      return new Rules(
          initialCapital, pointsToCapitalRate, maxConversionCapital, conversionCooldownHours,
          baseCreditLimitPct, maxCreditOutstandingPct, minLearningPointsForCredit, maxParticipants,
          durationMinutes, marketScope, crisisEpisodeId, simStartDate, simEndDate, roomKind,
          archiveMode, agentEnabled, sessionSalt, forecastScenario, agentTickIndex, arenaState,
          teamEnabled, votesRequired);
    }

    public long initialCapitalMillimes() {
      return (long) Money.toAmount(initialCapital);
    }

    public long maxConversionMillimes() {
      return (long) Money.toAmount(maxConversionCapital);
    }
  }

  /**
   * PMF = round(100 × scoreObtenu / scoreMaximum × coefficientDifficulté).
   * Scores are on a 0–100 scale when scoreMaximum ≤ 0 (treated as 100).
   */
  public static int computePmf(double scoreObtained, double scoreMaximum, double difficultyCoefficient) {
    double max = scoreMaximum > 0 ? scoreMaximum : 100.0;
    double ratio = Math.max(0, Math.min(1.0, scoreObtained / max));
    double coef = difficultyCoefficient > 0 ? difficultyCoefficient : DIFF_BEGINNER;
    return (int) Math.round(100.0 * ratio * coef);
  }

  public static double difficultyCoefficient(String level) {
    if (level == null) return DIFF_BEGINNER;
    return switch (level.trim().toUpperCase(Locale.ROOT)) {
      case "INTERMEDIATE", "INTERMEDIAIRE", "LEARNER" -> DIFF_INTERMEDIATE;
      case "ADVANCED", "AVANCE", "EXPERT", "COMMANDER", "COMMANDANT" -> DIFF_ADVANCED;
      default -> DIFF_BEGINNER;
    };
  }

  /** Credit ceiling in millimes based on rules + learning points (no opaque scoring). */
  public static long creditCeilingMillimes(Rules rules, int learningPoints, long alreadyDrawn) {
    long base = (long) Math.round(rules.initialCapitalMillimes() * (rules.baseCreditLimitPct() / 100.0));
    if (learningPoints < rules.minLearningPointsForCredit()) return 0;
    int extraBuckets = Math.max(0, (learningPoints - rules.minLearningPointsForCredit()) / 100);
    long bonus = (long) Math.round(rules.initialCapitalMillimes() * 0.05 * Math.min(extraBuckets, 4));
    long ceiling = Math.min(
        base + bonus,
        (long) Math.round(rules.initialCapitalMillimes() * (rules.maxCreditOutstandingPct() / 100.0)));
    return Math.max(0, ceiling - alreadyDrawn);
  }

  /** Capital millimes from converting {@code pmfToSpend} at the room's DT-per-PMF rate, capped. */
  public static long conversionCapitalMillimes(Rules rules, int pmfToSpend) {
    if (pmfToSpend <= 0 || rules.pointsToCapitalRate() <= 0) return 0;
    double capitalDt = pmfToSpend * rules.pointsToCapitalRate();
    long millimes = (long) Money.toAmount(capitalDt);
    return Math.min(millimes, rules.maxConversionMillimes());
  }

  public static int pointsNeededForCapital(Rules rules, double capitalDesired) {
    if (rules.pointsToCapitalRate() <= 0) return Integer.MAX_VALUE;
    return (int) Math.ceil(capitalDesired / rules.pointsToCapitalRate());
  }

  /**
   * Trading return excluding external capital (point conversions + outstanding credit).
   * tradingReturn = (grossEquity − externalCapital − initialCapital) / initialCapital.
   */
  public static double tradingReturnPct(double grossEquity, double initialCapital, double externalCapital) {
    double base = Math.max(1.0, initialCapital);
    return ((grossEquity - externalCapital - initialCapital) / base) * 100.0;
  }

  /**
   * Indice de Performance Globale / 100 (Market Trading Room — not a universal market standard).
   * IPG = 0.35·P + 0.25·R + 0.20·C + 0.10·D + 0.10·K
   */
  public static double ipg(
      double tradingReturnPct,
      double maxDrawdownPct,
      int learningPoints,
      int missionsCompleted,
      boolean tradingLocked,
      double cooperationOrJustificationScore) {
    double p = performanceComponent(tradingReturnPct);
    double r = riskComponent(maxDrawdownPct);
    double c = knowledgeComponent(learningPoints, missionsCompleted);
    double d = disciplineComponent(tradingLocked);
    double k = clamp(cooperationOrJustificationScore, 0, 100);
    return round1(0.35 * p + 0.25 * r + 0.20 * c + 0.10 * d + 0.10 * k);
  }

  /** @deprecated Prefer {@link #ipg}; kept for call-site compatibility during migration. */
  public static double pedagogicalScore(
      double tradingReturnPct,
      double maxDrawdownPct,
      int learningPoints,
      int missionsCompleted,
      boolean tradingLocked) {
    return ipg(tradingReturnPct, maxDrawdownPct, learningPoints, missionsCompleted, tradingLocked, 70);
  }

  public static Map<String, Object> ipgBreakdown(
      double tradingReturnPct,
      double maxDrawdownPct,
      int learningPoints,
      int missionsCompleted,
      boolean tradingLocked,
      double cooperationOrJustificationScore) {
    double p = performanceComponent(tradingReturnPct);
    double r = riskComponent(maxDrawdownPct);
    double c = knowledgeComponent(learningPoints, missionsCompleted);
    double d = disciplineComponent(tradingLocked);
    double k = clamp(cooperationOrJustificationScore, 0, 100);
    double total = round1(0.35 * p + 0.25 * r + 0.20 * c + 0.10 * d + 0.10 * k);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("ipg", total);
    m.put("components", Map.of(
        "performance", Map.of("value", round1(p), "weight", 0.35, "rule",
            "50 + 2×rendement trading % (hors apports), borné [0,100]"),
        "risk", Map.of("value", round1(r), "weight", 0.25, "rule",
            "100 − 4×perte maximale % (séances terminées), borné [0,100]"),
        "knowledge", Map.of("value", round1(c), "weight", 0.20, "rule",
            "points/2 + 8×missions validées, borné [0,100]"),
        "discipline", Map.of("value", round1(d), "weight", 0.10, "rule",
            "80 si trading libre, 35 si verrouillé"),
        "cooperation", Map.of("value", round1(k), "weight", 0.10, "rule",
            "Solo: qualité des justifications; équipe: participation aux votes")));
    m.put("inputs", Map.of(
        "tradingReturnPct", tradingReturnPct,
        "maxDrawdownPct", maxDrawdownPct,
        "learningPoints", learningPoints,
        "missionsCompleted", missionsCompleted,
        "tradingLocked", tradingLocked,
        "cooperationScore", cooperationOrJustificationScore));
    m.put("limits",
        "Ce bilan pédagogique est propre au simulateur : ce n'est pas une mesure financière reconnue. "
            + "Le rendement exclut les points convertis et le crédit. Le bilan n'est pas fiable "
            + "si des cours manquent.");
    return m;
  }

  public static Map<String, Object> scoreExplanation() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("fr",
        "Classement au ratio de Sharpe : rendement moyen par séance ÷ son écart-type, annualisé, hors apports "
            + "(points convertis, crédit). Tout miser sur un titre augmente le risque autant que le gain espéré. "
            + "Classé après 5 séances terminées. Le bilan pédagogique est affiché à part et ne classe personne : "
            + "35 % performance + 25 % risque (perte maximale mesurée) + 20 % connaissances + 10 % discipline "
            + "+ 10 % coopération.");
    m.put("ranking", "SHARPE");
    m.put("weights", Map.of(
        "performance", 0.35,
        "risk", 0.25,
        "knowledge", 0.20,
        "discipline", 0.10,
        "cooperation", 0.10));
    m.put("name", "Bilan pédagogique");
    return m;
  }

  public static String levelFromPoints(int points) {
    if (points >= 800) return "EXPERT";
    if (points >= 400) return "ADVANCED";
    if (points >= 200) return "INTERMEDIATE";
    if (points >= 50) return "LEARNER";
    return "BEGINNER";
  }

  /** Conversion cap by room mode (central calibration). */
  public static double conversionCapForMode(String mode) {
    if (mode == null) return 10_000;
    return switch (mode.toUpperCase(Locale.ROOT)) {
      case "COMPETITION" -> 5_000;
      case "CLASSROOM" -> 5_000;
      case "LEARNING" -> 5_000; // group default; solo may raise via rules
      default -> 10_000; // PRACTICE / solo lab
    };
  }

  private static double performanceComponent(double tradingReturnPct) {
    return clamp(50 + tradingReturnPct * 2.0, 0, 100);
  }

  private static double riskComponent(double maxDrawdownPct) {
    return clamp(100 - Math.abs(maxDrawdownPct) * 4.0, 0, 100);
  }

  private static double knowledgeComponent(int learningPoints, int missionsCompleted) {
    return clamp(learningPoints / 2.0 + missionsCompleted * 8.0, 0, 100);
  }

  private static double disciplineComponent(boolean tradingLocked) {
    return tradingLocked ? 35 : 80;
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

  private static String str(Object v, String fallback) {
    return v == null ? fallback : String.valueOf(v);
  }

  private static boolean bool(Object v, boolean fallback) {
    if (v instanceof Boolean b) return b;
    if (v instanceof String s) return Boolean.parseBoolean(s);
    return fallback;
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  private static double round1(double v) {
    return Math.round(v * 10.0) / 10.0;
  }
}
