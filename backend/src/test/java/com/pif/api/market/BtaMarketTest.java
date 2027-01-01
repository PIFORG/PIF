package com.pif.api.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.bonds.BondPricer;
import com.pif.api.bonds.BondPricer.Bond;
import com.pif.api.bonds.BondPricer.Curve;
import com.pif.api.bonds.BondPricer.CurvePoint;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BtaMarketTest {

  static final long DAY_MS = SimulatedMarketProvider.BUCKETS_PER_DAY * SimulatedMarketProvider.BUCKET_MS;

  /** Weekdays from 01/12/2021 to 30/04/2026: December 2021 is the history, the loop starts in 2022. */
  static final List<LocalDate> CALENDAR = weekdays(LocalDate.of(2021, 12, 1), LocalDate.of(2026, 4, 30));
  /** Sessions of the history, before the loop's first session. */
  static final int HISTORY = (int) CALENDAR.stream().filter(d -> d.getYear() < 2022).count();

  /** Official curve of 13/04/2026 (Tunisie Clearing), as stored. */
  static final double[] ZC_20260413 = {0.0694794194763, 0.0798438808705, 0.0847821701778, 0.0870721602723,
      0.0880959584536, 0.0885231367717, 0.088674972622, 0.0887040427683, 0.0886818026025, 0.0886410006814,
      0.0885961046707, 0.0885530784618, 0.0885140252039, 0.0884793671794, 0.0884488514372, 0.0884220006503,
      0.0883983053627, 0.0883772981829, 0.0883585759259, 0.0883418001993, 0.0883266901635};

  /** BTA 9,87 % Janv 2032 (TNCYAUILJ413): jouissance 08/01/2025, échéance 08/01/2032 (avis BVMT). */
  static final BtaMarket.Line JAN_2032 = new BtaMarket.Line("TNCYAUILJ413", "BTA 9,87% Janv2032",
      Bond.bta(1000, 0.0987, LocalDate.of(2032, 1, 8), LocalDate.of(2025, 1, 8)), LocalDate.of(2025, 1, 8),
      "OFFICIAL", "avis");
  /** BTA 6,3 % Mars 2026 (TN0008000622): échéance 15/03/2026. */
  static final BtaMarket.Line MAR_2026 = new BtaMarket.Line("TN0008000622", "BTA 6.3% Mars 2026",
      Bond.bta(1000, 0.063, LocalDate.of(2026, 3, 15), LocalDate.of(2016, 6, 15)), LocalDate.of(2022, 1, 3),
      "OFFICIAL", "avis");

  static List<LocalDate> weekdays(LocalDate from, LocalDate to) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
      if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) out.add(d);
    }
    return out;
  }

  static Curve curve(LocalDate date) {
    List<CurvePoint> points = new ArrayList<>();
    points.add(new CurvePoint(1 / 365.0, ZC_20260413[0]));
    for (int y = 1; y <= 20; y++) points.add(new CurvePoint(y, ZC_20260413[y]));
    return new Curve(date, points);
  }

  static BtaMarket market() {
    BvmtReplay replay = BvmtReplay.of(CALENDAR, Map.of());
    return BtaMarket.of(replay, List.of(JAN_2032, MAR_2026),
        Map.of(LocalDate.of(2026, 4, 13), curve(LocalDate.of(2026, 4, 13)),
            LocalDate.of(2026, 4, 29), curve(LocalDate.of(2026, 4, 29))));
  }

  /** Game day replaying {@code date} in the first loop (the loop starts at the first session of 2022). */
  static long dayOf(LocalDate date) {
    return CALENDAR.indexOf(date) - HISTORY;
  }

  static Instant at(LocalDate date) {
    return SimulatedMarketProvider.SIMULATION_EPOCH.plusMillis(dayOf(date) * DAY_MS + 12 * 3_600_000L);
  }

  @Test
  void theCurvePriceGivesBackTheRealTradeOf13April2026() {
    // BVMT, 13/04/2026: 50 bonds at 104,490 % for 53 556,493 DT, i.e. 1 071,130 DT a bond: 26,230 DT of accrued
    // interest, exact/365 from the coupon of 08/01/2026 to the settlement of 15/04/2026 (J+2).
    BtaMarket.Day d = market().day("TNCYAUILJ413", dayOf(LocalDate.of(2026, 4, 13))).orElseThrow();
    assertEquals(LocalDate.of(2026, 4, 15), d.settlement());
    assertEquals(1000 * 0.0987 * 97 / 365, d.valuation().accrued(), 1e-9);
    assertEquals(26.230, d.valuation().accrued(), 0.001);
    assertEquals(104.490, d.valuation().cleanPct(), 0.01);
    assertEquals(53_556_493 / 50.0 / 1000, d.valuation().dirty(), 0.1);
  }

  @Test
  void theQuoteIsTheDirtyPriceInMillimesWithTheMeasuredHalfSpread() {
    BtaMarket m = market();
    MarketQuote q = m.quote("TNCYAUILJ413", at(LocalDate.of(2026, 4, 13)));
    BondPricer.Valuation v = m.day("TNCYAUILJ413", dayOf(LocalDate.of(2026, 4, 13))).orElseThrow().valuation();
    assertEquals(Math.round(v.dirty() * 1000), q.mid(), 0);
    assertEquals(475, q.ask() - q.mid(), 0);
    assertEquals(475, q.mid() - q.bid(), 0);
    assertTrue(q.depth() > 0);
  }

  @Test
  void aLineIsNotQuotedBeforeItTradesWithoutItsCurveOrOnceRepaid() {
    BtaMarket m = market();
    assertTrue(m.day("TNCYAUILJ413", dayOf(LocalDate.of(2024, 12, 31))).isEmpty(), "before its first session");
    assertTrue(m.day("TNCYAUILJ413", dayOf(LocalDate.of(2026, 4, 10))).isEmpty(), "no curve on or before");
    assertTrue(m.day("TNCYAUILJ413", dayOf(LocalDate.of(2026, 4, 28))).isEmpty(), "curve older than 7 days");
    assertTrue(m.day("TN0008000622", dayOf(LocalDate.of(2026, 3, 13))).isEmpty(), "settles on or after maturity");
    assertNull(m.quote("UNKNOWN", at(LocalDate.of(2026, 4, 13))));
  }

  @Test
  void aCouponGoesToTheHoldersOfTheSessionWhoseSettlementReachesIt() {
    // Coupon of Thursday 08/01/2026: bought on Tuesday 06/01 the line settles on the 8th, ex-coupon.
    List<BtaMarket.Event> events = market().events("TNCYAUILJ413", at(LocalDate.of(2026, 1, 2)),
        at(LocalDate.of(2026, 1, 9)));
    assertEquals(1, events.size());
    BtaMarket.Event e = events.getFirst();
    assertEquals(BtaMarket.Event.Kind.COUPON, e.kind());
    assertEquals(LocalDate.of(2026, 1, 6), e.session());
    assertEquals(LocalDate.of(2026, 1, 8), e.paymentDate());
    assertEquals(98_700, e.coupon(), 0);
    assertEquals(0, e.principal(), 0);
    assertEquals(SimulatedMarketProvider.SIMULATION_EPOCH.plusMillis(dayOf(LocalDate.of(2026, 1, 6)) * DAY_MS),
        e.at());
  }

  @Test
  void atMaturityTheLineIsRepaidAtParWithItsLastCoupon() {
    // Maturity Sunday 15/03/2026: the first settlement on or after it is Monday 16/03, of the session of Thursday 12.
    List<BtaMarket.Event> events = market().events("TN0008000622", at(LocalDate.of(2026, 3, 2)),
        at(LocalDate.of(2026, 3, 20)));
    assertEquals(1, events.size());
    BtaMarket.Event e = events.getFirst();
    assertEquals(BtaMarket.Event.Kind.REDEMPTION, e.kind());
    assertEquals(LocalDate.of(2026, 3, 12), e.session());
    assertEquals(63_000, e.coupon(), 0);
    assertEquals(1_000_000, e.principal(), 0);
  }

  @Test
  void atTheEndOfTheFirstLoopALineHeldIsBoughtBackAtItsLastValue() {
    BtaMarket m = market();
    long loopEnd = CALENDAR.size() - HISTORY;
    Instant from = SimulatedMarketProvider.SIMULATION_EPOCH.plusMillis((loopEnd - 3) * DAY_MS);
    Instant to = SimulatedMarketProvider.SIMULATION_EPOCH.plusMillis((loopEnd + 2) * DAY_MS);
    List<BtaMarket.Event> events = m.events("TNCYAUILJ413", from, to);
    assertEquals(1, events.size());
    BtaMarket.Event e = events.getFirst();
    assertEquals(BtaMarket.Event.Kind.LOOP_END, e.kind());
    double last = m.day("TNCYAUILJ413", loopEnd - 1).orElseThrow().valuation().dirty();
    assertEquals(Math.round(last * 1000), e.principal(), 0);
    assertTrue(m.day("TNCYAUILJ413", loopEnd).isEmpty(), "not quoted in the second loop");
  }

  @Test
  void aJouissanceBetweenTwoAnniversariesGivesAShortFirstCoupon() {
    // BTA 7,75 % Mars 2035: jouissance 28/01/2026, coupons on 5 March; the first runs 36 days.
    Bond b = Bond.bta(1000, 0.0775, LocalDate.of(2035, 3, 5), LocalDate.of(2026, 1, 28));
    assertEquals(10, b.years());
    assertEquals(LocalDate.of(2026, 1, 28), b.start());
    List<BondPricer.Flow> flows = BondPricer.schedule(b);
    assertEquals(LocalDate.of(2026, 3, 5), flows.getFirst().date());
    assertEquals(77.5 * 36 / 365, flows.getFirst().coupon(), 1e-9);
    assertEquals(77.5, flows.get(1).coupon(), 1e-9);
    // After the first coupon, the accrued interest restarts from 5 March (the trade of 03/06/2026 settled so).
    assertEquals(77.5 * 92 / 365, BondPricer.accrued(b, LocalDate.of(2026, 6, 5)), 1e-9);
    // A jouissance on an anniversary is an ordinary line.
    assertNull(Bond.bta(1000, 0.0987, LocalDate.of(2032, 1, 8), LocalDate.of(2025, 1, 8)).accrualStart());
  }

  @Test
  void aTermSheetIsReadFromTheInstrumentMetadata() {
    BtaMarket.Line l = BtaMarket.line("TNRZET64V1L9", " BTA 7,75% Mars2035 ",
        "{\"nominal\":1000,\"couponRate\":0.0775,\"maturity\":\"2035-03-05\",\"accrualStart\":\"2026-01-28\","
            + "\"tradableFrom\":\"2026-01-29\",\"terms\":\"OFFICIAL\",\"source\":\"avis\"}");
    assertEquals("BTA 7,75% Mars2035", l.name());
    assertEquals(LocalDate.of(2026, 1, 28), l.bond().start());
    BtaMarket.Line measured = BtaMarket.line("TN0008000747", "BTA 7,2% Mai 2027",
        "{\"nominal\":1000,\"couponRate\":0.072,\"maturity\":\"2027-05-13\",\"accrualStart\":null,"
            + "\"tradableFrom\":\"2022-05-13\",\"terms\":\"MEASURED\",\"source\":\"mesure\"}");
    assertEquals(LocalDate.of(2026, 5, 13), BondPricer.previousCoupon(measured.bond(), LocalDate.of(2026, 9, 1)));
    assertTrue(measured.bond().start().isBefore(measured.tradableFrom()) || measured.bond().start()
        .equals(measured.tradableFrom().minusYears(1)));
    assertNull(BtaMarket.line("X", "x", "{\"maturity\":\"2030-01-01\"}"));
  }
}
