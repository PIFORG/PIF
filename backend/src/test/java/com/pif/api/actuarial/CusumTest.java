package com.pif.api.actuarial;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CusumTest {

  private static final double H = Cusum.threshold(Cusum.K, 2 * MarketIntegrity.ARL0_HOURS);

  /** 100 estimation values of mean 0 and standard deviation 1 (alternating ±1), then {@code tail}. */
  private static double[] series(double... tail) {
    double[] x = new double[100 + tail.length];
    for (int i = 0; i < 100; i++) x[i] = i % 2 == 0 ? 1 : -1;
    System.arraycopy(tail, 0, x, 100, tail.length);
    return x;
  }

  private static Cusum.Result run(double[] x) {
    return Cusum.run(x, 100, 75, Cusum.K, H, true);
  }

  @Test
  void stableSeriesGivesNoSignal() {
    double[] tail = new double[500];
    for (int i = 0; i < tail.length; i++) tail[i] = i % 2 == 0 ? 0.9 : -0.9;
    Cusum.Result r = run(series(tail));
    assertTrue(r.sufficient());
    assertTrue(r.signals().isEmpty());
  }

  @Test
  void shiftOfTwoDeviationsSignalsAfterTheExpectedNumberOfSteps() {
    double[] tail = new double[20];
    Arrays.fill(tail, 10, 20, 2.0);
    Cusum.Result r = run(series(tail));
    // σ̂ of ±1 over 100 values is sqrt(100/99); each shifted step adds z − k to S⁺.
    double step = 2.0 / Math.sqrt(100.0 / 99) - Cusum.K;
    int expected = 100 + 10 + (int) Math.ceil(H / step) - 1;
    assertEquals(expected, r.signals().getFirst());
    assertTrue(r.points().get(expected).up() > H);
  }

  @Test
  void fallOfTwoDeviationsSignalsOnTheLowerSide() {
    double[] tail = new double[10];
    Arrays.fill(tail, -2.0);
    Cusum.Result r = run(series(tail));
    int i = r.signals().getFirst();
    assertTrue(r.points().get(i).down() > H);
    assertEquals(0, r.points().get(i).up());
  }

  @Test
  void tooFewEstimationValuesMonitorsNothing() {
    double[] x = series(5, 5, 5, 5, 5, 5, 5);
    for (int i = 0; i < 40; i++) x[i] = Double.NaN;
    Cusum.Result r = run(x);
    assertFalse(r.sufficient());
    assertEquals(60, r.estimationCount());
    assertTrue(r.signals().isEmpty());
    assertTrue(r.points().subList(100, x.length).stream().allMatch(p -> p.phase() == Cusum.Phase.MISSING));
  }

  @Test
  void missingValueLeavesTheStatisticUnchanged() {
    Cusum.Result r = run(series(1.5, Double.NaN, 1.5));
    Cusum.Point before = r.points().get(100);
    Cusum.Point gap = r.points().get(101);
    assertEquals(Cusum.Phase.MISSING, gap.phase());
    assertEquals(before.up(), gap.up());
    assertEquals(before.up() + (1.5 / Math.sqrt(100.0 / 99) - Cusum.K), r.points().get(102).up(), 1e-12);
  }

  @Test
  void laterObservationsChangeNeitherEstimatesNorEarlierPoints() {
    double[] a = series(0.3, -0.2, 0.8, 0.1, 0.4);
    double[] b = a.clone();
    b[103] = 50;
    b[104] = -50;
    Cusum.Result ra = run(a);
    Cusum.Result rb = run(b);
    assertEquals(ra.mean(), rb.mean());
    assertEquals(ra.sd(), rb.sd());
    assertEquals(ra.points().subList(0, 103), rb.points().subList(0, 103));
  }

  @Test
  void sameInputSameResult() {
    double[] x = series(0.3, 2.5, 2.5, 2.5, -1, 3);
    assertEquals(run(x), run(x));
  }

  @Test
  void thresholdInvertsTheSiegmundApproximation() {
    // Siegmund gives about 338 for k = 0.5, h = 4; the exact in-control ARL is 336 (Hawkins & Olwell, 1998).
    assertEquals(336, Cusum.arl0(0.5, 4), 336 * 0.02);
    assertEquals(4, Cusum.threshold(0.5, Cusum.arl0(0.5, 4)), 1e-9);
  }

  @Test
  void simulatedRunLengthMatchesTheTargetArl() {
    double h = Cusum.threshold(Cusum.K, 200);
    Random rng = new Random(7);
    int runs = 3000;
    double total = 0;
    for (int r = 0; r < runs; r++) {
      double s = 0;
      int t = 0;
      do {
        t++;
        s = Math.max(0, s + rng.nextGaussian() - Cusum.K);
      } while (s <= h);
      total += t;
    }
    assertEquals(200, total / runs, 200 * 0.08);
  }
}
