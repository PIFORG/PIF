package com.pif.api.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.onboarding.PracticeScenario.Asset;
import com.pif.api.onboarding.PracticeScenario.Close;
import com.pif.api.onboarding.PracticeScenario.Market;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PracticeScenarioTest {

  private static final LocalDate D1 = LocalDate.of(2020, 3, 2);
  private static final LocalDate D2 = LocalDate.of(2020, 3, 16);
  private static final LocalDate D3 = LocalDate.of(2020, 3, 31);

  /** Huit valeurs à 10 DT le 28/02/2020, puis trois clôtures de mars (millimes). */
  static Market market() {
    Map<String, double[]> paths = Map.of(
        "180045", new double[] {9800, 9500, 9200},
        "160015", new double[] {9600, 9000, 8900},
        "110025", new double[] {9700, 9300, 9000},
        "767001", new double[] {9900, 9400, 9100},
        "744001", new double[] {9500, 8500, 8100},
        "761001", new double[] {9400, 8600, 8000},
        "757001", new double[] {9000, 7000, 6800},
        "772001", new double[] {9600, 8900, 8700});
    List<Asset> assets = new ArrayList<>();
    for (var l : PracticeScenario.LISTINGS) {
      double[] p = paths.get(l.historyCode());
      assets.add(new Asset(l.historyCode(), l.name(), l.sector(), 10_000,
          List.of(new Close(D1, p[0]), new Close(D2, p[1]), new Close(D3, p[2])), 0.2, 200_000));
    }
    return new Market(assets);
  }

  private static Map<String, Object> m(Object... kv) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (int i = 0; i < kv.length; i += 2) out.put((String) kv[i], kv[i + 1]);
    return out;
  }

  /** Rejoue les réponses données, puis complète la réponse en cours avec le bon choix de calcul si demandé. */
  private static List<Map<String, Object>> withChoice(List<Map<String, Object>> answers, Map<String, Object> next,
      String field, boolean right) {
    var s = PracticeScenario.replay(market(), answers);
    int choice = right ? s.correctChoice : (s.correctChoice + 1) % s.choiceValues.size();
    next.put(field, choice);
    List<Map<String, Object>> out = new ArrayList<>(answers);
    out.add(next);
    return out;
  }

  private static List<Map<String, Object>> disciplined() {
    List<Map<String, Object>> a = new ArrayList<>();
    a.add(m("codes", List.of("180045", "110025", "744001", "772001")));
    a.add(m("weights", m("180045", 20, "110025", 20, "744001", 20, "772001", 20), "cash", 20));
    a = withChoice(a, m("orderType", "LIMIT", "stopPct", 15), "costChoice", true);
    a.add(m("action", "KEEP"));
    a = withChoice(a, m("action", "FOLLOW_PLAN"), "lossChoice", true);
    a.add(m("action", "HOLD", "reason", "PLAN"));
    return a;
  }

  private static List<Map<String, Object>> impulsive() {
    List<Map<String, Object>> a = new ArrayList<>();
    a.add(m("codes", List.of("180045", "160015", "757001")));
    a.add(m("weights", m("180045", 10, "160015", 10, "757001", 80), "cash", 0));
    a = withChoice(a, m("orderType", "MARKET", "stopPct", 0), "costChoice", false);
    a.add(m("action", "CONCENTRATE"));
    a = withChoice(a, m("action", "SELL_ALL"), "lossChoice", false);
    a.add(m("action", "HOLD", "reason", "REBOUND"));
    return a;
  }

  @Test
  void disciplinedDecisionsReachAdvanced() {
    var s = PracticeScenario.replay(market(), disciplined());
    var o = ScoreGrid.DEFAULT.apply(PracticeScenario.fractions(s));
    assertThat(o.components()).allSatisfy((k, v) -> assertThat(v).isEqualTo(100));
    assertThat(o.level()).isEqualTo("ADVANCED");
  }

  @Test
  void impulsiveDecisionsStayBeginnerWhateverTheReturn() {
    var s = PracticeScenario.replay(market(), impulsive());
    var o = ScoreGrid.DEFAULT.apply(PracticeScenario.fractions(s));
    assertThat(o.components()).containsEntry(ScoreGrid.KNOWLEDGE, 17).containsEntry(ScoreGrid.INSTRUMENTS, 46)
        .containsEntry(ScoreGrid.RISK, 10).containsEntry(ScoreGrid.DECISIONS, 7);
    assertThat(o.score()).isEqualTo(20);
    assertThat(o.level()).isEqualTo("BEGINNER");
  }

  @Test
  void stopsFireOnTheFirstCloseThatCrossesThem() {
    var a = disciplined().subList(0, 4);
    var s = PracticeScenario.replay(market(), a);
    // Stop à −15 % : 8,500 DT. Seul Telnet (8,500 le 16/03) le franchit.
    assertThat(s.stopFills).hasSize(1);
    assertThat(s.stopFills.get(0).code()).isEqualTo("744001");
    assertThat(s.stopFills.get(0).date()).isEqualTo(D2);
    assertThat(s.stopFills.get(0).price()).isEqualTo(8500);
    assertThat(s.book.held()).doesNotContain("744001");
  }

  @Test
  void costQuestionIncludesTheRealCommission() {
    var a = disciplined().subList(0, 2);
    var s = PracticeScenario.replay(market(), a);
    // 20 % de 10 000 DT à 10 DT : 199 titres (1 990 DT + 4,975 DT de commission à 0,25 %).
    double expected = 199 * 10_000 + 199 * 10_000 * 0.0025;
    assertThat(s.choiceValues.get(s.correctChoice)).isCloseTo(expected, within(1.0));
    assertThat(s.choiceValues).doesNotHaveDuplicates().hasSize(3);
  }

  @Test
  void invalidAnswersAreRefused() {
    var s = PracticeScenario.replay(market(), List.of());
    assertThatThrownBy(() -> PracticeScenario.apply(s, m("codes", List.of("180045", "110025"))))
        .hasMessageContaining("3 à 5");
    var s2 = PracticeScenario.replay(market(), disciplined().subList(0, 1));
    assertThatThrownBy(() -> PracticeScenario.apply(s2,
        m("weights", m("180045", 20, "110025", 20, "744001", 20, "772001", 20), "cash", 15)))
        .hasMessageContaining("100 %");
    assertThatThrownBy(() -> PracticeScenario.apply(s2,
        m("weights", m("180045", 20, "110025", 20, "744001", 20, "757001", 20), "cash", 20)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void reactionsDependOnThePortfolio() {
    var a = new ArrayList<>(disciplined().subList(0, 2));
    a = new ArrayList<>(withChoice(a, m("orderType", "LIMIT", "stopPct", 0), "costChoice", true));
    a.add(m("action", "KEEP"));
    var s = PracticeScenario.replay(market(), a);
    assertThat(PracticeScenario.reactActions(s)).doesNotContain("CANCEL_STOPS").contains("ADD_GRADUALLY");
    assertThatThrownBy(() -> PracticeScenario.apply(s, m("action", "CANCEL_STOPS", "lossChoice", 0)))
        .hasMessageContaining("non disponible");
  }

  @Test
  void replayIsDeterministic() {
    var first = PracticeScenario.replay(market(), disciplined());
    var second = PracticeScenario.replay(market(), disciplined());
    assertThat(first.evidence).isEqualTo(second.evidence);
    assertThat(first.value()).isEqualTo(second.value());
  }

  @Test
  void viewsExposeChoicesButNotTheAnswer() {
    var s = PracticeScenario.replay(market(), disciplined().subList(0, 2));
    var view = OnboardingViews.practiceStep(s);
    assertThat(view.get("kind")).isEqualTo("BUY");
    assertThat(view.toString()).doesNotContain("correct");
    assertThat(OnboardingViews.feeRule()).isEqualTo("Commission : 0,25 % du montant, minimum 0,500 DT");
  }

  @Test
  void historyLoaderNeedsAYearOfSessions() {
    var listing = PracticeScenario.LISTINGS.get(0);
    List<PracticeMarketData.Bar> bars = new ArrayList<>();
    LocalDate d = LocalDate.of(2019, 1, 2);
    for (int i = 0; i < 120; i++, d = d.plusDays(2)) bars.add(new PracticeMarketData.Bar("180045", d, 10_000, 5_000_000));
    bars.add(new PracticeMarketData.Bar("180045", LocalDate.of(2020, 2, 28), 11_000, 0));
    bars.add(new PracticeMarketData.Bar("180045", D3, 9_900, 0));
    var asset = PracticeMarketData.asset(listing, bars);
    assertThat(asset.entry()).isEqualTo(11_000);
    assertThat(asset.shock()).isEqualTo(9_900);
    assertThat(asset.vol2019()).isZero();
    assertThat(asset.turnover2019()).isEqualTo(5_000);
    assertThatThrownBy(() -> PracticeMarketData.asset(listing, bars.subList(100, bars.size())))
        .hasMessageContaining("manquantes");
  }
}
