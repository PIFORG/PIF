package com.pif.api.trading;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.Execution;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The French transaction tax on the day's net purchase position (BOI-TCA-FIN-10-30 § 137). */
class TransactionTaxTest {

  private static final double BPS = 40;

  private static Instant at(long day, int period) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (day * BUCKETS_PER_DAY + period) * BUCKET_MS);
  }

  @Test
  void theNetPositionIsValuedAtTheDaysAveragePurchasePriceRoundedUpToTheCent() {
    // 1 000 bought at 50 €, 500 at 49 €, 600 sold: 900 net × 49.67 € (49.666… rounded up) × 0.4 % = 178.812 €
    assertThat(TransactionTax.due(1_500, 600, 1_000 * 50_000 + 500 * 49_000, BPS)).isEqualTo(178_812);
    // nothing when the day's sales cover its purchases
    assertThat(TransactionTax.due(100, 100, 100 * 50_000, BPS)).isZero();
    assertThat(TransactionTax.due(100, 150, 100 * 50_000, BPS)).isZero();
  }

  @Test
  void aRoundTripWithinTheSessionEndsWithoutTax() {
    TransactionTax tax = new TransactionTax();
    double bought = tax.charge("MC", at(3, 10), OrderSide.BUY, 20, 20 * 479_100, BPS);
    assertThat(bought).isEqualTo(Math.round(20 * 479_100 * 0.004));
    // selling them the same session takes the tax back: what the day was charged is the law's tax, here nothing
    double sold = tax.charge("MC", at(3, 200), OrderSide.SELL, 20, 20 * 481_000, BPS);
    assertThat(bought + sold).isZero();
  }

  @Test
  void eachTradeIsChargedTheChangeOfTheDaysTax() {
    TransactionTax tax = new TransactionTax();
    double total = 0;
    total += tax.charge("AC", at(5, 1), OrderSide.BUY, 1_000, 1_000 * 50_000, BPS);
    total += tax.charge("AC", at(5, 2), OrderSide.BUY, 500, 500 * 49_000, BPS);
    total += tax.charge("AC", at(5, 3), OrderSide.SELL, 600, 600 * 49_500, BPS);
    assertThat(total).isEqualTo(TransactionTax.due(1_500, 600, 1_000 * 50_000 + 500 * 49_000, BPS));
    // the preview of a further sale is the refund it would bring, and changes nothing
    assertThat(tax.preview("AC", at(5, 4), OrderSide.SELL, 900, 900 * 49_500, BPS)).isEqualTo(-178_812);
    assertThat(tax.preview("AC", at(5, 4), OrderSide.SELL, 900, 900 * 49_500, BPS)).isEqualTo(-178_812);
  }

  @Test
  void aSaleOfSharesBoughtAnotherDayIsNotRefunded() {
    TransactionTax tax = new TransactionTax();
    double monday = tax.charge("MC", at(1, 5), OrderSide.BUY, 10, 10 * 480_000, BPS);
    assertThat(monday).isPositive();
    // Tuesday's sale: no purchase that day, no tax to take back; Monday's tax stays due
    assertThat(tax.charge("MC", at(2, 5), OrderSide.SELL, 10, 10 * 485_000, BPS)).isZero();
    // another share's day is its own
    assertThat(tax.charge("AC", at(1, 6), OrderSide.SELL, 10, 10 * 45_000, BPS)).isZero();
  }

  @Test
  void aRefundComesBackAsCashAndRealisedGainKeepingTheLedgerBalanced() {
    // 20 bought at 479.10 € with 23.955 € commission + 38.328 € tax, sold at the same price with 23.955 € commission
    Ledger ledger = Ledger.empty(50_000_000);
    Ledger.bookExecution(ledger, new Execution("MC", OrderSide.BUY, 479_100, 20, 23_955 + 38_328, 479_100));
    Ledger.bookExecution(ledger, new Execution("MC", OrderSide.SELL, 479_100, 20, 23_955, 479_100));
    ledger.refundFee(38_328);
    // the round trip costs only the two commissions, as the law asks no tax on it
    assertThat(ledger.cash()).isEqualTo(50_000_000 - 2 * 23_955);
    assertThat(ledger.feesPaid()).isEqualTo(2 * 23_955);
    assertThat(ledger.realizedPnl()).isEqualTo(-2 * 23_955);
  }
}
