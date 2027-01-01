package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.Holding;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.MarketQuote.LatentBook;
import com.pif.api.market.MarketQuote.Phase;
import com.pif.api.trading.Engine.Book;
import com.pif.api.trading.Engine.Fill;
import com.pif.api.trading.Engine.InstrumentTerms;
import com.pif.api.trading.Engine.OrderRequest;
import com.pif.api.trading.Engine.Period;
import com.pif.api.trading.Engine.WorkingOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** BVMT trading rules on the order engine (Règlement de parquet of 2 October 2023). */
class EngineBvmtRulesTest {

  private static final Instant T0 = Instant.parse("2026-06-01T10:00:00Z");
  /** κ = 0.001; last 10 000, touch 9 990 / 10 010; static thresholds 9 400 / 10 600 (± 6 %). */
  private static final double KAPPA = 0.001;

  private static MarketQuote quote(Phase phase, double lower, double upper, double last) {
    return new MarketQuote("ACME", T0, 10_000, 9_990, 10_010, 0,
        new LatentBook(KAPPA, lower, upper, last, phase, phase == Phase.CLOSED ? T0.plusSeconds(3_600) : null,
            9_400, 10_600));
  }

  /** Continuous trading: dynamic thresholds ± 2 % around the last price 10 000. */
  private static final MarketQuote CONTINUOUS = quote(Phase.CONTINUOUS, 9_800, 10_200, 10_000);

  private static InstrumentTerms terms() {
    return new InstrumentTerms("ACME", "EQUITY", "TECH", "ACTIVE", 1, TradingRules.FEE_SCHEDULES.get("EQUITY"));
  }

  private static Book cashBook() {
    return new Book(new Ledger(100_000_000, new LinkedHashMap<>(), 0, 0, 0), new ArrayList<>(), 100);
  }

  private static WorkingOrder market(String id, OrderSide side, double quantity) {
    return WorkingOrder.open(id, new OrderRequest("ACME", side, OrderType.MARKET, quantity, null, null), T0);
  }

