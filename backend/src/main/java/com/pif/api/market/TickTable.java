package com.pif.api.market;

/**
 * A price-dependent tick grid: the tick of an order depends on its price range and on the share's liquidity band.
 *
 * <p>{@link #MIFID_II}: the table of the Annex to Commission Delegated Regulation (EU) 2017/588 (RTS 11, tick size
 * regime for shares under MiFID II, OJ L 87 of 31.3.2017, p. 411), copied from EUR-Lex. Art. 2(1): a trading venue
 * applies to orders in shares a tick at least equal to the one of the liquidity band of the share's average daily
 * number of transactions (ADNT) on its most relevant market, in the row of the order's price. Art. 3: the competent
 * authority computes the ADNT each year on the preceding calendar year and publishes it by 1 March.
 *
 * @param lowerBounds lower bound of each price range, in currency units (the first is 0)
 * @param bandLowerBounds lower bound of each liquidity band, in transactions per day (the first is 0)
 * @param ticks tick of each price range (row) in each liquidity band (column), in currency units
 */
public record TickTable(double[] lowerBounds, double[] bandLowerBounds, double[][] ticks) {

  /** RTS 11, Annex: 19 price ranges × 6 liquidity bands (ADNT 0, 10, 80, 600, 2 000, 9 000). */
  public static final TickTable MIFID_II = new TickTable(
      new double[] {0, 0.1, 0.2, 0.5, 1, 2, 5, 10, 20, 50, 100, 200, 500, 1_000, 2_000, 5_000, 10_000, 20_000, 50_000},
      new double[] {0, 10, 80, 600, 2_000, 9_000},
      new double[][] {
          {0.0005, 0.0002, 0.0001, 0.0001, 0.0001, 0.0001},
          {0.001, 0.0005, 0.0002, 0.0001, 0.0001, 0.0001},
          {0.002, 0.001, 0.0005, 0.0002, 0.0001, 0.0001},
          {0.005, 0.002, 0.001, 0.0005, 0.0002, 0.0001},
          {0.01, 0.005, 0.002, 0.001, 0.0005, 0.0002},
          {0.02, 0.01, 0.005, 0.002, 0.001, 0.0005},
          {0.05, 0.02, 0.01, 0.005, 0.002, 0.001},
          {0.1, 0.05, 0.02, 0.01, 0.005, 0.002},
          {0.2, 0.1, 0.05, 0.02, 0.01, 0.005},
          {0.5, 0.2, 0.1, 0.05, 0.02, 0.01},
          {1, 0.5, 0.2, 0.1, 0.05, 0.02},
          {2, 1, 0.5, 0.2, 0.1, 0.05},
          {5, 2, 1, 0.5, 0.2, 0.1},
          {10, 5, 2, 1, 0.5, 0.2},
          {20, 10, 5, 2, 1, 0.5},
          {50, 20, 10, 5, 2, 1},
          {100, 50, 20, 10, 5, 2},
          {200, 100, 50, 20, 10, 5},
          {500, 200, 100, 50, 20, 10}});

  /** The liquidity band (1 to 6) of a share whose average daily number of transactions is {@code adnt}. */
  public int band(double adnt) {
    int band = 1;
    for (int i = 1; i < bandLowerBounds.length; i++) if (adnt >= bandLowerBounds[i]) band = i + 1;
    return band;
  }

  /** The tick, in currency units, of an order at {@code price} on a share of liquidity band {@code band} (1 to 6). */
  public double tick(double price, int band) {
    int column = Math.max(1, Math.min(bandLowerBounds.length, band)) - 1;
    int row = 0;
    for (int i = 1; i < lowerBounds.length; i++) if (price >= lowerBounds[i]) row = i;
    return ticks[row][column];
  }
}
