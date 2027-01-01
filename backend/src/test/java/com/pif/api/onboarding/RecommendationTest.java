package com.pif.api.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RecommendationTest {

  private static ScoreGrid.Outcome outcome(String level, int k, int i, int r, int d, boolean capped) {
    Map<String, Integer> c = new LinkedHashMap<>();
    c.put(ScoreGrid.KNOWLEDGE, k);
    c.put(ScoreGrid.INSTRUMENTS, i);
    c.put(ScoreGrid.RISK, r);
    c.put(ScoreGrid.DECISIONS, d);
    return new ScoreGrid.Outcome(0, c, level, capped);
  }

  @Test
  void firstMissionTargetsTheWeakestComponentAtTheLevel() {
    assertThat(Recommendation.missionFor("BEGINNER", ScoreGrid.RISK)).isEqualTo("protect-your-capital");
    assertThat(Recommendation.missionFor("INTERMEDIATE", ScoreGrid.INSTRUMENTS)).isEqualTo("diversification-challenge");
    assertThat(Recommendation.missionFor("ADVANCED", ScoreGrid.DECISIONS)).isEqualTo("overconfident-trader");
    // Égalité : la gestion des risques passe d'abord.
    assertThat(Recommendation.weakest(outcome("BEGINNER", 30, 30, 30, 30, false).components()))
        .isEqualTo(ScoreGrid.RISK);
  }

  @Test
  void strengthsAndPointsToImprove() {
    var rec = Recommendation.build(outcome("INTERMEDIATE", 80, 72, 50, 65, false));
    assertThat(rec.get("strengths")).isEqualTo(List.of("Connaissances financières", "Analyse des instruments"));
    assertThat(rec.get("improve")).isEqualTo(List.of("Gestion des risques"));
    assertThat((String) rec.get("message")).contains("gestion des risques");
    assertThat(((Map<?, ?>) rec.get("mission")).get("link")).isEqualTo("/learn/missions/market-shock");
    assertThat(((Map<?, ?>) rec.get("simulator")).get("link")).isEqualTo("/trading");
  }

  @Test
  void cappedResultSaysWhy() {
    var rec = Recommendation.build(outcome("INTERMEDIATE", 100, 100, 55, 100, true));
    assertThat((String) rec.get("message")).contains("sous 60/100");
  }

  @Test
  void everyRecommendedMissionIsPlayable() {
    var playable = com.pif.api.learning.engine.MissionCatalog.MISSIONS.stream()
        .filter(m -> m.availability().equals("IMPLEMENTED")).map(m -> m.slug()).toList();
    for (String level : List.of("BEGINNER", "INTERMEDIATE", "ADVANCED")) {
      for (String c : ScoreGrid.COMPONENTS) assertThat(playable).contains(Recommendation.missionFor(level, c));
    }
  }
}
