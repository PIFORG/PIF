package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.finance.ExecutionRules;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.market.MarketProfile;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.MarketQuote.LatentBook;
import com.pif.api.trading.Engine.Book;
import com.pif.api.trading.Engine.Fill;
import com.pif.api.trading.Engine.InstrumentTerms;
import com.pif.api.trading.Engine.OrderRequest;
import com.pif.api.trading.Engine.WorkingOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Square-root impact on a latent book (Tóth et al. 2011): κ = Y·σ/√V. */
class EngineImpactTest {

  private static final Instant T0 = Instant.parse("2026-06-01T10:00:00Z");
  /** σ = 2 %/day, V = 400 shares/day, Y = 1: κ = 0.02/20 = 0.001. Limits 9 400 / 10 600. */
  private static final double KAPPA = 0.02 / Math.sqrt(400);
  private static final MarketQuote QUOTE = new MarketQuote("ACME", T0, 10_000, 9_990, 10_010, 0,
      new LatentBook(KAPPA, 9_400, 10_600));

  private static InstrumentTerms terms() {
    return new InstrumentTerms("ACME", "EQUITY", "TECH", "ACTIVE", 1, TradingRules.FEE_SCHEDULES.get("EQUITY"));
  }

  private static Book cashBook() {
    return new Book(new Ledger(100_000_000, new LinkedHashMap<>(), 0, 0, 0), new ArrayList<>(), 100);
  }

  @Test
  void theMarginalPriceFollowsTheSquareRootLawAndTheAverageCostIsTwoThirdsOfIt() {
    // 100 shares = 25 % of V: the marginal price moves by Y·σ·√(Q/V) = 2 % × 0.5 = 1 %.
    assertThat(ExecutionRules.latentImpact(OrderSide.BUY, KAPPA, 0, 100)).isCloseTo(0.01, within(1e-12));
    // On the tick grid: share s rests at level ⌊κ√s·touch/tick⌋ = ⌊1.001√s⌋, so level k holds shares k² … (k+1)² − 1
    // (2k + 1 shares) and 100 shares fill levels 0…9: 10 010 + 10 × Σ k(2k+1)/100 = 10 010 + 61.5 = 10 071.5 → 10 072
    // (rounded against the buyer; the continuous 2/3 rule gives 10 077).
    assertThat(ExecutionRules.latentAveragePrice(OrderSide.BUY, 10_010, KAPPA, 0, 100, 10)).isEqualTo(10_072);
    // Sell side from 9 990 (κ·touch = 9.99): levels hold 2, 3, 5, 7, …, 18 shares: 9 990 − 60.6 = 9 929.4 → 9 929.
    assertThat(ExecutionRules.latentAveragePrice(OrderSide.SELL, 9_990, KAPPA, 0, 100, 10)).isEqualTo(9_929);
    assertThat(ExecutionRules.latentImpact(OrderSide.SELL, KAPPA, 0, 100)).isCloseTo(-0.01, within(1e-12));
  }

  @Test
  void theVisibleBookShowsTheSharesEachTickLevelHolds() {
    // Offers from the ask 10 010: level k holds shares k² … (k+1)² − 1, i.e. 1, 3, 5, … shares.
    List<Engine.Level> asks = Engine.bookLevels(QUOTE, OrderSide.BUY, 0, 10);
    assertThat(asks).hasSize(10);
    assertThat(asks.get(0)).isEqualTo(new Engine.Level(10_010, 1, 1));
    assertThat(asks.get(1)).isEqualTo(new Engine.Level(10_020, 3, 4));
    assertThat(asks.get(2)).isEqualTo(new Engine.Level(10_030, 5, 9));
    // Ten levels hold exactly 100 shares, and buying them costs what the engine charges: 10 071.5 on average.
    assertThat(asks.get(9).cumulative()).isEqualTo(100);
    double cost = asks.stream().mapToDouble(l -> l.price() * l.quantity()).sum();
    assertThat(cost / 100).isEqualTo(10_071.5);
    // Bids from 9 990 (κ·bid = 9.99 < one tick): 2, 3, 5 shares.
    List<Engine.Level> bids = Engine.bookLevels(QUOTE, OrderSide.SELL, 0, 3);
    assertThat(bids).containsExactly(new Engine.Level(9_990, 2, 2), new Engine.Level(9_980, 3, 5),
        new Engine.Level(9_970, 5, 10));
    // Up to the threshold: 60 levels, 3 593 shares in all, the last at 10 600.
    List<Engine.Level> all = Engine.bookLevels(QUOTE, OrderSide.BUY, 0, 1_000);
    assertThat(all.get(all.size() - 1).price()).isEqualTo(10_600);
    assertThat(all.get(all.size() - 1).cumulative()).isEqualTo(3_593);
    // After 2 shares taken in the period, the first level left is 10 020 with 2 shares.
    assertThat(Engine.bookLevels(QUOTE, OrderSide.BUY, 2, 1).get(0)).isEqualTo(new Engine.Level(10_020, 2, 2));
  }

