package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ArenaPerturbationAgentTest {

  @Test
  void pickIsDeterministicForSaltAndTick() {
    Map<String, Object> a = ArenaPerturbationAgent.pick("salt-a", 3);
    Map<String, Object> b = ArenaPerturbationAgent.pick("salt-a", 3);
    assertThat(a.get("templateId")).isEqualTo(b.get("templateId"));
    assertThat(a.get("fiction")).isEqualTo(true);
    assertThat(a.get("disclaimer")).asString().contains("Fiction");
  }

  @Test
  void differentTicksCanDiverge() {
    Map<String, Object> a = ArenaPerturbationAgent.pick("salt-a", 1);
    Map<String, Object> b = ArenaPerturbationAgent.pick("salt-a", 2);
    // Not required to differ every time, but payload always carries tick
    assertThat(a.get("tickIndex")).isEqualTo(1);
    assertThat(b.get("tickIndex")).isEqualTo(2);
  }

  @Test
  void shockMovesNamedFictionalSymbolsAndTimingVaries() {
    Map<String, Object> gap = new java.util.LinkedHashMap<>();
    gap.put("moves", java.util.List.of(
        Map.of("symbol", "CTB", "shockPct", -4.0),
        Map.of("symbol", "TEK", "shockPct", -4.0)));
    Map<String, Object> state = ArenaBook.advance(null, gap, 50_000L);
    assertThat(ArenaBook.factor(state, "CTB")).isEqualTo(0.96);
    assertThat(ArenaBook.factor(state, "TEK")).isEqualTo(0.96);
    assertThat(ArenaBook.factor(state, "OLV")).isEqualTo(1);
    assertThat(ArenaBook.nextPulseAt(state)).isEqualTo(50_000L);
    int delay = ArenaPerturbationAgent.nextDelaySeconds("book-salt", 4);
    assertThat(delay).isBetween(12, 40);
    assertThat(ArenaPerturbationAgent.templateCatalog().size()).isGreaterThanOrEqualTo(30);
    Map<String, Object> picked = ArenaPerturbationAgent.pick("book-salt", 7);
    assertThat(picked.get("fiction")).isEqualTo(true);
  }
}
