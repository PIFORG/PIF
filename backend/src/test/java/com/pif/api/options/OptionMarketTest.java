package com.pif.api.options;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.EodReplay;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.options.OptionMarket.Contract;
import com.pif.api.options.OptionPricer.Right;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** Inputs read at the eve, the expiry calendar, the clock of T, and the market maker's quote. */
class OptionMarketTest {

  // a replay calendar of weekdays in April 2019, Good Friday (19/04) closed
  private static final List<LocalDate> CALENDAR = calendar();
  private static final long DAY = 900; // game day of the first session

  private static List<LocalDate> calendar() {
    List<LocalDate> out = new java.util.ArrayList<>();
    for (LocalDate d = LocalDate.of(2019, 4, 1); d.isBefore(LocalDate.of(2019, 7, 31)); d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5 && !d.equals(LocalDate.of(2019, 4, 19))) out.add(d);
    }
    return out;
  }

  private static OptionMarket.Data data() {
    TreeMap<LocalDate, Double> vix9d = new TreeMap<>();
    TreeMap<LocalDate, Double> vix = new TreeMap<>();
    TreeMap<LocalDate, Double> vix3m = new TreeMap<>();
    TreeMap<LocalDate, Double> dtb3 = new TreeMap<>();
    TreeMap<LocalDate, Long> closes = new TreeMap<>();
    TreeMap<LocalDate, Long> dividends = new TreeMap<>();
    for (LocalDate d : CALENDAR) {
      vix9d.put(d, 11.0);
      vix.put(d, 13.0);
      vix3m.put(d, 15.0);
      closes.put(d, 290_000L);
      if (d.getDayOfMonth() != 8) dtb3.put(d, 2.40); // a day without a T-bill fixing keeps the last
    }
    vix.put(LocalDate.of(2019, 4, 2), 20.0); // only the eve counts
    closes.put(LocalDate.of(2018, 12, 31), 249_000L);
    dividends.put(LocalDate.of(2018, 6, 15), 1_246L);
    dividends.put(LocalDate.of(2018, 9, 21), 1_323L);
    dividends.put(LocalDate.of(2018, 12, 21), 1_435L);
    dividends.put(LocalDate.of(2019, 3, 15), 1_233L);
    dividends.put(LocalDate.of(2018, 3, 16), 1_097L); // more than a year before the eve: left out
    return new OptionMarket.Data(vix9d, vix, vix3m, dtb3, closes, dividends);
  }

  private static Instant at(long day, int period) {
    return Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli()
        + (day * SimulatedMarketProvider.BUCKETS_PER_DAY + period) * SimulatedMarketProvider.BUCKET_MS);
  }

  private static OptionMarket market(MarketQuote.Phase phase) {
    return new OptionMarket(at -> {
      long bucket = Math.floorDiv(at.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(),
          SimulatedMarketProvider.BUCKET_MS);
      long day = Math.floorDiv(bucket, SimulatedMarketProvider.BUCKETS_PER_DAY);
      int position = (int) (day - DAY);
      if (position < 0 || position >= CALENDAR.size()) return Optional.empty();
      return Optional.of(new EodReplay.Session(day, 0, position, CALENDAR.get(position)));
    }, at -> new MarketQuote("SPY", at, 290_000, 289_990, 290_010, 0,
        new MarketQuote.LatentBook(0, 0, Double.POSITIVE_INFINITY, 290_000, phase, null, 0,
            Double.POSITIVE_INFINITY)), () -> CALENDAR, OptionMarketTest::data);
  }

  @Test
  void inputsAreReadAtTheEve() {
    OptionMarket.Inputs in = market(MarketQuote.Phase.CONTINUOUS).inputs(LocalDate.of(2019, 4, 3));
    assertThat(in.eve()).isEqualTo(LocalDate.of(2019, 4, 2));
    assertThat(in.vix()).isEqualTo(20.0);
    // dividends of the 365 days to the eve: June, September, December 2018 and March 2019
    assertThat(in.dividends12m()).isEqualTo(1_246 + 1_323 + 1_435 + 1_233);
    assertThat(in.dividendYield()).isCloseTo(-Math.log(1 - 5_237 / 290_000.0), within(1e-12));
    // DTB3 2.40 % (discount basis): price 1 − 0.024 × 91/360, continuous rate ln(1/price) × 365/91
    assertThat(in.rate()).isCloseTo(Math.log(1 / (1 - 0.024 * 91 / 360)) * 365 / 91, within(1e-12));
    assertThat(market(MarketQuote.Phase.CONTINUOUS).inputs(LocalDate.of(2019, 4, 9)).dtb3()).isEqualTo(2.40);
  }

  @Test
  void termStructureIsLinearInTotalVariance() {
    OptionMarket.Inputs in = market(MarketQuote.Phase.CONTINUOUS).inputs(LocalDate.of(2019, 4, 5));
    assertThat(in.termStructure(9)).isCloseTo(0.11, within(1e-12));
    assertThat(in.termStructure(30)).isCloseTo(0.13, within(1e-12));
    assertThat(in.termStructure(93)).isCloseTo(0.15, within(1e-12));
    double w = 0.11 * 0.11 * 9 + (0.13 * 0.13 * 30 - 0.11 * 0.11 * 9) * (20 - 9) / 21.0;
    assertThat(in.termStructure(20)).isCloseTo(Math.sqrt(w / 20), within(1e-12));
    assertThat(in.sigma(30)).isCloseTo(OptionMarket.IV_TO_VIX * 0.13, within(1e-12));
  }

  @Test
  void monthlyExpiriesFollowTheReplayedCalendar() {
    OptionMarket m = market(MarketQuote.Phase.CONTINUOUS);
    EodReplay.Session s = new EodReplay.Session(DAY + 1, 0, 1, CALENDAR.get(1)); // 02/04/2019
    List<Contract> e = m.expiries(s);
    // Good Friday 19/04/2019 closed: the April contracts expire on Thursday 18/04
    assertThat(e).extracting(Contract::expiryDate).containsExactly(LocalDate.of(2019, 4, 18),
        LocalDate.of(2019, 5, 17), LocalDate.of(2019, 6, 21));
    assertThat(e.get(0).expiryDay()).isEqualTo(DAY + CALENDAR.indexOf(LocalDate.of(2019, 4, 18)));
  }

  @Test
  void timeLeftCountsCalendarDaysAndTheRestOfTheSession() {
    LocalDate thu = LocalDate.of(2019, 4, 18);
    assertThat(OptionMarket.daysLeft(thu, OptionMarket.LAST, thu)).isZero();
    assertThat(OptionMarket.daysLeft(thu, 0, thu)).isCloseTo(6.5 / 24, within(1e-12));
    assertThat(OptionMarket.daysLeft(LocalDate.of(2019, 4, 12), OptionMarket.LAST, thu)).isEqualTo(6.0);
  }

  @Test
  void quoteIsTheModelPlusMinusTheMeasuredHalfSpread() {
    OptionMarket m = market(MarketQuote.Phase.CONTINUOUS);
    Contract c = new Contract(DAY + CALENDAR.indexOf(LocalDate.of(2019, 5, 17)), LocalDate.of(2019, 5, 17),
        Right.CALL, 290_000);
    Instant at = at(DAY + 5, 100);
    OptionMarket.OptionQuote q = m.quote(c, at).orElseThrow();
    assertThat(q.tradable()).isTrue();
    double days = OptionMarket.daysLeft(CALENDAR.get(5), 100, LocalDate.of(2019, 5, 17));
    double expected = OptionPricer.price(Right.CALL, 290_000, 290_000, days / 365, q.rate(), q.dividendYield(),
        q.inputs().sigma(days));
    assertThat(q.mid()).isCloseTo(expected, within(1e-6));
    // the table read at the scale of 2026 (S₀ = 732.08 $), the half-spread brought back to S = 290 $
    double scale = 290_000 / 732_080.0;
    double table = OptionMarket.HALF_SPREAD.floorEntry(q.mid() / scale).getValue();
    assertThat(q.halfSpread()).isCloseTo(Math.max(5, table * scale), within(1e-9));
    assertThat(q.bid() % 10).isZero();
    assertThat(q.ask() - q.bid()).isBetween(30.0, 80.0);
    assertThat(q.bid()).isLessThan(q.mid());
    assertThat(q.ask()).isGreaterThan(q.mid());
  }

  @Test
  void halfSpreadIsHomogeneousInThePriceAndNeverBelowHalfATick() {
    // at the measurement's spot, the table itself
    assertThat(OptionMarket.halfSpread(12_000, 732_080)).isEqualTo(75.0);
    // the same option at half the spot costs half and is quoted half as wide
    assertThat(OptionMarket.halfSpread(6_000, 366_040)).isCloseTo(37.5, within(1e-9));
    // a few cents: half a tick
    assertThat(OptionMarket.halfSpread(20, 280_000)).isEqualTo(5.0);
  }

  @Test
  void noQuoteDuringAHaltAndTheCodeRoundTrips() {
    OptionMarket halted = market(MarketQuote.Phase.RESERVED);
    Contract c = new Contract(DAY + CALENDAR.indexOf(LocalDate.of(2019, 5, 17)), LocalDate.of(2019, 5, 17),
        Right.PUT, 285_000);
    assertThat(halted.quote(c, at(DAY + 5, 100)).orElseThrow().tradable()).isFalse();
    assertThat(c.code()).isEqualTo("SPY190517P00285000");
    assertThat(halted.contract(c.code(), at(DAY + 5, 100))).contains(c);
    assertThat(halted.contract(c.code(), at(DAY + CALENDAR.size() - 1, 0))).isEmpty();
  }
}
