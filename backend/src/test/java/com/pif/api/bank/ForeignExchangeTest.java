package com.pif.api.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.market.SimulatedMarketProvider;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** The bank's exchange desk on the BCT fixing of 22/12/2026 (USD 3,13363 TND, EUR 3,31362 TND). */
class ForeignExchangeTest {

  private static final ForeignExchange.Fixing DAY =
      new ForeignExchange.Fixing(LocalDate.of(2026, 12, 22), 3.13363, 3.31362);

  @Test
  void theRulesAreTheCitedOnes() {
    assertEquals(0.0015, ForeignExchange.SPREAD, 1e-12); // 15 pips, circular 2016-01 art. 17
    assertEquals(0.002, ForeignExchange.COMMISSION, 1e-12); // 2 ‰, BTK tariff 16/06/2025
    assertEquals(List.of("TND", "EUR", "USD"), ForeignExchange.CURRENCIES);
  }

  @Test
  void dinarsIntoDollars_commissionFirstThenTheBanksAsk() {
    var q = ForeignExchange.quote("TND", "USD", 1_000_000, DAY); // 1 000 DT
    assertEquals(2_000, q.commission()); // 2 DT
    assertEquals(318_404, q.credited()); // 998 DT at 1 / (3,13363 + 0,00075): 318,404 $
    assertEquals(1 / 3.13363, q.mid(), 1e-12);
    assertEquals(1 / 3.13438, q.rate(), 1e-12);
    assertEquals(76, q.spreadCost()); // 0,076 $: the commission (≈ 0,64 $) is what costs
    assertEquals(LocalDate.of(2026, 12, 22), q.fixingDate());
  }

  @Test
  void eurosIntoDinars_atTheBanksBid() {
    var q = ForeignExchange.quote("EUR", "TND", 1_000_000, DAY); // 1 000 €
    assertEquals(3_306_244, q.credited()); // 998 € at 3,31362 − 0,00075
  }

  @Test
  void euroAgainstDollar_isTheCrossOfTheTwoDinarRates() {
    var q = ForeignExchange.quote("EUR", "USD", 1_000_000, DAY);
    assertEquals(3.31362 / 3.13363, q.mid(), 1e-12);
    assertEquals((3.31362 - 0.00075) / (3.13363 + 0.00075), q.rate(), 1e-12);
    assertEquals(1_054_831, q.credited());
    var back = ForeignExchange.quote("USD", "EUR", 1_000_000, DAY);
    assertEquals(943_350, back.credited());
  }

  @Test
  void aRoundTripNeverGains() {
    for (String a : ForeignExchange.CURRENCIES) {
      for (String b : ForeignExchange.CURRENCIES) {
        if (a.equals(b)) continue;
        long there = ForeignExchange.quote(a, b, 5_000_000, DAY).credited();
        long back = ForeignExchange.quote(b, a, there, DAY).credited();
        assertTrue(back < 5_000_000, a + " → " + b + " → " + a + " : " + back);
        assertTrue(back > 5_000_000 * 0.995, "the loss is the two commissions and spreads, about 0,4 %: " + back);
      }
    }
  }

  @Test
  void theAppliedRateIsNeverBetterThanTheMid() {
    for (String a : ForeignExchange.CURRENCIES) {
      for (String b : ForeignExchange.CURRENCIES) {
        if (a.equals(b)) continue;
        var q = ForeignExchange.quote(a, b, 1_234_567, DAY);
        assertTrue(q.rate() < q.mid(), a + b);
        assertTrue(q.credited() <= Math.floor((q.debited() - q.commission()) * q.mid()), a + b);
      }
    }
  }

  @Test
  void aThousandthTooSmallToConvertCreditsNothing() {
    assertEquals(0, ForeignExchange.quote("TND", "USD", 1, DAY).credited()); // 0,001 DT is not 0,001 $
  }

  @Test
  void sameCurrencyOrUnknownCurrencyOrNothingIsRefused() {
    assertThrows(IllegalArgumentException.class, () -> ForeignExchange.quote("TND", "TND", 1_000, DAY));
    assertThrows(IllegalArgumentException.class, () -> ForeignExchange.quote("TND", "GBP", 1_000, DAY));
    assertThrows(IllegalArgumentException.class, () -> ForeignExchange.quote("TND", "USD", 0, DAY));
  }

  @Test
  void fixingsKeepOnlyTheDaysBothCurrenciesWereQuoted() {
    var usd = new TreeMap<LocalDate, Double>();
    var eur = new TreeMap<LocalDate, Double>();
    usd.put(LocalDate.of(2018, 1, 2), 2.48);
    eur.put(LocalDate.of(2018, 1, 2), 2.97);
    usd.put(LocalDate.of(2018, 1, 3), 2.49); // no euro that day
    var f = ForeignExchange.fixings(usd, eur);
    assertEquals(1, f.size());
    assertEquals(LocalDate.of(2018, 1, 2), f.get(0).date());
  }

  @Test
  void gameDayNShowsFixingNModuloT_onItsOwnCalendar() {
    var list = List.of(new ForeignExchange.Fixing(LocalDate.of(2018, 1, 2), 2.48, 2.97),
        new ForeignExchange.Fixing(LocalDate.of(2018, 1, 3), 2.49, 2.98),
        new ForeignExchange.Fixing(LocalDate.of(2018, 1, 4), 2.50, 2.99));
    var fx = new ForeignExchange(() -> list);
    Instant day0 = SimulatedMarketProvider.SIMULATION_EPOCH;
    Duration day = Duration.ofMillis(SimulatedMarketProvider.BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY);
    assertEquals(LocalDate.of(2018, 1, 2), fx.fixing(day0).date());
    assertEquals(LocalDate.of(2018, 1, 2), fx.fixing(day0.plus(day).minusMillis(1)).date()); // all day long
    assertEquals(LocalDate.of(2018, 1, 3), fx.fixing(day0.plus(day)).date());
    assertEquals(LocalDate.of(2018, 1, 2), fx.fixing(day0.plus(day.multipliedBy(3))).date()); // the loop
    assertEquals(LocalDate.of(2018, 1, 4), fx.fixing(day0.minus(day)).date()); // before the epoch, too
  }

  @Test
  void withoutRatesTheDeskSaysSo() {
    var fx = new ForeignExchange(List::of);
    assertFalse(fx.available());
    assertThrows(IllegalStateException.class, () -> fx.fixing(Instant.now()));
  }

  @Test
  void theRateIsSaidPerUnitOfTheForeignCurrency() {
    assertEquals("1 USD = 3,13438 TND",
        ForeignExchange.quote("TND", "USD", 1_000_000, DAY).rateText());
    assertEquals("1 EUR = 3,31287 TND",
        ForeignExchange.quote("EUR", "TND", 1_000_000, DAY).rateText());
    assertEquals("1 EUR = 1,05695 USD",
        ForeignExchange.quote("EUR", "USD", 1_000_000, DAY).rateText());
    assertEquals("1 EUR = 1,05793 USD",
        ForeignExchange.quote("USD", "EUR", 1_000_000, DAY).rateText());
  }
}
