package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** The rules of each market come from its texts: the profile holds them, the engine reads them. */
class MarketProfileTest {

  @Test
  void theMifidTwoGridIsTheAnnexOfRts11() {
    TickTable grid = TickTable.MIFID_II;
    // liquidity bands by average daily number of transactions: 0, 10, 80, 600, 2 000, 9 000
    assertThat(grid.band(0)).isEqualTo(1);
    assertThat(grid.band(9.9)).isEqualTo(1);
    assertThat(grid.band(10)).isEqualTo(2);
    assertThat(grid.band(80)).isEqualTo(3);
    assertThat(grid.band(600)).isEqualTo(4);
    assertThat(grid.band(2_000)).isEqualTo(5);
    assertThat(grid.band(9_000)).isEqualTo(6);
    assertThat(grid.band(150_000)).isEqualTo(6);
    // rows read on EUR-Lex (Annex to Delegated Regulation (EU) 2017/588)
    assertThat(grid.tick(0.05, 1)).isEqualTo(0.0005);
    assertThat(grid.tick(0.05, 6)).isEqualTo(0.0001);
    assertThat(grid.tick(1.5, 1)).isEqualTo(0.01);
    assertThat(grid.tick(15, 3)).isEqualTo(0.02);
    assertThat(grid.tick(150, 5)).isEqualTo(0.05);
    assertThat(grid.tick(150, 6)).isEqualTo(0.02);
    assertThat(grid.tick(750, 6)).isEqualTo(0.1);
    assertThat(grid.tick(60_000, 1)).isEqualTo(500);
    // a price on a bound belongs to the upper range: 100 ≤ price < 200
    assertThat(grid.tick(99.99, 6)).isEqualTo(0.01);
    assertThat(grid.tick(100, 6)).isEqualTo(0.02);
    // each row's tick never grows with liquidity, and each column's never shrinks with the price
    for (int r = 0; r < grid.ticks().length; r++) {
      for (int c = 1; c < 6; c++) assertThat(grid.ticks()[r][c]).isLessThanOrEqualTo(grid.ticks()[r][c - 1]);
      if (r > 0) for (int c = 0; c < 6; c++) assertThat(grid.ticks()[r][c]).isGreaterThanOrEqualTo(grid.ticks()[r - 1][c]);
    }
  }

  @Test
  void parisCac40SharesHaveEuronextsCollars() {
    MarketProfile p = MarketProfile.FRANCE_CAC40;
    assertThat(p.dynamicContinuous()).isEqualTo(0.03);
    assertThat(p.staticContinuous()).isEqualTo(0.08);
    assertThat(p.dynamicAuction()).isEqualTo(0.06);
    assertThat(p.reservationMs()).isEqualTo(180_000L);
    assertThat(p.timetable().openingAuction()).isEqualTo("09:00");
    assertThat(p.timetable().closingAuction()).isEqualTo("17:35");
    assertThat(p.timetable().tradingAtLastEnd()).isEqualTo("17:40");
    // prices in thousandths of a euro: a CAC 40 share at 152.34 € (band 6) quotes by 0.02 €, at 52.34 € by 0.01 €
    assertThat(p.priceScale()).isEqualTo(1_000);
    assertThat(p.tickAt(152_340, 6)).isEqualTo(20);
    assertThat(p.tickAt(52_340, 6)).isEqualTo(10);
    assertThat(p.dividendWithholding()).isCloseTo(0.128 + 0.186, within(1e-12));
  }

  @Test
  void otherParisSharesHaveWiderCollars() {
    MarketProfile p = MarketProfile.FRANCE;
    assertThat(p.dynamicContinuous()).isEqualTo(0.05);
    assertThat(p.staticContinuous()).isEqualTo(0.10);
    assertThat(p.dynamicAuction()).isEqualTo(0.10);
    assertThat(p.tickTable()).isSameAs(TickTable.MIFID_II);
  }

  @Test
  void tunisiaKeepsItsSingleTick() {
    MarketProfile p = MarketProfile.TUNISIA;
    assertThat(p.tickTable()).isNull();
    assertThat(p.priceScale()).isEqualTo(1_000);
    assertThat(p.tickAt(5_000, 1)).isEqualTo(10);
    assertThat(p.tickAt(250_000, 6)).isEqualTo(10);
  }
}
