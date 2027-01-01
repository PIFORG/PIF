package com.pif.api.trading;

import com.pif.api.finance.Risk;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Risk-adjusted standing of a portfolio, used to rank players in challenges and rooms.
 *
 * <p><b>Ranking: the Sharpe ratio</b> (Sharpe 1966, 1994) of the session returns net of deposits and withdrawals:
 * SR = mean(r) / sd(r) · √252. Cash earns nothing in the game, so the risk-free rate is 0 (Conception, consistent with
 * the game). A ratio of return to risk removes the reward a raw return gives to an all-in bet in a short contest (tournament
 * risk-shifting: Brown, Harlow &amp; Starks 1996, Journal of Finance 51): concentrating on one share raises the risk as
 * much as the hoped-for return.
 *
 * <p>Shown beside it, not ranked on: the compounded return, the annualised volatility, the maximum drawdown, the
 * standard error of the Sharpe ratio for independent returns (Lo 2002, Financial Analysts Journal 58: √((1 + SR²/2)/T)
 * per session) and the effective number of positions 1/Σwᵢ² (wᵢ the weight of position i in the invested value; 1 for a
 * single share, n for n equal positions).
 *
 * <p>A portfolio is ranked once it has {@link #MIN_SESSIONS} session returns, the minimum the platform already asks for a
 * volatility ({@link Risk#MIN_VOLATILITY_RETURNS}). A portfolio that stayed in cash has no risk and no return: SR = 0.
 */
public final class RiskAdjusted {

  public static final int MIN_SESSIONS = Risk.MIN_VOLATILITY_RETURNS;
  public static final double SESSIONS_PER_YEAR = 252;

  private RiskAdjusted() {}

  /** Percentages are in % (2 decimals); the Sharpe ratio is annualised (2 decimals). */
  public record Score(int sessions, Double returnPct, Double volatilityPct, Double sharpe, Double sharpeStandardError,
      Double maxDrawdownPct, Double effectivePositions, boolean ranked, String reason) {

    public Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("sessions", sessions);
      m.put("returnPct", returnPct);
      m.put("volatilityPct", volatilityPct);
      m.put("sharpe", sharpe);
      m.put("sharpeStandardError", sharpeStandardError);
      m.put("maxDrawdownPct", maxDrawdownPct);
      m.put("effectivePositions", effectivePositions);
      m.put("ranked", ranked);
      m.put("reason", reason);
      return m;
    }

    @SuppressWarnings("unchecked")
    public static Score fromJson(Object raw) {
      if (!(raw instanceof Map<?, ?> m0)) return null;
      Map<String, Object> m = (Map<String, Object>) m0;
      return new Score(m.get("sessions") instanceof Number n ? n.intValue() : 0, num(m.get("returnPct")),
          num(m.get("volatilityPct")), num(m.get("sharpe")), num(m.get("sharpeStandardError")),
          num(m.get("maxDrawdownPct")), num(m.get("effectivePositions")), Boolean.TRUE.equals(m.get("ranked")),
          m.get("reason") == null ? null : String.valueOf(m.get("reason")));
    }

    private static Double num(Object o) {
      return o instanceof Number n ? n.doubleValue() : null;
    }
  }

  /**
   * {@code sessionReturns}: simple returns of each completed session, net of external flows (oldest first);
   * {@code positionValues}: market value of each position now (cash excluded).
   */
  public static Score of(double[] sessionReturns, Map<String, Double> positionValues) {
    int t = sessionReturns.length;
    Double effective = effectivePositions(positionValues);
    if (t == 0) {
      return new Score(0, null, null, null, null, null, effective, false,
          "Classé après " + MIN_SESSIONS + " séances terminées (0 pour l'instant).");
    }
    double growth = 1;
    double peak = 1;
    double drawdown = 0;
    double sum = 0;
    boolean allZero = true;
    for (double r : sessionReturns) {
      growth *= 1 + r;
      peak = Math.max(peak, growth);
      drawdown = Math.max(drawdown, 1 - growth / peak);
      sum += r;
      if (r != 0) allZero = false;
    }
    double mean = sum / t;
    Double sd = Risk.sampleStdDev(sessionReturns);
    Double sharpe = null;
    Double se = null;
    if (allZero) {
      sharpe = 0.0;
    } else if (sd != null && sd > 0) {
      double perSession = mean / sd;
      sharpe = perSession * Math.sqrt(SESSIONS_PER_YEAR);
      se = Math.sqrt((1 + perSession * perSession / 2) / t) * Math.sqrt(SESSIONS_PER_YEAR);
    }
    boolean ranked = t >= MIN_SESSIONS && sharpe != null;
    String reason = ranked ? null
        : t < MIN_SESSIONS ? "Classé après " + MIN_SESSIONS + " séances terminées (" + t + " pour l'instant)."
        : "Ratio de Sharpe non défini.";
    return new Score(t, round2((growth - 1) * 100), sd == null ? null : round2(sd * Math.sqrt(SESSIONS_PER_YEAR) * 100),
        sharpe == null ? null : round2(sharpe), se == null ? null : round2(se), round2(drawdown * 100), effective,
        ranked, reason);
  }

  /** 1/Σwᵢ² over positions of positive value; null without any position. */
  public static Double effectivePositions(Map<String, Double> positionValues) {
    double total = 0;
    for (double v : positionValues.values()) if (v > 0) total += v;
    if (total <= 0) return null;
    double hhi = 0;
    for (double v : positionValues.values()) {
      if (v > 0) hhi += (v / total) * (v / total);
    }
    return round2(1 / hhi);
  }

  /**
   * Orders two scores for a ranking: ranked before unranked, then higher Sharpe, then higher return.
   */
  public static int compare(Score a, Score b) {
    if (a == null || b == null) return a == null ? (b == null ? 0 : 1) : -1;
    if (a.ranked() != b.ranked()) return a.ranked() ? -1 : 1;
    int s = Double.compare(b.sharpe() == null ? Double.NEGATIVE_INFINITY : b.sharpe(),
        a.sharpe() == null ? Double.NEGATIVE_INFINITY : a.sharpe());
    if (s != 0) return s;
    return Double.compare(b.returnPct() == null ? Double.NEGATIVE_INFINITY : b.returnPct(),
        a.returnPct() == null ? Double.NEGATIVE_INFINITY : a.returnPct());
  }

  private static double round2(double v) {
    return Math.round(v * 100.0) / 100.0;
  }
}
