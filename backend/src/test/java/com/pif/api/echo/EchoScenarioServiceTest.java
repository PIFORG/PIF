package com.pif.api.echo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the screen receives to let one replay a shock or move the quantity of a sale. */
class EchoScenarioServiceTest {

  private static final UUID PORTFOLIO = UUID.randomUUID();
  private final EchoFinancialTools tools = mock(EchoFinancialTools.class);
  private final EchoScenarioService scenarios = new EchoScenarioService(tools);

  @BeforeEach
  void portfolio() {
    when(tools.portfolio(any(), any())).thenReturn(Map.of("name", "Euros", "baseCurrency", "EUR", "equity", 10_000.0,
        "cash", 4_000.0, "asOf", "2026-12-22T16:30:00Z", "positions", List.of(
            Map.of("symbol", "AIR", "quantity", 25.0, "marketValue", 5_000.0),
            Map.of("symbol", "OR", "quantity", 3.0, "marketValue", 1_000.0))));
  }

  /** The slider multiplies each value by the shock: that is only right if the server's own model is linear. */
  @Test
  void aShockReplayedOnScreenIsWhatTheServerWouldAnswer() {
    EchoAnswer ten = scenarios.shock(null, PORTFOLIO, 10, false);
    EchoAnswer twentyFive = scenarios.shock(null, PORTFOLIO, 25, false);
    assertThat(ten.context).containsEntry("shockPct", -10.0).containsEntry("equity", 10_000.0).containsEntry("currency", "EUR");
    assertThat(ten.answer).contains("9").contains("€").doesNotContain("EUR");
    for (int i = 0; i < 2; i++) {
      double value = (double) row(ten, i).get("value");
      assertThat((double) row(twentyFive, i).get("impact")).isCloseTo(value * -25.0 / 100, within(0.001));
    }
  }

  @Test
  void aSaleGivesTheOrderAndWhatIsHeldAndKeepsItsCurrency() {
    when(tools.preTradeRisk(any(), any(), any())).thenReturn(Map.of("currency", "EUR", "asOf", "2026-12-22T16:30:00Z",
        "current", Map.of("cash", 4_000.0, "equity", 10_000.0, "largestWeight", 0.5, "effectiveHoldings", 3.0),
        "proposed", Map.of("cash", 6_390.0, "equity", 9_990.0, "largestWeight", 0.26, "effectiveHoldings", 2.0),
        "evaluation", Map.of("accepted", true, "estimate", Map.of("notional", 2_400.0, "fee", 10.0))));
    Map<String, Object> state = new HashMap<>();
    EchoAnswer sale = scenarios.sellFraction(null, PORTFOLIO, "AIR", 0.5, state);
    assertThat(sale.context).containsEntry("held", 25.0).containsEntry("currency", "EUR");
    assertThat(EchoRiskAdvisor.castMap(sale.context.get("orderDraft"))).containsEntry("symbol", "AIR")
        .containsEntry("side", "SELL").containsEntry("quantity", 12.0);

    EchoAnswer compared = scenarios.beforeAfter(state);
    assertThat(compared.evidence).anySatisfy(e -> assertThat(e).containsEntry("unit", "EUR"));
    assertThat(compared.evidence).noneSatisfy(e -> assertThat(e).containsEntry("unit", "TND"));
  }

  @Test
  void theSharesCitedByIsinComeWithTheirName() {
    when(tools.instrument("TN0001000108")).thenReturn(Optional.of(Map.of("name", "MONOPRIX")));
    var conversations = new EchoConversationService(null, tools, null, scenarios, null, null);
    var answer = new EchoAnswer("PORTFOLIO_EXPOSURE").text("TN0001000108 pèse 40 %, SPY 10 %.");
    assertThat(conversations.isinNames(answer)).containsExactly(Map.entry("TN0001000108", "MONOPRIX"));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> row(EchoAnswer a, int i) {
    return ((List<Map<String, Object>>) a.scenario.get("rows")).get(i);
  }
}
