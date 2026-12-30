package com.pif.api.trading;

import static com.pif.api.trading.TradingRules.LIMIT_BAND_PCT;
import static com.pif.api.trading.TradingRules.MAX_OPEN_ORDERS;
import static com.pif.api.trading.TradingRules.MAX_ORDER_QUANTITY;
import static com.pif.api.trading.TradingRules.ORDER_EXPIRY_DAYS;

import com.pif.api.finance.Booking;
import com.pif.api.finance.Execution;
import com.pif.api.finance.ExecutionRules;
import com.pif.api.finance.NumericRules;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.Money;
import com.pif.api.finance.OrderRules;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.finance.PreTrade.OpenBuyLimit;
import com.pif.api.finance.PreTrade.PreTradeEstimate;
import com.pif.api.finance.Valuation;
import com.pif.api.market.MarketQuote;
import com.pif.api.web.NumberText;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/**
 * Server-authoritative order handling for persistent portfolios. Pure functions over
 * an in-memory book: the service loads the book inside a locked transaction, calls these, and persists the result.
 * Preview and placement call the same {@link #evaluateOrder}, so they cannot disagree on the same state and quote.
 * Market orders fill at the touch up to the depth left in the quote period; limits fill when they cross; sell stops
 * and take-profits trigger on the last price (BVMT art. 5.5.4) and then sell as market orders. On a BVMT share
 * (latent book) the trading phase applies: auctions clear at one price, a fixing share trades only at its fixings, an
 * order stops at the dynamic threshold (the share is then reserved) and the rest of a market order stays in the book.
 */
public final class Engine {

  /** Price grid of latent books (BVMT shares: 0.010 TND, art. 8.1.4). */

  private Engine() {}

  public record InstrumentTerms(String symbol, String assetClass, String sector, String status, double lotSize,
      FeeSchedule fees) {}

  /** Terms status of an instrument whose whole market the operator has closed (see MarketSessionControl). */
  public static final String MARKET_CLOSED = "MARKET_CLOSED";

  /** A working order and its mutable state; {@code changed} marks objects that must be written back. */
  public static final class WorkingOrder {
    public final String id;
    public final String symbol;
    public final OrderSide side;
    public final OrderType type;
    public final double quantity;
    public double filledQuantity;
    /** Σ price × quantity over fills, for the average price. */
    public double filledValue;
    public final Double limitPrice;
    public final Double stopPrice;
    public boolean triggered;
    public String status;
    public String statusReason;
    public final Instant submittedAt;
    public Instant expiresAt;
    public Instant closedAt;
    public boolean changed;

    public WorkingOrder(String id, String symbol, OrderSide side, OrderType type, double quantity,
        double filledQuantity, double filledValue, Double limitPrice, Double stopPrice, boolean triggered,
        String status, String statusReason, Instant submittedAt, Instant expiresAt, Instant closedAt,
        boolean changed) {
      this.id = id;
      this.symbol = symbol;
      this.side = side;
      this.type = type;
      this.quantity = quantity;
      this.filledQuantity = filledQuantity;
      this.filledValue = filledValue;
      this.limitPrice = limitPrice;
      this.stopPrice = stopPrice;
      this.triggered = triggered;
      this.status = status;
      this.statusReason = statusReason;
      this.submittedAt = submittedAt;
      this.expiresAt = expiresAt;
      this.closedAt = closedAt;
      this.changed = changed;
    }

    /** A new, unfilled order from an accepted request. */
    public static WorkingOrder open(String id, OrderRequest request, Instant now) {
      return new WorkingOrder(id, request.symbol(), request.side(), request.type(), request.quantity(), 0, 0,
          request.limitPrice(), request.stopPrice(), false, "OPEN", null, now, null, null, true);
    }
  }

