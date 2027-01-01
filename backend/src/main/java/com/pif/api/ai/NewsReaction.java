package com.pif.api.ai;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * What happens to a share's price around its real news: before, on and after the session they belong to.
 *
 * <p>An event study (MacKinlay 1997), the method of the pump-and-dump project (part I.3) applied to company news:
 *
 * <ul>
 *   <li>event: a share on a session with news (session as in {@link NewsSentiment}); its tone is the mean
 *       Loughran-McDonald tone of those headlines, positive, negative or neutral (no word of either list);</li>
 *   <li>abnormal return: the log return minus a market model fitted on sessions [−130, −11] against SPY, at least
 *       {@value #MIN_ESTIMATION} sessions without corporate action;</li>
 *   <li>windows: before = sum over [−5, −1], session = day 0, next session = +1, after = sum over [+1, +5];</li>
 *   <li>tests: the mean of each window is tested on the means of the sessions (shares hit by the same market day are
 *       not independent); the gap between positive and negative news is tested by shuffling the tones
 *       {@value #PERMUTATIONS} times (seed fixed).</li>
 * </ul>
 *
 * <p>Only sessions whose whole window [−130, +5] is already closed in the game are read: nothing comes from the
 * future of the replay.
 */
final class NewsReaction {

  static final int ESTIMATION_FROM = -130;
  static final int ESTIMATION_TO = -11;
  static final int MIN_ESTIMATION = 100;
  static final int WINDOW = 5;
  static final int PERMUTATIONS = 5000;
  static final long SEED = 20_261_224L;
  /** A move beyond two standard deviations of the share's own abnormal return. */
  static final double EXTREME = 2.0;
  static final int MIN_EVENTS = 30;
  static final LocalTime OPEN = LocalTime.of(9, 30);
  static final String MARKET_SYMBOL = "SPY";

  private NewsReaction() {}

  enum Tone {
    POSITIVE, NEGATIVE, NEUTRAL;

    static Tone of(double tone) {
      return tone > 0 ? POSITIVE : tone < 0 ? NEGATIVE : NEUTRAL;
    }
  }

  /** One share on one session with news; {@code ar} holds the abnormal returns of sessions −5 to +5. */
  record Event(String symbol, LocalDate date, Tone tone, int count, boolean outsideSession, double[] ar, double sigma) {
    double before() {
      double s = 0;
      for (int k = 0; k < WINDOW; k++) s += ar[k];
      return s;
    }

    double session() {
      return ar[WINDOW];
    }

    double next() {
      return ar[WINDOW + 1];
    }

    double after() {
      double s = 0;
      for (int k = WINDOW + 1; k <= 2 * WINDOW; k++) s += ar[k];
      return s;
    }
  }

  enum Window {
    BEFORE("Avant (5 séances)"), SESSION("Séance de la nouvelle"), NEXT("Séance suivante"), AFTER("Après (5 séances)");

    final String label;

    Window(String label) {
      this.label = label;
    }

    double of(Event e) {
      return switch (this) {
        case BEFORE -> e.before();
        case SESSION -> e.session();
        case NEXT -> e.next();
        case AFTER -> e.after();
      };
    }
  }

  /** The market return of each session: SPY, or the equal-weighted shares if SPY is not in the panel. */
  static double[] market(AiPanel panel) {
    int n = panel.calendar().size();
    for (AiPanel.Series s : panel.series()) {
      if (MARKET_SYMBOL.equals(s.symbol())) return returns(s);
    }
    double[] sum = new double[n];
    int[] count = new int[n];
    for (AiPanel.Series s : panel.series()) {
      double[] r = returns(s);
      for (int t = 0; t < n; t++) {
        if (Double.isFinite(r[t])) {
          sum[t] += r[t];
          count[t]++;
        }
      }
    }
    double[] m = new double[n];
    for (int t = 0; t < n; t++) m[t] = count[t] == 0 ? Double.NaN : sum[t] / count[t];
    return m;
  }

  /** Log returns; NaN on the first session, a missing close or a corporate action. */
  static double[] returns(AiPanel.Series s) {
    double[] x = s.logClose();
    double[] r = new double[x.length];
    r[0] = Double.NaN;
    for (int t = 1; t < x.length; t++) {
      double v = x[t] - x[t - 1];
      r[t] = Double.isFinite(v) && !s.corporate()[t] ? v : Double.NaN;
    }
    return r;
  }

  /** Abnormal returns of sessions t−5..t+5 and the residual standard deviation, or null if not measurable. */
  static double[] abnormal(double[] r, double[] m, int t, int lastIndex) {
    if (t + ESTIMATION_FROM < 1 || t + WINDOW > lastIndex) return null;
    double sx = 0;
    double sy = 0;
    int n = 0;
    for (int k = t + ESTIMATION_FROM; k <= t + ESTIMATION_TO; k++) {
      if (Double.isFinite(r[k]) && Double.isFinite(m[k])) {
        sx += m[k];
        sy += r[k];
        n++;
      }
    }
    if (n < MIN_ESTIMATION) return null;
    double mx = sx / n;
    double my = sy / n;
    double sxy = 0;
    double sxx = 0;
    for (int k = t + ESTIMATION_FROM; k <= t + ESTIMATION_TO; k++) {
      if (Double.isFinite(r[k]) && Double.isFinite(m[k])) {
        sxy += (m[k] - mx) * (r[k] - my);
        sxx += (m[k] - mx) * (m[k] - mx);
      }
    }
    if (!(sxx > 0)) return null;
    double beta = sxy / sxx;
    double alpha = my - beta * mx;
    double ss = 0;
    for (int k = t + ESTIMATION_FROM; k <= t + ESTIMATION_TO; k++) {
      if (Double.isFinite(r[k]) && Double.isFinite(m[k])) {
        double e = r[k] - alpha - beta * m[k];
        ss += e * e;
      }
    }
    double[] out = new double[2 * WINDOW + 2];
    for (int k = -WINDOW; k <= WINDOW; k++) {
      double v = r[t + k] - alpha - beta * m[t + k];
      if (!Double.isFinite(v)) return null;
      out[k + WINDOW] = v;
    }
    out[2 * WINDOW + 1] = Math.sqrt(ss / (n - 2));
    return out;
  }

  /** The measurable events, and the abnormal moves of the same shares on sessions without news (same period). */
  record Sample(List<Event> events, List<Double> quiet) {}

  static Sample sample(AiPanel panel, Map<String, Map<LocalDate, NewsSentiment.Day>> days, int lastIndex) {
    double[] m = market(panel);
    Map<LocalDate, Integer> index = new HashMap<>();
    for (int t = 0; t < panel.calendar().size(); t++) index.put(panel.calendar().get(t), t);
    List<Event> events = new ArrayList<>();
    int first = Integer.MAX_VALUE;
    int last = -1;
    for (AiPanel.Series s : panel.series()) {
      if (MARKET_SYMBOL.equals(s.symbol())) continue;
      double[] r = returns(s);
      for (var e : days.getOrDefault(s.symbol(), Map.of()).entrySet()) {
        Integer t = index.get(e.getKey());
        if (t == null) continue;
        double[] a = abnormal(r, m, t, lastIndex);
        if (a == null) continue;
        double[] ar = java.util.Arrays.copyOf(a, 2 * WINDOW + 1);
        events.add(new Event(s.symbol(), e.getKey(), Tone.of(e.getValue().tone()), e.getValue().count(),
            outsideSession(e.getValue()), ar, a[2 * WINDOW + 1]));
        first = Math.min(first, t);
        last = Math.max(last, t);
      }
    }
    List<Double> quiet = new ArrayList<>();
    if (last >= 0) {
      for (AiPanel.Series s : panel.series()) {
        Map<LocalDate, NewsSentiment.Day> own = days.get(s.symbol());
        if (own == null || MARKET_SYMBOL.equals(s.symbol())) continue;
        double[] r = returns(s);
        for (int t = first; t <= last; t++) {
          if (own.containsKey(panel.calendar().get(t))) continue;
          double[] a = abnormal(r, m, t, lastIndex);
          if (a != null) quiet.add(Math.abs(a[WINDOW]) / a[2 * WINDOW + 1]);
        }
      }
    }
    return new Sample(events, quiet);
  }

  /**
   * True when every headline of the day came out while New York was closed: the whole session return then follows
   * the news, none of it can be the move the news describes.
   */
  static boolean outsideSession(NewsSentiment.Day day) {
    for (NewsSentiment.Scored sc : day.items()) {
      ZonedDateTime local = sc.headline().publishedAt().atZone(NewsSentiment.NEW_YORK);
      LocalTime time = local.toLocalTime();
      boolean weekday = local.getDayOfWeek().getValue() <= 5;
      if (weekday && !time.isBefore(OPEN) && time.isBefore(NewsSentiment.CLOSE)) return false;
    }
    return true;
  }

  // --- Measures ---------------------------------------------------------------------------------------------------

  static Map<String, Object> measure(Sample sample) {
    List<Event> events = sample.events();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("events", events.size());
    body.put("sessions", events.stream().map(Event::date).distinct().count());
    events.stream().map(Event::date).min(LocalDate::compareTo).ifPresent(d -> body.put("from", d.toString()));
    events.stream().map(Event::date).max(LocalDate::compareTo).ifPresent(d -> body.put("to", d.toString()));
    Map<String, Object> byTone = new LinkedHashMap<>();
    for (Tone tone : Tone.values()) {
      List<Event> g = events.stream().filter(e -> e.tone() == tone).toList();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("events", g.size());
      if (g.size() >= MIN_EVENTS) {
        Map<String, Object> windows = new LinkedHashMap<>();
        for (Window w : Window.values()) windows.put(w.name(), window(g, w));
        m.put("windows", windows);
        m.put("path", path(g));
      }
      byTone.put(tone.name(), m);
    }
    body.put("byTone", byTone);
    body.put("gap", gaps(events, PERMUTATIONS));
    body.put("gapOutsideSession", gaps(events.stream().filter(Event::outsideSession).toList(), PERMUTATIONS));
    body.put("eventsOutsideSession", events.stream().filter(Event::outsideSession).count());
    body.put("extreme", extreme(events, sample.quiet()));
    body.put("neutralShare", events.isEmpty() ? null
        : round4(events.stream().filter(e -> e.tone() == Tone.NEUTRAL).count() / (double) events.size()));
    return body;
  }

  /** Mean (date-clustered t), share above zero with its Wilson interval. */
  static Map<String, Object> window(List<Event> g, Window w) {
    Map<LocalDate, double[]> byDate = new HashMap<>();
    int above = 0;
    double sum = 0;
    for (Event e : g) {
      double v = w.of(e);
      sum += v;
      if (v > 0) above++;
      double[] acc = byDate.computeIfAbsent(e.date(), k -> new double[2]);
      acc[0] += v;
      acc[1]++;
    }
    double[] means = byDate.values().stream().mapToDouble(a -> a[0] / a[1]).toArray();
    double t = tStatistic(means);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("label", w.label);
    m.put("mean", round6(sum / g.size()));
    m.put("t", Double.isFinite(t) ? round2(t) : null);
    m.put("p", Double.isFinite(t) ? round4(2 * (1 - normalCdf(Math.abs(t)))) : null);
    m.put("sessions", means.length);
    m.put("shareAbove", round4(above / (double) g.size()));
    double[] ci = wilson(above, g.size());
    m.put("shareAboveInterval", Map.of("lower", round4(ci[0]), "upper", round4(ci[1])));
    return m;
  }

  /** Mean cumulated abnormal return from session −5 to each session up to +5. */
  static List<Double> path(List<Event> g) {
    double[] cum = new double[2 * WINDOW + 1];
    for (Event e : g) {
      double c = 0;
      for (int k = 0; k <= 2 * WINDOW; k++) {
        c += e.ar()[k];
        cum[k] += c;
      }
    }
    List<Double> out = new ArrayList<>();
    for (double c : cum) out.add(round6(c / g.size()));
    return out;
  }

  /** Positive minus negative, per window, with the permutation p-value (tones shuffled across all events). */
  static Map<String, Object> gaps(List<Event> events, int permutations) {
    Map<String, Object> out = new LinkedHashMap<>();
    long pos = events.stream().filter(e -> e.tone() == Tone.POSITIVE).count();
    long neg = events.stream().filter(e -> e.tone() == Tone.NEGATIVE).count();
    out.put("events", events.size());
    if (pos < MIN_EVENTS || neg < MIN_EVENTS) return out;
    Tone[] labels = events.stream().map(Event::tone).toArray(Tone[]::new);
    for (Window w : Window.values()) {
      double[] x = events.stream().mapToDouble(w::of).toArray();
      double observed = diff(x, labels);
      SplittableRandom rng = new SplittableRandom(SEED + w.ordinal());
      Tone[] shuffled = labels.clone();
      int extreme = 0;
      for (int b = 0; b < permutations; b++) {
        for (int i = shuffled.length - 1; i > 0; i--) {
          int j = rng.nextInt(i + 1);
          Tone tmp = shuffled[i];
          shuffled[i] = shuffled[j];
          shuffled[j] = tmp;
        }
        if (Math.abs(diff(x, shuffled)) >= Math.abs(observed)) extreme++;
      }
      out.put(w.name(), Map.of("label", w.label, "gap", round6(observed),
          "p", round4((1 + extreme) / (double) (permutations + 1))));
    }
    return out;
  }

  private static double diff(double[] x, Tone[] labels) {
    double sp = 0;
    double sn = 0;
    int np = 0;
    int nn = 0;
    for (int i = 0; i < x.length; i++) {
      if (labels[i] == Tone.POSITIVE) {
        sp += x[i];
        np++;
      } else if (labels[i] == Tone.NEGATIVE) {
        sn += x[i];
        nn++;
      }
    }
    return sp / np - sn / nn;
  }

  /** Share of sessions whose abnormal move exceeds two standard deviations, with news and without. */
  static Map<String, Object> extreme(List<Event> events, List<Double> quiet) {
    long k1 = events.stream().filter(e -> Math.abs(e.session()) / e.sigma() > EXTREME).count();
    long k0 = quiet.stream().filter(v -> v > EXTREME).count();
    int n1 = events.size();
    int n0 = quiet.size();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("withNews", n1 == 0 ? null : round4(k1 / (double) n1));
    m.put("withNewsCount", n1);
    m.put("withoutNews", n0 == 0 ? null : round4(k0 / (double) n0));
    m.put("withoutNewsCount", n0);
    if (n1 > 0 && n0 > 0) {
      double p1 = k1 / (double) n1;
      double p0 = k0 / (double) n0;
      double pooled = (k1 + k0) / (double) (n1 + n0);
      double se = Math.sqrt(pooled * (1 - pooled) * (1.0 / n1 + 1.0 / n0));
      double z = se > 0 ? (p1 - p0) / se : Double.NaN;
      m.put("z", Double.isFinite(z) ? round2(z) : null);
      m.put("p", Double.isFinite(z) ? round4(1 - normalCdf(z)) : null);
    }
    return m;
  }

  // --- Small numerics ---------------------------------------------------------------------------------------------

  static double tStatistic(double[] v) {
    int n = v.length;
    if (n < 2) return Double.NaN;
    double mean = 0;
    for (double x : v) mean += x;
    mean /= n;
    double ss = 0;
    for (double x : v) ss += (x - mean) * (x - mean);
    double sd = Math.sqrt(ss / (n - 1));
    return sd > 0 ? mean / (sd / Math.sqrt(n)) : Double.NaN;
  }

  static double[] wilson(long k, long n) {
    if (n == 0) return new double[] {Double.NaN, Double.NaN};
    double z = 1.959963984540054;
    double p = k / (double) n;
    double d = 1 + z * z / n;
    double c = (p + z * z / (2.0 * n)) / d;
    double h = z * Math.sqrt(p * (1 - p) / n + z * z / (4.0 * n * n)) / d;
    return new double[] {Math.max(0, c - h), Math.min(1, c + h)};
  }

  /** Standard normal distribution function (erfc rational approximation, error below 1.2e-7). */
  static double normalCdf(double x) {
    double z = Math.abs(x) / Math.sqrt(2);
    double t = 1 / (1 + 0.5 * z);
    double erfc = t * Math.exp(-z * z - 1.26551223 + t * (1.00002368 + t * (0.37409196 + t * (0.09678418
        + t * (-0.18628806 + t * (0.27886807 + t * (-1.13520398 + t * (1.48851587 + t * (-0.82215223
        + t * 0.17087277)))))))));
    return x >= 0 ? 1 - erfc / 2 : erfc / 2;
  }

  static double round2(double v) {
    return Math.round(v * 100) / 100.0;
  }

  static double round4(double v) {
    return Math.round(v * 1e4) / 1e4;
  }

  static double round6(double v) {
    return Math.round(v * 1e6) / 1e6;
  }
}
