package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.finance.Risk;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RiskStudioTest {

  @Test
  void methodologyStatesHorizonConfidenceAndNeverTreatsVaRAsGuarantee() {
    Map<String, Object> m = RiskStudio.methodology("TND", 12, 2);
    assertThat(m.get("horizon")).isEqualTo("1 jour de bourse");
    assertThat(m.get("confidenceLevel")).isEqualTo(0.95);
    assertThat(m.get("currency")).isEqualTo("TND");
    assertThat(m.get("minVarObservations")).isEqualTo(Risk.MIN_VAR_OBSERVATIONS);
    @SuppressWarnings("unchecked")
    List<String> limitations = (List<String>) m.get("limitations");
    assertThat(limitations.get(0)).contains("ne garantit pas");
    assertThat(limitations.stream().anyMatch(s -> s.contains("12"))).isTrue();
  }

  @Test
  void riskContributionsUnavailableBelowMinObservations() {
    Map<String, Double> values = new LinkedHashMap<>();
    values.put("CTB", 1000.0);
    Map<String, double[]> returns = Map.of("CTB", new double[] {0.01, -0.02, 0.0});
    Map<String, Object> out = RiskStudio.riskContributions(values, returns, 10_000, x -> x);
    assertThat(out.get("available")).isEqualTo(false);
    assertThat((String) out.get("unavailableReason")).contains(String.valueOf(Risk.MIN_VAR_OBSERVATIONS));
  }

  @Test
  void contributionsAddUpToTheExpectedShortfall() {
    double[] a = new double[40];
    double[] b = new double[40];
    for (int i = 0; i < 40; i++) {
      a[i] = -0.001 * i;
      b[i] = 0.0002 * i; // gains when the other falls
    }
    Map<String, Double> values = new LinkedHashMap<>();
    values.put("A", 1000.0);
    values.put("B", 500.0);
    double[] pnl = new double[40];
    for (int i = 0; i < 40; i++) pnl[i] = 1000 * a[i] + 500 * b[i];
    Map<String, Object> out = RiskStudio.riskContributions(values, Map.of("A", a, "B", b), 2000, x -> x);
    @SuppressWarnings("unchecked")
    var rows = (List<Map<String, Object>>) out.get("byInstrument");
    double sum = rows.stream().mapToDouble(r -> (Double) r.get("tailLossContribution")).sum();
    assertThat(sum).isCloseTo(Risk.historicalVaR(pnl, 0.95).expectedShortfall(), org.assertj.core.data.Offset.offset(1e-9));
    assertThat((Double) rows.get(1).get("tailLossContribution")).isNegative();
  }

  @Test
  void diversificationNeedsTwoHoldings() {
    Map<String, Object> one = RiskStudio.diversification(Map.of("CTB", new double[] {0.01, 0.02, 0.0, -0.01, 0.03}),
        List.of("CTB"));
    assertThat(one.get("meanPairwiseCorrelation")).isNull();
    assertThat(one.get("unavailableReason")).isEqualTo("Il faut au moins deux positions.");
  }

  @Test
  void snapshotFlagsPositionLimitBreach() {
    Map<String, Double> values = Map.of("CTB", 8000.0);
    Map<String, Object> snap = RiskStudio.snapshot(2000, values, 0, 50.0);
    assertThat(snap.get("largestWeight")).isEqualTo(0.8);
    assertThat(snap.get("withinPositionLimit")).isEqualTo(false);
    assertThat(snap.get("exposure")).isEqualTo(0.8);
  }
}