  /** {@code orders}: working orders (OPEN or PARTIALLY_FILLED), oldest first. */
  /**
   * {@code marketBuyProvision}: price at which a market buy waiting in the book reserves cash (the session's upper
   * threshold, the highest price it can execute at today); null when market orders never wait.
   */
  /**
   * {@code optionCollateral}: cash reserved by the account's short puts (strike × 100 per contract), null when the
   * account holds no options.
   */
  public record Book(Ledger ledger, List<WorkingOrder> orders, double maxPositionWeightPct,
      ToDoubleFunction<String> marketBuyProvision, TransactionTax transactionTax,
      java.util.function.DoubleSupplier optionCollateral) {
    public Book(Ledger ledger, List<WorkingOrder> orders, double maxPositionWeightPct,
        ToDoubleFunction<String> marketBuyProvision, TransactionTax transactionTax) {
      this(ledger, orders, maxPositionWeightPct, marketBuyProvision, transactionTax, null);
    }

    public Book(Ledger ledger, List<WorkingOrder> orders, double maxPositionWeightPct) {
      this(ledger, orders, maxPositionWeightPct, null, null);
    }

    public Book(Ledger ledger, List<WorkingOrder> orders, double maxPositionWeightPct,
        ToDoubleFunction<String> marketBuyProvision) {
      this(ledger, orders, maxPositionWeightPct, marketBuyProvision, null);
    }
  }

  /** {@code reservedUntil}: end of the reservation this fill caused by reaching a dynamic threshold, else null. */
  /** {@code taxRefund}: French transaction tax given back by a sale taking back a purchase of the same session. */
  public record Fill(String orderId, String symbol, OrderSide side, double quantity, double price, double notional,
      double fee, double spreadCost, double realizedPnl, MarketQuote quote, double cashAfter, double impact,
      Instant reservedUntil, double taxRefund) {}

  public record OrderRequest(String symbol, OrderSide side, OrderType type, double quantity, Double limitPrice,
      Double stopPrice) {}

  public record Rejection(String code, String message) {}

  /**
   * {@code referencePrice}: the limit for limit buys, otherwise the ask (buys) or bid (sells). {@code fillableNow}:
   * units that would fill on placement at the current quote.
   */
  public record Evaluation(Rejection rejection, double referencePrice, PreTradeEstimate estimate,
      boolean executesNow, double fillableNow, double availableCash, double held, double equity,
      List<String> warnings) {}

  public record Period(Instant asOf, Map<String, MarketQuote> quotes) {}

  /**
   * Units an order can take from this quote after {@code used} units of the same period. Flat book: the depth left at
   * the touch. Latent book: until the marginal price reaches the bound (the limit price if any, the session's price
   * limit otherwise).
   */
  public static double liquidityLeft(MarketQuote quote, OrderSide side, Double limitPrice, double used) {
    return liquidityLeft(quote, side, limitPrice, used, false);
  }

  /** Same, up to the session's static threshold instead of the dynamic threshold in force when {@code toStatic}. */
  static double liquidityLeft(MarketQuote quote, OrderSide side, Double limitPrice, double used, boolean toStatic) {
    MarketQuote.LatentBook book = quote.book();
    if (!book.open()) return 0;
    if (book.flat()) return Math.max(0, ExecutionRules.remainingDepth(quote.quote(), used));
    double bound = side == OrderSide.BUY ? (toStatic ? book.staticUpper() : book.upper())
        : (toStatic ? book.staticLower() : book.lower());
    if (limitPrice != null) bound = side == OrderSide.BUY ? Math.min(bound, limitPrice) : Math.max(bound, limitPrice);
    double touch = touch(quote, side);
    return Math.max(0, ExecutionRules.latentCapacity(side, touch, book.kappa(), bound, book.tickAt(touch)) - used);
  }

  /**
   * Price of {@code quantity} units after {@code used}: the touch on a flat book, the average of the walk on a latent
   * one in continuous trading, the single clearing price in an auction.
   */
  public static double fillPrice(MarketQuote quote, OrderSide side, double used, double quantity) {
    MarketQuote.LatentBook book = quote.book();
    if (book.flat() || quantity <= 0) {
      return book.auction() && !book.flat() ? quote.last() : ExecutionRules.executionPrice(side, quote.quote());
    }
    if (book.auction()) {
      return ExecutionRules.latentClearingPrice(side, quote.last(), book.kappa(), used, quantity,
          book.tickAt(quote.last()), book.lower(), book.upper());
    }
    double touch = touch(quote, side);
    return ExecutionRules.latentAveragePrice(side, touch, book.kappa(), used, quantity, book.tickAt(touch));
  }

