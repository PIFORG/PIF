package com.pif.api.stress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.stress.BankProfile.CreditSegment;
import com.pif.api.stress.StressEngine.Outcome;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class StressEngineTest {

  private static final BankProfile BIAT = BankProfile.find("BIAT");
  private static final BankProfile ATTIJARI = BankProfile.find("ATTIJARI");
  private static final BankProfile WIFAK = BankProfile.find("WIFAK");
  private static final double EPS = 1e-9;

  private static StressFactors only(int index, double value) {
    double[] v = StressFactors.NEUTRAL.toArray();
    v[index] = value;
    return StressFactors.of(v);
  }

  @Test
  void theThreeListedBanksAreLoadedAndTheirBalanceSheetsBalance() {
    assertThat(BankProfile.ALL).extracting(BankProfile::id).containsExactly("BIAT", "ATTIJARI", "WIFAK");
    assertThat(BankProfile.ALL).filteredOn(b -> b.participative() != null).extracting(BankProfile::id)
        .containsExactly("WIFAK");
    for (BankProfile b : BankProfile.ALL) {
      assertThat(b.totalAssets()).as(b.id()).isCloseTo(b.totalLiabilities() + b.cet1(), within(1e-6));
    }
    // Published totals (M DT): BIAT net of the intangible assets deducted from core capital.
    assertThat(BIAT.totalAssets()).isCloseTo(26_606.988 - (103.046 - 91.510), within(1e-6));
    assertThat(ATTIJARI.totalAssets()).isCloseTo(13_762.592, within(1e-6));
    assertThat(WIFAK.totalAssets()).isCloseTo(2_045.576724, within(1e-6));
  }

  @Test
  void theNeutralScenarioReproducesThePublished2025NetIncomeAndCostOfRisk() {
    for (BankProfile b : BankProfile.ALL) {
      Outcome o = StressEngine.run(b, StressFactors.NEUTRAL);
      assertThat(o.netIncome()).as(b.id()).isCloseTo(b.published().netIncome(), within(1e-6));
      assertThat(o.creditCost()).as(b.id()).isCloseTo(b.published().costOfRisk(), within(1e-6));
      assertThat(o.bondRevaluation()).isZero();
      assertThat(o.equityRevaluation()).isZero();
      for (StressEngine.SegmentResult s : o.credit()) {
        assertThat(s.pdStressed()).isCloseTo(s.pdBase(), within(1e-12));
        assertThat(s.lgdStressed()).isEqualTo(s.lgdBase());
      }
    }
    assertThat(StressEngine.run(WIFAK, StressFactors.NEUTRAL).dcrCost()).isZero();
    assertThat(StressEngine.run(WIFAK, StressFactors.NEUTRAL).psiaAbsorbed()).isCloseTo(0, within(1e-12));
  }

  @Test
  void lossGivenDefaultIsTheCoverageOfClassifiedLoansPublishedByEachBank() {
    assertThat(BIAT.credit().get(0).lgd()).isCloseTo((690.055 + 235.486) / 1_126.644, within(EPS));
    assertThat(ATTIJARI.credit().get(0).lgd())
        .isCloseTo((272.891 - 83.636 - 11.221 + 29.630 + 54.038) / 493.895, within(EPS));
    assertThat(WIFAK.credit().get(0).lgd()).isEqualTo(0.4592);
    for (BankProfile b : BankProfile.ALL) {
      double loans = b.credit().stream().mapToDouble(CreditSegment::ead).sum();
      for (CreditSegment s : b.credit()) {
        assertThat(s.pd() * s.lgd() * loans).as(b.id()).isCloseTo(b.published().costOfRisk(), within(1e-9));
      }
    }
  }

  @Test
  void riskWeightedAssetsFollowCircular201806() {
    double rwa = BIAT.treasury().interbank() * 0.2 + BIAT.treasury().otherAssets()
        + BIAT.treasury().equityHoldings() * 1.0
        + BIAT.credit().get(0).ead() * 0.5 + BIAT.credit().get(1).ead() * 1.0
        + 0.15 * 12.5 * (1_594.799 + 1_479.714) / 2;
    assertThat(StressEngine.initial(BIAT).rwa()).isCloseTo(rwa, within(1e-6));
    // Cash, the central bank and the Tunisian State are weighted at 0 %.
    assertThat(BIAT.credit().get(0).riskWeight()).isEqualTo(0.5);
    // Participative bank: alpha of 80 % on assets funded by unrestricted investment accounts (art. 49).
    assertThat(WIFAK.participative().alpha()).isEqualTo(0.8);
  }

  @Test
  void attijarisComputedTier1RatioIsCloseToItsPublishedRatio() {
    double computed = StressEngine.initial(ATTIJARI).cet1Ratio();
    assertThat(computed).isCloseTo(ATTIJARI.published().tier1Ratio(), within(0.01));
    for (BankProfile b : BankProfile.ALL) {
      assertThat(StressEngine.initial(b).cet1Ratio()).as(b.id()).isGreaterThan(StressEngine.TIER1_MINIMUM);
      assertThat(StressEngine.initial(b).lcr()).as(b.id()).isGreaterThan(StressEngine.LCR_MINIMUM);
      assertThat(b.published().loanToDeposit()).as(b.id()).isLessThan(StressEngine.LOAN_TO_DEPOSIT_MAXIMUM);
    }
  }

  @Test
  void sightDepositRunOffWeightsTheRegulatoryRatesByTheSectorsDepositorMix() {
    assertThat(TunisianBanks.SIGHT_RUNOFF).isCloseTo(0.475 * 0.05 + 0.398 * 0.15 + 0.127 * 0.30, within(1e-12));
    assertThat(BIAT.liabilities().get(0).runoff30d()).isEqualTo(TunisianBanks.SIGHT_RUNOFF);
  }

  @Test
  void aRateRiseMovesTheMarginByTheRepricingGapButNotCapitalThroughBondsHeldAtCost() {
    StressFactors rate = only(0, 300);
    for (BankProfile b : BankProfile.ALL) {
      Outcome o = StressEngine.run(b, rate);
      double base = StressEngine.run(b, StressFactors.NEUTRAL).marginIncome();
      assertThat(o.marginIncome() - base).as(b.id()).isCloseTo(0.03 * StressEngine.repricingGap(b), within(EPS));
      assertThat(o.bondRevaluation()).as(b.id()).isZero();
      // The lending rate acts with a one-year lag in the ECB model: no default effect within the horizon.
      for (StressEngine.SegmentResult s : o.credit()) assertThat(s.pdStressed()).isCloseTo(s.pdBase(), within(1e-12));
    }
    // Bonds still lose market value inside the liquid-asset buffer.
    assertThat(StressEngine.run(BIAT, rate).ratios().hqla())
        .isLessThan(StressEngine.run(BIAT, StressFactors.NEUTRAL).ratios().hqla());
  }

  @Test
  void displacedCommercialRiskIsPaidOnTheInvestmentAccountsRenewedWithinTheYear() {
    Outcome p = StressEngine.run(WIFAK, only(0, 300));
    double pass = (2.892808 + 234.616047) / 419.671314;
    assertThat(WIFAK.participative().dcrPassThrough()).isCloseTo(pass, within(EPS));
    assertThat(p.perUsed()).isZero();
    assertThat(p.dcrCost()).isCloseTo(0.03 * pass * WIFAK.psia(), within(EPS));
  }

  @Test
  void fixedMarginMurabahaDoesNotReprice() {
    CreditSegment murabaha = WIFAK.credit().stream().filter(s -> s.key().equals("murabaha")).findFirst()
        .orElseThrow();
    assertThat(murabaha.floatingShare()).isZero();
    assertThat(BIAT.credit()).allSatisfy(s -> assertThat(s.floatingShare()).isPositive());
  }

  @Test
  void expectedLossIsPdTimesLgdTimesEadWithTheMeasuredSatellite() {
    StressFactors f = new StressFactors(0, -20, 2, -3, -20, 0, 1.5, 1);
    CreditSegment s = BIAT.credit().get(0);
    double logit = Math.log(s.pd() / (1 - s.pd())) + 0.03661 * 3 + 0.267 * -Math.log(0.8);
    double pd = 1 / (1 + Math.exp(-logit)) * 1.5;
    double lgd = s.lgd() + (1 - s.lgd()) * 0.20;
    StressEngine.SegmentResult r = StressEngine.run(BIAT, f).credit().get(0);
    assertThat(r.pdStressed()).isCloseTo(pd, within(1e-12));
    assertThat(r.lgdStressed()).isCloseTo(lgd, within(1e-12));
    assertThat(r.eclStressed()).isCloseTo(pd * lgd * s.ead(), within(1e-9));
    // Unemployment has no separate effect: the ECB panel does not include it.
    assertThat(StressEngine.run(BIAT, only(2, 5)).creditCost())
        .isCloseTo(StressEngine.run(BIAT, StressFactors.NEUTRAL).creditCost(), within(EPS));
  }

  @Test
  void capitalFallsMonotonicallyWithTheIntensityOfTheCombinedScenario() {
    StressFactors severe = StressFactors.preset("combined-severe").factors();
    for (BankProfile b : BankProfile.ALL) {
      double previous = Double.POSITIVE_INFINITY;
      double previousLcr = Double.POSITIVE_INFINITY;
      for (int k = 0; k <= 8; k++) {
        StressEngine.Ratios r = StressEngine.run(b, severe.scaled(k / 4.0)).ratios();
        assertThat(r.cet1Ratio()).as(b.id() + " intensity " + k / 4.0).isLessThan(previous);
        assertThat(r.lcr()).as(b.id() + " intensity " + k / 4.0).isLessThanOrEqualTo(previousLcr);
        previous = r.cet1Ratio();
        previousLcr = r.lcr();
      }
    }
  }

  @Test
  void depositRunsLowerTheLiquidityCoverageRatio() {
    for (BankProfile b : BankProfile.ALL) {
      double base = StressEngine.run(b, StressFactors.NEUTRAL).ratios().lcr();
      double run = StressEngine.run(b, only(7, 2.5)).ratios().lcr();
      assertThat(run).as(b.id()).isLessThan(base);
    }
  }

  @Test
  void investmentAccountsAbsorbPartOfTheParticipativeBanksFinancingLosses() {
    StressFactors defaults = only(6, 2.5);
    Outcome p = StressEngine.run(WIFAK, defaults);
    assertThat(p.psiaPoolLoss()).isPositive();
    assertThat(p.irrUsed()).isZero();
    assertThat(p.psiaAbsorbed()).isCloseTo(p.psiaPoolLoss() * 0.2, within(EPS));
    BankProfile noSharing = new BankProfile(WIFAK.id(), WIFAK.name(), WIFAK.shortName(), WIFAK.kind(),
        WIFAK.description(), WIFAK.specificities(), WIFAK.treasury(), WIFAK.credit(), WIFAK.pls(),
        WIFAK.liabilities(), WIFAK.cet1(), WIFAK.income(),
        new BankProfile.Participative(0.8, WIFAK.participative().dcrPassThrough(), 0, 0, 0), WIFAK.published(),
        WIFAK.source(), WIFAK.provenance());
    assertThat(StressEngine.run(noSharing, defaults).ratios().cet1()).isLessThan(p.ratios().cet1());
  }

  @Test
  void everyBankCarriesTheProvenanceOfItsParameters() {
    for (BankProfile b : BankProfile.ALL) {
      assertThat(b.provenance()).as(b.id()).extracting(BankProfile.Provenance::status)
          .contains(BankProfile.Status.MEASURED, BankProfile.Status.IMPOSED, BankProfile.Status.PANEL,
              BankProfile.Status.DESIGN);
      assertThat(b.provenance()).allSatisfy(p -> assertThat(p.source()).isNotBlank());
      assertThat(b.source()).contains("31/12/2025");
    }
  }

  @Test
  void runsAreDeterministic() {
    StressFactors f = StressFactors.preset("combined-severe").factors();
    for (BankProfile b : BankProfile.ALL) assertThat(StressEngine.run(b, f)).isEqualTo(StressEngine.run(b, f));
  }

  @Test
  void shapleyContributionsAddUpExactlyToTheTotalChange() {
    StressFactors f = StressFactors.preset("combined-severe").factors();
    for (BankProfile b : BankProfile.ALL) {
      double total = StressEngine.run(b, f).ratios().cet1Ratio()
          - StressEngine.run(b, StressFactors.NEUTRAL).ratios().cet1Ratio();
      double[] phi = StressAttribution.shapley(b, f, o -> o.ratios().cet1Ratio());
      assertThat(Arrays.stream(phi).sum()).as(b.id()).isCloseTo(total, within(1e-12));
      double lcrTotal = StressEngine.run(b, f).ratios().lcr() - StressEngine.run(b, StressFactors.NEUTRAL).ratios().lcr();
      assertThat(Arrays.stream(StressAttribution.shapley(b, f, o -> o.ratios().lcr())).sum())
          .isCloseTo(lcrTotal, within(1e-12));
    }
  }

  @Test
  void aNeutralFactorReceivesNoContributionAndASingleShockReceivesAll() {
    StressFactors rate = only(0, 300);
    double[] phi = StressAttribution.shapley(BIAT, rate, o -> o.ratios().cet1Ratio());
    double total = StressEngine.run(BIAT, rate).ratios().cet1Ratio()
        - StressEngine.run(BIAT, StressFactors.NEUTRAL).ratios().cet1Ratio();
    assertThat(phi[0]).isCloseTo(total, within(1e-12));
    for (int i = 1; i < phi.length; i++) assertThat(phi[i]).isCloseTo(0, within(1e-12));
  }

  @Test
  void intensityScalesShocksAroundTheirNeutralValueWithinBounds() {
    StressFactors f = StressFactors.preset("combined-severe").factors();
    assertThat(f.scaled(0)).isEqualTo(StressFactors.NEUTRAL);
    assertThat(f.scaled(1)).isEqualTo(f);
    StressFactors half = f.scaled(0.5);
    assertThat(half.rateShockBps()).isEqualTo(125);
    assertThat(half.defaultMultiplier()).isEqualTo(1.25);
    assertThat(f.scaled(3).equityShockPct()).isEqualTo(-80); // clamped to the accepted range
  }
}
