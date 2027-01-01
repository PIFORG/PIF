package com.pif.api.finance;

/** Order terms and resting-order behaviour. */
public final class OrderRules {

  private OrderRules() {}

  /** {@code triggered}: a stop stays triggered once the bid has reached it. Prices are null when absent. */
  public record RestingOrder(OrderType type, OrderSide side, Double limitPrice, Double stopPrice, boolean triggered) {}

  public record RestingOrderAction(boolean triggered, boolean execute) {}

  /** A limit price must stay within ±bandPct % of the mid, which catches fat-finger prices. */
  public static boolean limitWithinBand(double limitPrice, double mid, double bandPct) {
    double band = bandPct / 100;
    return limitPrice >= mid * (1 - band) && limitPrice <= mid * (1 + band);
  }

  /** A protective sell stop must sit below the current bid; at or above it, it would trigger at once. */
  public static boolean stopBelowBid(double stopPrice, Quote quote) {
    return stopPrice < quote.bid();
  }

  /** A take-profit sell must sit above the current bid; at or below it, it would trigger at once. */
  public static boolean takeProfitAboveBid(double takeProfitPrice, Quote quote) {
    return takeProfitPrice > quote.bid();
  }

  /** What a resting order does against a new quote: a stop triggers and then sells; a limit executes when it crosses. */
  public static RestingOrderAction restingOrderAction(RestingOrder order, Quote quote) {
    if (order.type() == OrderType.STOP && order.stopPrice() != null) {
      boolean triggered = order.triggered() || ExecutionRules.sellStopTriggered(order.stopPrice(), quote);
      return new RestingOrderAction(triggered, triggered);
    }
    if (order.type() == OrderType.TAKE_PROFIT && order.stopPrice() != null) {
      boolean triggered = order.triggered() || ExecutionRules.sellTakeProfitTriggered(order.stopPrice(), quote);
      return new RestingOrderAction(triggered, triggered);
    }
    if (order.type() == OrderType.LIMIT && order.limitPrice() != null) {
      return new RestingOrderAction(order.triggered(), ExecutionRules.limitCrosses(order.side(), order.limitPrice(), quote));
    }
    return new RestingOrderAction(order.triggered(), false);
  }

  /**
   * Same against the last traded price (BVMT Règlement de parquet, art. 5.5.4): a stop triggers when the last price or
   * the fixing price reaches it; a market order resting in the book executes as soon as the share trades.
   */
  public static RestingOrderAction restingOrderAction(RestingOrder order, Quote quote, double last) {
    if (order.type() == OrderType.STOP && order.stopPrice() != null) {
      boolean triggered = order.triggered() || ExecutionRules.sellStopTriggeredAtLast(order.stopPrice(), last);
      return new RestingOrderAction(triggered, triggered);
    }
    if (order.type() == OrderType.TAKE_PROFIT && order.stopPrice() != null) {
      boolean triggered = order.triggered()
          || ExecutionRules.sellTakeProfitTriggeredAtLast(order.stopPrice(), last);
      return new RestingOrderAction(triggered, triggered);
    }
    if (order.type() == OrderType.MARKET) return new RestingOrderAction(order.triggered(), true);
    return restingOrderAction(order, quote);
  }

  /** Units one fill can take: what is left of the order, capped by the holding for sells and by the depth still free. */
  public static double fillableQuantity(OrderSide side, double remaining, double held, double depthLeft) {
    double cap = side == OrderSide.SELL ? Math.min(remaining, held) : remaining;
    return Math.max(0, Math.min(cap, depthLeft));
  }
}
