package com.pif.api.stress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.config.OpenApiConfig;
import com.pif.api.web.ApiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StressServiceTest {

  private final StressService service = new StressService(SharedModels.INSTANCE);

  @SuppressWarnings("unchecked")
  private static Map<String, Object> map(Object o) {
    return (Map<String, Object>) o;
  }

  @SuppressWarnings("unchecked")
  private static List<Object> list(Object o) {
    return (List<Object>) o;
  }

  private static double d(Object o) {
    return ((Number) o).doubleValue();
  }

  private Map<String, Object> run(Map<String, Object> body) {
    return service.run(StressDtos.run(body));
  }

  @Test
  void validationAcceptsPresetsOverridesAndIntensity() {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("scenario", "rate-shock");
    body.put("factors", Map.of("equityShockPct", -20));
    body.put("intensity", 0.5);
    StressDtos.RunRequest r = StressDtos.run(body);
    assertThat(r.presetId()).isEqualTo("rate-shock");
    assertThat(r.factors().rateShockBps()).isEqualTo(300);
    assertThat(r.factors().equityShockPct()).isEqualTo(-20);
    assertThat(r.intensity()).isEqualTo(0.5);
    StressDtos.RunRequest empty = StressDtos.run(new LinkedHashMap<>());
    assertThat(empty.factors()).isEqualTo(StressFactors.NEUTRAL);
    assertThat(empty.intensity()).isEqualTo(1);
  }

  @Test
  void validationRejectsUnknownPresetsFactorsAndOutOfRangeValues() {
    assertThatThrownBy(() -> StressDtos.run(Map.of("scenario", "apocalypse"))).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> StressDtos.run(Map.of("factors", Map.of("oilPrice", 1))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> StressDtos.run(Map.of("factors", Map.of("rateShockBps", 5000))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> StressDtos.run(Map.of("factors", Map.of("defaultMultiplier", "beaucoup"))))
        .isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> StressDtos.run(Map.of("intensity", 3))).isInstanceOf(ApiException.class);
    assertThatThrownBy(() -> StressDtos.run(Map.of("extra", true))).isInstanceOf(ApiException.class);
  }

  @Test
  void theCapitalBridgeAddsUpToTheStressedCapitalForBothBanks() {
    Map<String, Object> out = run(Map.of("scenario", "combined-severe"));
    for (Object o : list(out.get("banks"))) {
      Map<String, Object> bank = map(o);
      Map<String, Object> bridge = map(bank.get("capitalBridge"));
      double sum = d(bridge.get("start"));
      for (Object s : list(bridge.get("steps"))) sum += d(map(s).get("amount"));
      double stressedCet1 = d(map(map(bank.get("projections")).get("stressed")).get("cet1"));
      assertThat(sum).as((String) bank.get("id")).isCloseTo(stressedCet1, within(0.01));
      assertThat(d(bridge.get("end"))).isCloseTo(stressedCet1, within(0.001));
    }
  }

  @Test
  void lossSourcesAndAbsorbersBalanceExactlyForEveryPresetAndBank() {
    for (StressFactors.Preset preset : StressFactors.PRESETS) {
      Map<String, Object> out = run(Map.of("scenario", preset.id()));
      for (Object o : list(out.get("banks"))) {
        Map<String, Object> bank = map(o);
        Map<String, Object> la = map(bank.get("lossAbsorption"));
        double sources = list(la.get("sources")).stream().mapToDouble(s -> d(map(s).get("amount"))).sum();
        double absorbers = list(la.get("absorbers")).stream().mapToDouble(s -> d(map(s).get("amount"))).sum();
        String what = preset.id() + " " + bank.get("id");
        assertThat(sources).as(what).isCloseTo(absorbers, within(0.01));
        assertThat(sources).as(what).isCloseTo(d(la.get("total")), within(0.01));
        double consumed = d(map(map(bank.get("projections")).get("baseline")).get("cet1"))
            - d(map(map(bank.get("projections")).get("stressed")).get("cet1"));
        assertThat(d(la.get("capitalConsumed"))).as(what).isCloseTo(consumed, within(0.01));
      }
    }
  }

  @Test
  void investmentAccountHoldersAppearAmongAbsorbersOnlyForTheParticipativeBank() {
    Map<String, Object> out = run(Map.of("scenario", "combined-severe"));
    for (Object o : list(out.get("banks"))) {
      Map<String, Object> bank = map(o);
      List<Object> keys = list(map(bank.get("lossAbsorption")).get("absorbers")).stream()
          .map(a -> map(a).get("key")).toList();
      if ("WIFAK".equals(bank.get("id"))) assertThat(keys).contains("psia", "cet1").doesNotContain("irr", "per");
      else assertThat(keys).doesNotContain("psia", "irr", "per").contains("cet1");
    }
  }

  @Test
  void thePreviewReturnsModelEstimatesForEveryBankOnceTrained() {
    Map<String, Object> preview = SharedModels.INSTANCE.preview(StressFactors.preset("recession").factors());
    assertThat(preview.get("ready")).isEqualTo(true);
    assertThat(list(preview.get("banks"))).hasSize(BankProfile.ALL.size());
    for (Object o : list(preview.get("banks"))) {
      Map<String, Object> b = map(o);
      assertThat(d(b.get("cet1Ratio")))
          .isCloseTo(d(b.get("baselineCet1Ratio")) + d(b.get("cet1ChangePp")) / 100, within(1e-5));
    }
    Map<String, Object> exact = run(Map.of("scenario", "recession"));
    double exactCet1 = d(map(map(map(list(exact.get("banks")).get(0)).get("projections")).get("stressed"))
        .get("cet1Ratio"));
    // Within the training domain the preview is close to the engine (documented test MAE ≈ 0.26 pp).
    assertThat(d(map(list(preview.get("banks")).get(0)).get("cet1Ratio"))).isCloseTo(exactCet1, within(0.01));
    assertThat(new StressModelService().preview(StressFactors.NEUTRAL).get("ready")).isEqualTo(false);
  }

  @Test
  void theSevereScenarioBreachesWifaksTier1WhileTheLargeConventionalBanksHold() {
    Map<String, Object> severe = run(Map.of("scenario", "combined-severe"));
    for (Object o : list(severe.get("banks"))) {
      Map<String, Object> res = map(map(o).get("resilience"));
      if ("WIFAK".equals(map(o).get("id"))) {
        assertThat(res.get("status")).isEqualTo("VULNERABLE");
        assertThat(d(res.get("capitalShortfall"))).isPositive();
      } else {
        assertThat(res.get("status")).isEqualTo("RESILIENT");
        assertThat(d(res.get("capitalShortfall"))).isZero();
      }
    }
    Map<String, Object> baseline = run(Map.of("scenario", "baseline"));
    for (Object o : list(baseline.get("banks"))) {
      Map<String, Object> res = map(map(o).get("resilience"));
      assertThat(res.get("status")).isEqualTo("RESILIENT");
      assertThat(d(res.get("cet1DepletionPp"))).isZero();
    }
  }

  /** A preset says every shock it applies: the reader must be able to explain the losses it shows. */
  @Test
  void everyPresetDescriptionNamesEachOfItsShocks() {
    List<String> words = List.of("taux", "actions", "chômage", "pib", "immobilier", "commissions", "défauts", "retraits");
    for (StressFactors.Preset p : StressFactors.PRESETS) {
      for (int i = 0; i < words.size(); i++) {
        if (p.factors().get(i) == StressFactors.NEUTRAL.get(i)) continue;
        assertThat(p.description().toLowerCase(java.util.Locale.ROOT)).as(p.id()).contains(words.get(i));
      }
    }
  }

  @Test
  void theAttributionAndTheComparisonAreConsistentWithTheProjections() {
    Map<String, Object> out = run(Map.of("scenario", "recession"));
    for (Object o : list(out.get("banks"))) {
      Map<String, Object> attribution = map(map(o).get("attribution"));
      double sum = list(attribution.get("cet1Ratio")).stream().mapToDouble(c -> d(map(c).get("value"))).sum();
      assertThat(sum).isCloseTo(d(attribution.get("cet1RatioTotal")), within(1e-7));
      assertThat(list(attribution.get("explanation"))).isNotEmpty();
    }
    assertThat(list(out.get("comparisons"))).hasSize(2).extracting(c -> map(c).get("conventionalId"))
        .containsExactly("BIAT", "ATTIJARI");
    Map<String, Object> comparison = map(list(out.get("comparisons")).get(0));
    assertThat(comparison.get("participativeId")).isEqualTo("WIFAK");
    Map<String, Object> cet1 = map(map(comparison.get("metrics")).get("cet1Ratio"));
    // The three values are each rounded to 6 decimals, so they can disagree by up to two rounding units.
    assertThat(d(cet1.get("difference")))
        .isCloseTo(d(cet1.get("participative")) - d(cet1.get("conventional")), within(2e-6));
    assertThat(list(comparison.get("factorGaps"))).hasSize(StressFactors.DEFINITIONS.size());
    assertThat(list(comparison.get("explanation"))).isNotEmpty()
        .allSatisfy(s -> assertThat((String) s).doesNotContain("NaN").doesNotContain("{"));
    // Mechanism notes are scaled to each bank's size and stated once per comparison.
    String text = String.join(" ", list(comparison.get("explanation")).stream().map(String::valueOf).toList());
    assertThat(text.split("Coût du risque :", -1)).hasSizeLessThanOrEqualTo(2);
    if (text.contains("Coût du risque :")) assertThat(text).contains("% des crédits");
    assertThat(list(out.get("sensitivity"))).hasSize(StressService.SENSITIVITY_INTENSITIES.length);
  }

  @Test
  void theCatalogDescribesTheListedBanksWithTheirProvenanceAndValidation() {
    Map<String, Object> catalog = service.catalog();
    assertThat(list(catalog.get("banks"))).hasSize(3);
    for (Object o : list(catalog.get("banks"))) {
      Map<String, Object> bank = map(o);
      Map<String, Object> sheet = map(bank.get("balanceSheet"));
      assertThat(d(sheet.get("totalAssets"))).isCloseTo(d(sheet.get("totalLiabilitiesAndEquity")), within(1e-6));
      assertThat(list(bank.get("provenance"))).isNotEmpty();
      Map<String, Object> net = map(list(map(bank.get("validation")).get("rows")).get(0));
      assertThat(net.get("key")).isEqualTo("netIncome");
      assertThat(d(net.get("gap"))).isCloseTo(0, within(1e-5));
    }
    Map<String, Object> thresholds = map(catalog.get("thresholds"));
    assertThat(thresholds).containsEntry("cet1Minimum", 0.07).containsEntry("lcrMinimum", 1.0)
        .doesNotContainKeys("cet1Buffer", "leverageMinimum");
    assertThat(String.join(" ", list(catalog.get("limitations")).stream().map(String::valueOf).toList()))
        .doesNotContain("fictiv");
    assertThat(list(catalog.get("presets"))).hasSize(StressFactors.PRESETS.size());
    assertThat(list(catalog.get("factors"))).hasSize(8);
  }

  @Test
  void theRequestSchemaIsPublished() {
    assertThat(new OpenApiConfig().pifOpenApi().getComponents().getSchemas()).containsKey("RunStressTestDto");
  }

  @Test
  void frenchFormattingOfExplanations() {
    assertThat(StressService.fr(1234.5, 1)).isEqualTo("1 234,5");
    assertThat(StressService.pp(-0.0215)).isEqualTo("−2,15 pp");
    assertThat(StressService.pp(0.004)).isEqualTo("+0,40 pp");
  }
}
