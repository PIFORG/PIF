package com.pif.api.turbos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.EodReplay;
import com.pif.api.market.Rng;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.turbos.TurboMarket.Product;
import com.pif.api.turbos.TurboMarket.Side;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The strike's financing and dividends, the gap premium, the issuer's quote and the barrier. */
class TurboMarketTest {

  private static final int PERIODS = SimulatedMarketProvider.BUCKETS_PER_DAY;
  /** Weekdays of December 2026: game day n replays CALENDAR[n mod size]. */
  private static final List<LocalDate> CALENDAR = calendar();
  private static final double ESTR = 2.445;

  private static List<LocalDate> calendar() {
    List<LocalDate> out = new java.util.ArrayList<>();
    for (LocalDate d = LocalDate.of(2026, 12, 1); !d.isAfter(LocalDate.of(2026, 12, 22)); d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    }
    return out;
  }

  /** An index whose sessions are given level by level (flat at 8 000 points unless set). */
  private static final class FakeIndex implements TurboMarket.Index {
    final Map<Long, double[]> levels = new HashMap<>();
    double sigma = 0.01;

    @Override
    public Optional<EodReplay.Session> session(Instant at) {
      long day = Math.floorDiv(TurboMarket.bucketOf(at), PERIODS);
      int position = (int) Math.floorMod(day, (long) CALENDAR.size());
      return Optional.of(new EodReplay.Session(day, (int) (day / CALENDAR.size()), position, CALENDAR.get(position)));
    }

    @Override
    public double[] levels(long day) {
      return levels.computeIfAbsent(day, d -> flat(8_000_000));
    }

    @Override
    public double sigma(long day) {
      return sigma;
    }

    @Override
    public LocalDate dateOf(long day) {
      return CALENDAR.get((int) Math.floorMod(day, (long) CALENDAR.size()));
    }
  }

  private static double[] flat(double level) {
    double[] l = new double[PERIODS];
    java.util.Arrays.fill(l, level);
    return l;
  }

  private static TurboMarket market(FakeIndex index, Map<LocalDate, Double> dividends) {
    TreeMap<LocalDate, Double> estr = new TreeMap<>();
    for (LocalDate d : CALENDAR) estr.put(d, ESTR);
    return new TurboMarket(index, () -> new TurboMarket.Data(estr, dividends));
  }

  private static Instant at(long day, int period) {
    return TurboMarket.instantOf(day * PERIODS + period);
  }

  @Test
  void gapPremiumIsTheMeasuredMedianJoinedLinearly() {
    assertThat(TurboMarket.gapRate(0.010)).isEqualTo(0.0018);
    assertThat(TurboMarket.gapRate(0.025)).isEqualTo(0.0017);
    assertThat(TurboMarket.gapRate(0.040)).isEqualTo(0.0012);
    assertThat(TurboMarket.gapRate(0.0525)).isCloseTo((0.0012 + 0.00084) / 2, within(1e-12));
    assertThat(TurboMarket.gapRate(0.12)).isEqualTo(0.00058);
    assertThat(TurboMarket.gapRate(0.40)).isEqualTo(0.00058);
    // the measured check: Vontobel at 3.67 % of distance, 0.097 € for the index at 8 372.46
    assertThat(TurboMarket.gapRate(0.0367) * 8_372.46 / 100).isCloseTo(0.097, within(0.03));
  }

  @Test
  void bridgeCrossingProbabilityMatchesAFineMonteCarlo() {
    // two levels 0.4 % and 0.2 % above the barrier, a bridge of σ = 0.3 % over the interval
    double v = 0.003 * 0.003;
    double p = TurboMarket.crossing(1.004, 1.002, 1.0, v);
    assertThat(p).isCloseTo(Math.exp(-2 * Math.log(1.004) * Math.log(1.002) / v), within(1e-12));
    Rng rng = new Rng(42);
    int paths = 20_000;
    int steps = 400;
    int touched = 0;
    double a = Math.log(1.004);
    double b = Math.log(1.002);
    double sd = Math.sqrt(v / steps);
    for (int i = 0; i < paths; i++) {
      double[] w = new double[steps + 1];
      for (int s = 1; s <= steps; s++) w[s] = w[s - 1] + sd * rng.normal();
      for (int s = 0; s <= steps; s++) {
        double t = (double) s / steps;
        if (a + w[s] - t * w[steps] + t * (b - a) <= 0) {
          touched++;
          break;
        }
      }
    }
    // a discrete watch misses some touches: the fine Monte Carlo sits a little below the exact probability
    assertThat((double) touched / paths).isCloseTo(p, within(0.03));
    assertThat(TurboMarket.crossing(1.004, 0.999, 1.0, v)).isEqualTo(1);
    assertThat(TurboMarket.crossing(1.004, 1.002, 1.0, 0)).isZero();
  }

