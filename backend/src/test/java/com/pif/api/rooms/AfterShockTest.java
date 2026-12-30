package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.BvmtReplay.Footprint;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

/** After a shock, volatility rises by the measured laws and fades, drawn with the room's seed. */
class AfterShockTest {

  private static final Instant AT = Instant.parse("2026-03-02T10:00:00Z");

  @Test
  void aMoveLargerThanTheThresholdIsOneJumpPerSession() {
    List<Double> steps = AfterShock.steps(-0.30, 0.06);
    assertThat(steps).hasSize(6);
    assertThat(steps.subList(0, 5)).allSatisfy(s -> assertThat(s).isCloseTo(Math.log(0.94), within(1e-12)));
    assertThat(steps.stream().mapToDouble(Double::doubleValue).sum()).isCloseTo(Math.log(0.70), within(1e-12));
    assertThat(AfterShock.steps(0.04, 0.06)).singleElement().satisfies(x -> assertThat(x).isCloseTo(Math.log(1.04), within(1e-12)));
  }

  @Test
  void aSharesOwnJumpRaisesItsVarianceByTheMeasuredLaw() {
    // jump-aftermath.py: excess variance 0.187·J² the next session, × 0.526 each session after
    double j = Math.log(0.95);
    double[] v = AfterShock.excessVariance(AfterShock.steps(-0.05, 0.06), AfterShock.SHARE_C, AfterShock.SHARE_C,
        AfterShock.SHARE_PHI);
    assertThat(v[0]).isZero();
    assertThat(v[1]).isCloseTo(0.187 * j * j, within(1e-12));
    assertThat(v[2] / v[1]).isCloseTo(0.526, within(1e-12));
    assertThat(v[v.length - 1] / v[1]).isLessThan(AfterShock.CUTOFF);
  }

  @Test
  void aMarketCrashFollowsTheIndexGjrGarch() {
    // calibrate.py step 8, GJR-GARCH(1,1)-t on 2018-2023 (COVID included): after −5 %, σ ≈ 2.3 % the next session,
    // half-life 2.3 sessions
    double first = AfterShock.MARKET_ALPHA + AfterShock.MARKET_GAMMA;
    assertThat(first).isCloseTo(0.2003, within(0.0001));
    double[] v = AfterShock.excessVariance(AfterShock.steps(-0.05, 0.06), first, first, AfterShock.MARKET_PHI);
    assertThat(Math.sqrt(v[1])).isCloseTo(0.0231, within(0.0005));
    assertThat(AfterShock.MARKET_PHI).isCloseTo(0.739, within(0.001));
    assertThat(Math.log(0.5) / Math.log(AfterShock.MARKET_PHI)).isCloseTo(2.3, within(0.05));
  }

  @Test
  void theDrawsHaveUnitVarianceAndAreReproducible() {
    SplittableRandom rng = new SplittableRandom(7);
    double sum = 0;
    double sq = 0;
    int n = 200_000;
    for (int i = 0; i < n; i++) {
      double z = AfterShock.studentT(rng);
      sum += z;
      sq += z * z;
    }
    assertThat(sum / n).isCloseTo(0, within(0.01));
    assertThat(sq / n).isCloseTo(1, within(0.02));
    List<Footprint> a = AfterShock.afterShare(AT, -0.05, 0.06, 42);
    assertThat(AfterShock.afterShare(AT, -0.05, 0.06, 42)).isEqualTo(a);
    assertThat(AfterShock.afterShare(AT, -0.05, 0.06, 43)).isNotEqualTo(a);
    // one diffusion per session, each starting at a session's opening after the session of the shock
    assertThat(a).allSatisfy(f -> {
      assertThat(f.decay()).isEqualTo(com.pif.api.market.BvmtReplay.Decay.DIFFUSION);
      assertThat(f.at()).isAfter(RoomClock.dayStart(AT).plusSeconds(86_399));
      assertThat(RoomClock.dayStart(f.at())).isEqualTo(f.at());
    });
    assertThat(a.stream().map(Footprint::at).distinct().count()).isEqualTo(a.size());
  }

  @Test
  void anAfterShockSpreadsOverItsSessionInsteadOfJumping() {
    // validation games: the extra variance arrived in 4 steps per session; it now builds up period after period
    Instant open = RoomClock.dayStart(AT).plusSeconds(86_400);
    Footprint f = Footprint.diffusion(open, Math.expm1(-0.03), 0.02, 12345L);
    long bucket = com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
    int periods = com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
    assertThat(com.pif.api.market.BvmtReplay.displacement(List.of(f), open)).isZero();
    double previous = 0;
    double largest = 0;
    double sumSquares = 0;
    for (int j = 1; j <= periods; j++) {
      double x = Math.log1p(com.pif.api.market.BvmtReplay.displacement(List.of(f), open.plusMillis(j * bucket)));
      largest = Math.max(largest, Math.abs(x - previous));
      sumSquares += (x - previous) * (x - previous);
      previous = x;
    }
    // the whole move at the session's close, and from then on
    assertThat(previous).isCloseTo(-0.03, within(1e-12));
    assertThat(com.pif.api.market.BvmtReplay.displacement(List.of(f), open.plusSeconds(5 * 86_400)))
        .isCloseTo(Math.expm1(-0.03), within(1e-12));
    // no jump: each 5-minute step is a small share of the session's standard deviation (0.02 / √288 ≈ 0.0012)
    assertThat(largest).isLessThan(0.006);
    // the path's quadratic variation is that of a Brownian motion of standard deviation 0.02 over the session
    assertThat(Math.sqrt(sumSquares)).isCloseTo(0.02, within(0.005));
    // the same seed draws the same path
    Footprint g = Footprint.diffusion(open, Math.expm1(-0.03), 0.02, 12345L);
    Instant mid = open.plusMillis(144 * bucket);
    assertThat(com.pif.api.market.BvmtReplay.displacement(List.of(g), mid))
        .isEqualTo(com.pif.api.market.BvmtReplay.displacement(List.of(f), mid));
  }

  @Test
  void aMarketCrashMovesEveryShareWithTheMarket() {
    // one common draw, scaled by each share's β / β̄
    List<Footprint> one = AfterShock.afterMarket(AT, 0.05, 0.06, 1.0, 99);
    List<Footprint> two = AfterShock.afterMarket(AT, 0.05, 0.06, 2.0, 99);
    assertThat(one).hasSameSizeAs(two);
    for (int i = 0; i < one.size(); i++) {
      assertThat(Math.log1p(two.get(i).impact())).isCloseTo(2 * Math.log1p(one.get(i).impact()), within(1e-12));
    }
  }

  @Test
  void aStoredShockBringsItsAfterShock() {
    Map<String, Object> state = Map.of("shocks", List.of(Map.of("at", AT.toString(), "share", "TN0001800457",
        "impact", -0.05, "decay", "PERMANENT", "limit", 0.06)));
    List<Footprint> fp = RoomShock.byShare(state, null).get("TN0001800457");
    assertThat(fp.get(0).impact()).isEqualTo(-0.05);
    assertThat(fp.size()).isGreaterThan(1);
    assertThat(fp.subList(1, fp.size())).allSatisfy(f -> assertThat(f.at()).isAfter(AT));
  }
}
