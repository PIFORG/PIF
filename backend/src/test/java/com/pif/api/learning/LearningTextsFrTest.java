package com.pif.api.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.learning.engine.Assessments;
import com.pif.api.learning.engine.Command;
import com.pif.api.learning.engine.Mentor;
import com.pif.api.learning.engine.MissionCatalog;
import com.pif.api.learning.engine.Simulator;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Every text a learner reads while playing a mission is French, with French numbers. */
class LearningTextsFrTest {

  private static final Pattern FOREIGN = Pattern.compile(
      "\\b(drawdown|spreads?|stress[ -]tests?|debrief|overtrading|the|your|with|order|orders|sell|buy)\\b",
      Pattern.CASE_INSENSITIVE);
  /** "1.5 %" or "1,250.00" in a sentence. */
  private static final Pattern ENGLISH_NUMBER = Pattern.compile("\\d\\.\\d|\\d,\\d{3}\\.");
  /** Fields that are codes for the screens, not sentences. */
  private static final Set<String> CODES = Set.of("id", "slug", "type", "kind", "status", "symbol", "sector", "side",
      "rationale", "rationales", "sentiment", "level", "competency", "competencies", "availability", "mentorModes",
      "allowedOrderTypes", "stepLabel", "scenarioId", "relatedStorySlug", "key", "engine", "source", "version", "mode");

  @Test
  void writesFrenchNumbers() {
    assertEquals("12,50", LearningFr.fixed(12.5, 2));
    assertEquals("\u22123,2", LearningFr.fixed(-3.2, 1));
    assertEquals("0,0", LearningFr.fixed(-0.01, 1));
    assertEquals("10\u00a0000", LearningFr.plain(10_000));
    assertEquals("0,125", LearningFr.plain(0.125));
    assertEquals("—", LearningFr.fixed(Double.NaN, 1));
  }

  @Test
  void speaksFrenchFromTheBriefingToTheScoreInEveryMission() {
    List<String> wrong = new ArrayList<>();
    for (var mission : MissionCatalog.MISSIONS) {
      if (mission.scenario() == null || mission.scenario().assets().isEmpty()) continue;
      Set<String> texts = new LinkedHashSet<>();
      collect(LearningViews.missionBriefing(mission), texts);
      var ctx = Simulator.createContext(mission);
      var state = Simulator.initialState(ctx);
      int seq = 1;
      String symbol = mission.scenario().assets().get(0).symbol();
      List<Command> opening = new ArrayList<>();
      opening.add(Command.placeOrder(symbol, "BUY", "MARKET", 5, null, null, "LONG_TERM_VIEW", true, 70.0));
      opening.add(Command.placeOrder(symbol, "BUY", "MARKET", 900_000, null, null, "LONG_TERM_VIEW", true, 70.0));
      opening.add(Command.placeOrder(symbol, "SELL", "STOP", 1, null, 1.0, "LIMIT_DOWNSIDE", true, 70.0));
      for (var s : mission.scenario().stressScenarios()) opening.add(Command.stressTest(s.id()));
      for (Command c : opening) {
        try {
          var r = Simulator.applyCommand(ctx, state, c, seq);
          seq++;
          state = r.state();
          collect(r.message(), texts);
        } catch (Simulator.SimulationError refused) {
          collect(refused.getMessage(), texts);
        }
      }
      for (String mode : List.of("GUIDED", "SOCRATIC", "CRITICAL")) message(Mentor.mentorDuringSession(ctx, state, mode), texts);
      while (state.status.equals("ACTIVE") && !Simulator.isMarketClosed(ctx, state)) {
        var r = Simulator.applyCommand(ctx, state, Command.of("ADVANCE"), seq++);
        state = r.state();
        collect(r.message(), texts);
        collect(LearningViews.sessionState(ctx, state), texts);
      }
      if (state.status.equals("ACTIVE")) state = Simulator.applyCommand(ctx, state, Command.of("FINISH"), seq).state();
      collect(LearningViews.sessionState(ctx, state), texts);
      var assessment = Assessments.assessSession(ctx, state);
      collect(assessment.strengths(), texts);
      collect(assessment.improvements(), texts);
      assessment.components().forEach(c -> c.evidence().forEach(e -> {
        collect(e.label(), texts);
        collect(e.detail(), texts);
      }));
      message(Mentor.mentorDebrief(ctx, state, assessment), texts);

      assertTrue(texts.size() > 20, mission.slug());
      for (String text : texts) {
        // The one English word a mission teaches, given next to its French name.
        String read = text.replace("(spread)", "");
        if (FOREIGN.matcher(read).find() || ENGLISH_NUMBER.matcher(text).find()) wrong.add(mission.slug() + " : " + text);
      }
    }
    assertEquals(List.of(), wrong);
  }

  private static void message(Mentor.MentorMessage m, Set<String> texts) {
    collect(m.topic(), texts);
    collect(m.message(), texts);
    collect(m.questions(), texts);
    collect(m.evidence(), texts);
  }

  private static void collect(Object value, Set<String> texts) {
    if (value instanceof String s) texts.add(s);
    else if (value instanceof List<?> list) list.forEach(v -> collect(v, texts));
    else if (value instanceof Map<?, ?> map) {
      map.forEach((k, v) -> {
        if (!CODES.contains(String.valueOf(k))) collect(v, texts);
      });
    }
  }
}