  @Test
  void strikeIsFinancedOverCalendarDaysOnA360Basis() {
    FakeIndex index = new FakeIndex();
    TurboMarket m = market(index, Map.of());
    // game day 2 replays Thursday 03/12, day 3 Friday 04/12, day 4 Monday 07/12
    Product call = new Product(Side.CALL, 2, CALENDAR.get(2), 7_600_000);
    Product put = new Product(Side.PUT, 2, CALENDAR.get(2), 8_400_000);
    assertThat(m.strike(call, 2)).isEqualTo(7_600_000);
    double callRate = ESTR / 100 + TurboMarket.MARGIN;
    double putRate = ESTR / 100 - TurboMarket.MARGIN;
    assertThat(m.strike(call, 3)).isCloseTo(7_600_000 * (1 + callRate / 360), within(1e-6));
    assertThat(m.strike(call, 4)).isCloseTo(7_600_000 * (1 + callRate / 360) * (1 + callRate * 3 / 360),
        within(1e-6));
    assertThat(m.strike(put, 4)).isCloseTo(8_400_000 * (1 + putRate / 360) * (1 + putRate * 3 / 360),
        within(1e-6));
    assertThat(m.strike(put, 4)).isLessThan(8_400_000); // €STR below the margin: a put's strike falls
    // across the replay's loop (22/12 → 01/12) one day is financed
    assertThat(m.financedDays(CALENDAR.size())).isEqualTo(1);
  }

  @Test
  void dividendsLowerTheStrikeByTheIndexPoints() {
    TreeMap<LocalDate, Double> gr = new TreeMap<>();
    TreeMap<LocalDate, Long> closes = new TreeMap<>();
    gr.put(LocalDate.of(2026, 12, 1), 20_000.0);
    closes.put(LocalDate.of(2026, 12, 1), 80_000_000L); // 8 000 points in 0.0001
    gr.put(LocalDate.of(2026, 12, 2), 20_000.0 * 1.001);
    closes.put(LocalDate.of(2026, 12, 2), 80_000_000L); // GR up 0.1 %, price flat: 8 points of dividends
    gr.put(LocalDate.of(2026, 12, 3), 20_000.0 * 1.001 * 1.00002);
    closes.put(LocalDate.of(2026, 12, 3), 80_000_000L); // 0.16 point: below the threshold, noise
    Map<LocalDate, Double> div = TurboMarket.dividendFractions(gr, closes, 10_000);
    assertThat(div).containsOnlyKeys(LocalDate.of(2026, 12, 2));
    assertThat(div.get(LocalDate.of(2026, 12, 2))).isCloseTo(0.001, within(1e-12));

    FakeIndex index = new FakeIndex();
    TurboMarket m = market(index, div);
    Product call = new Product(Side.CALL, 0, CALENDAR.get(0), 7_600_000);
    double financed = 7_600_000 * (1 + (ESTR / 100 + TurboMarket.MARGIN) / 360);
    assertThat(m.strike(call, 1)).isCloseTo(financed - 0.001 * 8_000_000, within(1e-6));
  }

  @Test
  void issuerQuotesIntrinsicPlusGapWithinOneCent() {
    FakeIndex index = new FakeIndex();
    TurboMarket m = market(index, Map.of());
    Product call = new Product(Side.CALL, 0, CALENDAR.get(0), 7_600_000);
    TurboMarket.TurboQuote q = m.quote(call, at(0, 100)).orElseThrow();
    assertThat(q.distance()).isCloseTo(0.05, within(1e-12));
    assertThat(q.intrinsic()).isCloseTo(4_000, within(1e-9)); // (8 000 − 7 600) / 100 = 4.00 €
    assertThat(q.gap()).isCloseTo(TurboMarket.gapRate(0.05) * 8_000_000 / 100, within(1e-9));
    assertThat(q.ask() - q.bid()).isEqualTo(TurboMarket.SPREAD);
    assertThat(q.bid()).isLessThanOrEqualTo(q.mid());
    assertThat(q.ask()).isGreaterThanOrEqualTo(q.mid());
    assertThat(q.bid() % TurboMarket.TICK).isZero();
    assertThat(q.tradable()).isTrue();
    assertThat(q.leverage()).isCloseTo(80.0 / (q.ask() / 1_000), within(1e-9));
    Product put = new Product(Side.PUT, 0, CALENDAR.get(0), 8_400_000);
    assertThat(m.quote(put, at(0, 100)).orElseThrow().intrinsic()).isCloseTo(4_000, within(1e-9));
    // auctions of the index: valued, not traded
    assertThat(m.quote(call, at(0, 0)).orElseThrow().tradable()).isFalse();
    assertThat(m.quote(call, at(0, PERIODS - 1)).orElseThrow().tradable()).isFalse();
  }