  /** One visible level of the order book: price, shares at that price, shares up to and including it. */
  public record Level(double price, double quantity, double cumulative) {}

  /**
   * The order book shown on screen, from the same latent book the orders execute against: on the {@code side} an
   * order takes (BUY: the offers), up to {@code max} levels within the threshold in force, after the {@code used}
   * units this portfolio already took in the period. In an auction, or while the share waits for one (fixing,
   * reservation), the levels start at the last price: buying the cumulative quantity clears at that level's price.
   * A flat book shows its depth at the best price.
   */
  public static List<Level> bookLevels(MarketQuote quote, OrderSide side, double used, int max) {
    MarketQuote.LatentBook book = quote.book();
    List<Level> out = new ArrayList<>();
    if (book.flat()) {
      double left = Math.max(0, ExecutionRules.remainingDepth(quote.quote(), used));
      if (left > 0) out.add(new Level(side == OrderSide.BUY ? quote.ask() : quote.bid(), left, left));
      return out;
    }
    double touch = book.phase() == MarketQuote.Phase.CONTINUOUS ? touch(quote, side) : quote.last();
    double bound = side == OrderSide.BUY ? book.upper() : book.lower();
    double cumulative = 0;
    // the tick at the touch: within the dynamic threshold the walk stays in the touch's price range of the grid
    for (double[] l : ExecutionRules.latentLevels(side, touch, book.kappa(), used, bound, book.tickAt(touch), max)) {
      cumulative += l[1];
      out.add(new Level(l[0], l[1], cumulative));
    }
    return out;
  }

  /** The quote orders are decided against: in an auction, bid = ask = the last price (one clearing price). */
  static com.pif.api.finance.Quote decisionQuote(MarketQuote quote) {
    if (!quote.book().auction() || quote.book().flat()) return quote.quote();
    return new com.pif.api.finance.Quote(quote.last(), quote.last(), quote.last(), quote.depth());
  }

  /** Relative move of the marginal price caused by the fill (0 on a flat book). */
  public static double impactOf(MarketQuote quote, OrderSide side, double used, double quantity) {
    if (quote.book().flat() || quantity <= 0) return 0;
    return ExecutionRules.latentImpact(side, quote.book().kappa(), used, quantity);
  }

  private static double touch(MarketQuote quote, OrderSide side) {
    if (quote.book().auction()) return quote.last();
    return side == OrderSide.BUY ? quote.ask() : quote.bid();
  }

  /** Whether the rest of a market order stays in the book: always on a BVMT share, never on a flat open book. */
  private static boolean marketRests(MarketQuote quote) {
    return !quote.book().flat() || !quote.book().open();
  }

  /** "in about 1 h 05 min" until {@code at}, from the start of the quote period. */
  private static String wait(MarketQuote quote, Instant at) {
    long minutes = Math.max(0, Duration.between(quote.asOf(), at).toMinutes());
    return minutes >= 60 ? "in about " + minutes / 60 + " h " + String.format("%02d", minutes % 60) + " min"
        : "in about " + minutes + " min";
  }

  private static String dt(double amount) {
    return NumberText.toLocaleEnUs(Money.fromAmount(amount), 3, 3);
  }

  private static String units(double n) {
    return NumberText.toLocaleEnUs(n);
  }

  public static boolean isWorking(String status) {
    return "OPEN".equals(status) || "PARTIALLY_FILLED".equals(status);
  }

  public static double availableCash(Book book, Function<String, InstrumentTerms> termsOf) {
    double reserved = 0;
    for (WorkingOrder order : book.orders()) {
      if (order.side != OrderSide.BUY || !isWorking(order.status)) continue;
      Double price = order.limitPrice;
      if (price == null && order.type == OrderType.MARKET && book.marketBuyProvision() != null) {
        price = book.marketBuyProvision().applyAsDouble(order.symbol);
      }
      if (price != null && Double.isFinite(price)) {
        reserved += PreTrade.reservedCash(
            List.of(new OpenBuyLimit(price, order.quantity - order.filledQuantity)),
            termsOf.apply(order.symbol).fees());
      }
    }
    if (book.optionCollateral() != null) reserved += book.optionCollateral().getAsDouble();
    return book.ledger().cash() - reserved;
  }

