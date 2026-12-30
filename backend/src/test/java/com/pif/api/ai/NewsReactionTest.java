package com.pif.api.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class NewsReactionTest {

  static final int N = 300;

  static List<LocalDate> calendar() {
    List<LocalDate> c = new ArrayList<>();
    LocalDate d = LocalDate.of(2026, 1, 5);
    while (c.size() < N) {
      if (d.getDayOfWeek().getValue() <= 5) c.add(d);
      d = d.plusDays(1);
    }
    return c;
  }

  /** A share that follows the market exactly (alpha 0.0002, beta 1.5), plus given extra moves. */
  static AiPanel.Series share(String symbol, double[] market, Map<Integer, Double> extra, boolean[] corporate) {
    double[] x = new double[N];
    for (int t = 1; t < N; t++) x[t] = x[t - 1] + 0.0002 + 1.5 * market[t] + extra.getOrDefault(t, 0.0);
    return new AiPanel.Series(symbol, symbol, symbol, x, new double[N], new boolean[N], corporate);
  }

  static double[] marketReturns(long seed) {
    Random rng = new Random(seed);
    double[] m = new double[N];
    for (int t = 1; t < N; t++) m[t] = 0.01 * rng.nextGaussian();
    return m;
  }

  static AiPanel.Series spy(double[] m) {
    double[] x = new double[N];
    for (int t = 1; t < N; t++) x[t] = x[t - 1] + m[t];
    return new AiPanel.Series("SPY", "SPY", "SPY", x, new double[N], new boolean[N], new boolean[N]);
  }

  static NewsSentiment.Day day(double tone, LocalDate date, int hour) {
    var h = new NewsSentiment.Headline(ZonedDateTime.of(date, LocalTime.of(hour, 0), NewsSentiment.NEW_YORK)
        .toInstant(), "titre", "https://example.test", List.of("A"));
    return new NewsSentiment.Day(tone, List.of(new NewsSentiment.Scored(h, null)));
  }

  @Test
  void aShareThatOnlyFollowsTheMarketHasNoAbnormalReturn() {
    double[] m = marketReturns(1);
    AiPanel.Series a = share("A", m, Map.of(), new boolean[N]);
    double[] ar = NewsReaction.abnormal(NewsReaction.returns(a), m, 200, N - 1);
    assertNotNull(ar);
    for (int k = 0; k <= 2 * NewsReaction.WINDOW; k++) assertEquals(0, ar[k], 1e-12);
  }

  @Test
  void aJumpOnTheNewsSessionIsMeasuredExactly() {
    double[] m = marketReturns(2);
    AiPanel.Series a = share("A", m, Map.of(200, 0.05, 198, 0.01), new boolean[N]);
    double[] ar = NewsReaction.abnormal(NewsReaction.returns(a), m, 200, N - 1);
    assertEquals(0.05, ar[NewsReaction.WINDOW], 1e-12);
    assertEquals(0.01, ar[NewsReaction.WINDOW - 2], 1e-12);
  }

  @Test
  void nothingFromTheFutureOfTheGameIsRead() {
    double[] m = marketReturns(3);
    AiPanel.Series a = share("A", m, Map.of(), new boolean[N]);
    double[] r = NewsReaction.returns(a);
    assertNotNull(NewsReaction.abnormal(r, m, 200, 205));
    assertNull(NewsReaction.abnormal(r, m, 200, 204), "session +5 not closed yet");
    assertNull(NewsReaction.abnormal(r, m, 100, N - 1), "estimation window would start before the data");
  }

  @Test
  void aCorporateActionInTheWindowExcludesTheEvent() {
    double[] m = marketReturns(4);
    boolean[] corporate = new boolean[N];
    corporate[203] = true;
    AiPanel.Series a = share("A", m, Map.of(), corporate);
    assertNull(NewsReaction.abnormal(NewsReaction.returns(a), m, 200, N - 1));
  }

  @Test
  void positiveAndNegativeNewsAreSeparatedAndTheGapIsSignificant() {
    double[] m = marketReturns(5);
    List<LocalDate> cal = calendar();
    Map<Integer, Double> extraA = new HashMap<>();
    Map<LocalDate, NewsSentiment.Day> daysA = new HashMap<>();
    for (int t = 140; t < 290; t++) {
      boolean positive = t % 2 == 0;
      extraA.put(t, positive ? 0.01 : -0.01);
      daysA.put(cal.get(t), day(positive ? 0.5 : -0.5, cal.get(t), 18));
    }
    AiPanel panel = new AiPanel(AiMarket.US, cal, List.of(spy(m), share("A", m, extraA, new boolean[N])));
    var sample = NewsReaction.sample(panel, Map.of("A", daysA), N - 1);
    assertTrue(sample.events().size() > 100);
    var gap = NewsReaction.gaps(sample.events(), 500);
    @SuppressWarnings("unchecked")
    var session = (Map<String, Object>) gap.get("SESSION");
    assertTrue((double) session.get("gap") > 0.015, "positive minus negative ≈ +2 %");
    assertTrue((double) session.get("p") < 0.01);
    assertTrue(sample.events().stream().allMatch(NewsReaction.Event::outsideSession));
  }

  @Test
  void identicalTonesGiveNoSignificantGap() {
    double[] m = marketReturns(6);
    List<LocalDate> cal = calendar();
    Random rng = new Random(7);
    Map<Integer, Double> extra = new HashMap<>();
    Map<LocalDate, NewsSentiment.Day> days = new HashMap<>();
    for (int t = 140; t < 290; t++) {
      extra.put(t, 0.01 * rng.nextGaussian());
      days.put(cal.get(t), day(rng.nextBoolean() ? 0.5 : -0.5, cal.get(t), 18));
    }
    AiPanel panel = new AiPanel(AiMarket.US, cal, List.of(spy(m), share("A", m, extra, new boolean[N])));
    var gap = NewsReaction.gaps(NewsReaction.sample(panel, Map.of("A", days), N - 1).events(), 500);
    @SuppressWarnings("unchecked")
    var session = (Map<String, Object>) gap.get("SESSION");
    assertTrue((double) session.get("p") > 0.01, "random tones carry no signal");
  }

  @Test
  void theCumulatedPathEndsAtBeforePlusSessionPlusAfter() {
    double[] ar = {0.01, -0.02, 0.0, 0.005, 0.0, 0.03, -0.01, 0.0, 0.002, 0.0, 0.001};
    var e = new NewsReaction.Event("A", LocalDate.of(2026, 6, 1), NewsReaction.Tone.POSITIVE, 1, true, ar, 0.01);
    List<Double> path = NewsReaction.path(List.of(e));
    assertEquals(e.before() + e.session() + e.after(), path.get(path.size() - 1), 1e-6);
    assertEquals(e.after(), -0.007 + 0.0, 1e-12);
  }

  @Test
  void headlinesDuringTheSessionAreNotOutsideIt() {
    LocalDate monday = LocalDate.of(2026, 6, 1);
    assertFalse(NewsReaction.outsideSession(day(0.5, monday, 10)));
    assertTrue(NewsReaction.outsideSession(day(0.5, monday, 18)));
    assertTrue(NewsReaction.outsideSession(day(0.5, monday.minusDays(2), 11)), "Saturday");
  }

  @Test
  void extremeMovesAreCountedWithAndWithoutNews() {
    double[] ar = new double[11];
    ar[5] = 0.05;
    var big = new NewsReaction.Event("A", LocalDate.of(2026, 6, 1), NewsReaction.Tone.NEUTRAL, 1, true, ar, 0.01);
    var small = new NewsReaction.Event("A", LocalDate.of(2026, 6, 2), NewsReaction.Tone.NEUTRAL, 1, true,
        new double[11], 0.01);
    var m = NewsReaction.extreme(List.of(big, small), List.of(0.5, 0.5, 3.0, 0.1));
    assertEquals(0.5, m.get("withNews"));
    assertEquals(0.25, m.get("withoutNews"));
  }

  @Test
  void numericsAgreeWithKnownValues() {
    assertEquals(0.975, NewsReaction.normalCdf(1.959964), 1e-6);
    assertEquals(0.5, NewsReaction.normalCdf(0), 1e-7);
    double[] ci = NewsReaction.wilson(50, 100);
    assertEquals(0.4038, ci[0], 1e-4);
    assertEquals(0.5962, ci[1], 1e-4);
  }
}
