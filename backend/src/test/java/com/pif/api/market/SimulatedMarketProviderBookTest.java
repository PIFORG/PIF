package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Fictional instruments trade on the same square-root latent book as the replayed BVMT shares. */
class SimulatedMarketProviderBookTest {

  private final SimulatedMarketProvider provider = new SimulatedMarketProvider();

  private static Instant period(long bucket) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
  }

  @Test
  void kappaComesFromTheInstrumentsVolatilityAndTheMeasuredValueTraded() {
    MarketQuote q = provider.quote("CTB", period(1_000));
    assertFalse(q.book().flat());
    // κ = σ/√V, V = 108 415.5 TND / price: CTB, σ = 1.4 % a day.
    double shares = SimulatedMarketProvider.DAILY_VALUE_TRADED_TND / (q.mid() / 1000);
    assertEquals(0.014 / Math.sqrt(shares), q.book().kappa(), 1e-12);
    // Continuous, dynamic threshold ± 2 % around the price, no session so no static threshold.
    assertEquals(MarketQuote.Phase.CONTINUOUS, q.book().phase());
    assertEquals(q.mid() * 1.02, q.book().upper(), BvmtReplay.TICK);
    assertEquals(q.mid() * 0.98, q.book().lower(), BvmtReplay.TICK);
    assertEquals(Double.POSITIVE_INFINITY, q.book().staticUpper());
    // Prices are unchanged by the book.
    assertEquals(q.mid(), provider.quote("CTB", period(1_000), List.of()).mid());
  }

  @Test
  void aPortfoliosFootprintMovesThePriceAndAReservationStopsTrading() {
    Instant trade = period(1_000).plusSeconds(60);
    var footprints = List.of(new BvmtReplay.Footprint(trade, 0.01, trade.plusMillis(BvmtReplay.RESERVATION_MS)));
    MarketQuote base = provider.quote("CTB", period(1_001));
    MarketQuote moved = provider.quote("CTB", period(1_001), footprints);
    // Right after the trade, G = 1: the price is 1 % higher.
    assertEquals(Math.round(base.mid() * 1.01), moved.mid(), 1);
    assertEquals(MarketQuote.Phase.RESERVED, moved.book().phase());
    assertEquals(period(1_003), moved.book().opensAt()); // reserved until 10 min after the trade: next period start
    assertEquals(MarketQuote.Phase.AUCTION, provider.quote("CTB", period(1_003), footprints).book().phase());
    assertEquals(MarketQuote.Phase.CONTINUOUS, provider.quote("CTB", period(1_004), footprints).book().phase());
    assertNull(provider.quote("CTB", period(1_004), footprints).book().opensAt());
  }

  @Test
  void aRoomMarkScalesTheBookWithThePrices() {
    MarketQuote q = provider.quote("CTB", period(1_000));
    MarketQuote marked = q.scaled(0.9);
    assertEquals(Math.round(q.mid() * 0.9), marked.mid());
    assertEquals(q.book().kappa(), marked.book().kappa());
    assertEquals(q.book().upper() * 0.9, marked.book().upper(), 1e-9);
    assertEquals(MarketQuote.Phase.CONTINUOUS, marked.book().phase());
  }
}
