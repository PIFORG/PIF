package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.market.MarketQuote.LatentBook;
import com.pif.api.market.MarketQuote.Phase;
import com.pif.api.market.MarketSessionControl.Event;
import com.pif.api.trading.Engine;
import com.pif.api.trading.Engine.Book;
import com.pif.api.trading.Engine.InstrumentTerms;
import com.pif.api.trading.Engine.OrderRequest;
import com.pif.api.trading.Engine.Period;
import com.pif.api.trading.Engine.WorkingOrder;
import com.pif.api.trading.TradingRules;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MarketSessionControlTest {

  private static final Instant T0 = Instant.parse("2026-12-24T10:00:00Z");
  private static final UUID ADMIN = UUID.randomUUID();

  private static Event event(String market, String action, Instant at) {
    return new Event(UUID.randomUUID(), market, action, "Incident technique sur le flux", ADMIN, at);
  }

  @Test
  void theStateOfAMarketIsTheLastDecisionBeforeTheInstant() {
    List<Event> events = List.of(
        event("TN", "CLOSE", T0),
        event("TN", "OPEN", T0.plusSeconds(3_600)),
        event("FR", "CLOSE", T0.plusSeconds(600)));
    assertThat(MarketSessionControl.closureAt(events, "TN", T0.minusSeconds(1))).isEmpty();
    assertThat(MarketSessionControl.closureAt(events, "TN", T0)).isPresent();
    assertThat(MarketSessionControl.closureAt(events, "TN", T0.plusSeconds(1_800)))
        .get().extracting(Event::reason).isEqualTo("Incident technique sur le flux");
    assertThat(MarketSessionControl.closureAt(events, "TN", T0.plusSeconds(3_600))).isEmpty();
    // markets are independent: Paris closed later, New York never
    assertThat(MarketSessionControl.closureAt(events, "FR", T0.plusSeconds(3_600))).isPresent();
    assertThat(MarketSessionControl.closureAt(events, "US", T0.plusSeconds(3_600))).isEmpty();
  }

  private static MarketQuote quote(Instant at) {
    return new MarketQuote("ACME", at, 10_000, 9_990, 10_010, 0,
        new LatentBook(0.001, 9_800, 10_200, 10_000, Phase.CONTINUOUS, null, 9_400, 10_600));
  }

  private static InstrumentTerms terms(String status) {
    return new InstrumentTerms("ACME", "EQUITY", "BVMT", status, 1, TradingRules.FEE_SCHEDULES.get("EQUITY"));
  }

  private static Book book() {
    return new Book(new Ledger(100_000_000, new LinkedHashMap<>(), 0, 0, 0), new ArrayList<>(), 100);
  }

  @Test
  void aClosedMarketRefusesANewOrderWithItsOwnCode() {
    var request = new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET, 10, null, null);
    var evaluation = Engine.evaluateOrder(book(), request, terms(Engine.MARKET_CLOSED), quote(T0),
        s -> terms(Engine.MARKET_CLOSED), s -> 10_000, 0);
    assertThat(evaluation.rejection()).isNotNull();
    assertThat(evaluation.rejection().code()).isEqualTo(Engine.MARKET_CLOSED);
  }

  @Test
  void aRestingOrderWaitsDuringTheClosureAndFillsAfterTheReopening() {
    Book book = book();
    // a buy limit above the ask: it would fill at once on an open market
    WorkingOrder order = WorkingOrder.open("w", new OrderRequest("ACME", OrderSide.BUY, OrderType.LIMIT, 10,
        10_100.0, null), T0);
    book.orders().add(order);
    var closed = Engine.matchWorkingOrders(book, List.of(new Period(T0, Map.of("ACME", quote(T0)))),
        s -> terms(Engine.MARKET_CLOSED));
    assertThat(closed).isEmpty();
    assertThat(Engine.isWorking(order.status)).isTrue();
    Instant reopened = T0.plusSeconds(3_600);
    var open = Engine.matchWorkingOrders(book, List.of(new Period(reopened, Map.of("ACME", quote(reopened)))),
        s -> terms("ACTIVE"));
    assertThat(open).hasSize(1);
  }
}
