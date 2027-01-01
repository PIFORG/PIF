package com.pif.api.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.finance.OrderSide;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.MarketQuote;
import com.pif.api.trading.TradingRules;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The trading agent plays the replay like a player: it decides after a close, executes at the next opening auction at
 * a player's price and costs, and sees nothing after the close it decides on.
 */
class AgentServiceTest {

  static final FeeSchedule EQUITY = TradingRules.FEE_SCHEDULES.get("EQUITY");

  static AgentSimulator.Exchange exchange(AiPanel panel, FeeSchedule fees, Map<String, Map<LocalDate, Double>> divs) {
    return exchange(panel, fees, divs, 0.001);
  }

  /** Opening auction of t at the close of t−1, impact κ, thresholds ±6 %; dividends where given. */
  static AgentSimulator.Exchange exchange(AiPanel panel, FeeSchedule fees, Map<String, Map<LocalDate, Double>> divs,
      double kappa) {
    Map<String, AiPanel.Series> series = AiModelRegistry.bySymbol(panel);
    return new AgentSimulator.Exchange() {
      private double price(String symbol, int t) {
        return Math.round(Math.exp(series.get(symbol).logClose()[Math.max(0, t)]) * 1000);
      }

      public MarketQuote open(String symbol, LocalDate date) {
        int t = Collections.binarySearch(panel.calendar(), date);
        if (t < 0) return null;
        double ref = price(symbol, t - 1);
        var book = new MarketQuote.LatentBook(kappa, ref * 0.94, ref * 1.06, ref, MarketQuote.Phase.AUCTION, null,
            ref * 0.94, ref * 1.06);
        return new MarketQuote(symbol, Instant.EPOCH, ref, ref, ref, 0, book);
      }

      public double close(String symbol, LocalDate date) {
        return price(symbol, Collections.binarySearch(panel.calendar(), date));
      }

      public double dividend(String symbol, LocalDate date) {
        return divs.getOrDefault(symbol, Map.of()).getOrDefault(date, 0.0);
      }

      public FeeSchedule fees(String symbol, LocalDate date) {
        return fees;
      }

      public double withholding() {
        return 0.10;
      }
    };
  }

  static AgentService agents(AiPanel panel, LocalDate gameDate, FeeSchedule fees) {
    return new AgentService(AiServiceTest.service(panel, gameDate), m -> exchange(panel, fees, Map.of()));
  }

  @SuppressWarnings("unchecked")
  static List<Map<String, Object>> strategies(Map<String, Object> body) {
    return (List<Map<String, Object>>) ((Map<String, Object>) body.get("yearToDate")).get("strategies");
  }

