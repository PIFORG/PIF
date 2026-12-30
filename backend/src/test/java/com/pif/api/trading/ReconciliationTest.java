package com.pif.api.trading;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Equity minus contributions must be explained to the last thousandth: realised, unrealised, dividends received. */
class ReconciliationTest {

  private static double difference(double cash, double income, double optionsValue, double optionsCost) {
    Instant now = Instant.parse("2026-01-10T00:00:00Z");
    Map<String, Object> out = Analytics.portfolioAnalytics(new Analytics.AnalyticsInput(now,
        now.minusSeconds(864_000), cash, 0, 10_000, 0, 0, 0, List.of(), List.of(), List.of(), Map.of(), cash,
        List.of(), null, optionsValue, optionsCost, income));
    return ((Number) ((Map<?, ?>) out.get("reconciliation")).get("difference")).doubleValue();
  }

  @Test
  void aDividendReceivedIsAGainAndNotAGap() {
    assertEquals(0, difference(10_040, 40, 0, 0), 1e-9);
  }

  @Test
  void optionsCountForTheirValueLessTheirCost() {
    assertEquals(0, difference(9_700, 0, 450, 300), 1e-9);
  }

  @Test
  void aPositionThatWasNeverPaidForStillShows() {
    assertEquals(300, difference(10_000, 0, 300, 300), 1e-9);
  }
}
