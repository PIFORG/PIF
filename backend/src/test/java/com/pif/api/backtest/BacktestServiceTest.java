package com.pif.api.backtest;

import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.SessionBar;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketDataWarehouseRepository.EodBar;
import com.pif.api.market.MarketDataWarehouseRepository.EodInstrument;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.market.UsReplay;
import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.web.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The service on small replays: test prices, not market data. */
class BacktestServiceTest {

  private static final int SESSIONS = 80;
  private static final int PLAYING = 60;

  private static List<LocalDate> calendar(LocalDate from) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; out.size() < SESSIONS; d = d.plusDays(1)) if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    return out;
  }

  private static final List<LocalDate> TUNIS = calendar(LocalDate.of(2022, 1, 3));
  private static final List<LocalDate> NEW_YORK = calendar(LocalDate.of(2020, 3, 2));

  private static InstrumentRow row(String symbol, String assetClass, String currency) {
    return new InstrumentRow(UUID.randomUUID(), symbol, symbol, assetClass, "Santé", currency, "ACTIVE", 3, 0, 1, "SRC",
        symbol, false, "{}");
  }

  private static BacktestService service() {
    List<SessionBar> thin = new ArrayList<>();
    for (int t = 0; t < SESSIONS; t++) thin.add(new SessionBar(TUNIS.get(t), 10_050, 9_950, 10_000 + 10 * (t % 3), 9_000));
    List<EodBar> bars = new ArrayList<>();
    for (int t = 0; t < SESSIONS; t++) {
      LocalDate d = NEW_YORK.get(t);
      bars.add(new EodBar(UsReplay.MARKET, d, 500_000, 501_000, 499_000, 500_000, 50_000_000, 0));
      // a 4-for-1 split on session 40: the stored price falls from 400 $ to 100 $
      long p = t < 40 ? 400_000 : 100_000;
      bars.add(new EodBar("ACME", d, p, p + 1_000, p - 1_000, p, 5_000_000, 0));
    }
    UsReplay us = UsReplay.of(bars, List.of(new EodInstrument(UsReplay.MARKET, "SPY", "ETF", "{\"market\":\"US\"}"),
        new EodInstrument("ACME", "Acme", "EQUITY", "{\"market\":\"US\",\"group\":\"DJIA\",\"corporateActions\":[{\"date\":\""
            + NEW_YORK.get(40) + "\",\"factor\":0.25}]}")));
    PriceFeed feed = new PriceFeed(new SimulatedMarketProvider(), BvmtReplay.of(TUNIS, Map.of("THIN", thin)),
        EuronextReplay.of(List.of(), List.of()), us);
    Map<String, InstrumentRow> rows = new HashMap<>();
    rows.put("THIN", row("THIN", "EQUITY", "TND"));
    rows.put("ACME", row("ACME", "EQUITY", "USD"));
    rows.put("SPY", row("SPY", "FUND", "USD"));
    rows.put("BOND", row("BOND", "BOND", "TND"));
    TradingRepository trading = mock(TradingRepository.class);
    when(trading.instrumentBySymbol(anyString())).thenAnswer(i -> Optional.ofNullable(rows.get(i.<String>getArgument(0))));
    return new BacktestService(trading, feed,
        Clock.fixed(SIMULATION_EPOCH.plusSeconds(PLAYING * 86_400L + 3_600), ZoneOffset.UTC));
  }

  private static Map<String, Object> run(String strategy, Map<String, Object> params, String... symbols) {
    return service().run(BacktestDtos.run(new HashMap<>(Map.of("strategy", strategy, "symbols", List.of(symbols),
        "start", "2018-01-01T00:00:00.000Z", "end", "2026-12-28T00:00:00.000Z", "params", params,
        "initialCash", 100_000))));
  }

  @Test
  void theTestStopsTheDayBeforeTheSessionBeingReplayed() {
    Map<String, Object> r = run("BUY_AND_HOLD", Map.of(), "THIN");
    assertThat(r.get("start")).isEqualTo(TUNIS.get(21).toString());
    assertThat(r.get("end")).isEqualTo(TUNIS.get(PLAYING - 1).toString());
    assertThat(r.get("currency")).isEqualTo("TND");
    assertThat(r.get("reference")).isNull();
    assertThat(service().periods()).extracting(p -> p.get("market") + " " + p.get("to"))
        .containsExactly("TN " + TUNIS.get(PLAYING - 1), "US " + NEW_YORK.get(PLAYING - 1));
  }

  @Test
  @SuppressWarnings("unchecked")
  void aSplitIsNotALoss() {
    Map<String, Object> r = run("BUY_AND_HOLD", Map.of(), "ACME");
    Map<String, Object> metrics = (Map<String, Object>) r.get("metrics");
    // only the fees and the impact are lost, not three quarters of the money
    assertThat((double) metrics.get("totalReturn")).isBetween(-0.01, 0.0);
    assertThat((double) ((List<Map<String, Object>>) r.get("trades")).get(0).get("price")).isCloseTo(100, within(1.0));
  }

  @Test
  @SuppressWarnings("unchecked")
  void theReferencePaysTheSameCostsOnTheSameSessions() {
    Map<String, Object> hold = run("BUY_AND_HOLD", Map.of(), "ACME", "SPY");
    Map<String, Object> periodic = run("PERIODIC_REBALANCE", Map.of("rebalanceEvery", 5), "ACME", "SPY");
    assertThat(periodic.get("reference")).isEqualTo(hold.get("metrics"));
    assertThat(((List<Map<String, Object>>) periodic.get("curve")).get(0)).containsEntry("reference", 100_000.0);
  }

  @Test
  void oneMarketAtATimeAndNoBond() {
    assertThatThrownBy(() -> run("BUY_AND_HOLD", Map.of(), "THIN", "ACME")).isInstanceOf(ApiException.class)
        .hasMessageContaining("un seul marché");
    assertThatThrownBy(() -> run("BUY_AND_HOLD", Map.of(), "BOND")).hasMessageContaining("bon du Trésor");
    assertThatThrownBy(() -> run("MA_CROSSOVER", Map.of(), "ACME", "SPY")).hasMessageContaining("un seul titre");
    assertThatThrownBy(() -> run("PERIODIC_REBALANCE", Map.of(), "ACME")).hasMessageContaining("deux titres");
  }

  @Test
  void theParametersAreWholeNumbersOfSessions() {
    assertThatThrownBy(() -> run("MA_CROSSOVER", Map.of("shortPeriod", 50, "longPeriod", 20), "ACME"))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> run("PERIODIC_REBALANCE", Map.of("rebalanceEvery", 0), "ACME"))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> run("BUY_AND_HOLD", Map.of("riskFreeAnnual", 1), "ACME")).isInstanceOf(ApiException.class);
  }
}
