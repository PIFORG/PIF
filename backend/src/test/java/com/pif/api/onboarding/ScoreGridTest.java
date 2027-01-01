package com.pif.api.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ScoreGridTest {

  private static Map<String, Double> all(double f) {
    return Map.of(ScoreGrid.KNOWLEDGE, f, ScoreGrid.INSTRUMENTS, f, ScoreGrid.RISK, f, ScoreGrid.DECISIONS, f);
  }

  @Test
  void levelBoundariesFollowTheGrid() {
    ScoreGrid g = ScoreGrid.DEFAULT;
    assertThat(g.apply(all(0)).level()).isEqualTo("BEGINNER");
    assertThat(g.apply(all(0.39)).level()).isEqualTo("BEGINNER");
    assertThat(g.apply(all(0.40)).level()).isEqualTo("INTERMEDIATE");
    assertThat(g.apply(all(0.74)).level()).isEqualTo("INTERMEDIATE");
    assertThat(g.apply(all(0.75)).level()).isEqualTo("ADVANCED");
    assertThat(g.apply(all(1)).score()).isEqualTo(100);
  }

  @Test
  void weightsAre25_25_30_20() {
    var o = ScoreGrid.DEFAULT.apply(Map.of(ScoreGrid.KNOWLEDGE, 1.0, ScoreGrid.INSTRUMENTS, 0.0,
        ScoreGrid.RISK, 0.0, ScoreGrid.DECISIONS, 0.0));
    assertThat(o.score()).isEqualTo(25);
    o = ScoreGrid.DEFAULT.apply(Map.of(ScoreGrid.KNOWLEDGE, 0.0, ScoreGrid.INSTRUMENTS, 0.0,
        ScoreGrid.RISK, 1.0, ScoreGrid.DECISIONS, 0.0));
    assertThat(o.score()).isEqualTo(30);
  }

  @Test
  void advancedNeedsAtLeast60InRisk() {
    var capped = ScoreGrid.DEFAULT.apply(Map.of(ScoreGrid.KNOWLEDGE, 1.0, ScoreGrid.INSTRUMENTS, 1.0,
        ScoreGrid.RISK, 0.55, ScoreGrid.DECISIONS, 1.0));
    assertThat(capped.score()).isEqualTo(87);
    assertThat(capped.level()).isEqualTo("INTERMEDIATE");
    assertThat(capped.riskCapped()).isTrue();

    var advanced = ScoreGrid.DEFAULT.apply(Map.of(ScoreGrid.KNOWLEDGE, 1.0, ScoreGrid.INSTRUMENTS, 1.0,
        ScoreGrid.RISK, 0.60, ScoreGrid.DECISIONS, 1.0));
    assertThat(advanced.level()).isEqualTo("ADVANCED");
    assertThat(advanced.riskCapped()).isFalse();
  }

  @Test
  void gridIsConfigurableAndChecked() {
    assertThat(OnboardingService.parseGrid("25,25,30,20,40,75,60")).isEqualTo(ScoreGrid.DEFAULT);
    assertThatThrownBy(() -> OnboardingService.parseGrid("25,25,30,25,40,75,60"))
        .hasMessageContaining("somme des poids");
    assertThatThrownBy(() -> ScoreGrid.DEFAULT.apply(Map.of(ScoreGrid.KNOWLEDGE, 1.0)))
        .hasMessageContaining("absente");
  }
}
