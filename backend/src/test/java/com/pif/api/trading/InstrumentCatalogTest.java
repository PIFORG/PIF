package com.pif.api.trading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.SessionBar;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.trading.InstrumentCatalog.Role;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InstrumentCatalogTest {

  private static final String ISIN = "TN0001800457";

  private static InstrumentRow row(String symbol, String providerId, String providerSymbol, boolean fictional,
      String metadata) {
    return new InstrumentRow(UUID.randomUUID(), symbol, symbol, "EQUITY", "Banque", "TND", "ACTIVE", 3, 0, 1,
        providerId, providerSymbol, fictional, metadata);
  }

  private static final InstrumentRow TICKER = row("BIAT", "CMF_BVMT_HIST", ISIN, false, null);
  private static final InstrumentRow ISIN_ROW = row(ISIN, "CMF_BVMT_HIST", ISIN, false, "{\"tradable\": true}");
  private static final InstrumentRow OLD_CODE = row("BV180045", "CMF_BVMT_HIST", "180045", false, "{\"tradable\": true}");
  private static final InstrumentRow ONLY_ISIN = row("TN0001000108", "CMF_BVMT_HIST", "TN0001000108", false, null);
  private static final InstrumentRow FICTIONAL = row("CTB", "pif-simulated-v1", "CTB", true, null);
  private static final InstrumentRow INDEX = row("SPX", "YAHOO", "^GSPC", false, "{\"tradable\": false}");

  private static InstrumentCatalog catalog() {
    List<LocalDate> calendar = new ArrayList<>();
    List<SessionBar> bars = new ArrayList<>();
    for (LocalDate d = LocalDate.of(2024, 1, 1); calendar.size() < 30; d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() > 5) continue;
      calendar.add(d);
      bars.add(new SessionBar(d, 10_100, 9_900, 10_000, 10));
    }
    BvmtReplay replay = BvmtReplay.of(calendar, Map.of(ISIN, bars, "TN0001000108", bars));
    TradingRepository repo = mock(TradingRepository.class);
    when(repo.instruments()).thenReturn(List.of(ISIN_ROW, TICKER, OLD_CODE, ONLY_ISIN, FICTIONAL, INDEX));
    return new InstrumentCatalog(repo, new PriceFeed(new SimulatedMarketProvider(), replay));
  }

  @Test
  void aReplayedShareIsListedOnceUnderItsTicker() {
    InstrumentCatalog catalog = catalog();
    assertEquals(Role.LISTED, catalog.role(TICKER));
    assertEquals(Role.DUPLICATE, catalog.role(ISIN_ROW));
    assertEquals("BIAT", catalog.preferredSymbol(ISIN_ROW));
    assertEquals(Role.LISTED, catalog.role(ONLY_ISIN));
  }

  @Test
  void aBvmtSeriesThatIsNotReplayedIsArchivedNotTradable() {
    InstrumentCatalog catalog = catalog();
    assertEquals(Role.ARCHIVE, catalog.role(OLD_CODE));
    assertFalse(catalog.tradable(OLD_CODE));
  }

  @Test
  void fictionalAndOtherMarketsKeepTheirOwnRules() {
    InstrumentCatalog catalog = catalog();
    assertTrue(catalog.tradable(FICTIONAL));
    assertEquals(Role.LISTED, catalog.role(INDEX));
    assertFalse(catalog.tradable(INDEX));
  }
}
