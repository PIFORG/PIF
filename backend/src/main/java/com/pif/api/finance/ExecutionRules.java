package com.pif.api.finance;

/** Execution rules against a top-of-book quote. */
public final class ExecutionRules {

  private ExecutionRules() {}

  /** Buys pay the ask, sells receive the bid. */
  public static double executionPrice(OrderSide side, Quote quote) {
    return side == OrderSide.BUY ? quote.ask() : quote.bid();
  }

  /** A limit order can execute when the opposite side of the book reaches its price. */
  public static boolean limitCrosses(OrderSide side, double limitPrice, Quote quote) {
    return side == OrderSide.BUY ? quote.ask() <= limitPrice : quote.bid() >= limitPrice;
  }

  /** Same test at placement: a marketable limit executes immediately. */
  public static boolean limitIsMarketable(OrderSide side, double limitPrice, Quote quote) {
    return side == OrderSide.BUY ? limitPrice >= quote.ask() : limitPrice <= quote.bid();
  }

  /** A sell stop triggers once the bid falls to or below the stop price, and then sells at the bid. */
  public static boolean sellStopTriggered(double stopPrice, Quote quote) {
    return quote.bid() <= stopPrice;
  }

  /** A sell take-profit triggers once the bid rises to or above the take-profit price, then sells at the bid. */
  public static boolean sellTakeProfitTriggered(double takeProfitPrice, Quote quote) {
    return quote.bid() >= takeProfitPrice;
  }

  /** Units still available at the best price after earlier fills in the same period. */
  public static double remainingDepth(Quote quote, double alreadyUsed) {
    return quote.depth() - alreadyUsed;
  }

  /**
   * Latent book on the tick grid (prices are multiples of the tick, BVMT art. 8.1.4): share s (s = 0, 1, …) has the
   * latent price touch·(1 ± κ√s) and rests at the tick level k = ⌊κ√s·touch/tick⌋ on its side of the touch (k = 0 is
   * the touch itself). The shares on levels 0…k−1 number ⌈(k·tick/(touch·κ))²⌉; level 0 always holds one at least.
   */
  static double sharesBelowLevel(double level, double touch, double kappa, double tick) {
    double x = level * tick / (touch * kappa);
    return Math.max(0, Math.ceil(x * x - 1e-9));
  }

  private static int levelOf(double share, double touch, double kappa, double tick) {
    int k = (int) Math.floor(kappa * Math.sqrt(share) * touch / tick + 1e-12);
    // Exact boundaries: share s is on level k when it lies below the first share of level k + 1.
    while (sharesBelowLevel(k + 1, touch, kappa, tick) <= share) k++;
    while (k > 0 && sharesBelowLevel(k, touch, kappa, tick) > share) k--;
    return k;
  }

  /**
   * The visible levels of a latent book on one side: up to {@code max} tick levels from the touch, each with its
   * price touch ± k·tick and the shares it still holds after the {@code used} first ones, stopping at {@code bound}.
   * Exactly the shares {@link #latentAveragePrice} walks through, level by level.
   */
  public static java.util.List<double[]> latentLevels(OrderSide side, double touch, double kappa, double used,
      double bound, double tick, int max) {
    java.util.List<double[]> levels = new java.util.ArrayList<>();
    double capacity = latentCapacity(side, touch, kappa, bound, tick);
    int k = levelOf(Math.max(0, used), touch, kappa, tick);
    while (levels.size() < max) {
      double from = Math.max(used, sharesBelowLevel(k, touch, kappa, tick));
      double to = Math.min(capacity, sharesBelowLevel(k + 1, touch, kappa, tick));
      if (from >= capacity) break;
      if (to > from) levels.add(new double[] {side == OrderSide.BUY ? touch + k * tick : touch - k * tick, to - from});
      k++;
    }
    return levels;
  }

  /**
   * Units that can execute against a latent book without trading beyond {@code bound}: the shares on the levels
   * from the touch to the bound, ⌈((|bound − touch| + tick)/(touch·κ))²⌉ (0 when the bound is behind the touch).
   */
  public static double latentCapacity(OrderSide side, double touch, double kappa, double bound, double tick) {
    if (Double.isInfinite(bound)) return Double.POSITIVE_INFINITY;
    double room = side == OrderSide.BUY ? bound - touch : touch - bound;
    if (room < -1e-9) return 0;
    double levels = Math.floor(room / tick + 1e-9) + 1;
    return sharesBelowLevel(levels, touch, kappa, tick);
  }

  /**
   * Average price of {@code quantity} units taken after {@code used} units of the same period: each share at its tick
   * level, touch ± k·tick; rounded to the millime against the trader. For large orders ≈ touch·(1 ± (2/3)κ√q).
   */
  public static double latentAveragePrice(OrderSide side, double touch, double kappa, double used, double quantity,
      double tick) {
    double cost = 0;
    double s = used;
    double end = used + quantity;
    int k = levelOf(s, touch, kappa, tick);
    while (s < end) {
      double next = Math.min(end, sharesBelowLevel(k + 1, touch, kappa, tick));
      double take = next - s;
      if (take > 0) {
        cost += take * (side == OrderSide.BUY ? touch + k * tick : touch - k * tick);
        s = next;
      }
      k++;
    }
    double average = cost / quantity;
    return side == OrderSide.BUY ? Math.ceil(average - 1e-9) : Math.floor(average + 1e-9);
  }

  /**
   * Auction (fixing): every one of the {@code used + quantity} units clears at the single price of the last one's
   * level, last ± k·tick (a uniform price on the tick grid, no bid-ask spread), within [lower, upper].
   */
  public static double latentClearingPrice(OrderSide side, double last, double kappa, double used, double quantity,
      double tick, double lower, double upper) {
    int k = levelOf(used + quantity - 1, last, kappa, tick);
    double price = side == OrderSide.BUY ? last + k * tick : last - k * tick;
    return Math.min(upper, Math.max(lower, price));
  }

  /** A sell stop triggers once the last price falls to or below the stop (BVMT art. 5.5.4: dernier cours traité). */
  public static boolean sellStopTriggeredAtLast(double stopPrice, double last) {
    return last <= stopPrice;
  }

  /** A sell take-profit triggers once the last price rises to or above the take-profit price. */
  public static boolean sellTakeProfitTriggeredAtLast(double takeProfitPrice, double last) {
    return last >= takeProfitPrice;
  }

  /** Move of the marginal price, κ·(√(u+q) − √u), signed + for buys: the peak impact the trade leaves on the market. */
  public static double latentImpact(OrderSide side, double kappa, double used, double quantity) {
    double impact = kappa * (Math.sqrt(used + quantity) - Math.sqrt(used));
    return side == OrderSide.BUY ? impact : -impact;
  }

  /** |fill − mid| × quantity: what crossing the spread cost. */
  public static double spreadCost(double price, double mid, double quantity) {
    return Math.abs(price - mid) * quantity;
  }
}
