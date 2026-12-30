package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.Holding;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A resting stop of a player who does not come back: at the next visit the server walks every elapsed 5-minute period,
 * oldest first, and the stop fills in the period where the last price reached it, at that period's price, never at
 * the price of the visit (BVMT Règlement de parquet, art. 5.5.4: a stop triggers on the last traded price, then
 * executes as a market order).
 */
class StopCatchUpTest {

  private static final Instant T0 = Instant.parse("2026-06-01T09:00:00Z");
  private static final long PERIOD_S = 300;
  private static final double KAPPA = 0.001;

  /** A continuous-trading period whose last price is {@code last} (millimes), one tick of spread on each side. */
  private static MarketQuote period(int index, double last) {
    return quote(T0.plusSeconds(index * PERIOD_S), last, Phase.CONTINUOUS);
  }

  private static MarketQuote quote(Instant at, double last, Phase phase) {
    return new MarketQuote("ACME", at, last, last - 10, last + 10, 0,
        new LatentBook(KAPPA, last * 0.98, last * 1.02, last, phase, null, last * 0.94, last * 1.06));
  }

  private static InstrumentTerms terms() {
    return new InstrumentTerms("ACME", "EQUITY", "TECH", "ACTIVE", 1, TradingRules.FEE_SCHEDULES.get("EQUITY"));
  }

  /** 100 shares bought at 10.000 DT and a sell stop at {@code stop}. */
  private static Book bookWithStop(double stop) {
    Ledger ledger = new Ledger(0, Map.of("ACME", new Holding("ACME", 100, 1_000_000)), 0, 0, 0);
    Book book = new Book(ledger, new ArrayList<>(), 100);
    book.orders().add(WorkingOrder.open("stop", new OrderRequest("ACME", OrderSide.SELL, OrderType.STOP, 100, null,
        stop), T0.minusSeconds(PERIOD_S)));
    return book;
  }

  private static List<Period> periods(MarketQuote... quotes) {
    List<Period> out = new ArrayList<>();
    for (MarketQuote q : quotes) out.add(new Period(q.asOf(), Map.of("ACME", q)));
    return out;
  }

  @Test
  void theStopFillsInThePeriodWhereTheLastPriceReachedItNotAtTheVisit() {
    Book book = bookWithStop(9_800);
    // The player left at 10.000 DT; the price slides, crosses the stop in period 3, and is at 9.000 DT at the visit.
    MarketQuote crossing = period(3, 9_790);
    List<Fill> fills = Engine.matchWorkingOrders(book, periods(period(1, 9_950), period(2, 9_850), crossing,
        period(4, 9_500), period(5, 9_200), period(6, 9_000)), s -> terms());

    assertThat(fills).hasSize(1);
    Fill fill = fills.get(0);
    assertThat(fill.quote().asOf()).isEqualTo(crossing.asOf());
    assertThat(Engine.executedAt(fill, book.orders().get(0))).isEqualTo(crossing.asOf());
    // Sold on that period's bid side (9.780 DT, then down the latent book), far above the 9.000 DT of the visit.
    assertThat(fill.price()).isLessThanOrEqualTo(9_780).isGreaterThan(9_700);
    assertThat(fill.quantity()).isEqualTo(100);
    assertThat(book.orders().get(0).status).isEqualTo("FILLED");
    assertThat(book.ledger().cash()).isGreaterThan(0);
  }

  @Test
  void aStopThatIsNeverReachedStaysInTheBook() {
    Book book = bookWithStop(9_800);
    List<Fill> fills = Engine.matchWorkingOrders(book, periods(period(1, 9_950), period(2, 9_810), period(3, 10_100)),
        s -> terms());
    assertThat(fills).isEmpty();
    assertThat(Engine.isWorking(book.orders().get(0).status)).isTrue();
    assertThat(book.orders().get(0).triggered).isFalse();
  }

  @Test
  void aGapBelowTheStopSellsAtTheOpeningPriceNotAtTheStop() {
    Book book = bookWithStop(9_800);
    // The next session opens at 9.000 DT (opening auction): a stop guarantees the trigger, not the price.
    MarketQuote opening = quote(T0.plusSeconds(86_400), 9_000, Phase.AUCTION);
    List<Fill> fills = Engine.matchWorkingOrders(book, periods(period(1, 9_950), opening), s -> terms());
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).quote().asOf()).isEqualTo(opening.asOf());
    assertThat(fills.get(0).price()).isLessThan(9_800).isGreaterThanOrEqualTo(8_900);
  }

  @Test
  void walkingTheSamePeriodsAgainChangesNothing() {
    Book book = bookWithStop(9_800);
    List<Period> elapsed = periods(period(1, 9_850), period(2, 9_700), period(3, 9_600));
    assertThat(Engine.matchWorkingOrders(book, elapsed, s -> terms())).hasSize(1);
    double cash = book.ledger().cash();
    // A second visit over the same periods (or a retried request) finds no working order: no second sale.
    assertThat(Engine.matchWorkingOrders(book, elapsed, s -> terms())).isEmpty();
    assertThat(book.ledger().cash()).isEqualTo(cash);
  }

  @Test
  void aTakeProfitAlsoFillsInThePeriodWhereItWasReached() {
    Ledger ledger = new Ledger(0, Map.of("ACME", new Holding("ACME", 100, 1_000_000)), 0, 0, 0);
    Book book = new Book(ledger, new ArrayList<>(), 100);
    book.orders().add(WorkingOrder.open("tp", new OrderRequest("ACME", OrderSide.SELL, OrderType.TAKE_PROFIT, 100,
        null, 10_500.0), T0.minusSeconds(PERIOD_S)));
    MarketQuote reached = period(2, 10_520);
    List<Fill> fills = Engine.matchWorkingOrders(book, periods(period(1, 10_300), reached, period(3, 10_900)),
        s -> terms());
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).quote().asOf()).isEqualTo(reached.asOf());
    assertThat(fills.get(0).price()).isLessThanOrEqualTo(10_510);
  }
}
