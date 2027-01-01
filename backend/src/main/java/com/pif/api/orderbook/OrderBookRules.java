package com.pif.api.orderbook;

import com.pif.api.finance.Ledger;
import com.pif.api.finance.Money;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.orderbook.MatchingEngine.BookOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Pre-trade checks for a new book order. Pure; throws {@link OrderBookException} with a French message. */
public final class OrderBookRules {

  private OrderBookRules() {}

  /** Largest accepted quantity per order (keeps notional arithmetic exact in millimes). */
  public static final long MAX_QUANTITY = 1_000_000;

  /**
   * Validates shape, holdings and cash before matching.
   *
   * @param ownOpen the same portfolio's resting book orders, every symbol (they reserve cash and shares)
   * @param opposite resting orders of the other side for this symbol (to price a MARKET buy)
   */
  public static void validate(BookOrder incoming, Ledger ledger, List<BookOrder> ownOpen, List<BookOrder> opposite,
      Function<String, FeeSchedule> feesBySymbol) {
    if (incoming.quantity < 1 || incoming.quantity > MAX_QUANTITY) {
      throw new OrderBookException(OrderBookException.Code.VALIDATION_ERROR,
          "La quantité doit être un entier entre 1 et " + MAX_QUANTITY + ".");
    }
    if (incoming.type == OrderType.LIMIT && (incoming.limitPrice == null || incoming.limitPrice <= 0)) {
      throw new OrderBookException(OrderBookException.Code.VALIDATION_ERROR,
          "Un ordre à cours limité exige un prix limite positif.");
    }
    if (incoming.type == OrderType.MARKET && incoming.limitPrice != null) {
      throw new OrderBookException(OrderBookException.Code.VALIDATION_ERROR,
          "Un ordre au marché ne prend pas de prix limite.");
    }
    if (incoming.type != OrderType.MARKET && incoming.type != OrderType.LIMIT) {
      throw new OrderBookException(OrderBookException.Code.VALIDATION_ERROR,
          "Le carnet n'accepte que les ordres MARKET et LIMIT.");
    }
    FeeSchedule fees = feesBySymbol.apply(incoming.symbol);

    if (incoming.side == OrderSide.SELL) {
      long offered = 0;
      for (BookOrder o : ownOpen) {
        if (o.side == OrderSide.SELL && o.symbol.equals(incoming.symbol) && o.resting()) offered += o.remaining();
      }
      double free = Ledger.heldQuantity(ledger, incoming.symbol) - offered;
      if (incoming.quantity > free) {
        throw new OrderBookException(OrderBookException.Code.INSUFFICIENT_POSITION,
            "Vente à découvert interdite : vous détenez " + (long) Math.max(0, free)
                + " titre(s) disponible(s) pour " + incoming.symbol + ".");
      }
      if (incoming.type == OrderType.MARKET && !hasResting(opposite, OrderSide.BUY)) {
        throw new OrderBookException(OrderBookException.Code.NO_LIQUIDITY,
            "Aucun acheteur dans le carnet : passez un ordre à cours limité.");
      }
      return;
    }

    double reserved = reservedCash(ownOpen, feesBySymbol);
    double needed;
    if (incoming.type == OrderType.LIMIT) {
      needed = Money.notional(incoming.limitPrice, incoming.quantity)
          + MatchingEngine.fee(fees, incoming.limitPrice, incoming.quantity);
    } else {
      needed = marketBuyCost(incoming, opposite, fees);
    }
    double free = ledger.cash() - reserved;
    if (needed > free) {
      throw new OrderBookException(OrderBookException.Code.INSUFFICIENT_CASH,
          "Liquidités insuffisantes : " + String.format(java.util.Locale.FRANCE, "%.3f", Money.fromAmount(needed)) + " DT requis, "
              + String.format(java.util.Locale.FRANCE, "%.3f", Money.fromAmount(Math.max(0, free))) + " DT disponibles (ordres en attente déduits).");
    }
  }

  /** Cash committed by resting buys: remaining × limit + fee, per order. */
  /** Brokerage of the player book: the desk schedule of the asset class (shares by default). */
  public static FeeSchedule fees(String assetClass) {
    FeeSchedule f = com.pif.api.trading.TradingRules.FEE_SCHEDULES.get(assetClass);
    return f != null ? f : com.pif.api.trading.TradingRules.FEE_SCHEDULES.get("EQUITY");
  }

  public static double reservedCash(List<BookOrder> ownOpen, Function<String, FeeSchedule> feesBySymbol) {
    double reserved = 0;
    for (BookOrder o : ownOpen) {
      if (o.side != OrderSide.BUY || !o.resting() || o.limitPrice == null) continue;
      reserved += Money.notional(o.limitPrice, o.remaining())
          + MatchingEngine.fee(feesBySymbol.apply(o.symbol), o.limitPrice, o.remaining());
    }
    return reserved;
  }

  /** Cost of a MARKET buy walking the asks, best first; NO_LIQUIDITY when there is no ask at all. */
  static double marketBuyCost(BookOrder incoming, List<BookOrder> opposite, FeeSchedule fees) {
    List<BookOrder> asks = new ArrayList<>();
    for (BookOrder o : opposite) {
      if (o.side == OrderSide.SELL && o.resting() && o.limitPrice != null && !o.userId.equals(incoming.userId)) {
        asks.add(o);
      }
    }
    if (asks.isEmpty()) {
      throw new OrderBookException(OrderBookException.Code.NO_LIQUIDITY,
          "Aucun vendeur dans le carnet : passez un ordre à cours limité.");
    }
    asks.sort(MatchingEngine.priority(OrderSide.SELL));
    long left = incoming.quantity;
    double cost = 0;
    for (BookOrder a : asks) {
      if (left <= 0) break;
      long q = Math.min(left, a.remaining());
      cost += Money.notional(a.limitPrice, q) + MatchingEngine.fee(fees, a.limitPrice, q);
      left -= q;
    }
    return cost;
  }

  private static boolean hasResting(List<BookOrder> orders, OrderSide side) {
    for (BookOrder o : orders) if (o.side == side && o.resting() && o.limitPrice != null) return true;
    return false;
  }
}