  public static double bookEquity(Book book, ToDoubleFunction<String> midOf) {
    return Valuation.equityOf(book.ledger().cash(), Valuation.marketValues(book.ledger().positions(), midOf));
  }

  /** Instrument terms, then account checks ({@link PreTrade#checkOrder}). Nothing is changed. */
  public static Evaluation evaluateOrder(Book book, OrderRequest request, InstrumentTerms terms, MarketQuote quote,
      Function<String, InstrumentTerms> termsOf, ToDoubleFunction<String> midOf, double depthUsed) {
    double held = Ledger.heldQuantity(book.ledger(), request.symbol());
    double cash = availableCash(book, termsOf);
    double equity = bookEquity(book, midOf);
    Double bound = request.type() == OrderType.LIMIT ? request.limitPrice() : null;
    double depthLeft = liquidityLeft(quote, request.side(), bound, depthUsed);
    double walked = Math.max(1, Math.min(request.quantity(), depthLeft));
    double referencePrice = request.type() == OrderType.LIMIT && request.side() == OrderSide.BUY
        && request.limitPrice() != null ? request.limitPrice()
        : fillPrice(quote, request.side(), depthUsed, walked);
    PreTradeEstimate estimate = PreTrade.estimateOrder(request.side(), referencePrice, request.quantity(),
        terms.fees());
    boolean marketable = request.type() == OrderType.MARKET || (request.type() == OrderType.LIMIT
        && request.limitPrice() != null
        && ExecutionRules.limitIsMarketable(request.side(), request.limitPrice(), decisionQuote(quote)));
    double fillableNow = marketable
        ? OrderRules.fillableQuantity(request.side(), request.quantity(), held, depthLeft) : 0;

    if (MARKET_CLOSED.equals(terms.status())) {
      return reject("The market of " + request.symbol() + " is closed by the operator; only cancellations are "
          + "accepted until it reopens.", MARKET_CLOSED, referencePrice, estimate, cash, held, equity);
    }
    if (!"ACTIVE".equals(terms.status())) {
      return reject(request.symbol() + " is halted; orders are not accepted.", "INSTRUMENT_HALTED", referencePrice,
          estimate, cash, held, equity);
    }
    if (quote != null && quote.book().phase() == MarketQuote.Phase.SUSPENDED) {
      return reject("Trading is suspended by the circuit breaker (art. 3.7); only cancellations are accepted until "
          + "it resumes.", "MARKET_SUSPENDED", referencePrice, estimate, cash, held, equity);
    }
    if (!NumericRules.isInteger(request.quantity()) || request.quantity() < 1
        || request.quantity() > MAX_ORDER_QUANTITY || request.quantity() % terms.lotSize() != 0) {
      return reject("Quantity must be a whole number of lots of " + units(terms.lotSize()) + ", between 1 and "
          + units(MAX_ORDER_QUANTITY) + ".", "INVALID_QUANTITY", referencePrice, estimate, cash, held, equity);
    }
    if (request.type() == OrderType.LIMIT) {
      if (request.limitPrice() == null) {
        return reject("A limit order needs a limit price.", "PRICE_REQUIRED", referencePrice, estimate, cash, held,
            equity);
      }
      if (!OrderRules.limitWithinBand(request.limitPrice(), quote.mid(), LIMIT_BAND_PCT)) {
        return reject("The limit price must be within " + NumberText.toText(LIMIT_BAND_PCT)
            + " % of the current mid price (" + dt(quote.mid()) + " DT).", "LIMIT_OUT_OF_BAND", referencePrice,
            estimate, cash, held, equity);
      }
    }
    if (request.type() == OrderType.STOP || request.type() == OrderType.TAKE_PROFIT) {
      if (request.side() == OrderSide.BUY) {
        return reject(
            request.type() == OrderType.TAKE_PROFIT
                ? "Take-profit orders are protective sells; buy take-profits are not supported."
                : "Stop orders are protective sells; buy stops are not supported.",
            "STOP_BUY_UNSUPPORTED", referencePrice, estimate, cash, held, equity);
      }
      if (request.stopPrice() == null) {
        return reject(
            request.type() == OrderType.TAKE_PROFIT
                ? "A take-profit order needs a trigger price."
                : "A stop order needs a stop price.",
            "PRICE_REQUIRED", referencePrice, estimate, cash, held, equity);
      }
      if (request.type() == OrderType.STOP && !(request.stopPrice() < quote.last())) {
        return reject("A stop must be below the last price (" + dt(quote.last())
            + " DT); at or above it, it would trigger at once.", "STOP_NOT_BELOW_LAST", referencePrice, estimate,
            cash, held, equity);
      }
      if (request.type() == OrderType.TAKE_PROFIT && !(request.stopPrice() > quote.last())) {
        return reject("A take-profit must be above the last price (" + dt(quote.last())
            + " DT); at or below it, it would trigger at once.", "TAKE_PROFIT_NOT_ABOVE_LAST", referencePrice,
            estimate, cash, held, equity);
      }
    }

    double pendingBuyQuantity = 0;
    for (WorkingOrder o : book.orders()) {
      if (o.symbol.equals(request.symbol()) && o.side == OrderSide.BUY && isWorking(o.status)) {
        pendingBuyQuantity += o.quantity - o.filledQuantity;
      }
    }
    PreTrade.Rejection check = PreTrade.checkOrder(new PreTrade.PreTradeInput(request.side(), request.quantity(),
        referencePrice, quote.mid(), held, pendingBuyQuantity, cash, equity, terms.fees(),
        book.maxPositionWeightPct()));
    if (check instanceof PreTrade.InsufficientPosition p) {
      return reject("You hold " + units(p.held()) + " " + request.symbol() + "; you cannot sell more than you hold.",
          "INSUFFICIENT_POSITION", referencePrice, estimate, cash, held, equity);
    }
    if (check instanceof PreTrade.InsufficientCash c) {
      return reject("This order needs " + dt(c.needed()) + " DT including commission, but only "
          + dt(c.available()) + " DT is available (cash minus amounts reserved for open buy orders).",
          "INSUFFICIENT_CASH", referencePrice, estimate, cash, held, equity);
    }
    if (check instanceof PreTrade.PositionLimit l) {
      return reject("This order would raise " + request.symbol() + " to " + NumberText.toFixed(l.weightPct(), 1)
          + " % of equity; this portfolio's limit is " + NumberText.toText(l.limitPct()) + " %.",
          "POSITION_LIMIT", referencePrice, estimate, cash, held, equity);
    }
    if (request.type() == OrderType.MARKET && depthLeft == 0 && !marketRests(quote)) {
      return reject("No units are left at the best price in this 5-minute period. Try again in the next period or "
          + "use a limit order.", "NO_LIQUIDITY", referencePrice, estimate, cash, held, equity);
    }
    boolean rests = fillableNow < request.quantity() && (request.type() != OrderType.MARKET || marketRests(quote));
    if (rests && book.orders().stream().filter(o -> isWorking(o.status)).count() >= MAX_OPEN_ORDERS) {
      return reject("A portfolio can have at most " + MAX_OPEN_ORDERS + " open orders. Cancel one first.",
          "TOO_MANY_OPEN_ORDERS", referencePrice, estimate, cash, held, equity);
    }

    List<String> warnings = new ArrayList<>();
    MarketQuote.LatentBook lb = quote.book();
    boolean buy = request.side() == OrderSide.BUY;
    if (lb.phase() == MarketQuote.Phase.CLOSED) {
      warnings.add(request.symbol() + " is quoted by fixing: orders execute only at its fixings. This order waits "
          + "for the next fixing, " + wait(quote, lb.opensAt()) + ".");
    } else if (lb.phase() == MarketQuote.Phase.RESERVED) {
      warnings.add(request.symbol() + " is reserved for 10 minutes after crossing its dynamic threshold (2 %): orders "
          + "accumulate and execute at the reopening auction, " + wait(quote, lb.opensAt()) + ".");
    } else if (lb.auction() && !lb.flat() && marketable) {
      warnings.add("This period is an auction: every unit executes at one clearing price ("
          + dt(fillPrice(quote, request.side(), depthUsed, Math.max(1, Math.min(request.quantity(), depthLeft))))
          + " DT), without a bid-ask spread.");
    }
    if (marketable && lb.open() && request.quantity() > depthLeft) {
      double staticLeft = liquidityLeft(quote, request.side(), bound, depthUsed, true);
      double threshold = buy ? lb.upper() : lb.lower();
      if (lb.flat()) {
        if (request.type() == OrderType.MARKET) {
          warnings.add("Only " + units(depthLeft) + " units are offered at the best " + (buy ? "ask" : "bid")
              + " now; a market order fills that much and cancels the rest.");
        }
      } else if (lb.phase() == MarketQuote.Phase.CONTINUOUS && depthLeft < staticLeft) {
        warnings.add(depthLeft == 0
            ? "The price is at the dynamic threshold (2 % from the last price: " + dt(threshold) + " DT): the order "
                + "stays in the book until the share trades again."
            : "Only " + units(depthLeft) + " units can execute before the price reaches the dynamic threshold "
                + "(2 % from the last price: " + dt(threshold) + " DT). The rest stays in the book; the share is then "
                + "reserved for 10 minutes and reopens by auction within 4 %.");
      } else if (bound == null || (buy ? bound > threshold : bound < threshold)) {
        warnings.add(depthLeft == 0
            ? "The price is at the session's threshold (" + dt(threshold) + " DT): the order stays in the book until "
                + "the next session."
            : "Only " + units(depthLeft) + " units can execute before the price reaches the session's threshold ("
                + dt(threshold) + " DT). The rest stays in the book until the next session.");
      }
    }
    if (request.type() == OrderType.MARKET && !lb.flat() && lb.open() && depthLeft > 0) {
      double q = Math.min(request.quantity(), depthLeft);
      double touch = touch(quote, request.side());
      double average = fillPrice(quote, request.side(), depthUsed, q);
      double move = Math.abs(impactOf(quote, request.side(), depthUsed, q));
      if (average != touch) {
        warnings.add(lb.auction()
            ? "Price impact: " + units(q) + " units clear at " + dt(average) + " DT, "
                + NumberText.toFixed(Math.abs(average / touch - 1) * 1e4, 1) + " bps from the last price ("
                + dt(touch) + " DT)."
            : "Price impact: " + units(q) + " units walk the book from " + dt(touch) + " to an average of "
                + dt(average) + " DT (" + NumberText.toFixed(Math.abs(average / touch - 1) * 1e4, 1)
                + " bps) and move the price by " + NumberText.toFixed(move * 1e4, 1) + " bps.");
      }
    }
    if (request.type() == OrderType.LIMIT && marketable) {
      warnings.add("This limit price is marketable: it executes now at the best price, which may be better than "
          + "your limit.");
    }
    if (request.type() == OrderType.LIMIT && marketable && fillableNow < request.quantity()) {
      warnings.add("Only " + units(fillableNow) + " units can fill now; the rest stays open at your limit.");
    }
    if (request.side() == OrderSide.SELL) {
      double committed = 0;
      for (WorkingOrder o : book.orders()) {
        if (o.symbol.equals(request.symbol()) && o.side == OrderSide.SELL && isWorking(o.status)) {
          committed += o.quantity - o.filledQuantity;
        }
      }
      if (committed > 0) {
        warnings.add("Open sell orders already cover " + units(committed) + " of your " + units(held) + " "
            + request.symbol() + "; whichever fills first leaves less for the others.");
      }
    }
    return new Evaluation(null, referencePrice, estimate, fillableNow > 0, fillableNow, cash, held, equity,
        List.copyOf(warnings));
  }

