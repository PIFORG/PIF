package com.pif.api.orderbook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.finance.Holding;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.orderbook.MatchingEngine.BookOrder;
import com.pif.api.orderbook.MatchingEngine.Result;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MatchingEngineTest {

  private static final String SYM = "TEK";
  /** No fee keeps the cash arithmetic of the examples readable; fees are covered in their own test. */
  private static final FeeSchedule NO_FEE = new FeeSchedule(0, 0);
  private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");

  private final UUID alice = UUID.randomUUID();
  private final UUID bob = UUID.randomUUID();
  private final UUID carol = UUID.randomUUID();
  private final Map<UUID, UUID> portfolioOf = new HashMap<>();
  private final Map<UUID, Ledger> ledgers = new HashMap<>();

  /** A participant with cash (millimes) and optionally some TEK shares at 9.000 DT cost. */
  private UUID account(UUID user, long cash, long shares) {
    UUID p = UUID.randomUUID();
    Map<String, Holding> pos = new LinkedHashMap<>();
    if (shares > 0) pos.put(SYM, new Holding(SYM, shares, shares * 9_000));
    ledgers.put(p, new Ledger(cash, pos, 0, 0, 0));
    portfolioOf.put(user, p);
    return p;
  }

  private BookOrder order(UUID user, OrderSide side, OrderType type, Long limit, long qty, int secondsAfterT0) {
    return new BookOrder(UUID.randomUUID(), SYM, user, portfolioOf.get(user), side, type, limit, qty, 0,
        MatchingEngine.OPEN, T0.plusSeconds(secondsAfterT0));
  }

  private Result submit(BookOrder incoming, List<BookOrder> book, FeeSchedule fees) {
    return MatchingEngine.submit(SYM, incoming, book, ledgers::get, fees);
  }

  private double held(UUID user) {
    return Ledger.heldQuantity(ledgers.get(portfolioOf.get(user)), SYM);
  }

  private double cash(UUID user) {
    return ledgers.get(portfolioOf.get(user)).cash();
  }

  @Test
  void twoPlayersMatchAtTheRestingPrice_cashAndPositionsSettled() {
    account(alice, 0, 10);
    account(bob, 1_000_000, 0);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 10, 0);
    submit(ask, List.of(), NO_FEE); // rests: nobody to trade with yet
    assertEquals(MatchingEngine.OPEN, ask.status);

    BookOrder bid = order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 10, 1);
    Result r = submit(bid, List.of(ask), NO_FEE);

    assertEquals(1, r.trades().size());
    assertEquals(10_000, r.trades().get(0).price());
    assertEquals(10, r.trades().get(0).quantity());
    assertEquals(MatchingEngine.FILLED, bid.status);
    assertEquals(MatchingEngine.FILLED, ask.status);
    assertEquals(100_000, cash(alice), 1e-9);     // +10 × 10.000 DT
    assertEquals(900_000, cash(bob), 1e-9);       // −10 × 10.000 DT
    assertEquals(0, held(alice), 1e-9);
    assertEquals(10, held(bob), 1e-9);
  }

  @Test
  void partialFill_buy100AgainstAsk60_restsTheRemaining40() {
    account(alice, 0, 60);
    account(bob, 10_000_000, 0);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 60, 0);
    BookOrder bid = order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 100, 1);

    Result r = submit(bid, List.of(ask), NO_FEE);

    assertEquals(60, r.trades().get(0).quantity());
    assertEquals(60, bid.filled);
    assertEquals(40, bid.remaining());
    assertEquals(MatchingEngine.PARTIAL, bid.status); // the 40 stay in the book
    assertEquals(MatchingEngine.FILLED, ask.status);
    assertEquals(60, held(bob), 1e-9);
  }

  @Test
  void noCounterparty_limitOrderRestsInTheBook() {
    account(alice, 0, 10);
    account(bob, 1_000_000, 0);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 11_000L, 10, 0);
    BookOrder bid = order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 10, 1); // below the ask: no cross

    Result r = submit(bid, List.of(ask), NO_FEE);

    assertTrue(r.trades().isEmpty());
    assertEquals(MatchingEngine.OPEN, bid.status);
    assertEquals(MatchingEngine.OPEN, ask.status);
    assertEquals(1_000_000, cash(bob), 1e-9);
  }

  @Test
  void priceTimePriority_bestPriceFirstThenOldest_executesAtEachRestingPrice() {
    account(alice, 0, 10);
    account(carol, 0, 10);
    account(bob, 10_000_000, 0);
    BookOrder aliceLate = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 5, 5);
    BookOrder carolEarly = order(carol, OrderSide.SELL, OrderType.LIMIT, 10_000L, 5, 1);
    BookOrder cheap = order(alice, OrderSide.SELL, OrderType.LIMIT, 9_500L, 3, 9);
    BookOrder bid = order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 10, 10);

    Result r = submit(bid, new ArrayList<>(List.of(aliceLate, carolEarly, cheap)), NO_FEE);

    assertEquals(3, r.trades().size());
    assertEquals(cheap.id, r.trades().get(0).sellOrderId());       // best price first
    assertEquals(9_500, r.trades().get(0).price());
    assertEquals(carolEarly.id, r.trades().get(1).sellOrderId());  // equal price: oldest first
    assertEquals(aliceLate.id, r.trades().get(2).sellOrderId());
    assertEquals(2, r.trades().get(2).quantity());                 // 3 + 5 + 2 = 10
    assertEquals(MatchingEngine.PARTIAL, aliceLate.status);
    assertEquals(3, aliceLate.remaining());
    assertEquals(MatchingEngine.FILLED, bid.status);
  }

  @Test
  void bvmtPriority_priceThenOriginThenTime_clientsBeforeHouseAtTheSamePrice() {
    // Règlement de parquet, art. 6.2.2 (price, then origin, then time) and 5.3.1 (clients and UCITS before market
    // maker, liquidity contract and own account): an older house order at the same price is served after a client
    account(alice, 0, 10);
    account(carol, 0, 10);
    account(bob, 10_000_000, 0);
    BookOrder houseEarly = new BookOrder(UUID.randomUUID(), SYM, carol, portfolioOf.get(carol), OrderSide.SELL,
        OrderType.LIMIT, 10_000L, 5, 0, MatchingEngine.OPEN, T0.plusSeconds(1), MatchingEngine.Origin.HOUSE);
    BookOrder clientLate = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 5, 5);
    BookOrder houseCheaper = new BookOrder(UUID.randomUUID(), SYM, carol, portfolioOf.get(carol), OrderSide.SELL,
        OrderType.LIMIT, 9_900L, 2, 0, MatchingEngine.OPEN, T0.plusSeconds(8), MatchingEngine.Origin.HOUSE);
    BookOrder bid = order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 9, 10);

    Result r = submit(bid, new ArrayList<>(List.of(houseEarly, clientLate, houseCheaper)), NO_FEE);

    assertEquals(houseCheaper.id, r.trades().get(0).sellOrderId());  // price first, whatever the origin
    assertEquals(clientLate.id, r.trades().get(1).sellOrderId());    // same price: the client before the house
    assertEquals(houseEarly.id, r.trades().get(2).sellOrderId());    // although the house order is older
    assertEquals(2, r.trades().get(2).quantity());                   // 2 + 5 + 2 = 9
    // a player's order is a client order
    assertEquals(MatchingEngine.Origin.CLIENT, bid.origin);
  }

  @Test
  void sellMatchesHighestBidFirst() {
    account(alice, 0, 4);
    account(bob, 10_000_000, 0);
    account(carol, 10_000_000, 0);
    BookOrder low = order(bob, OrderSide.BUY, OrderType.LIMIT, 9_000L, 4, 0);
    BookOrder high = order(carol, OrderSide.BUY, OrderType.LIMIT, 9_800L, 4, 1);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 9_000L, 4, 2);

    Result r = submit(ask, List.of(low, high), NO_FEE);

    assertEquals(high.id, r.trades().get(0).buyOrderId());
    assertEquals(9_800, r.trades().get(0).price());
    assertEquals(MatchingEngine.OPEN, low.status);
  }

  @Test
  void shortSellingIsRefusedBeforeMatching() {
    account(alice, 1_000_000, 0); // holds no TEK
    BookOrder sell = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 1, 0);
    OrderBookException e = assertThrows(OrderBookException.class,
        () -> OrderBookRules.validate(sell, ledgers.get(portfolioOf.get(alice)), List.of(), List.of(), s -> NO_FEE));
    assertEquals(OrderBookException.Code.INSUFFICIENT_POSITION, e.code());
  }

  @Test
  void sharesAlreadyOfferedCannotBeSoldTwice() {
    account(alice, 0, 10);
    BookOrder resting = order(alice, OrderSide.SELL, OrderType.LIMIT, 12_000L, 8, 0);
    BookOrder again = order(alice, OrderSide.SELL, OrderType.LIMIT, 11_000L, 5, 1);
    OrderBookException e = assertThrows(OrderBookException.class,
        () -> OrderBookRules.validate(again, ledgers.get(portfolioOf.get(alice)), List.of(resting), List.of(),
            s -> NO_FEE));
    assertEquals(OrderBookException.Code.INSUFFICIENT_POSITION, e.code());
  }

  @Test
  void restingSellerWithoutSharesAnymoreIsCancelled_noShortSaleAtExecution() {
    account(alice, 0, 10);
    account(carol, 0, 5);
    account(bob, 10_000_000, 0);
    BookOrder stale = order(alice, OrderSide.SELL, OrderType.LIMIT, 9_000L, 10, 0);
    BookOrder good = order(carol, OrderSide.SELL, OrderType.LIMIT, 9_500L, 5, 1);
    // Alice's shares left her portfolio after she posted the order.
    ledgers.put(portfolioOf.get(alice), Ledger.empty(0));

    Result r = submit(order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 5, 2), List.of(stale, good), NO_FEE);

    assertEquals(MatchingEngine.CANCELLED, stale.status);
    assertEquals(0, stale.filled);
    assertEquals(1, r.trades().size());
    assertEquals(good.id, r.trades().get(0).sellOrderId());
    assertEquals(0, held(alice), 1e-9);
  }

  @Test
  void cashReservedByRestingBuysIsNotSpentTwice() {
    account(bob, 100_000, 0); // 100 DT
    BookOrder resting = order(bob, OrderSide.BUY, OrderType.LIMIT, 9_000L, 10, 0); // reserves 90 DT
    BookOrder another = order(bob, OrderSide.BUY, OrderType.LIMIT, 9_000L, 2, 1);  // needs 18 DT
    OrderBookException e = assertThrows(OrderBookException.class,
        () -> OrderBookRules.validate(another, ledgers.get(portfolioOf.get(bob)), List.of(resting), List.of(),
            s -> NO_FEE));
    assertEquals(OrderBookException.Code.INSUFFICIENT_CASH, e.code());
  }

  @Test
  void marketOrderTakesWhatExistsAndCancelsTheRest() {
    account(alice, 0, 3);
    account(bob, 10_000_000, 0);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 3, 0);
    BookOrder market = order(bob, OrderSide.BUY, OrderType.MARKET, null, 5, 1);

    Result r = submit(market, List.of(ask), NO_FEE);

    assertEquals(3, r.trades().get(0).quantity());
    assertEquals(MatchingEngine.CANCELLED, market.status); // no invented liquidity for the last 2
    assertEquals(3, market.filled);
  }

  @Test
  void marketOrderWithEmptyBookIsRefused() {
    account(bob, 10_000_000, 0);
    BookOrder market = order(bob, OrderSide.BUY, OrderType.MARKET, null, 5, 0);
    OrderBookException e = assertThrows(OrderBookException.class,
        () -> OrderBookRules.validate(market, ledgers.get(portfolioOf.get(bob)), List.of(), List.of(), s -> NO_FEE));
    assertEquals(OrderBookException.Code.NO_LIQUIDITY, e.code());
  }

  @Test
  void selfTradeIsPrevented_andNothingIsBooked() {
    account(alice, 10_000_000, 10);
    BookOrder myAsk = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 5, 0);
    BookOrder myBid = order(alice, OrderSide.BUY, OrderType.LIMIT, 10_000L, 5, 1);
    OrderBookException e = assertThrows(OrderBookException.class, () -> submit(myBid, List.of(myAsk), NO_FEE));
    assertEquals(OrderBookException.Code.SELF_TRADE, e.code());
    assertEquals(10_000_000, cash(alice), 1e-9);
    assertEquals(MatchingEngine.OPEN, myAsk.status);
  }

  @Test
  void feesAreChargedToBothSides() {
    account(alice, 0, 10);
    account(bob, 1_000_000, 0);
    FeeSchedule equity = new FeeSchedule(25, 500); // 0.25 %, min 0.500 DT
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 10, 0);
    Result r = submit(order(bob, OrderSide.BUY, OrderType.LIMIT, 10_000L, 10, 1), List.of(ask), equity);

    assertEquals(500, r.trades().get(0).buyFee()); // 0.25 % of 100 DT = 0.25 DT → minimum 0.5 DT
    assertEquals(1_000_000 - 100_000 - 500, cash(bob), 1e-9);
    assertEquals(100_000 - 500, cash(alice), 1e-9);
  }

  @Test
  void concurrentOrdersSerialisedOnOneBook_neverOverfillTheResting() throws Exception {
    // Many buyers race for one ask of 50. The service serialises matching per symbol (advisory lock);
    // here the same serialisation is a monitor on the shared book. Invariant: exactly 50 traded, no oversell.
    account(alice, 0, 50);
    BookOrder ask = order(alice, OrderSide.SELL, OrderType.LIMIT, 10_000L, 50, 0);
    List<BookOrder> book = new ArrayList<>(List.of(ask));
    List<UUID> buyers = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      UUID u = UUID.randomUUID();
      account(u, 1_000_000, 0);
      buyers.add(u);
    }
    List<Long> traded = java.util.Collections.synchronizedList(new ArrayList<>());
    List<Thread> threads = new ArrayList<>();
    for (int i = 0; i < buyers.size(); i++) {
      UUID u = buyers.get(i);
      int at = i + 1;
      threads.add(new Thread(() -> {
        synchronized (book) {
          Result r = submit(order(u, OrderSide.BUY, OrderType.LIMIT, 10_000L, 4, at), book, NO_FEE);
          r.trades().forEach(t -> traded.add(t.quantity()));
          if (r.incoming().resting()) book.add(r.incoming());
        }
      }));
    }
    threads.forEach(Thread::start);
    for (Thread t : threads) t.join();

    assertEquals(50, traded.stream().mapToLong(Long::longValue).sum());
    assertEquals(MatchingEngine.FILLED, ask.status);
    assertEquals(0, held(alice), 1e-9);
    double bought = buyers.stream().mapToDouble(this::held).sum();
    assertEquals(50, bought, 1e-9);
    assertNull(ask.reason);
  }
}