  @Test
  void theDayIssueIsAFivePointGridFromOneToFiftyPercent() {
    FakeIndex index = new FakeIndex();
    index.levels.put(0L, flat(8_003_000));
    TurboMarket m = market(index, Map.of());
    List<Product> calls = m.issue(at(0, 10), Side.CALL);
    assertThat(calls.get(0).initialStrike()).isEqualTo(7_920_000); // ≤ 8 003 × 0.99 = 7 922.97
    assertThat(calls.get(calls.size() - 1).initialStrike()).isEqualTo(4_005_000); // ≥ 4 001.5
    List<Product> puts = m.issue(at(0, 10), Side.PUT);
    assertThat(puts.get(0).initialStrike()).isEqualTo(8_085_000); // ≥ 8 083.03
    assertThat(puts.get(puts.size() - 1).initialStrike()).isEqualTo(12_000_000); // ≤ 12 004.5
    assertThat(m.issuedOn(calls.get(0), 0)).isTrue();
    assertThat(m.issuedOn(calls.get(0), 1)).isFalse(); // yesterday's issue is not sold any more
    assertThat(m.issuedOn(new Product(Side.CALL, 0, CALENDAR.get(0), 7_960_000), 0)).isFalse(); // 0.5 %
    assertThat(m.issuedOn(new Product(Side.CALL, 0, CALENDAR.get(0), 7_921_000), 0)).isFalse(); // off the grid
    Product p = calls.get(3);
    assertThat(m.product(p.code(), at(0, 10))).contains(p);
    assertThat(m.product(p.code().replace("-0-", "-5-"), at(0, 10))).isEmpty(); // not issued yet
  }

  @Test
  void anOpenBeyondTheBarrierKnocksOutAtTheOpen() {
    FakeIndex index = new FakeIndex();
    double[] gap = flat(7_500_000);
    index.levels.put(1L, gap);
    TurboMarket m = market(index, Map.of());
    Product call = new Product(Side.CALL, 0, CALENDAR.get(0), 7_600_000);
    assertThat(m.knockOut(call, at(0, PERIODS - 1))).isEmpty();
    assertThat(m.knockOut(call, at(1, 0))).contains(at(1, 0));
    TurboMarket.TurboQuote q = m.quote(call, at(1, 50)).orElseThrow();
    assertThat(q.knockedOut()).isTrue();
    assertThat(q.bid()).isZero();
    assertThat(q.tradable()).isFalse();
  }

  @Test
  void aLevelBeyondTheBarrierKnocksOutAtItsPeriod() {
    FakeIndex index = new FakeIndex();
    index.sigma = 0; // no bridge: only the watched levels
    double[] day = flat(8_000_000);
    for (int j = 120; j < PERIODS; j++) day[j] = 8_500_000;
    day[150] = 8_420_000;
    index.levels.put(0L, day);
    TurboMarket m = market(index, Map.of());
    Product put = new Product(Side.PUT, 0, CALENDAR.get(0), 8_400_000);
    assertThat(m.knockOut(put, at(0, 119))).isEmpty();
    assertThat(m.knockOut(put, at(0, 200))).contains(at(0, 120));
    // asked again later: the same answer, from the scan kept
    assertThat(m.knockOut(put, at(3, 10))).contains(at(0, 120));
  }

  @Test
  void aCloserBarrierIsNeverTouchedAfterAFartherOne() {
    FakeIndex index = new FakeIndex();
    index.sigma = 0.012;
    Rng rng = new Rng(7);
    for (long d = 0; d < 15; d++) {
      double[] l = new double[PERIODS];
      double x = Math.log(8_000_000) + 0.01 * rng.normal();
      for (int j = 0; j < PERIODS; j++) {
        x += index.sigma / Math.sqrt(PERIODS - 1) * rng.normal();
        l[j] = Math.exp(x);
      }
      index.levels.put(d, l);
    }
    TurboMarket m = market(index, Map.of());
    Instant end = at(14, PERIODS - 1);
    long previous = -1;
    for (long k = 7_950_000; k >= 7_600_000; k -= 5_000) {
      Optional<Instant> ko = m.knockOut(new Product(Side.CALL, 0, CALENDAR.get(0), k), end);
      long bucket = ko.map(TurboMarket::bucketOf).orElse(Long.MAX_VALUE);
      assertThat(bucket).isGreaterThanOrEqualTo(previous);
      previous = bucket;
    }
    assertThat(m.knockOut(new Product(Side.CALL, 0, CALENDAR.get(0), 7_950_000), end)).isPresent();
  }
}
