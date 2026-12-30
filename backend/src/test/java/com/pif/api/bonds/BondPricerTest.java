package com.pif.api.bonds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.bonds.BondPricer.Bond;
import com.pif.api.bonds.BondPricer.Curve;
import com.pif.api.bonds.BondPricer.CurvePoint;
import com.pif.api.bonds.BondPricer.Flow;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BondPricerTest {

  /** BVMT notice: BTA 8,8 % Sept 2032 (B0932), nominal 1 000 DT, in fine, jouissance 28/09/2022, échéance 28/09/2032. */
  static final Bond BTA_2032 = Bond.inFine(1000, 0.088, LocalDate.of(2032, 9, 28), 10);

  /** Official curve of 24/12/2026 (tunisiayieldcurve.tn), the first points as published. */
  static Curve curve20261224() {
    return new Curve(LocalDate.of(2026, 12, 24), List.of(
        new CurvePoint(1 / 365.0, 0.0698922488528),
        new CurvePoint(1, 0.0768917990865),
        new CurvePoint(2, 0.0810074886571),
        new CurvePoint(3, 0.0835098151931),
        new CurvePoint(4, 0.0850967797685),
        new CurvePoint(5, 0.0861493527475)));
  }

  static Curve flat(double r) {
    List<CurvePoint> pts = new ArrayList<>();
    pts.add(new CurvePoint(1 / 365.0, r));
    for (int y = 1; y <= 20; y++) pts.add(new CurvePoint(y, r));
    return new Curve(LocalDate.of(2026, 1, 1), pts);
  }

  @Test
  void theCurveGivesBackThePublishedDiscountFactors() {
    Curve c = curve20261224();
    assertEquals(0.9285983985098, c.discount(1), 1e-12);
    assertEquals(0.8557415018036, c.discount(2), 1e-12);
    // halfway between two published maturities: the rate is interpolated, not the factor
    assertEquals((0.0768917990865 + 0.0810074886571) / 2, c.rate(1.5), 1e-15);
    // held flat beyond the last point
    assertEquals(0.0861493527475, c.rate(9), 1e-15);
  }

  @Test
  void aBtaPaysAYearlyCouponAndItsNominalAtMaturity() {
    List<Flow> flows = BondPricer.schedule(BTA_2032);
    assertEquals(10, flows.size());
    assertEquals(LocalDate.of(2023, 9, 28), flows.getFirst().date());
    assertEquals(88, flows.getFirst().total(), 1e-9);
    assertEquals(1088, flows.getLast().total(), 1e-9);
    assertEquals(LocalDate.of(2032, 9, 28), flows.getLast().date());
  }

  @Test
  void accruedInterestCountsActualDaysOver365() {
    // 28/09/2026 → 24/12/2026 = 87 days
    assertEquals(1000 * 0.088 * 87 / 365, BondPricer.accrued(BTA_2032, LocalDate.of(2026, 12, 24)), 1e-9);
    assertEquals(0, BondPricer.accrued(BTA_2032, LocalDate.of(2026, 9, 28)), 1e-12);
    assertEquals(0, BondPricer.accrued(BTA_2032, LocalDate.of(2032, 9, 28)), 1e-12);
  }

  @Test
  void onACurveFlatAtTheCouponTheBondIsWorthParOnACouponDate() {
    var v = BondPricer.value(BTA_2032, flat(0.088), LocalDate.of(2026, 9, 28));
    // exact/365 with leap years: 366-day periods move the price by a few hundredths of a point, no more
    assertEquals(100, v.cleanPct(), 0.05);
    assertEquals(0.088, v.yield(), 1e-4);
  }

  @Test
  void theYieldGivesBackThePrice() {
    LocalDate s = LocalDate.of(2026, 12, 24);
    var v = BondPricer.value(BTA_2032, curve20261224(), s);
    assertEquals(v.dirty(), BondPricer.dirtyAtYield(BTA_2032, s, v.yield()), 1e-6);
    assertEquals(v.clean(), v.dirty() - v.accrued(), 1e-9);
    // the bond pays 8,8 % on a curve at 7,7-8,6 %: above par, its yield on the curve
    assertTrue(v.cleanPct() > 100, "cleanPct " + v.cleanPct());
    assertTrue(v.yield() > 0.083 && v.yield() < 0.0862, "yield " + v.yield());
    assertEquals(LocalDate.of(2027, 9, 28), v.nextCoupon());
  }

  @Test
  void durationAndConvexityMatchFiniteDifferences() {
    LocalDate s = LocalDate.of(2026, 12, 24);
    double y = 0.085;
    double h = 1e-5;
    double p = BondPricer.dirtyAtYield(BTA_2032, s, y);
    double up = BondPricer.dirtyAtYield(BTA_2032, s, y + h);
    double down = BondPricer.dirtyAtYield(BTA_2032, s, y - h);
    assertEquals(-(up - down) / (2 * h) / p, BondPricer.modifiedDuration(BTA_2032, s, y), 1e-6);
    assertEquals((up - 2 * p + down) / (h * h) / p, BondPricer.convexity(BTA_2032, s, y), 1e-3);
  }

  @Test
  void aHigherCurveLowersThePrice() {
    LocalDate s = LocalDate.of(2026, 12, 24);
    assertTrue(BondPricer.value(BTA_2032, flat(0.10), s).clean() < BondPricer.value(BTA_2032, flat(0.08), s).clean());
  }

  @Test
  void aNationalLoanWithDeferredAmortizationRepaysEqualInstalmentsAfterItsGracePeriod() {
    // « 7 ans dont 2 ans de franchise », nominal 100 DT, 9 %: five repayments of 20 DT, interest on what is owed
    Bond en = new Bond(100, 0.09, LocalDate.of(2028, 3, 1), 7, 5);
    List<Flow> flows = BondPricer.schedule(en);
    assertEquals(List.of(0.0, 0.0, 20.0, 20.0, 20.0, 20.0, 20.0), flows.stream().map(Flow::principal).toList());
    assertEquals(9, flows.get(0).coupon(), 1e-9);
    assertEquals(9, flows.get(2).coupon(), 1e-9);
    assertEquals(7.2, flows.get(3).coupon(), 1e-9);
    assertEquals(1.8, flows.get(6).coupon(), 1e-9);
    assertEquals(60, BondPricer.outstanding(en, LocalDate.of(2025, 3, 1)), 1e-9);
    // accrued on what is still owed: 60 DT × 9 % × 31/365
    assertEquals(60 * 0.09 * 31 / 365, BondPricer.accrued(en, LocalDate.of(2025, 4, 1)), 1e-9);
    // quoted on the capital still owed: near par on a curve at its coupon
    assertEquals(100, BondPricer.value(en, flat(0.09), LocalDate.of(2025, 3, 1)).cleanPct(), 0.05);
  }

  @Test
  void aMaturedBondHasNoPrice() {
    assertThrows(IllegalArgumentException.class, () -> BondPricer.value(BTA_2032, flat(0.08), LocalDate.of(2032, 9, 28)));
    assertThrows(IllegalArgumentException.class, () -> new Bond(100, 0.09, LocalDate.of(2028, 3, 1), 5, 6));
  }
}
