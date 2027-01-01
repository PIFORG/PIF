package com.pif.api.turbos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.turbos.TurboMarket.Product;
import com.pif.api.turbos.TurboMarket.Side;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Average cost, realised P&L and the 10 % thresholds of article 62 § 2. */
class TurboBookTest {

  private static final Product CALL = new Product(Side.CALL, 812, LocalDate.of(2026, 12, 22), 8_240_000);
  private static final Instant T0 = Instant.parse("2026-03-01T10:00:00Z");

  @Test
  void averageCostAndRealisedPnl() {
    TurboBook book = new TurboBook();
    book.buy(CALL, 100, 148_000, 1_470, T0); // 100 at 1.48 €
    book.buy(CALL, 100, 152_000, 1_510, T0.plusSeconds(60)); // 100 at 1.52 €
    assertThat(book.quantity(CALL)).isEqualTo(200);
    assertThat(book.open().get(0).averagePrice()).isEqualTo(1_500);
    TurboBook.Applied sold = book.sell(CALL, 50, 80_000); // 50 at 1.60 €
    assertThat(sold.realizedPnl()).isEqualTo(80_000 - 75_000);
    assertThat(book.open().get(0).cost()).isEqualTo(225_000);
    TurboBook.Applied knocked = book.sell(CALL, 150, 0); // knock-out: worth 0
    assertThat(knocked.realizedPnl()).isEqualTo(-225_000);
    assertThat(book.open()).isEmpty();
    assertThatThrownBy(() -> book.sell(CALL, 1, 1_000)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void thresholdsAreMultiplesOfTenPercentOfTheInitialValue() {
    assertThat(TurboBook.threshold(1_000, 1_000)).isZero();
    assertThat(TurboBook.threshold(901, 1_000)).isZero();
    assertThat(TurboBook.threshold(900, 1_000)).isEqualTo(1);
    assertThat(TurboBook.threshold(650, 1_000)).isEqualTo(3);
    assertThat(TurboBook.threshold(0, 1_000)).isEqualTo(10);
    assertThat(TurboBook.threshold(1_500, 1_000)).isZero();
  }

  @Test
  void aPurchaseResetsTheNotifiedThresholdToTheNewAverage() {
    TurboBook book = new TurboBook();
    book.buy(CALL, 100, 100_000, 990, T0);
    book.markAlerted(CALL, 3);
    assertThat(book.open().get(0).alerted()).isEqualTo(3);
    // 100 more at 0.60 €: the average is 0.80 €, the bid of 0.60 € is 25 % below it: two thresholds reached
    book.buy(CALL, 100, 60_000, 600, T0.plusSeconds(60));
    assertThat(book.open().get(0).alerted()).isEqualTo(2);
    book.sell(CALL, 200, 120_000);
    book.buy(CALL, 10, 10_000, 990, T0.plusSeconds(120));
    assertThat(book.open().get(0).alerted()).isZero();
  }
}
