package com.pif.api.trading;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.finance.BondMove;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.PricePoint;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.trading.StressScenarios.Basis;
import com.pif.api.trading.StressScenarios.Move;
import com.pif.api.trading.StressScenarios.Target;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StressScenariosTest {

  private static final Instant DAY_1 = Instant.parse("2026-01-02T00:00:00Z");

  private static PriceFeed noData() {
    return new PriceFeed(new SimulatedMarketProvider(), BvmtReplay.of(List.of(), Map.of()),
        EuronextReplay.of(List.of(), List.of()));
  }

  private static Move regulatory(String currency, String assetClass, String sector) {
    return StressScenarios.of(noData(), currency, DAY_1, s -> s).stream()
        .filter(s -> s.id().equals("solvency-equity")).findFirst().orElseThrow()
        .moveOf().apply(new Target("X", assetClass, sector));
  }

  @Test
  void findsTheWorstRunOfSessions() {
    double[] r = {Double.NaN, Math.log(0.97), Math.log(1.02), Math.log(0.98), Math.log(0.98)};
    var day = StressScenarios.worst(r, 4, 1);
    assertEquals(1, day.to());
    assertEquals(-0.03, day.move(), 1e-12);
    var two = StressScenarios.worst(r, 4, 2);
    assertEquals(4, two.to());
    assertEquals(0.98 * 0.98 - 1, two.move(), 1e-12);
  }

  @Test
  void neverShowsACrashStillToCome() {
    double[] r = {Double.NaN, Math.log(0.99), Math.log(1.01), Math.log(0.80)};
    assertEquals(1, StressScenarios.worst(r, 2, 1).to());
    // game day 3, four sessions: positions 0 to 2 are over, position 3 is being played
    assertEquals(2, StressScenarios.completed(3, 0, 4));
    assertEquals(3, StressScenarios.completed(9, 0, 4)); // second loop: every session is known
  }

  @Test
  void aMarketThatNeverFellHasNoMeasuredShock() {
    assertNull(StressScenarios.worst(new double[] {Double.NaN, 0.01, 0.02}, 2, 1));
  }

  @Test
  void theIndexFundFallsWithTheSharesAndCommoditiesFallMore() {
    assertEquals(-0.39, regulatory("USD", "FUND", "Fonds indiciel (S&P 500)").fraction());
    assertEquals(-0.49, regulatory("USD", "FUND", "Matières premières — énergie").fraction());
    assertEquals(-0.39, regulatory("EUR", "EQUITY", "Banques").fraction());
    assertEquals(-0.49, regulatory("TND", "EQUITY", "BVMT").fraction());
    assertEquals(Basis.NONE, regulatory("TND", "BOND", "BVMT").basis());
  }

  @Test
  void aRateRiseLowersABondLessThanItsDurationAlone() {
    assertEquals(-0.0375, BondMove.ofYield(4, 50, 0.01), 1e-12);
  }

  @Test
  void aDividendDetachedIsNotALoss() {
    Instant a = Instant.parse("2026-01-10T00:00:00Z");
    Instant b = Instant.parse("2026-01-11T00:00:00Z");
    Instant c = Instant.parse("2026-01-12T00:00:00Z");
    var closes = List.of(new PricePoint(a, 10_000), new PricePoint(b, 9_600), new PricePoint(c, 9_600));
    // detached at the opening of the session that follows the first close: the same instant
    double[] r = PortfoliosService.totalReturns(closes, List.of(new PortfoliosService.Detached(a, 400)));
    assertArrayEquals(new double[] {0, 0}, r, 1e-12);
    assertTrue(PortfoliosService.totalReturns(closes, List.of())[0] < -0.03);
  }
}