  @Test
  void changingTheFutureChangesNothingTheAgentDidOrDecides() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    int fromGameDate = Collections.binarySearch(panel.calendar(), AiServiceTest.GAME_DATE);
    AiPanel rewritten = AiServiceTest.panel(7, Map.of("S0", fromGameDate, "S2", fromGameDate));
    Map<String, Object> a = agents(panel, AiServiceTest.GAME_DATE, EQUITY).agent("TN");
    Map<String, Object> b = agents(rewritten, AiServiceTest.GAME_DATE, EQUITY).agent("TN");
    assertThat(b.get("yearToDate")).isEqualTo(a.get("yearToDate"));
    assertThat(b.get("decisions")).isEqualTo(a.get("decisions"));
    assertThat(b.get("pastYears")).isEqualTo(a.get("pastYears"));
    // the year runs from its first session to the last close before the game session
    @SuppressWarnings("unchecked")
    Map<String, Object> ytd = (Map<String, Object>) a.get("yearToDate");
    assertThat(LocalDate.parse((String) ytd.get("from"))).isEqualTo(LocalDate.of(2020, 1, 1));
    assertThat(LocalDate.parse((String) ytd.get("to"))).isBefore(AiServiceTest.GAME_DATE);
  }

  @Test
  void everyOrderPaysAPlayersPriceAndCosts() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    // a market cheap enough for the agent to trade on a random walk: 1 bp, almost no impact
    FeeSchedule cheap = new FeeSchedule(1, 0, 0, 0);
    AgentSimulator.Exchange ex = exchange(panel, cheap, Map.of(), 1e-6);
    AgentService service = new AgentService(AiServiceTest.service(panel, AiServiceTest.GAME_DATE), m -> ex);
    AgentSimulator sim = new AgentSimulator(panel, ex);
    int from = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(2019, 1, 1));
    int to = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(2020, 1, 1)) - 1;
    for (AgentSimulator.Strategy s : List.of(service.new Agent(AiMarket.TN, panel, ex), sim.buyAndHold(),
        sim.movingAverage())) {
      AgentSimulator.Book book = sim.run(s, from, to, AgentService.CAPITAL);
      assertThat(book.trades).as(s.id()).isNotEmpty();
      double cash = AgentService.CAPITAL;
      for (AgentSimulator.Trade t : book.trades) {
        MarketQuote q = ex.open(t.symbol(), t.date());
        double value = t.price() * t.quantity();
        assertThat(t.fees()).isEqualTo(cheap.fee(t.side(), value));
        // the clearing price moves against the order (κ√Q), never in its favour
        if (t.side() == OrderSide.BUY) assertThat(t.price()).isGreaterThanOrEqualTo(q.last());
        else assertThat(t.price()).isLessThanOrEqualTo(q.last());
        cash += t.side() == OrderSide.BUY ? -value - t.fees() : value - t.fees();
        assertThat(cash).as("cash never negative").isGreaterThanOrEqualTo(-1e-6);
      }
      assertThat(book.cash).isCloseTo(cash, within(1e-6));
      assertThat(book.fees).isCloseTo(book.trades.stream().mapToDouble(AgentSimulator.Trade::fees).sum(),
          within(1e-6));
    }
  }

  @Test
  void theAgentBuysOnlyWhatPaysTheRoundTripAndHoldsFiveLinesAtMost() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    AgentSimulator.Exchange ex = exchange(panel, EQUITY, Map.of());
    AgentService service = new AgentService(AiServiceTest.service(panel, AiServiceTest.GAME_DATE), m -> ex);
    AgentService.Agent agent = service.new Agent(AiMarket.TN, panel, ex);
    int from = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(2019, 1, 1));
    new AgentSimulator(panel, ex).run(agent, from, from + 200, AgentService.CAPITAL);
    assertThat(agent.decisions).isNotEmpty();
    for (List<AgentService.Decision> day : agent.decisions.values()) {
      assertThat(day.stream().filter(d -> d.action().equals("ACHETER") || d.action().equals("CONSERVER")).count())
          .isLessThanOrEqualTo(AgentService.MAX_LINES);
      for (AgentService.Decision d : day) {
        if (d.action().equals("ACHETER")) {
          // at least the two commissions, plus the impact
          assertThat(d.threshold()).isGreaterThan(2 * EQUITY.feeBps() / 10_000);
          assertThat(d.expected()).isGreaterThan(d.threshold());
        }
        if (d.action().equals("VENDRE")) assertThat(d.expected()).isLessThanOrEqualTo(0);
        assertThat(d.reason()).isNotBlank();
      }
    }
  }

  @Test
  void whenTheCostsExceedEveryExpectedGainTheAgentStaysInCash() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    FeeSchedule dear = new FeeSchedule(500, EQUITY.minFee(), 0, 0);
    Map<String, Object> body = agents(panel, AiServiceTest.GAME_DATE, dear).agent("TN");
    Map<String, Object> agent = strategies(body).getFirst();
    assertThat(agent.get("id")).isEqualTo("agent");
    assertThat(agent.get("trades")).isEqualTo(0);
    assertThat(agent.get("totalReturn")).isEqualTo(0.0);
    @SuppressWarnings("unchecked")
    var decisions = (List<Map<String, Object>>) body.get("decisions");
    assertThat(decisions).allMatch(d -> d.get("action").equals("ATTENDRE"));
    // the references pay the same dear costs and still trade
    assertThat(((Number) strategies(body).get(1).get("trades")).intValue()).isPositive();
  }

  @Test
  void buyAndHoldBuysTheUniverseOnceAndADividendIsPaidNetOfWithholding() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    int from = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(2019, 1, 1));
    LocalDate exDate = panel.calendar().get(from + 10);
    AgentSimulator.Exchange ex = exchange(panel, EQUITY, Map.of("S1", Map.of(exDate, 500.0)));
    AgentSimulator sim = new AgentSimulator(panel, ex);
    AgentSimulator.Book book = sim.run(sim.buyAndHold(), from, from + 20, AgentService.CAPITAL);
    assertThat(book.trades).hasSize(6).allMatch(t -> t.side() == OrderSide.BUY && t.date().equals(
        panel.calendar().get(from)));
    long held = book.positions.get("S1");
    assertThat(book.dividends).isCloseTo(500.0 * held * 0.9, within(1e-6));
    // each line about a sixth of the capital
    for (AgentSimulator.Trade t : book.trades) {
      assertThat(t.price() * t.quantity()).isBetween(AgentService.CAPITAL / 6 * 0.95, AgentService.CAPITAL / 6);
    }
  }

  @Test
  void theMovingAverageRuleHoldsAShareOnlyAboveItsFiftySessionAverage() {
    AiPanel panel = AiServiceTest.panel(7, Map.of());
    AgentSimulator sim = new AgentSimulator(panel, exchange(panel, EQUITY, Map.of()));
    AgentSimulator.Strategy rule = sim.movingAverage();
    int t = 400;
    Set<String> hold = rule.hold(t, Set.of(), new AgentSimulator.Book(AgentService.CAPITAL));
    for (AiPanel.Series s : panel.series()) {
      double sum = 0;
      for (int k = 0; k < AgentSimulator.MOVING_AVERAGE; k++) sum += Math.exp(s.logClose()[t - k]);
      boolean above = Math.exp(s.logClose()[t]) > sum / AgentSimulator.MOVING_AVERAGE;
      assertThat(hold.contains(s.symbol())).as(s.symbol()).isEqualTo(above);
    }
  }

  @Test
  void performanceReadsTheDailyValues() {
    AgentSimulator.Book book = new AgentSimulator.Book(100);
    double[] values = {110, 99, 121};
    for (int i = 0; i < values.length; i++) {
      book.dates.add(LocalDate.of(2020, 1, 2 + i));
      book.equity.add(values[i]);
    }
    Map<String, Object> m = AgentSimulator.performance(book, 100);
    assertThat(m.get("totalReturn")).isEqualTo(0.21);
    assertThat(m.get("maxDrawdown")).isEqualTo(-0.1);
    assertThat(m.get("sessions")).isEqualTo(3);
  }
}
