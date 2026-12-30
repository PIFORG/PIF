package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RiskAdjustedTest {

  @Test
  void theSharpeRatioIsTheMeanOverTheStandardDeviationAnnualised() {
    double[] r = {0.01, -0.005, 0.02, 0.0, 0.005};
    // mean 0.006, sample sd √(0.000370/4) = 0.0096177; SR = 0.006 / 0.0096177 · √252 = 9.903
    RiskAdjusted.Score s = RiskAdjusted.of(r, Map.of("A", 1.0));
    assertThat(s.sharpe()).isCloseTo(9.90, within(0.01));
    assertThat(s.volatilityPct()).isCloseTo(0.0096177 * Math.sqrt(252) * 100, within(0.01));
    // compounded: 1.01 · 0.995 · 1.02 · 1 · 1.005 − 1 = 3.02 %
    assertThat(s.returnPct()).isCloseTo(3.02, within(0.01));
    // Lo (2002): √((1 + SR²/2) / T) per session, annualised
    double perSession = 0.006 / 0.0096177;
    assertThat(s.sharpeStandardError())
        .isCloseTo(Math.sqrt((1 + perSession * perSession / 2) / 5) * Math.sqrt(252), within(0.01));
    assertThat(s.ranked()).isTrue();
  }

  @Test
  void leverageDoesNotChangeTheSharpeRatio() {
    double[] r = {0.01, -0.005, 0.02, 0.0, 0.005, -0.01};
    double[] doubled = new double[r.length];
    for (int i = 0; i < r.length; i++) doubled[i] = 2 * r[i];
    RiskAdjusted.Score one = RiskAdjusted.of(r, Map.of());
    RiskAdjusted.Score two = RiskAdjusted.of(doubled, Map.of());
    // twice the bet: twice the return and twice the risk, the same ratio
    assertThat(two.sharpe()).isEqualTo(one.sharpe());
    assertThat(two.volatilityPct()).isCloseTo(2 * one.volatilityPct(), within(0.02));
  }

  @Test
  void aPortfolioLeftInCashHasNoRiskAndNoReturn() {
    RiskAdjusted.Score s = RiskAdjusted.of(new double[] {0, 0, 0, 0, 0}, Map.of());
    assertThat(s.sharpe()).isZero();
    assertThat(s.ranked()).isTrue();
    assertThat(s.effectivePositions()).isNull();
  }

  @Test
  void fewerThanFiveSessionsAreNotRanked() {
    RiskAdjusted.Score s = RiskAdjusted.of(new double[] {0.01, 0.02, -0.01}, Map.of());
    assertThat(s.ranked()).isFalse();
    assertThat(s.reason()).contains("5 séances", "3 pour l'instant");
  }

  @Test
  void theMaximumDrawdownIsMeasuredFromThePeak() {
    // 1 → 1.10 → 0.88 → 0.968 → 0.8712 → 0.95832: worst fall from 1.10 to 0.8712 = 20.8 %
    RiskAdjusted.Score s = RiskAdjusted.of(new double[] {0.10, -0.20, 0.10, -0.10, 0.10}, Map.of());
    assertThat(s.maxDrawdownPct()).isCloseTo(20.8, within(0.01));
  }

  @Test
  void theEffectiveNumberOfPositionsIsTheInverseHerfindahl() {
    assertThat(RiskAdjusted.effectivePositions(Map.of("A", 100.0))).isEqualTo(1.0);
    assertThat(RiskAdjusted.effectivePositions(Map.of("A", 50.0, "B", 50.0, "C", 50.0, "D", 50.0))).isEqualTo(4.0);
    // 70 / 20 / 10: 1 / (0.49 + 0.04 + 0.01) = 1.85
    assertThat(RiskAdjusted.effectivePositions(Map.of("A", 70.0, "B", 20.0, "C", 10.0))).isEqualTo(1.85);
  }

  @Test
  void rankedScoresComeFirstThenTheHigherSharpe() {
    RiskAdjusted.Score low = RiskAdjusted.of(new double[] {0.01, -0.01, 0.01, -0.01, 0.005}, Map.of());
    RiskAdjusted.Score high = RiskAdjusted.of(new double[] {0.004, 0.002, 0.005, 0.003, 0.002}, Map.of());
    RiskAdjusted.Score early = RiskAdjusted.of(new double[] {0.5}, Map.of());
    assertThat(RiskAdjusted.compare(high, low)).isNegative();
    assertThat(RiskAdjusted.compare(low, early)).isNegative();
    assertThat(RiskAdjusted.compare(early, null)).isNegative();
  }

  @Test
  void theScoreSurvivesItsJsonRoundTrip() {
    RiskAdjusted.Score s = RiskAdjusted.of(new double[] {0.01, -0.005, 0.02, 0.0, 0.005}, Map.of("A", 1.0, "B", 3.0));
    assertThat(RiskAdjusted.Score.fromJson(s.toJson())).isEqualTo(s);
  }
}
