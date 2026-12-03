package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.learning.engine.Mastery;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForecastScenarioBuilderTest {

  @Test
  void sameSaltIsReproducibleAndDifferentSaltDiverges() {
    UUID user = UUID.fromString("11111111-1111-1111-1111-111111111111");
    List<Mastery.CompetencyMastery> mastery = List.of(
        new Mastery.CompetencyMastery("RISK_MANAGEMENT", 40.0, 40.0, null, 2, "DEVELOPING", 3, null),
        new Mastery.CompetencyMastery("TRADING_EXECUTION", 70.0, 70.0, null, 2, "DEVELOPING", 3, null));
    Map<String, Object> a = ForecastScenarioBuilder.build(user, mastery, "abc123", new ForecastModelPort.Noop());
    Map<String, Object> b = ForecastScenarioBuilder.build(user, mastery, "abc123", new ForecastModelPort.Noop());
    Map<String, Object> c = ForecastScenarioBuilder.build(user, mastery, "xyz999", new ForecastModelPort.Noop());
    assertThat(a.get("archetype")).isEqualTo(b.get("archetype"));
    assertThat(a.get("sessionSalt")).isEqualTo("abc123");
    assertThat(a.get("engine")).isEqualTo("PROCEDURAL_V1");
    assertThat(a.get("briefingFr")).asString().isNotBlank();
    // Anti-adaptation: different salt changes variant at minimum
    @SuppressWarnings("unchecked")
    Map<String, Object> antiA = (Map<String, Object>) a.get("antiAdaptation");
    @SuppressWarnings("unchecked")
    Map<String, Object> antiC = (Map<String, Object>) c.get("antiAdaptation");
    assertThat(antiA.get("variant")).isNotEqualTo(antiC.get("variant"));
  }

  @Test
  void visibleHidesFutureDaysAndArchetypeUntilUnlock() {
    UUID user = UUID.fromString("22222222-2222-2222-2222-222222222222");
    Map<String, Object> full = ForecastScenarioBuilder.build(user, List.of(), "salt-1", new ForecastModelPort.Noop());
    int horizon = ((Number) full.get("horizonDays")).intValue();
    Map<String, Object> early = ForecastScenarioBuilder.visible(full, 1, false);
    assertThat(early.get("archetype")).isNull();
    assertThat(early.get("archetypeLabel")).isNull();
    assertThat(early.get("revealedDay")).isEqualTo(1);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> shown = (List<Map<String, Object>>) early.get("events");
    assertThat(shown).allMatch(e -> ((Number) e.get("day")).intValue() <= 1);
    Map<String, Object> done = ForecastScenarioBuilder.visible(full, horizon, true);
    assertThat(done.get("archetype")).isEqualTo(full.get("archetype"));
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> all = (List<Map<String, Object>>) done.get("events");
    assertThat(all).hasSize(((List<?>) full.get("events")).size());
  }
}
