package com.pif.api.backtest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.backtest.BacktestEngine.Result;
import com.pif.api.backtest.BacktestEngine.Trade;
import com.pif.api.backtest.Strategy.Bar;
import com.pif.api.backtest.Strategy.Line;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.SessionClose;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Hand-checked backtests; prices and amounts in thousandths. */
class BacktestEngineTest {

  private static final LocalDate DAY = LocalDate.of(2024, 1, 1);
  private static final FeeSchedule FREE = new FeeSchedule(0, 0);

  private static SessionClose session(int t, double close) {
    return new SessionClose(DAY.plusDays(t), close, 0, 0, 1e9, true);
  }

  /** One bar per session from each share's sessions. */
  private static List<Bar> bars(FeeSchedule fees, Map<String, List<SessionClose>> shares) {
    int length = shares.values().iterator().next().size();
    List<Bar> out = new ArrayList<>();
    for (int t = 0; t < length; t++) {
      Map<String, Line> lines = new HashMap<>();
      for (var e : shares.entrySet()) lines.put(e.getKey(), new Line(e.getValue().get(t), fees));
      out.add(new Bar(DAY.plusDays(t), lines));
    }
    return out;
  }

  private static List<SessionClose> closes(double... prices) {
    List<SessionClose> out = new ArrayList<>();
    for (int t = 0; t < prices.length; t++) out.add(session(t, prices[t]));
    return out;
  }

  private static Result run(Strategy strategy, List<String> symbols, List<Bar> bars, Map<String, Integer> params,
      double cash) {
    return BacktestEngine.run(strategy, symbols, bars, 0, params, Map.of(), cash);
  }

  @Test
  void aDecisionIsExecutedAtTheNextCloseInWholeShares() {
    Result r = run(new BuyAndHoldStrategy(), List.of("X"), bars(FREE, Map.of("X", closes(100, 110, 120))), Map.of(), 1_150);
    assertThat(r.trades()).hasSize(1);
    Trade t = r.trades().get(0);
    assertThat(t.date()).isEqualTo(DAY.plusDays(1));
    assertThat(t.price()).isEqualTo(110);
    assertThat(t.quantity()).isEqualTo(10); // 1 150 / 110 = 10.45
    assertThat(r.curve().stream().map(p -> p.equity()).toList()).containsExactly(1_150.0, 1_150.0, 1_250.0);
  }

  @Test
  void buyingAndHoldingSeveralSharesNeverRebalances() {
    var shares = Map.of("A", closes(100, 100, 200, 50, 300), "B", closes(100, 100, 40, 90, 10));
    Result r = run(new BuyAndHoldStrategy(), List.of("A", "B"), bars(FREE, shares), Map.of(), 10_000);
    assertThat(r.trades()).hasSize(2).allMatch(t -> t.side() == OrderSide.BUY && t.quantity() == 50);
    Result periodic = run(new PeriodicRebalancingStrategy(), List.of("A", "B"), bars(FREE, shares),
        Map.of("rebalanceEvery", 2), 10_000);
    assertThat(periodic.trades()).anyMatch(t -> t.side() == OrderSide.SELL);
  }

  @Test
  void anOrderPaysItsImpactAndTheDeskFees() {
    // κ = 0.001: 100 shares move the close by 1 %; 0.25 % with a minimum of 500, 0.4 % of tax on a purchase
    FeeSchedule fees = new FeeSchedule(25, 500, 40);
    List<SessionClose> x = List.of(session(0, 1_000), new SessionClose(DAY.plusDays(1), 1_000, 0, 0.001, 1e9, true),
        session(2, 1_000));
    Result r = run(new BuyAndHoldStrategy(), List.of("X"), bars(fees, Map.of("X", x)), Map.of(), 102_000);
    Trade t = r.trades().get(0);
    assertThat(t.quantity()).isEqualTo(100); // 100 × 1 010 = 101 000, + 500 + 404 = 101 904; one more would not fit
    assertThat(t.price()).isCloseTo(1_010, within(1e-9));
    assertThat(t.fee()).isEqualTo(904);
    assertThat(r.impactCost()).isCloseTo(1_000, within(1e-6));
    assertThat(r.finalEquity()).isCloseTo(102_000 - 904 - 1_000, within(1e-6));
  }