  @Test
  void anOrderStopsAtTheDynamicThresholdAndReservesTheShareForTenMinutes() {
    // 20 tick levels from the ask 10 010 to last + 2 % = 10 200 hold ⌈(200/10.01)²⌉ = ⌈399.2⌉ = 400 shares.
    WorkingOrder order = market("m", OrderSide.BUY, 5_000);
    var evaluation = Engine.evaluateOrder(cashBook(), new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET,
        5_000, null, null), terms(), CONTINUOUS, s -> terms(), s -> 10_000, 0);
    assertThat(evaluation.fillableNow()).isEqualTo(400);
    assertThat(evaluation.warnings()).anyMatch(w -> w.startsWith(
        "Only 400 units can execute before the price reaches the dynamic threshold (2 % from the last price: 10.200 DT)"));
    List<Fill> fills = Engine.placeOrder(cashBook(), order, terms(), CONTINUOUS, new HashMap<>(), T0);
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).quantity()).isEqualTo(400);
    assertThat(fills.get(0).reservedUntil()).isEqualTo(T0.plusMillis(BvmtReplay.RESERVATION_MS));
    // The rest stays in the book (art. 8.5.1.1), it is not cancelled.
    assertThat(order.status).isEqualTo("PARTIALLY_FILLED");
  }

  @Test
  void aLimitInsideTheDynamicThresholdDoesNotReserveTheShare() {
    WorkingOrder order = WorkingOrder.open("l", new OrderRequest("ACME", OrderSide.BUY, OrderType.LIMIT, 5_000,
        10_110.0, null), T0);
    Fill fill = Engine.placeOrder(cashBook(), order, terms(), CONTINUOUS, new HashMap<>(), T0).get(0);
    assertThat(fill.quantity()).isEqualTo(121);
    assertThat(fill.reservedUntil()).isNull();
  }

  @Test
  void anAuctionClearsEveryUnitAtOnePrice() {
    // Auction (opening, closing, fixing, reopening): ± 4 %, one clearing price for all, the level of the last share.
    MarketQuote auction = quote(Phase.AUCTION, 9_600, 10_400, 10_000);
    Fill fill = Engine.placeOrder(cashBook(), market("a", OrderSide.BUY, 100), terms(), auction, new HashMap<>(), T0)
        .get(0);
    // κ·last = 10 millimes = one tick per √share: share 99 is on level ⌊√99⌋ = 9, so all 100 shares clear at 10 090.
    assertThat(fill.price()).isEqualTo(10_090);
    assertThat(fill.notional()).isEqualTo(1_009_000);
    // One share clears at the last price itself: an auction has no bid-ask spread.
    Fill one = Engine.placeOrder(cashBook(), market("t", OrderSide.BUY, 1), terms(), auction, new HashMap<>(), T0)
        .get(0);
    assertThat(one.price()).isEqualTo(10_000);
  }

  @Test
  void aSuspendedMarketAcceptsNoOrder() {
    // circuit breaker (art. 3.7): only cancellations are accepted until the resumption
    MarketQuote suspended = quote(Phase.SUSPENDED, 9_400, 10_600, 10_000);
    var evaluation = Engine.evaluateOrder(cashBook(), new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET, 100,
        null, null), terms(), suspended, s -> terms(), s -> 10_000, 0);
    assertThat(evaluation.rejection()).isNotNull();
    assertThat(evaluation.rejection().code()).isEqualTo("MARKET_SUSPENDED");
    // a resting order does not execute while suspended
    WorkingOrder order = market("s", OrderSide.BUY, 100);
    assertThat(Engine.placeOrder(cashBook(), order, terms(), suspended, new HashMap<>(), T0)).isEmpty();
  }

  @Test
  void aFixingShareWaitsForItsNextFixing() {
    MarketQuote closed = quote(Phase.CLOSED, 9_550, 10_450, 10_000);
    Book book = cashBook();
    var evaluation = Engine.evaluateOrder(book, new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET, 100, null,
        null), terms(), closed, s -> terms(), s -> 10_000, 0);
    assertThat(evaluation.rejection()).isNull();
    assertThat(evaluation.fillableNow()).isZero();
    assertThat(evaluation.warnings()).anyMatch(w -> w.startsWith("ACME is quoted by fixing")
        && w.contains("in about 1 h 00 min"));
    WorkingOrder order = market("f", OrderSide.BUY, 100);
    assertThat(Engine.placeOrder(book, order, terms(), closed, new HashMap<>(), T0)).isEmpty();
    assertThat(order.status).isEqualTo("OPEN");
    // At the fixing the resting market order executes at the clearing price.
    MarketQuote fixing = new MarketQuote("ACME", T0.plusSeconds(3_600), 10_000, 9_990, 10_010, 0,
        new LatentBook(KAPPA, 9_550, 10_450, 10_000, Phase.AUCTION, null, 9_550, 10_450));
    List<Fill> fills = Engine.matchWorkingOrders(book, List.of(new Period(fixing.asOf(), Map.of("ACME", fixing))),
        s -> terms());
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).price()).isEqualTo(10_090);
    assertThat(order.status).isEqualTo("FILLED");
  }

  @Test
  void aWaitingMarketBuyReservesCashAtTheSessionUpperThreshold() {
    Book book = new Book(new Ledger(10_000_000, new LinkedHashMap<>(), 0, 0, 0), new ArrayList<>(), 100,
        s -> 10_600);
    WorkingOrder order = market("w", OrderSide.BUY, 100);
    Engine.placeOrder(book, order, terms(), quote(Phase.CLOSED, 9_550, 10_450, 10_000), new HashMap<>(), T0);
    double fee = book.ledger().cash() - 1_060_000 - Engine.availableCash(book, s -> terms());
    assertThat(fee).isGreaterThanOrEqualTo(0).isLessThan(10_000);
  }

  @Test
  void aStopTriggersOnTheLastPriceNotOnTheBid() {
    Map<String, Holding> positions = new LinkedHashMap<>();
    positions.put("ACME", new Holding("ACME", 10, 100_000));
    Book book = new Book(new Ledger(1_000_000, positions, 0, 0, 0), new ArrayList<>(), 100);
    WorkingOrder stop = WorkingOrder.open("s", new OrderRequest("ACME", OrderSide.SELL, OrderType.STOP, 10, null,
        9_995.0), T0);
    book.orders().add(stop);
    // Bid 9 990 is below the stop but the last price 10 000 is not: no trigger (art. 5.5.4, dernier cours traité).
    assertThat(Engine.matchWorkingOrders(book, List.of(new Period(T0, Map.of("ACME", CONTINUOUS))), s -> terms()))
        .isEmpty();
    assertThat(stop.triggered).isFalse();
    MarketQuote lower = new MarketQuote("ACME", T0.plusSeconds(300), 9_990, 9_980, 10_000, 0,
        new LatentBook(KAPPA, 9_790, 10_190, 9_990, Phase.CONTINUOUS, null, 9_400, 10_600));
    List<Fill> fills = Engine.matchWorkingOrders(book, List.of(new Period(lower.asOf(), Map.of("ACME", lower))),
        s -> terms());
    assertThat(stop.triggered).isTrue();
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).quantity()).isEqualTo(10);
  }
}