  private static Evaluation reject(String message, String code, double referencePrice, PreTradeEstimate estimate,
      double cash, double held, double equity) {
    return new Evaluation(new Rejection(code, message), referencePrice, estimate, false, 0, cash, held, equity,
        List.of());
  }

  private static void closeOrder(WorkingOrder order, String status, String reason, Instant at) {
    order.status = status;
    order.statusReason = reason;
    order.closedAt = at.isBefore(order.submittedAt) ? order.submittedAt : at;
    order.changed = true;
  }

  public static void cancelWorkingOrder(WorkingOrder order, Instant now) {
    closeOrder(order, "CANCELLED", "Cancelled by you.", now);
  }

  /** When a fill happened: the quote period start for resting orders, the submission time for fills on placement. */
  public static Instant executedAt(Fill fill, WorkingOrder order) {
    return fill.quote().asOf().isBefore(order.submittedAt) ? order.submittedAt : fill.quote().asOf();
  }

  private static String depthKey(String symbol, OrderSide side) {
    return symbol + ":" + side.name();
  }

  /**
   * Fills as much of a working order as the quote period's liquidity allows. {@code depthUsed} counts units already
   * taken per side and symbol in this quote period and is updated.
   */
  public static Fill fillOrder(Book book, WorkingOrder order, InstrumentTerms terms, MarketQuote quote,
      Map<String, Double> depthUsed) {
    Ledger ledger = book.ledger();
    double held = Ledger.heldQuantity(ledger, order.symbol);
    if (order.side == OrderSide.SELL && held == 0) {
      closeOrder(order, "CANCELLED", "The position was already closed, so this sell order was cancelled.",
          quote.asOf());
      return null;
    }
    String key = depthKey(order.symbol, order.side);
    double used = depthUsed.getOrDefault(key, 0.0);
    Double limit = order.type == OrderType.LIMIT ? order.limitPrice : null;
    double capacity = liquidityLeft(quote, order.side, limit, used);
    double wanted = order.side == OrderSide.SELL ? Math.min(order.quantity - order.filledQuantity, held)
        : order.quantity - order.filledQuantity;
    double quantity = OrderRules.fillableQuantity(order.side, order.quantity - order.filledQuantity, held, capacity);
    if (quantity <= 0) return null;
    // Stopped by the dynamic threshold (not by the limit, not by the session's threshold): the share is reserved.
    Instant reservedUntil = null;
    if (quote.book().phase() == MarketQuote.Phase.CONTINUOUS && !quote.book().flat() && quantity < wanted
        && quantity >= capacity && capacity < liquidityLeft(quote, order.side, limit, used, true)) {
      Instant at = quote.asOf().isBefore(order.submittedAt) ? order.submittedAt : quote.asOf();
      reservedUntil = at.plusMillis(quote.book().market().reservationMs());
    }

    double price = fillPrice(quote, order.side, used, quantity);
    double impact = impactOf(quote, order.side, used, quantity);
    double value = Money.notional(price, quantity);
    // The French transaction tax is charged on the day's net purchase position (TransactionTax): a purchase adds to
    // it, a sale the same day takes it back. Without the portfolio's journal, it is charged on the purchase.
    double bps = terms.fees().buyTaxBps();
    Instant at = quote.asOf().isBefore(order.submittedAt) ? order.submittedAt : quote.asOf();
    // A rise of the day's tax is a fee of this fill; a fall (a sale taking back a purchase of the day) is refunded.
    double taxChange = bps > 0 && book.transactionTax() != null
        ? book.transactionTax().preview(order.symbol, at, order.side, quantity, value, bps) : 0;
    double fee = bps > 0 && book.transactionTax() != null
        ? terms.fees().commission(value) + Math.max(0, taxChange)
        : terms.fees().fee(order.side, value);
    double taxRefund = Math.max(0, -taxChange);
    if (order.side == OrderSide.BUY && value + fee > ledger.cash()) {
      closeOrder(order, "CANCELLED", "Not enough cash to complete this fill.", quote.asOf());
      return null;
    }
    if (bps > 0 && book.transactionTax() != null) {
      book.transactionTax().record(order.symbol, at, order.side, quantity, value);
    }
    Booking booking = Ledger.bookExecution(ledger,
        new Execution(order.symbol, order.side, price, quantity, fee, quote.mid()));
    double cashAfterTrade = ledger.cash();
    if (taxRefund > 0) ledger.refundFee(taxRefund);
    ledger.removeEmptyPosition(order.symbol);
    depthUsed.put(key, depthUsed.getOrDefault(key, 0.0) + quantity);
    order.filledQuantity += quantity;
    order.filledValue += value;
    order.changed = true;
    if (order.filledQuantity == order.quantity) closeOrder(order, "FILLED", null, quote.asOf());
    else order.status = "PARTIALLY_FILLED";

    if (order.side == OrderSide.SELL && Ledger.heldQuantity(ledger, order.symbol) == 0) {
      for (WorkingOrder other : book.orders()) {
        if (other != order && other.symbol.equals(order.symbol) && other.side == OrderSide.SELL
            && isWorking(other.status)) {
          closeOrder(other, "CANCELLED",
              "The position was closed, so the remaining sell orders for it were cancelled.", quote.asOf());
        }
      }
    }
    return new Fill(order.id, order.symbol, order.side, quantity, price, value, fee, booking.spreadCost(),
        booking.realizedPnl(), quote, cashAfterTrade, impact, reservedUntil, taxRefund);
  }