  @Test
  void theEngineReadsTheTickFromTheMarketProfile() {
    // Same latent book, a market whose tick is 20 instead of 10: every level sits on the 20-millime grid.
    MarketProfile coarse = new MarketProfile("XX", "Test", "TND", "test", 20, 0.06, 0.045, 0.03, 0.02, 0.04,
        600_000L, 0.10);
    MarketQuote quote = new MarketQuote("ACME", T0, 10_000, 9_990, 10_010, 0,
        new LatentBook(KAPPA, 9_400, 10_600, 0, MarketQuote.Phase.CONTINUOUS, null, 9_400, 10_600, coarse));
    List<Engine.Level> asks = Engine.bookLevels(quote, OrderSide.BUY, 0, 10);
    assertThat(asks).allSatisfy(l -> assertThat((l.price() - 10_010) % 20).isZero());
    assertThat(asks.get(1).price() - asks.get(0).price()).isEqualTo(20);
    assertThat(asks).isNotEqualTo(Engine.bookLevels(QUOTE, OrderSide.BUY, 0, 10));
    // The Tunisian profile is the one the replay quotes with.
    assertThat(MarketProfile.TUNISIA.tick()).isEqualTo(10);
    assertThat(MarketProfile.TUNISIA.reservationMs()).isEqualTo(10 * 60_000L);
  }

  @Test
  void executionsStopAtTheSessionPriceLimit() {
    // Buy side: 60 tick levels from 10 010 to 10 600 hold ⌈(600/10.01)²⌉ = ⌈3 592.8⌉ = 3 593 shares.
    assertThat(ExecutionRules.latentCapacity(OrderSide.BUY, 10_010, KAPPA, 10_600, 10)).isEqualTo(3_593);
    Map<String, Double> used = new HashMap<>();
    Book book = cashBook();
    WorkingOrder order = WorkingOrder.open("o1", new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET, 5_000,
        null, null), T0);
    List<Fill> fills = Engine.placeOrder(book, order, terms(), QUOTE, used, T0);
    assertThat(fills).hasSize(1);
    assertThat(fills.get(0).quantity()).isEqualTo(3_593);
    // The static threshold reserves the share until the next session: the rest waits in the book (art. 8.5.1.1).
    assertThat(fills.get(0).reservedUntil()).isNull();
    assertThat(order.status).isEqualTo("PARTIALLY_FILLED");
    var next = Engine.evaluateOrder(book, new OrderRequest("ACME", OrderSide.BUY, OrderType.MARKET, 1, null, null),
        terms(), QUOTE, s -> terms(), s -> QUOTE.mid(), used.get("ACME:BUY"));
    assertThat(next.rejection()).isNull();
    assertThat(next.fillableNow()).isZero();
    assertThat(next.warnings()).anyMatch(w -> w.startsWith("The price is at the session's threshold (10.600 DT)"));
  }

  @Test
  void twoOrdersInTheSamePeriodWalkTheBookLikeOneOrder() {
    Map<String, Double> used = new HashMap<>();
    Book book = cashBook();
    Fill first = Engine.placeOrder(book, WorkingOrder.open("a", new OrderRequest("ACME", OrderSide.BUY,
        OrderType.MARKET, 36, null, null), T0), terms(), QUOTE, used, T0).get(0);
    Fill second = Engine.placeOrder(book, WorkingOrder.open("b", new OrderRequest("ACME", OrderSide.BUY,
        OrderType.MARKET, 64, null, null), T0), terms(), QUOTE, used, T0).get(0);
    // Marginal moves 0.6 % then 1.0 − 0.6 = 0.4 %: together the 1 % of a single 100-share order.
    assertThat(first.impact() + second.impact()).isCloseTo(0.01, within(1e-12));
    assertThat(second.price()).isGreaterThan(first.price());
  }

  @Test
  void aLimitBuyFillsOnlyUpToItsLimit() {
    // Limit 10 110: 11 tick levels from the ask hold ⌈(110/10.01)²⌉ = ⌈120.8⌉ = 121 shares.
    Map<String, Double> used = new HashMap<>();
    WorkingOrder order = WorkingOrder.open("l", new OrderRequest("ACME", OrderSide.BUY, OrderType.LIMIT, 500,
        10_110.0, null), T0);
    Fill fill = Engine.placeOrder(cashBook(), order, terms(), QUOTE, used, T0).get(0);
    assertThat(fill.quantity()).isEqualTo(121);
    assertThat(fill.price()).isLessThanOrEqualTo(10_110);
    assertThat(order.status).isEqualTo("PARTIALLY_FILLED");
  }

  @Test
  void aFlatBookKeepsTheTouchPriceAndNoImpact() {
    MarketQuote flat = new MarketQuote("ACME", T0, 10_000, 9_990, 10_010, 100);
    Fill fill = Engine.placeOrder(cashBook(), WorkingOrder.open("f", new OrderRequest("ACME", OrderSide.BUY,
        OrderType.MARKET, 50, null, null), T0), terms(), flat, new HashMap<>(), T0).get(0);
    assertThat(fill.price()).isEqualTo(10_010);
    assertThat(fill.impact()).isZero();
  }
}
