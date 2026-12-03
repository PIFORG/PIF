package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.trading.TradingRepository.InstrumentRow;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Desk and order-book tradability: consultation-only series must never reach the ledger. */
class InstrumentTradabilityTest {

  private static InstrumentRow row(String sector, String currency, boolean fictional, String metadata) {
    return new InstrumentRow(UUID.randomUUID(), "AAPL", "Apple", "EQUITY", sector, currency, "ACTIVE", 3, 0, 1,
        "ARCHIVE_30Y", "AAPL", fictional, metadata);
  }

  @Test
  void jsonbTextWithSpaceIsHonoured() {
    // PostgreSQL renders jsonb::text as {"tradable": false} — the space used to defeat the check.
    assertThat(PortfoliosService.isTradable(row("Equity: Stock", "USD", false, "{\"market\": \"US\", \"tradable\": false}")))
        .isFalse();
  }

  @Test
  void compactJsonIsHonoured() {
    assertThat(PortfoliosService.isTradable(row("Equity: Stock", "USD", false, "{\"tradable\":false}"))).isFalse();
  }

  @Test
  void indexSectorIsNeverTradable() {
    assertThat(PortfoliosService.isTradable(row("Indice", "USD", false, "{\"tradable\": true}"))).isFalse();
  }

  @Test
  void realBvmtEquityIsTradable() {
    assertThat(PortfoliosService.isTradable(row("BVMT", "TND", false, "{\"market\": \"TN\", \"tradable\": true}")))
        .isTrue();
    assertThat(PortfoliosService.isTradable(row("BVMT", "TND", false, null))).isTrue();
  }

  @Test
  void fictionalInstrumentsStayTradable() {
    assertThat(PortfoliosService.isTradable(row("Tech", "TND", true, "{\"tradable\": false}"))).isTrue();
  }
}
