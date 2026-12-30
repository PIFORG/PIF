package com.pif.api.rooms;

import com.pif.api.market.BvmtReplay.Footprint;
import com.pif.api.market.SimulatedMarketProvider;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * After a shock, the price keeps moving more than usual for a few sessions, less and less: volatility clusters
 * (Mandelbrot 1963; Engle 1982). Two measured laws, one per kind of move:
 * <ul>
 *   <li>A share's own jump (an Arena news item, a crash on one share): its own variance rises by c·J² the next
 *   session, then is multiplied by φ each session. Measured on the 552 jumps of the BVMT shares 2022-2026
 *   (market-data/calibration/jump-aftermath.py, "volatility_after"): c = 0.187 (95 % CI 0.152-0.226), φ = 0.526
 *   (0.371-0.629), half-life 1.1 sessions; no measured difference between falls and rises.</li>
 *   <li>A market crash: the market's variance follows the GJR-GARCH(1,1)-t measured on the index (Glosten,
 *   Jagannathan and Runkle 1993; calibrate.py step 8, sample 2018-2023, the COVID crash included): after a fall ε,
 *   h rises by (α + γ)·ε², then is multiplied each session by its persistence α + γ/2 + β = 0.739 (half-life 2.3
 *   sessions). Every share moves with the market by its
 *   β / β̄, as in the crash itself (GameMasterCrash).</li>
 *   <li>A sector crash: each of its shares follows the share law above with its own move J, the draws being common
 *   to the sector (the crash's key): the sector stays agitated together, each share in proportion to its move. A
 *   GARCH per sector is not fitted: most sectors have 2 to 10 shares rarely traded.</li>
 * </ul>
 * A move larger than one static threshold is reached one threshold per session (BvmtReplay): each session's step
 * counts as one jump. Each session's extra move is drawn with the room's seed (the shock's own key): a Student-t
 * with the ν of the GJR fit (7.1), the law of a session's standardized return, times the session's excess standard
 * deviation. It builds up over the session along a Brownian bridge on its 288 periods, as the session's own path does
 * (BvmtReplay.Decay.DIFFUSION), and is permanent from the session's close like any price change. (Four jumps per
 * session, every 6 hours of the game session, showed as regular steps in the 5-minute prices of the validation
 * games: market-data/calibration/validate-games.py.) The Hamilton regime model of the same index (turbulent σ ×3.7, 4.2 sessions) describes the same
 * after-crash volatility without its dependence on the size of the fall: it is a cross-check, not added on top.
 */
public final class AfterShock {

  private AfterShock() {}

  /** Share's own jump: excess variance c·J² the next session (jump-aftermath.py). */
  public static final double SHARE_C = 0.187;
  /** Share's own jump: decay of the excess variance per session (half-life 1.1 sessions). */
  public static final double SHARE_PHI = 0.526;
  /** Index GJR-GARCH(1,1)-t (calibrate.py step 8). */
  public static final double MARKET_ALPHA = 0.0825;
  public static final double MARKET_GAMMA = 0.1178;
  public static final double MARKET_BETA = 0.5977;
  public static final double NU = 7.08;
  /** Persistence of the market's excess variance, α + γ/2 + β = 0.739. */
  public static final double MARKET_PHI = MARKET_ALPHA + MARKET_GAMMA / 2 + MARKET_BETA;
  /** Sessions followed: until the excess variance is under 1 % of its first value. */
  static final double CUTOFF = 0.01;

  private static final long BUCKET_MS = SimulatedMarketProvider.BUCKET_MS;
  private static final long DAY_MS = BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;

  /**
   * The steps a move takes, one per session, in log: a move larger than the static threshold {@code limit} is
   * reached one threshold per session.
   */
  static List<Double> steps(double impact, double limit) {
    List<Double> out = new ArrayList<>();
    double left = Math.log1p(impact);
    double max = impact < 0 ? -Math.log1p(-limit) : Math.log1p(limit);
    if (!(max > 0)) max = Math.abs(left);
    while (Math.abs(left) > 1e-12 && out.size() < 1_000) {
      double step = Math.signum(left) * Math.min(Math.abs(left), max);
      out.add(step);
      left -= step;
    }
    return out;
  }

  /**
   * The excess variance of each session after the move (index 0: the session of the move, which has none), as the
   * steps of the move feed it: V_k = Σ_{s<k} coefficient(s)·J_s²·φ^(k−s−1).
   */
  static double[] excessVariance(List<Double> steps, double first, double then, double phi) {
    int horizon = steps.size() + (int) Math.ceil(Math.log(CUTOFF) / Math.log(phi)) + 1;
    double[] v = new double[horizon];
    for (int k = 1; k < horizon; k++) {
      double sum = 0;
      for (int s = 0; s < Math.min(k, steps.size()); s++) {
        double j = steps.get(s);
        double coefficient = s == 0 ? first : then;
        sum += coefficient * j * j * Math.pow(phi, k - s - 1);
      }
      v[k] = sum;
    }
    return v;
  }

  /**
   * The extra moves of a series after a move: one diffusion per session after {@code at}. {@code loading} scales a
   * common draw (a share's β / β̄ for the market): shares with the same key share the session's draw and its path.
   * {@code key} seeds the draws.
   */
  static List<Footprint> moves(Instant at, double[] variance, long key, double loading) {
    List<Footprint> out = new ArrayList<>();
    long epoch = SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli();
    long day = Math.floorDiv(at.toEpochMilli() - epoch, DAY_MS);
    SplittableRandom rng = new SplittableRandom(key);
    for (int k = 1; k < variance.length; k++) {
      double sd = Math.sqrt(variance[k]);
      double z = studentT(rng);
      long path = rng.nextLong();
      if (!(sd > 0)) continue;
      Instant when = Instant.ofEpochMilli(epoch + (day + k) * DAY_MS);
      out.add(Footprint.diffusion(when, Math.expm1(loading * z * sd), loading * sd, path));
    }
    return out;
  }

  /** Sessions after a market crash of {@code fall} that carry its after-shock (the crash's session included). */
  public static int marketSessions(double fall, double limit) {
    return excessVariance(steps(-fall, limit), 1, 1, MARKET_PHI).length;
  }

  /** Sessions after a share's own move of {@code impact} that carry its after-shock (the move's session included). */
  public static int shareSessions(double impact, double limit) {
    return excessVariance(steps(impact, limit), SHARE_C, SHARE_C, SHARE_PHI).length;
  }

  /** After a share's own move (log steps from {@link #steps}). */
  public static List<Footprint> afterShare(Instant at, double impact, double limit, long key) {
    List<Double> steps = steps(impact, limit);
    return moves(at, excessVariance(steps, SHARE_C, SHARE_C, SHARE_PHI), key, 1);
  }

  /**
   * After a market crash of {@code fall} (0.05 = −5 %), for a share moving by {@code loading} = β / β̄ with the
   * market: the index's first step raises its variance by (α + γ)·ε² (a fall), each later step by the same law.
   */
  public static List<Footprint> afterMarket(Instant at, double fall, double limit, double loading, long key) {
    List<Double> steps = steps(-fall, limit);
    double first = MARKET_ALPHA + MARKET_GAMMA;
    return moves(at, excessVariance(steps, first, first, MARKET_PHI), key, loading);
  }

  /** A standardized Student-t draw (variance 1) with ν degrees of freedom: Z / √(χ²_ν / ν) · √((ν − 2) / ν). */
  static double studentT(SplittableRandom rng) {
    double z = rng.nextGaussian();
    double chi2 = 2 * gamma(rng, NU / 2);
    return z / Math.sqrt(chi2 / NU) * Math.sqrt((NU - 2) / NU);
  }

  /** Gamma(shape, 1) by Marsaglia and Tsang (2000), shape ≥ 1. */
  private static double gamma(SplittableRandom rng, double shape) {
    double d = shape - 1.0 / 3;
    double c = 1 / Math.sqrt(9 * d);
    while (true) {
      double x = rng.nextGaussian();
      double v = 1 + c * x;
      if (v <= 0) continue;
      v = v * v * v;
      double u = rng.nextDouble();
      if (Math.log(u) < 0.5 * x * x + d - d * v + d * Math.log(v)) return d * v;
    }
  }
}
