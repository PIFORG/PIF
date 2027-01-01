package com.pif.api.orderbook;

import com.pif.api.finance.Execution;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.Money;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade.FeeSchedule;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Matching for one symbol of the peer-to-peer order book (CLOB), by the BVMT's priority: price, then the order's
 * origin, then time (Règlement de parquet, 2 October 2023, art. 6.2.2; origins and their priority, art. 5.3.1).
 * Pure: no database, no clock.
 *
 * <ul>
 *   <li>A BUY matches resting SELLs priced at or below its limit (any price for MARKET), cheapest first; a SELL
 *       matches resting BUYs priced at or above its limit, highest first. Equal prices: client orders (clients,
 *       Tunisian or foreign, free or managed, and UCITS) before house orders (market maker, liquidity or buy-back
 *       contract, own account), then oldest first. Every player of the platform is a client: the house origin exists
 *       for the rule's completeness and its test.
 *   <li>The execution price is the resting order's limit price.
 *   <li>Partial fills: the incoming order takes what is available; a LIMIT remainder rests in the book, a MARKET
 *       remainder is cancelled (no fill is ever invented).
 *   <li>Each trade settles both parties through {@link Ledger#bookExecution}, which refuses a sell larger than the
 *       holding (no short selling) and a buy the cash cannot pay. A resting order whose owner can no longer settle
 *       is cancelled and matching moves on; the incoming order stops if its own owner cannot pay.
 * </ul>
 *
 * The caller provides the ledgers (loaded and row-locked on first use) and persists the result in one transaction.
 */
public final class MatchingEngine {

  private MatchingEngine() {}

  /** Status values stored in order_book_orders. */
  public static final String OPEN = "OPEN";
  public static final String PARTIAL = "PARTIAL";
  public static final String FILLED = "FILLED";
  public static final String CANCELLED = "CANCELLED";

  /**
   * Origin of an order (art. 5.3.1): CLIENT (accounts of clients, Tunisian or foreign, free or managed, and UCITS)
   * has priority over HOUSE (market maker, liquidity or buy-back contract, own account) at the same price.
   */
  public enum Origin { CLIENT, HOUSE }

  /** A book order; quantities are whole units, prices whole millimes. Mutated in place by matching. */
  public static final class BookOrder {
    public final UUID id;
    public final String symbol;
    public final UUID userId;
    public final UUID portfolioId;
    public final OrderSide side;
    public final OrderType type;
    /** Limit price in millimes; null for MARKET. */
    public final Long limitPrice;
    public final long quantity;
    public final Instant createdAt;
    public final Origin origin;
    public long filled;
    public String status;
    public String reason;
    public boolean changed;

    public BookOrder(UUID id, String symbol, UUID userId, UUID portfolioId, OrderSide side, OrderType type, Long limitPrice,
        long quantity, long filled, String status, Instant createdAt) {
      this(id, symbol, userId, portfolioId, side, type, limitPrice, quantity, filled, status, createdAt, Origin.CLIENT);
    }

    public BookOrder(UUID id, String symbol, UUID userId, UUID portfolioId, OrderSide side, OrderType type, Long limitPrice,
        long quantity, long filled, String status, Instant createdAt, Origin origin) {
      this.origin = origin == null ? Origin.CLIENT : origin;
      this.id = id;
      this.symbol = symbol;
      this.userId = userId;
      this.portfolioId = portfolioId;
      this.side = side;
      this.type = type;
      this.limitPrice = limitPrice;
      this.quantity = quantity;
      this.filled = filled;
      this.status = status;
      this.createdAt = createdAt;
    }

    public long remaining() {
      return quantity - filled;
    }

    public boolean resting() {
      return OPEN.equals(status) || PARTIAL.equals(status);
    }
  }

  /** One execution between a buy and a sell, at the resting price. Fees in millimes, per side. */
  public record Trade(UUID buyOrderId, UUID sellOrderId, UUID buyPortfolioId, UUID sellPortfolioId, long price,
      long quantity, long buyFee, long sellFee) {}

  /** Supplies each portfolio's ledger; implementations lock and load it on first use and return the same instance. */
  public interface Accounts {
    Ledger ledger(UUID portfolioId);
  }

  /** The incoming order after matching, the trades, and every resting order that changed. */
  public record Result(BookOrder incoming, List<Trade> trades, List<BookOrder> touchedResting) {}

  /** Best price first, then client before house origin, then oldest, then id (total order, deterministic). */
  public static Comparator<BookOrder> priority(OrderSide restingSide) {
    Comparator<BookOrder> byPrice = Comparator.comparingLong(o -> o.limitPrice);
    if (restingSide == OrderSide.BUY) byPrice = byPrice.reversed();
    return byPrice.thenComparing(o -> o.origin.ordinal()).thenComparing(o -> o.createdAt).thenComparing(o -> o.id);
  }

  /** Whether {@code incoming} may trade at the resting order's price. */
  public static boolean crosses(BookOrder incoming, long restingPrice) {
    if (incoming.type == OrderType.MARKET) return true;
    return incoming.side == OrderSide.BUY ? restingPrice <= incoming.limitPrice : restingPrice >= incoming.limitPrice;
  }

  public static long fee(FeeSchedule fees, long price, long quantity) {
    return (long) Money.commission(Money.notional(price, quantity), fees.feeBps(), fees.minFee());
  }

  /**
   * Matches {@code incoming} against the opposite side of the book.
   *
   * @param opposite resting orders of the other side for this symbol (any order; sorted here)
   * @throws OrderBookException SELF_TRADE when the order would cross one of the same user's resting orders
   */
  public static Result submit(String symbol, BookOrder incoming, List<BookOrder> opposite, Accounts accounts,
      FeeSchedule fees) {
    List<BookOrder> book = new ArrayList<>();
    for (BookOrder o : opposite) {
      if (o.resting() && o.side != incoming.side && o.limitPrice != null && o.remaining() > 0) book.add(o);
    }
    book.sort(priority(incoming.side == OrderSide.BUY ? OrderSide.SELL : OrderSide.BUY));

    // Self-trade prevention, before anything is booked: a participant never trades with themself.
    for (BookOrder r : book) {
      if (!crosses(incoming, r.limitPrice)) break;
      if (r.userId.equals(incoming.userId)) {
        throw new OrderBookException(OrderBookException.Code.SELF_TRADE,
            "Cet ordre croiserait l'un de vos propres ordres en attente : annulez-le d'abord.");
      }
    }

    List<Trade> trades = new ArrayList<>();
    List<BookOrder> touched = new ArrayList<>();
    for (BookOrder r : book) {
      if (incoming.remaining() <= 0) break;
      if (!crosses(incoming, r.limitPrice)) break;
      long price = r.limitPrice;
      long qty = Math.min(incoming.remaining(), r.remaining());
      BookOrder buy = incoming.side == OrderSide.BUY ? incoming : r;
      BookOrder sell = incoming.side == OrderSide.BUY ? r : incoming;
      Ledger buyer = accounts.ledger(buy.portfolioId);
      Ledger seller = accounts.ledger(sell.portfolioId);
      long buyFee = fee(fees, price, qty);
      long sellFee = fee(fees, price, qty);
      boolean buyerOk = buyer.cash() >= Money.notional(price, qty) + buyFee;
      boolean sellerOk = Ledger.heldQuantity(seller, symbol) >= qty;
      boolean restingOk = r == buy ? buyerOk : sellerOk;
      boolean incomingOk = incoming == buy ? buyerOk : sellerOk;
      if (!restingOk) {
        // The resting owner spent the cash or sold the shares elsewhere: drop that order, keep matching.
        r.status = CANCELLED;
        r.reason = r == buy ? "Annulé : liquidités insuffisantes au moment de l'exécution."
            : "Annulé : titres plus détenus au moment de l'exécution (pas de vente à découvert).";
        r.changed = true;
        touched.add(r);
        continue;
      }
      if (!incomingOk) {
        incoming.reason = incoming == buy ? "Liquidités insuffisantes pour poursuivre l'exécution."
            : "Quantité détenue insuffisante (pas de vente à découvert).";
        break;
      }
      Ledger.bookExecution(buyer, new Execution(symbol, OrderSide.BUY, price, qty, buyFee, price));
      Ledger.bookExecution(seller, new Execution(symbol, OrderSide.SELL, price, qty, sellFee, price));
      seller.removeEmptyPosition(symbol);
      for (BookOrder o : List.of(incoming, r)) {
        o.filled += qty;
        o.status = o.remaining() == 0 ? FILLED : PARTIAL;
        o.changed = true;
      }
      if (!touched.contains(r)) touched.add(r);
      trades.add(new Trade(buy.id, sell.id, buy.portfolioId, sell.portfolioId, price, qty, buyFee, sellFee));
    }

    if (incoming.remaining() > 0) {
      if (incoming.type == OrderType.MARKET || incoming.reason != null) {
        incoming.status = CANCELLED;
        if (incoming.reason == null) {
          incoming.reason = incoming.filled > 0
              ? "Contrepartie insuffisante : reliquat d'un ordre au marché annulé."
              : "Aucune contrepartie dans le carnet : ordre au marché annulé.";
        }
      } else {
        incoming.status = incoming.filled > 0 ? PARTIAL : OPEN;
      }
    }
    incoming.changed = true;
    return new Result(incoming, trades, touched);
  }
}
