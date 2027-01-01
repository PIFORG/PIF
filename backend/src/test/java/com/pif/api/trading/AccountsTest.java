package com.pif.api.trading;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.OrderSide;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRepository.PortfolioRow;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Euro accounts: which market they trade, the PEA's rules, French taxation and the transaction tax. */
class AccountsTest {

  private static final int YEAR = 255;

  private static InstrumentRow share(String symbol, String currency, String metadata) {
    return new InstrumentRow(UUID.randomUUID(), symbol, symbol, "EQUITY", "Banques", currency, "ACTIVE", 3, 0, 1,
        "EUR".equals(currency) ? "EURONEXT_EOD" : "CMF_BVMT_HIST", symbol, false, metadata);
  }

  private static final InstrumentRow LVMH = share("MC", "EUR", "{\"market\":\"FR\",\"ttf\":true,\"pea\":true}");
  private static final InstrumentRow STELLANTIS = share("STLAP", "EUR", "{\"market\":\"FR\",\"ttf\":false,\"pea\":true}");
  private static final InstrumentRow BIAT = share("BIAT", "TND", "{\"market\":\"TN\"}");

  private static Instant day(long d) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + d * BUCKETS_PER_DAY * BUCKET_MS);
  }

  private static PortfolioRow portfolio(String currency, String type, long contributions, long realized) {
    return new PortfolioRow(UUID.randomUUID(), UUID.randomUUID(), "p", currency, "ACTIVE", contributions, 0,
        contributions, realized, 0, 0, 50, 0, day(0), day(0), null, type);
  }

  @Test
  void theCurrencyFixesTheMarket() {
    PortfolioRow dinars = portfolio("TND", "CTO", 10_000_000, 0);
    PortfolioRow euros = portfolio("EUR", "CTO", 10_000_000, 0);
    assertThat(Accounts.refusal(dinars, BIAT)).isNull();
    assertThat(Accounts.refusal(euros, LVMH)).isNull();
    assertThat(Accounts.refusal(dinars, LVMH)).contains("en dinars");
    assertThat(Accounts.refusal(euros, BIAT)).contains("en euros");
  }

  @Test
  void aPeaHoldsEuropeanSharesOnly() {
    PortfolioRow pea = portfolio("EUR", "PEA", 10_000_000, 0);
    assertThat(Accounts.refusal(pea, STELLANTIS)).isNull();
    InstrumentRow outside = share("XYZ", "EUR", "{\"market\":\"FR\",\"pea\":false}");
    assertThat(Accounts.refusal(pea, outside)).contains("pas éligible au PEA");
  }

  @Test
  void theTransactionTaxFollowsTheReplayedDateAndTheBofipList() {
    // 0.3 % until 31/03/2025, 0.4 % from 01/04/2025; nothing on a share whose seat is outside France
    assertThat(Accounts.buyTaxBps(LVMH, LocalDate.of(2025, 3, 31))).isEqualTo(30);
    assertThat(Accounts.buyTaxBps(LVMH, LocalDate.of(2025, 4, 1))).isEqualTo(40);
    assertThat(Accounts.buyTaxBps(STELLANTIS, LocalDate.of(2026, 5, 22))).isZero();
    assertThat(Accounts.buyTaxBps(BIAT, LocalDate.of(2026, 5, 22))).isZero();
    // on a purchase only: 10 000 € of LVMH costs 25 € of commission and 40 € of tax; the sale only the commission
    FeeSchedule fees = new FeeSchedule(25, 500, 40);
    assertThat(fees.fee(OrderSide.BUY, 10_000_000)).isEqualTo(25_000 + 40_000);
    assertThat(fees.fee(OrderSide.SELL, 10_000_000)).isEqualTo(25_000);
  }

  @Test
  void aPeaIsTaxedAtClosureByItsAgeInReplayedSessions() {
    PortfolioRow pea = portfolio("EUR", "PEA", 100_000_000, 0);
    // 10 000 € of gain: 31.4 % before 5 × 255 sessions, 18.6 % after
    var young = Accounts.tax(pea, 110_000_000, 0, day(100), YEAR);
    assertThat(young.rate()).isEqualTo(0.128 + 0.186);
    assertThat(young.tax()).isEqualTo(Math.round(10_000_000 * (0.128 + 0.186)));
    assertThat(young.sessionsForExemption()).isEqualTo(5L * YEAR);
    var old = Accounts.tax(pea, 110_000_000, 0, day(5L * YEAR), YEAR);
    assertThat(old.rate()).isEqualTo(0.186);
    assertThat(old.tax()).isEqualTo(1_860_000);
    // no tax on a loss
    assertThat(Accounts.tax(pea, 90_000_000, 0, day(100), YEAR).tax()).isZero();
    // a withdrawal before 5 years would close the plan: refused; allowed after
    assertThat(Accounts.withdrawalRefusal(pea, day(100), YEAR)).contains("clôture");
    assertThat(Accounts.withdrawalRefusal(pea, day(5L * YEAR), YEAR)).isNull();
  }

  @Test
  void anOrdinaryEuroAccountBearsTheFlatTaxOnRealisedGains() {
    var cto = Accounts.tax(portfolio("EUR", "CTO", 100_000_000, 0), 100_000_000, 2_000_000, day(10), YEAR);
    assertThat(cto.account()).isEqualTo("CTO");
    assertThat(cto.tax()).isEqualTo(Math.round(2_000_000 * 0.314));
    // a dinar account: French taxation does not apply
    assertThat(Accounts.tax(portfolio("TND", "CTO", 1, 0), 1, 1, day(1), YEAR)).isNull();
    assertThat(Accounts.withdrawalRefusal(portfolio("EUR", "CTO", 1, 0), day(1), YEAR)).isNull();
  }

  private static final InstrumentRow APPLE = share("AAPL", "USD", "{\"market\":\"US\",\"group\":\"DJIA\"}");

  @Test
  void aDollarAccountTradesTheAmericanMarketsOnly() {
    PortfolioRow dollars = portfolio("USD", "CTO", 10_000_000, 0);
    assertThat(Accounts.marketOf("USD")).isEqualTo("US");
    assertThat(Accounts.marketOf(APPLE)).isEqualTo("US");
    assertThat(Accounts.refusal(dollars, APPLE)).isNull();
    assertThat(Accounts.refusal(dollars, LVMH)).contains("en dollars", "le marché français");
    assertThat(Accounts.refusal(portfolio("EUR", "CTO", 10_000_000, 0), APPLE)).contains("compte en dollars");
    // no French tax on a dollar account
    assertThat(Accounts.tax(dollars, 12_000_000, 1_000_000, day(10), YEAR)).isNull();
  }

  @Test
  void theSecFeeIsTheRateInForceAtTheReplayedSession() {
    // 23.10 $ per million until 21/05/2018, 13.00 $ from 22/05/2018 … 0 $ from 14/05/2025, 20.60 $ from 04/04/2026
    assertThat(Accounts.sellTaxBps(APPLE, LocalDate.of(2018, 1, 2))).isCloseTo(0.231, org.assertj.core.data.Offset.offset(1e-12));
    assertThat(Accounts.sellTaxBps(APPLE, LocalDate.of(2018, 5, 22))).isCloseTo(0.13, org.assertj.core.data.Offset.offset(1e-12));
    assertThat(Accounts.sellTaxBps(APPLE, LocalDate.of(2025, 12, 1))).isZero();
    assertThat(Accounts.sellTaxBps(APPLE, LocalDate.of(2026, 4, 4))).isCloseTo(0.206, org.assertj.core.data.Offset.offset(1e-12));
    assertThat(Accounts.sellTaxBps(LVMH, LocalDate.of(2026, 4, 4))).isZero();
    // a sale of 100 000 $ pays 2.06 $ at 20.60 $ per million; a purchase pays none
    FeeSchedule f = new FeeSchedule(25, 500, 0, 0.206);
    assertThat(f.fee(OrderSide.SELL, 100_000_000) - f.commission(100_000_000)).isEqualTo(2_060);
    assertThat(f.fee(OrderSide.BUY, 100_000_000)).isEqualTo(f.commission(100_000_000));
  }
}
