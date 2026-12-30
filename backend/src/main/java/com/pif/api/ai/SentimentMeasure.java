package com.pif.api.ai;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Does the tone of a share's news go with its return? Two questions, on the sessions that have news:
 *
 * <ul>
 *   <li>the same session: the tone of the news known at the close of t against the return of t, a check that the
 *       tone reads something real (Tetlock 2007 finds news tone and same-day returns move together);</li>
 *   <li>the next session: the same tone against the return of t+1, the only one a player could use.</li>
 * </ul>
 *
 * <p>Each session gives a rank correlation across the shares that have news (from {@value #MIN_SHARES} shares on);
 * its mean over the sessions is tested with t = mean / (sd / √sessions), as in Fama and MacBeth (1973). The
 * cross-section removes what moves the whole market that day. The mean next-session return after positive and after
 * negative news is shown too, with Welch's t.
 */
final class SentimentMeasure {

  /** Fewer shares with news on a session give no usable rank correlation. */
  static final int MIN_SHARES = 5;

  private SentimentMeasure() {}

  record Point(String symbol, LocalDate date, double tone, int count, double sameDay, double nextDay) {}

  /** The sessions with news, with both returns known (no corporate action, both sessions real). */
  static List<Point> points(AiPanel panel, Map<String, Map<LocalDate, NewsSentiment.Day>> days, int lastIndex) {
    List<Point> out = new ArrayList<>();
    Map<LocalDate, Integer> index = new HashMap<>();
    for (int t = 0; t < panel.calendar().size(); t++) index.put(panel.calendar().get(t), t);
    for (AiPanel.Series s : panel.series()) {
      for (var e : days.getOrDefault(s.symbol(), Map.of()).entrySet()) {
        Integer t = index.get(e.getKey());
        if (t == null || t < 1 || t + 1 > lastIndex) continue;
        double[] x = s.logClose();
        if (s.corporate()[t] || s.corporate()[t + 1]) continue;
        double r0 = x[t] - x[t - 1];
        double r1 = x[t + 1] - x[t];
        if (!Double.isFinite(r0) || !Double.isFinite(r1)) continue;
        out.add(new Point(s.symbol(), e.getKey(), e.getValue().tone(), e.getValue().count(), r0, r1));
      }
    }
    return out;
  }

  static Map<String, Object> measure(List<Point> points) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("observations", points.size());
    m.put("sameSession", crossSection(points, true));
    m.put("nextSession", crossSection(points, false));
    m.put("nextSessionBySign", bySign(points));
    return m;
  }

  private static Map<String, Object> crossSection(List<Point> points, boolean sameDay) {
    Map<LocalDate, List<Point>> bySession = new HashMap<>();
    for (Point p : points) bySession.computeIfAbsent(p.date(), k -> new ArrayList<>()).add(p);
    List<Double> ics = new ArrayList<>();
    for (List<Point> day : bySession.values()) {
      if (day.size() < MIN_SHARES) continue;
      List<double[]> pairs = new ArrayList<>();
      for (Point p : day) pairs.add(new double[] {p.tone(), sameDay ? p.sameDay() : p.nextDay()});
      double ic = AiModelRegistry.spearman(pairs);
      if (Double.isFinite(ic)) ics.add(ic);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    int n = ics.size();
    double mean = ics.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
    double sd = n < 2 ? Double.NaN : Math.sqrt(ics.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / (n - 1));
    m.put("sessions", n);
    m.put("ic", n == 0 ? null : round4(mean));
    m.put("icT", n < 2 || !(sd > 0) ? null : round2(mean / (sd / Math.sqrt(n))));
    return m;
  }

  private static Map<String, Object> bySign(List<Point> points) {
    List<Double> up = new ArrayList<>();
    List<Double> down = new ArrayList<>();
    for (Point p : points) {
      if (p.tone() > 0) up.add(p.nextDay());
      else if (p.tone() < 0) down.add(p.nextDay());
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("positiveNews", up.size());
    m.put("negativeNews", down.size());
    m.put("meanAfterPositive", up.isEmpty() ? null : round6(mean(up)));
    m.put("meanAfterNegative", down.isEmpty() ? null : round6(mean(down)));
    double se = Math.sqrt(variance(up) / up.size() + variance(down) / down.size());
    m.put("differenceT", up.size() < 2 || down.size() < 2 || !(se > 0) ? null : round2((mean(up) - mean(down)) / se));
    return m;
  }

  private static double mean(List<Double> v) {
    return v.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
  }

  private static double variance(List<Double> v) {
    if (v.size() < 2) return Double.NaN;
    double m = mean(v);
    return v.stream().mapToDouble(x -> (x - m) * (x - m)).sum() / (v.size() - 1);
  }

  private static double round2(double v) {
    return Math.round(v * 100.0) / 100.0;
  }

  private static double round4(double v) {
    return Math.round(v * 10_000.0) / 10_000.0;
  }

  private static double round6(double v) {
    return Math.round(v * 1_000_000.0) / 1_000_000.0;
  }
}
