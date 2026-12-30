package com.pif.api.actuarial;

import java.util.ArrayList;
import java.util.List;

/**
 * Page's CUSUM on standardised observations z_t = (x_t − μ̂)/σ̂, μ̂ and σ̂ estimated on an earlier window only:
 *
 * <pre>S⁺_t = max(0, S⁺_{t−1} + z_t − k)    S⁻_t = max(0, S⁻_{t−1} − z_t − k)    signal if max(S⁺_t, S⁻_t) &gt; h</pre>
 *
 * <p>Each step reads z_t alone: a value at t never depends on a later observation. A missing observation (NaN) leaves
 * both statistics unchanged and is reported as such. After a signal both statistics restart at 0, so repeated signals
 * are counted separately. A one-sided monitor ({@code twoSided = false}) keeps S⁻ at 0.
 *
 * <p>The threshold h comes from the in-control average run length ARL₀ (the mean number of observations before a
 * false signal on N(0, 1) data), by Siegmund's approximation for a one-sided CUSUM, b = h + 1.166:
 * ARL₀ ≈ (e^{2kb} − 2kb − 1)/(2k²). Two one-sided CUSUMs together signal twice as often, so a two-sided monitor
 * uses 2·ARL₀ for each side.
 */
final class Cusum {

  /** Conception: k = δ/2 is the optimal reference value to detect a mean shift of δ = 1 standard deviation. */
  static final double K = 0.5;

  private static final double SIEGMUND_CORRECTION = 1.166;

  enum Phase { ESTIMATION, MISSING, MONITORED }

  record Point(int index, Double value, Double z, double up, double down, boolean signal, Phase phase) {}

  record Result(boolean sufficient, int estimationCount, int requiredEstimation, double mean, double sd, double k,
      double h, List<Point> points, List<Integer> signals) {}

  private Cusum() {}

  /** Siegmund's approximation of the in-control ARL of a one-sided CUSUM on N(0, 1) observations. */
  static double arl0(double k, double h) {
    double b = h + SIEGMUND_CORRECTION;
    return (Math.exp(2 * k * b) - 2 * k * b - 1) / (2 * k * k);
  }

  /** Threshold h whose one-sided ARL₀ equals {@code arl0}, by bisection (the ARL grows with h). */
  static double threshold(double k, double arl0) {
    if (!(arl0 > 1)) throw new IllegalArgumentException("ARL0 must exceed 1");
    double lo = 0;
    double hi = 50;
    for (int i = 0; i < 100; i++) {
      double mid = (lo + hi) / 2;
      if (arl0(k, mid) < arl0) lo = mid;
      else hi = mid;
    }
    return (lo + hi) / 2;
  }

  /**
   * Runs the monitor on {@code x}: indices [0, estimationEnd) estimate μ̂ and σ̂ (sample standard deviation), indices
   * [estimationEnd, x.length) are monitored. With fewer than {@code requiredEstimation} valid observations in the
   * estimation window, or σ̂ = 0, nothing is monitored and {@code sufficient} is false.
   */
  static Result run(double[] x, int estimationEnd, int requiredEstimation, double k, double h, boolean twoSided) {
    if (estimationEnd < 0 || estimationEnd > x.length) throw new IllegalArgumentException("estimation window");
    int n = 0;
    double sum = 0;
    for (int i = 0; i < estimationEnd; i++) {
      if (Double.isFinite(x[i])) {
        n++;
        sum += x[i];
      }
    }
    double mean = n > 0 ? sum / n : Double.NaN;
    double squares = 0;
    for (int i = 0; i < estimationEnd; i++) if (Double.isFinite(x[i])) squares += (x[i] - mean) * (x[i] - mean);
    double sd = n > 1 ? Math.sqrt(squares / (n - 1)) : Double.NaN;
    boolean sufficient = n >= requiredEstimation && sd > 0;

    List<Point> points = new ArrayList<>(x.length);
    List<Integer> signals = new ArrayList<>();
    double up = 0;
    double down = 0;
    for (int i = 0; i < x.length; i++) {
      Double value = Double.isFinite(x[i]) ? x[i] : null;
      if (i < estimationEnd || !sufficient) {
        points.add(new Point(i, value, null, 0, 0, false, i < estimationEnd ? Phase.ESTIMATION : Phase.MISSING));
        continue;
      }
      if (value == null) {
        points.add(new Point(i, null, null, up, down, false, Phase.MISSING));
        continue;
      }
      double z = (value - mean) / sd;
      up = Math.max(0, up + z - k);
      down = twoSided ? Math.max(0, down - z - k) : 0;
      boolean signal = Math.max(up, down) > h;
      points.add(new Point(i, value, z, up, down, signal, Phase.MONITORED));
      if (signal) {
        signals.add(i);
        up = 0;
        down = 0;
      }
    }
    return new Result(sufficient, n, requiredEstimation, mean, sd, k, h, points, signals);
  }
}
