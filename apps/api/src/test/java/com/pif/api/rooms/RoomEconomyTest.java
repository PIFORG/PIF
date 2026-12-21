package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.rooms.RoomEconomy.Rules;
import org.junit.jupiter.api.Test;

class RoomEconomyTest {

  @Test
  void creditRequiresLearningPoints() {
    Rules rules = Rules.defaults();
    assertThat(RoomEconomy.creditCeilingMillimes(rules, 0, 0)).isZero();
    assertThat(RoomEconomy.creditCeilingMillimes(rules, 50, 0)).isPositive();
  }

  @Test
  void conversionUsesDtPerPmfAndIsCapped() {
    Rules rules = Rules.defaults(); // 1 PMF = 5 DT, cap 10_000 DT
    assertThat(rules.pointsToCapitalRate()).isEqualTo(5.0);
    long millimes = RoomEconomy.conversionCapitalMillimes(rules, 100);
    // 100 PMF × 5 DT = 500 DT = 500_000 millimes
    assertThat(millimes).isEqualTo(500_000L);
    long capped = RoomEconomy.conversionCapitalMillimes(rules, 1_000_000);
    assertThat(capped).isEqualTo(rules.maxConversionMillimes());
  }

  @Test
  void legacyRateAtLeast8IsMigratedToDefaultDtPerPmf() {
    Rules parsed = Rules.fromJson(java.util.Map.of("pointsToCapitalRate", 10.0));
    assertThat(parsed.pointsToCapitalRate()).isEqualTo(RoomEconomy.DEFAULT_DT_PER_PMF);
  }

  @Test
  void pmfFormulaUsesDifficultyCoefficients() {
    assertThat(RoomEconomy.computePmf(80, 100, RoomEconomy.DIFF_BEGINNER)).isEqualTo(80);
    assertThat(RoomEconomy.computePmf(80, 100, RoomEconomy.DIFF_INTERMEDIATE)).isEqualTo(96);
    assertThat(RoomEconomy.computePmf(80, 100, RoomEconomy.DIFF_ADVANCED)).isEqualTo(120);
  }

  @Test
  void ipgWeightsPreferRiskControlOverRecklessReturn() {
    double reckless = RoomEconomy.ipg(80, 40, 10, 0, true, 50);
    double steady = RoomEconomy.ipg(10, 5, 200, 2, false, 80);
    assertThat(steady).isGreaterThan(reckless);
  }

  @Test
  void tradingReturnExcludesConversionsAndOutstandingCredit() {
    double withExternal = RoomEconomy.tradingReturnPct(120_000, 100_000, 20_000);
    assertThat(withExternal).isEqualTo(0.0);
    double genuineGain = RoomEconomy.tradingReturnPct(110_000, 100_000, 0);
    assertThat(genuineGain).isEqualTo(10.0);
  }

  @Test
  void excessiveDrawdownLowersIpgVersusSteady() {
    double aggressive = RoomEconomy.ipg(30, 50, 100, 1, false, 70);
    double cautious = RoomEconomy.ipg(30, 2, 100, 1, false, 70);
    assertThat(cautious).isGreaterThan(aggressive);
  }

  @Test
  void ipgBreakdownExposesWeightsAndLimits() {
    var b = RoomEconomy.ipgBreakdown(10, 5, 100, 1, false, 70);
    assertThat(b.get("ipg")).isInstanceOf(Number.class);
    @SuppressWarnings("unchecked")
    var components = (java.util.Map<String, Object>) b.get("components");
    assertThat(components).containsKeys("performance", "risk", "knowledge", "discipline", "cooperation");
    assertThat(RoomEconomy.scoreExplanation().get("weights")).isEqualTo(
        java.util.Map.of(
            "performance", 0.35,
            "risk", 0.25,
            "knowledge", 0.20,
            "discipline", 0.10,
            "cooperation", 0.10));
  }

  @Test
  void conversionCapsByMode() {
    assertThat(RoomEconomy.conversionCapForMode("PRACTICE")).isEqualTo(10_000);
    assertThat(RoomEconomy.conversionCapForMode("COMPETITION")).isEqualTo(5_000);
    assertThat(RoomEconomy.conversionCapForMode("CLASSROOM")).isEqualTo(5_000);
  }

  @Test
  void levelsProgressFromPoints() {
    assertThat(RoomEconomy.levelFromPoints(0)).isEqualTo("BEGINNER");
    assertThat(RoomEconomy.levelFromPoints(50)).isEqualTo("LEARNER");
    assertThat(RoomEconomy.levelFromPoints(200)).isEqualTo("INTERMEDIATE");
    assertThat(RoomEconomy.levelFromPoints(400)).isEqualTo("ADVANCED");
    assertThat(RoomEconomy.levelFromPoints(800)).isEqualTo("EXPERT");
  }

  @Test
  void rulesRoundTripRoomKindAndTeamFields() {
    Rules rules = Rules.defaults()
        .withOverrides("HISTORICAL", "COVID_2020", "2020-02-19", "2020-04-30",
            "ARCHIVE", "COVID", false, "salt1", null)
        .withTeam(true, 3)
        .withConversionCap(5_000);
    Rules parsed = Rules.fromJson(rules.toJson());
    assertThat(parsed.roomKind()).isEqualTo("ARCHIVE");
    assertThat(parsed.teamEnabled()).isTrue();
    assertThat(parsed.votesRequired()).isEqualTo(3);
    assertThat(parsed.maxConversionCapital()).isEqualTo(5_000);
  }

  @Test
  void twrNeutralizesExternalFlowsAcrossSubPeriods() {
    // OPENING 0 + 100k, then equity 110k + deposit 20k, then end equity 140k
    // Sub1: 110/100 = 1.10; Sub2: 140/(110+20) = 140/130 ≈ 1.0769 → TWR ≈ 18.46%
    Double twr = com.pif.api.finance.Performance.timeWeightedReturn(java.util.List.of(
        new com.pif.api.finance.Performance.ValuationPoint(0, 100_000),
        new com.pif.api.finance.Performance.ValuationPoint(110_000, 20_000),
        new com.pif.api.finance.Performance.ValuationPoint(140_000, 0)));
    assertThat(twr).isNotNull();
    assertThat(twr).isCloseTo(0.184615, org.assertj.core.data.Offset.offset(0.0001));
    // Naive (140k - 20k - 100k)/100k = 20% would overstate — TWR must stay below that.
    assertThat(twr).isLessThan(0.20);
  }

  @Test
  void twrNullWhenInsufficientSnapshots() {
    assertThat(com.pif.api.finance.Performance.timeWeightedReturn(java.util.List.of(
        new com.pif.api.finance.Performance.ValuationPoint(100_000, 0)))).isNull();
  }
}
