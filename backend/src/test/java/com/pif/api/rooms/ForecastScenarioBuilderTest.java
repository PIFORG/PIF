package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.learning.engine.Mastery;
import com.pif.api.market.BvmtReplay;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ForecastScenarioBuilderTest {

  private static final UUID USER = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final long DAY_MS = RoomShock.Footprints.DAY_MS;

  private static Map<String, Object> build(String salt) {
    return ForecastScenarioBuilder.build(USER, List.of(), salt, new ForecastModelPort.Noop());
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> script(Map<String, Object> scenario) {
    return (Map<String, Object>) scenario.get("script");
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> events(Map<String, Object> scenario) {
    return (List<Map<String, Object>>) scenario.get("events");
  }

  /** One scenario of each kind, found by trying salts. */
  private static Map<String, Map<String, Object>> oneOfEach() {
    Map<String, Map<String, Object>> byKind = new HashMap<>();
    for (int i = 0; i < 500 && byKind.size() < ForecastScenarioBuilder.ARCHETYPES.size(); i++) {
      Map<String, Object> s = build("salt-" + i);
      byKind.putIfAbsent(String.valueOf(s.get("archetype")), s);
    }
    return byKind;
  }

  @Test
  void sameSaltIsReproducibleAndDifferentSaltDiverges() {
    List<Mastery.CompetencyMastery> mastery = List.of(
        new Mastery.CompetencyMastery("RISK_MANAGEMENT", 40.0, 40.0, null, 2, "DEVELOPING", 3, null),
        new Mastery.CompetencyMastery("TRADING_EXECUTION", 70.0, 70.0, null, 2, "DEVELOPING", 3, null));
    Map<String, Object> a = ForecastScenarioBuilder.build(USER, mastery, "abc123", new ForecastModelPort.Noop());
    Map<String, Object> b = ForecastScenarioBuilder.build(USER, mastery, "abc123", new ForecastModelPort.Noop());
    Map<String, Object> c = ForecastScenarioBuilder.build(USER, mastery, "xyz999", new ForecastModelPort.Noop());
    assertThat(a).isEqualTo(b);
    assertThat(a.get("sessionSalt")).isEqualTo("abc123");
    assertThat(a.get("engine")).isEqualTo("BVMT_REPLAY_V2");
    assertThat(a.get("targetCompetency")).isEqualTo("RISK_MANAGEMENT");
    @SuppressWarnings("unchecked")
    Map<String, Object> antiA = (Map<String, Object>) a.get("antiAdaptation");
    @SuppressWarnings("unchecked")
    Map<String, Object> antiC = (Map<String, Object>) c.get("antiAdaptation");
    assertThat(antiA.get("variant")).isNotEqualTo(antiC.get("variant"));
  }

  @Test
  void theScenarioFollowsTheWeaknessAtTheDesignedRate() {
    // weakest: risk management, whose scenario is the correlated crash
    int follows = 0;
    int n = 4_000;
    for (int i = 0; i < n; i++) {
      if ("CORRELATED_CRASH".equals(build("rate-" + i).get("archetype"))) follows++;
    }
    assertThat(follows / (double) n).isCloseTo(ForecastScenarioBuilder.FOLLOW_WEAKNESS, within(0.03));
  }

  @Test
  void everyPhenomenonIsDrawnFromItsMeasuredLaw() {
    Map<String, Map<String, Object>> byKind = oneOfEach();
    assertThat(byKind.keySet()).containsExactlyInAnyOrderElementsOf(ForecastScenarioBuilder.ARCHETYPES);
    double limit = BvmtReplay.PROFILE.staticContinuous();

    Map<String, Object> crash = byKind.get("CORRELATED_CRASH");
    double fall = ((Number) script(crash).get("fallPct")).doubleValue() / 100;
    assertThat(Arrays.stream(ForecastScenarioBuilder.MARKET_FALLS).anyMatch(f -> Math.abs(f - fall) < 1e-3)).isTrue();
    int session = ((Number) script(crash).get("session")).intValue();
    assertThat(session).isBetween(ForecastScenarioBuilder.FIRST_TRIGGER_SESSION,
        ForecastScenarioBuilder.LAST_TRIGGER_SESSION);
    assertThat(crash.get("horizonDays")).isEqualTo(session - 1 + AfterShock.marketSessions(fall, limit));

    Map<String, Object> trap = byKind.get("MEAN_REVERSION_TRAP");
    double jump = -Math.log1p(((Number) script(trap).get("impact")).doubleValue());
    assertThat(jump).isBetween(RoomShock.ABS_QUANTILES[0], RoomShock.ABS_QUANTILES[RoomShock.ABS_QUANTILES.length - 1]);
    assertThat(script(trap).get("templateId")).isEqualTo("news-warning");

    Map<String, Object> news = byKind.get("NEWS_WHIPSAW");
    assertThat(RoomShock.template(String.valueOf(script(news).get("templateId"))).type()).isEqualTo("FAKE_NEWS");
    int trigger = ((Number) script(news).get("session")).intValue();
    assertThat(events(news)).anySatisfy(e -> {
      assertThat(e.get("type")).isEqualTo("DENIAL");
      assertThat(e.get("day")).isEqualTo(trigger + ForecastScenarioBuilder.DENIAL_SESSIONS);
    });

    Map<String, Object> mandate = byKind.get("ILLIQUID_EXECUTION");
    assertThat(script(mandate).get("kind")).isEqualTo("MANDATE");
    assertThat(mandate.get("horizonDays")).isEqualTo(ForecastScenarioBuilder.MANDATE_SESSIONS);

    Map<String, Object> quiet = byKind.get("QUIET_GRIND");
    assertThat(quiet.get("calm")).isEqualTo(true);
    assertThat(script(quiet).get("kind")).isEqualTo("NONE");
    assertThat(quiet.get("horizonDays")).isEqualTo(ForecastScenarioBuilder.QUIET_SESSIONS);
  }

  @Test
  void theScenarioIsDatedOnTheRoomClock() {
    Map<String, Object> crash = oneOfEach().get("CORRELATED_CRASH");
    Instant anchor = Instant.parse("2026-03-10T00:00:00Z");
    Map<String, Object> dated = ForecastScenarioBuilder.anchored(crash, anchor);
    int session = ((Number) script(crash).get("session")).intValue();
    double fraction = ((Number) script(crash).get("fraction")).doubleValue();
    Instant trigger = Instant.parse(String.valueOf(script(dated).get("at")));
    assertThat(trigger).isEqualTo(anchor.plusMillis((session - 1L) * DAY_MS + Math.round(fraction * DAY_MS)));
    assertThat(ForecastScenarioBuilder.sessionOf(anchor, trigger)).isEqualTo(session);
    // the room's clock can be moved forward (a new anchor): the scenario keeps its own first session
    assertThat(ForecastScenarioBuilder.startOf(dated, trigger)).isEqualTo(anchor);
    assertThat(events(dated)).anySatisfy(e -> {
      assertThat(e.get("type")).isEqualTo("SHOCK");
      assertThat(e.get("at")).isEqualTo(trigger.toString());
    });
  }

  @Test
  void visibleHidesWhatHasNotHappenedYet() {
    Map<String, Object> crash = oneOfEach().get("CORRELATED_CRASH");
    Instant anchor = Instant.parse("2026-03-10T00:00:00Z");
    Map<String, Object> dated = ForecastScenarioBuilder.anchored(crash, anchor);
    Instant trigger = Instant.parse(String.valueOf(script(dated).get("at")));
    int session = ForecastScenarioBuilder.sessionOf(anchor, trigger);

    Map<String, Object> before = ForecastScenarioBuilder.visible(dated, session, trigger.minusMillis(1), false);
    assertThat(before.get("archetype")).isNull();
    assertThat(before.get("script")).isNull();
    assertThat(before.get("debriefRubricFr")).isNull();
    assertThat(events(before)).noneMatch(e -> "SHOCK".equals(e.get("type")));

    Map<String, Object> after = ForecastScenarioBuilder.visible(dated, session, trigger, false);
    assertThat(events(after)).anyMatch(e -> "SHOCK".equals(e.get("type")));

    int horizon = ((Number) crash.get("horizonDays")).intValue();
    Map<String, Object> done = ForecastScenarioBuilder.visible(dated, horizon, null, true);
    assertThat(done.get("archetype")).isEqualTo("CORRELATED_CRASH");
    assertThat(events(done)).hasSize(events(dated).size());
  }

  @Test
  void theHamiltonRegimeOfEachSessionIsRead() {
    // measured: mid-2022 is calm, the end of July 2026 turbulent (the fall of the index, −11.8 % from 17/07)
    assertThat(RoomClock.calm(LocalDate.parse("2022-06-01"))).isTrue();
    assertThat(RoomClock.calm(LocalDate.parse("2026-07-28"))).isFalse();
  }
}
