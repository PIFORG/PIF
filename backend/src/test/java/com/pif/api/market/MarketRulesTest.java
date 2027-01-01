package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The compared rules read the figures the simulator applies, and say what it leaves out. */
class MarketRulesTest {

  private static final MarketRules.Panel PANEL = MarketRules.panel(
      List.of(LocalDate.of(2022, 1, 3), LocalDate.of(2026, 12, 22)),
      List.of(LocalDate.of(2024, 12, 24), LocalDate.of(2026, 12, 22)),
      List.of(LocalDate.of(2018, 1, 2), LocalDate.of(2026, 12, 22)));

  private static MarketRules.Row row(String id) {
    return PANEL.rows().stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
  }

  @Test
  void percentagesAreWrittenTheFrenchWay() {
    assertThat(MarketRules.pct(0.045)).isEqualTo("4,5 %");
    assertThat(MarketRules.pct(0.06)).isEqualTo("6 %");
    assertThat(MarketRules.pct(0.0025)).isEqualTo("0,25 %");
    assertThat(MarketRules.pct(0.314)).isEqualTo("31,4 %");
  }

  @Test
  void theFiguresComeFromTheMarketProfiles() {
    assertThat(row("static").tn().rule()).contains("±6 % en continu", "±4,5 % au fixing", "±3 % hors cote");
    assertThat(row("static").fr().rule()).contains("±8 % pour le CAC 40", "±10 % pour les autres");
    assertThat(row("dynamic").fr().rule()).contains("±3 %", "±6 % aux fixings");
    assertThat(row("breach").tn().rule()).contains("10 min");
    assertThat(row("breach").fr().rule()).contains("3 min");
    assertThat(row("tick").tn().rule()).startsWith("0,010 DT");
    assertThat(row("tax").fr().rule()).contains("0,4 %", "0,3 %", "01/04/2025");
    assertThat(row("brokerage").tn().rule()).contains("0,25 %");
    assertThat(PANEL.markets().get(1).data()).contains("2 séances", "24/12/2024", "22/12/2026");
  }

  @Test
  void everyRuleHasASource() {
    assertThat(PANEL.rows()).allSatisfy(r -> {
      assertThat(List.of(r.tn(), r.fr(), r.us())).allSatisfy(c -> {
        assertThat(c.rule()).isNotBlank();
        assertThat(c.source()).isNotBlank();
      });
    });
    assertThat(row("halt").tn().status()).isEqualTo(MarketRules.Status.ROOMS);
    assertThat(row("settlement").fr().status()).isEqualTo(MarketRules.Status.NOT_APPLIED);
    assertThat(row("halt").us().rule()).contains("−7 %", "−13 %", "−20 %");
    assertThat(row("halt").us().status()).isEqualTo(MarketRules.Status.APPLIED);
    assertThat(row("static").us().game()).contains("±5 %", "±10 %");
    assertThat(row("tax").us().rule()).contains("20,60 $", "04/04/2026");
    assertThat(row("settlement").us().status()).isEqualTo(MarketRules.Status.NOT_APPLIED);
    assertThat(PANEL.markets().get(2).data()).contains("02/01/2018", "22/12/2026");
  }
}
