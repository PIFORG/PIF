package com.pif.api.options;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.options.OptionMarket.Contract;
import com.pif.api.options.OptionPricer.Right;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Average-cost P&L of option positions, and the cover of short positions. */
class OptionBookTest {

  private static final Instant T = Instant.parse("2026-01-05T10:00:00Z");
  private static final Contract CALL = new Contract(40, LocalDate.of(2019, 2, 15), Right.CALL, 270_000);
  private static final Contract PUT = new Contract(40, LocalDate.of(2019, 2, 15), Right.PUT, 260_000);

  @Test
  void longCallBoughtThenSold() {
    OptionBook book = new OptionBook();
    book.apply(CALL, 2, 1_000_000, T); // 2 contracts at 5.00 $
    var sold = book.apply(CALL, -1, -700_000, T); // 1 at 7.00 $
    assertThat(sold.realizedPnl()).isEqualTo(200_000);
    assertThat(book.quantity(CALL)).isEqualTo(1);
    assertThat(sold.position().cost()).isEqualTo(500_000);
  }

  @Test
  void shortPutBoughtBackAndReservedCash() {
    OptionBook book = new OptionBook();
    book.apply(PUT, -3, -1_500_000, T); // received 5.00 $ on 3 contracts
    assertThat(book.collateral()).isEqualTo(260_000.0 * 100 * 3);
    var back = book.apply(PUT, 3, 900_000, T); // bought back at 3.00 $
    assertThat(back.realizedPnl()).isEqualTo(600_000);
    assertThat(book.collateral()).isZero();
    assertThat(book.open()).isEmpty();
  }

  @Test
  void aTradeThroughZeroFlipsThePosition() {
    OptionBook book = new OptionBook();
    book.apply(CALL, 1, 500_000, T);
    var flip = book.apply(CALL, -3, -1_800_000, T); // 3 sold at 6.00 $: closes 1, opens 2 short
    assertThat(flip.realizedPnl()).isEqualTo(100_000);
    assertThat(book.quantity(CALL)).isEqualTo(-2);
    assertThat(flip.position().cost()).isEqualTo(-1_200_000);
    assertThat(book.lockedShares()).isEqualTo(200);
  }

  @Test
  void valueCountsLongAndOwesShort() {
    OptionBook book = new OptionBook();
    book.apply(CALL, 2, 1_000_000, T);
    book.apply(PUT, -1, -400_000, T);
    double value = book.value(c -> c.right() == Right.CALL ? 6_000 : 3_000);
    assertThat(value).isEqualTo(2 * 6_000 * 100 - 3_000 * 100);
  }
}