  /** Places an evaluated, accepted order: fills what is marketable now, then rests or cancels the rest. */
  public static List<Fill> placeOrder(Book book, WorkingOrder order, InstrumentTerms terms, MarketQuote quote,
      Map<String, Double> depthUsed, Instant now) {
    book.orders().add(order);
    List<Fill> fills = new ArrayList<>();
    boolean marketable = order.type == OrderType.MARKET || (order.type == OrderType.LIMIT && order.limitPrice != null
        && ExecutionRules.limitIsMarketable(order.side, order.limitPrice, decisionQuote(quote)));
    if (marketable) {
      Fill fill = fillOrder(book, order, terms, quote, depthUsed);
      if (fill != null) fills.add(fill);
    }
    if (order.type == OrderType.MARKET && isWorking(order.status) && !marketRests(quote)) {
      closeOrder(order, "CANCELLED", "Only " + units(order.filledQuantity) + " of " + units(order.quantity)
          + " units were available at the best price; the rest was cancelled.", now);
    } else if (isWorking(order.status)) {
      order.expiresAt = now.plus(Duration.ofDays(ORDER_EXPIRY_DAYS));
    }
    return fills;
  }

  /**
   * Matches working orders against each quote period that started after the last match, oldest first; within a
   * period, orders are handled in submission order with fresh liquidity.
   */
  public static List<Fill> matchWorkingOrders(Book book, List<Period> periods,
      Function<String, InstrumentTerms> termsOf) {
    List<Fill> fills = new ArrayList<>();
    for (Period period : periods) {
      List<WorkingOrder> working = book.orders().stream().filter(o -> isWorking(o.status)).toList();
      if (working.isEmpty()) break;
      Map<String, Double> depthUsed = new HashMap<>();
      for (WorkingOrder order : working) {
        if (!isWorking(order.status)) continue;
        if (order.expiresAt != null && !order.expiresAt.isAfter(period.asOf())) {
          closeOrder(order, "EXPIRED",
              "The order expired after " + ORDER_EXPIRY_DAYS + " days without filling completely.",
              order.expiresAt);
          continue;
        }
        InstrumentTerms terms = termsOf.apply(order.symbol);
        MarketQuote quote = period.quotes().get(order.symbol);
        if (quote == null || !"ACTIVE".equals(terms.status())) continue;
        OrderRules.RestingOrderAction action = OrderRules.restingOrderAction(
            new OrderRules.RestingOrder(order.type, order.side, order.limitPrice, order.stopPrice, order.triggered),
            decisionQuote(quote), quote.last());
        if (action.triggered() != order.triggered) {
          order.triggered = action.triggered();
          order.changed = true;
        }
        if (action.execute()) {
          Fill fill = fillOrder(book, order, terms, quote, depthUsed);
          if (fill != null) fills.add(fill);
        }
      }
    }
    return fills;
  }

  public static Double averagePrice(WorkingOrder order) {
    return order.filledQuantity > 0 ? Money.divRound(order.filledValue, order.filledQuantity) : null;
  }
}