  @Test
  void aLargeOrderIsSpreadAndWaitsForASessionThatTrades() {
    List<SessionClose> x = List.of(session(0, 100), new SessionClose(DAY.plusDays(1), 100, 0, 0, 30, true),
        new SessionClose(DAY.plusDays(2), 100, 0, 0, 30, false), new SessionClose(DAY.plusDays(3), 100, 0, 0, 30, true),
        session(4, 100), session(5, 100));
    Result r = run(new BuyAndHoldStrategy(), List.of("X"), bars(FREE, Map.of("X", x)), Map.of(), 10_000);
    assertThat(r.trades().stream().map(t -> t.date().getDayOfMonth() + ":" + t.quantity()).toList())
        .containsExactly("2:30", "4:30", "5:40");
  }

  @Test
  void aDividendIsPaidToTheSharesAlreadyHeld() {
    List<SessionClose> x = List.of(session(0, 100), new SessionClose(DAY.plusDays(1), 100, 7, 0, 1e9, true),
        new SessionClose(DAY.plusDays(2), 95, 5, 0, 1e9, true));
    Result r = run(new BuyAndHoldStrategy(), List.of("X"), bars(FREE, Map.of("X", x)), Map.of(), 1_000);
    assertThat(r.dividends()).isEqualTo(50); // bought at the close of session 1: its dividend was already detached
    assertThat(r.finalEquity()).isEqualTo(1_000);
  }

  @Test
  void theCrossoverTradesOnlyWhenTheAveragesCross() {
    var bars = bars(FREE, Map.of("X", closes(10, 10, 12, 13, 14, 15, 9, 8, 7)));
    Result r = BacktestEngine.run(new MovingAverageCrossoverStrategy(), List.of("X"), bars, 1,
        Map.of("shortPeriod", 1, "longPeriod", 2), Map.of(), 1_300);
    // above at session 2 → bought at the close of 3; below at session 6 → sold at the close of 7
    assertThat(r.trades().stream().map(t -> t.side() + ":" + t.date().getDayOfMonth() + ":" + t.price()).toList())
        .containsExactly("BUY:4:13.0", "SELL:8:8.0");
    assertThat(r.trades().get(1).gain()).isEqualTo(-500);
    assertThat(r.curve().get(0).date()).isEqualTo(DAY.plusDays(1));
    BacktestMetrics.Metrics m = BacktestMetrics.compute(r, 1_300);
    assertThat(m.sales()).isEqualTo(1);
    assertThat(m.winningSales()).isZero();
  }

  @Test
  void measuresCountTwoHundredAndFiftyTwoSessionsAYear() {
    // up 1 % then back: a daily return of about ±1 %
    double[] year = new double[254];
    for (int t = 0; t < year.length; t++) year[t] = t % 2 == 0 ? 1_000 : 1_010;
    Result r = run(new BuyAndHoldStrategy(), List.of("X"), bars(FREE, Map.of("X", closes(year))), Map.of(), 1_010_000);
    BacktestMetrics.Metrics m = BacktestMetrics.compute(r, 1_010_000);
    assertThat(m.sessions()).isEqualTo(253);
    assertThat(m.volatility()).isCloseTo(0.01 * Math.sqrt(252), within(0.002));
    assertThat(m.annualizedReturn()).isCloseTo(Math.pow(1 + m.totalReturn(), 252.0 / 253) - 1, within(1e-12));
    assertThat(m.sharpeStandardError()).isCloseTo(Math.sqrt(252.0 / 253), within(0.01));
  }

  @Test
  void aReturnOfLessThanAYearIsNotAnnualised() {
    Result r = run(new BuyAndHoldStrategy(), List.of("X"),
        bars(FREE, Map.of("X", closes(100, 101, 103, 102, 105, 104, 108))), Map.of(), 10_100);
    BacktestMetrics.Metrics m = BacktestMetrics.compute(r, 10_100);
    assertThat(m.totalReturn()).isPositive();
    assertThat(m.annualizedReturn()).isNull();
  }
}
