package com.pif.api.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.MarketDataWarehouseRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The prediction models never see the future of the game: test panels of three years (2018-2020), built here,
 * stand for the real sessions.
 */
class AiServiceTest {

  static final LocalDate GAME_DATE = LocalDate.of(2020, 6, 15);

  private AiPanel panel;
  private AiService service;

  @BeforeEach
  void setUp() {
    panel = panel(7, Map.of());
    service = service(panel, GAME_DATE);
  }

  static List<LocalDate> weekdays(LocalDate from, LocalDate to) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
      if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) out.add(d);
    }
    return out;
  }

  /** Six shares on a random walk; {@code shift} adds a move to a share from a date on (index into the calendar). */
  static AiPanel panel(long seed, Map<String, Integer> shiftFrom) {
    List<LocalDate> calendar = weekdays(LocalDate.of(2018, 1, 2), LocalDate.of(2020, 12, 31));
    Random rng = new Random(seed);
    List<AiPanel.Series> series = new ArrayList<>();
    for (int k = 0; k < 6; k++) {
      String symbol = "S" + k;
      int n = calendar.size();
      double[] x = new double[n];
      double[] v = new double[n];
      boolean[] traded = new boolean[n];
      boolean[] corporate = new boolean[n];
      double level = Math.log(10 + k);
      for (int t = 0; t < n; t++) {
        level += rng.nextGaussian() * 0.012;
        if (shiftFrom.containsKey(symbol) && t >= shiftFrom.get(symbol)) level += 0.05;
        x[t] = level;
        v[t] = 1000 + rng.nextInt(500);
        traded[t] = true;
      }
      corporate[0] = true;
      series.add(new AiPanel.Series(symbol, symbol, "Titre " + k, x, v, traded, corporate));
    }
    return new AiPanel(AiMarket.TN, calendar, series);
  }

  static AiService service(AiPanel panel, LocalDate gameDate) {
    return new AiService(AiPanelLoader.of(Map.of(AiMarket.TN, panel)), null, null,
        m -> m == AiMarket.TN ? Optional.of(gameDate) : Optional.empty());
  }

  @Test
  void eachYearLearnsOnlyFromTheYearsBefore() {
    var samples = AiDataset.samples(panel);
    AiDataset.Split split = AiDataset.split(samples, 2020).orElseThrow();
    LocalDate start = LocalDate.of(2020, 1, 1);
    assertThat(split.train()).isNotEmpty().allMatch(s -> s.targetDate().isBefore(start));
    assertThat(split.validation()).isNotEmpty().allMatch(s -> s.targetDate().isBefore(start));
    assertThat(split.test()).isNotEmpty().allMatch(s -> s.targetDate().getYear() == 2020);
    // the validation follows the training in time, and the last session of 2019 (target in 2020) is purged
    assertThat(split.train().getLast().targetDate()).isBefore(split.validation().getFirst().targetDate());
    assertThat(split.validation()).noneMatch(s -> s.date().getYear() == 2019 && !s.targetDate().isBefore(start));
    // too few sessions before 2018: no model
    assertThat(AiDataset.split(samples, 2018)).isEmpty();
  }

  @Test
  void theFeaturesOfASessionDoNotDependOnLaterSessions() {
    int t = 300;
    double[] before = AiDataset.featuresAt(panel.series().get(0), t).orElseThrow();
    AiPanel changed = panel(7, Map.of("S0", t + 1));
    double[] after = AiDataset.featuresAt(changed.series().get(0), t).orElseThrow();
    assertThat(after).containsExactly(before);
  }

  @Test
  void changingTheFutureChangesNeitherTheModelNorThePrediction() {
    int fromGameDate = java.util.Collections.binarySearch(panel.calendar(), GAME_DATE);
    AiService rewritten = service(panel(7, Map.of("S0", fromGameDate, "S3", fromGameDate)), GAME_DATE);
    @SuppressWarnings("unchecked")
    var a = (List<Map<String, Object>>) service.predictLatest("TN").get("predictions");
    @SuppressWarnings("unchecked")
    var b = (List<Map<String, Object>>) rewritten.predictLatest("TN").get("predictions");
    assertThat(b).isEqualTo(a);
  }

  @Test
  void thePredictionIsOfTheGameSessionFromTheClosesBefore() {
    Map<String, Object> body = service.predictLatest("TN");
    assertThat(body.get("gameDate")).isEqualTo(GAME_DATE.toString());
    assertThat(LocalDate.parse((String) body.get("lastClose"))).isBefore(GAME_DATE);
    assertThat(body.get("modelYear")).isEqualTo(2020);
    assertThat(body).doesNotContainKey("actualNextReturn");
    @SuppressWarnings("unchecked")
    var rows = (List<Map<String, Object>>) body.get("predictions");
    assertThat(rows).hasSize(6).allSatisfy(r -> assertThat(r).doesNotContainKey("actual"));
    double first = ((Number) rows.getFirst().get("predictionGbm")).doubleValue();
    double last = ((Number) rows.getLast().get("predictionGbm")).doubleValue();
    assertThat(first).isGreaterThanOrEqualTo(last);
  }

  @Test
  void theScoresShownAreThoseOfEarlierYearsOnly() {
    Map<String, Object> card = service.model(AiModelRegistry.MODEL_GBM, "TN");
    @SuppressWarnings("unchecked")
    var rows = (List<Map<String, Object>>) card.get("walkForward");
    assertThat(rows).extracting(r -> r.get("year")).containsExactly(2019);
    assertThat(card.get("dataProvenance").toString()).contains("séances réelles");
    @SuppressWarnings("unchecked")
    Map<String, Object> test = (Map<String, Object>) ((Map<String, Object>) card.get("metrics")).get("test");
    assertThat(((Number) test.get("n")).intValue()).isPositive();
    assertThat(((Number) test.get("rmse")).doubleValue()).isFinite();
  }

  @Test
  void beforeEnoughHistoryTheModelSaysSoInsteadOfGuessing() {
    AiService early = service(panel, LocalDate.of(2018, 9, 3));
    assertThat(early.overview("TN").get("available")).isEqualTo(false);
    assertThatThrownBy(() -> early.predictLatest("TN")).hasMessageContaining("Pas assez de séances");
  }

  @Test
  void aShareRarelyTradedStaysOutAndAShareThatStopsLaterIsKeptUntilThen() {
    AiPanel.Series s = panel.series().get(0);
    boolean[] sparse = new boolean[s.traded().length];
    for (int t = 0; t < sparse.length; t++) sparse[t] = t % 2 == 0;
    AiPanel.Series rare = new AiPanel.Series("R", "R", "Rare", s.logClose(), s.volume(), sparse, s.corporate());
    assertThat(AiDataset.featuresAt(rare, 400)).isEmpty();
    boolean[] stops = s.traded().clone();
    for (int t = 500; t < stops.length; t++) stops[t] = false;
    AiPanel.Series stopping = new AiPanel.Series("Z", "Z", "Arrêt", s.logClose(), s.volume(), stops, s.corporate());
    assertThat(AiDataset.featuresAt(stopping, 400)).isPresent();
    assertThat(AiDataset.featuresAt(stopping, 520)).isEmpty();
  }

  @Test
  void aBvmtJumpBeyondTheStaticThresholdIsACorporateActionAndADividendIsAddedBack() {
    List<LocalDate> days = weekdays(LocalDate.of(2018, 1, 2), LocalDate.of(2018, 1, 31));
    List<MarketDataWarehouseRepository.EquityBar> bars = new ArrayList<>();
    long close = 10_000;
    for (int t = 0; t < days.size(); t++) {
      if (t == 5) close = 5_000; // free shares: halved, impossible under a 6 % threshold
      else if (t == 10) close = 9_000; // ex-dividend 0.500 TND: 10.000 → 9.000 is −5 % around 9.500
      bars.add(new MarketDataWarehouseRepository.EquityBar("TN0001800457", "11", days.get(t), close, close, close,
          100));
      if (t == 5) close = 10_000;
    }
    var warehouse = new MarketDataWarehouseRepository(null) {
      @Override
      public boolean tablesPresent() {
        return true;
      }

      @Override
      public List<EquityBar> equityBarsSince(LocalDate from, List<String> groups) {
        return bars;
      }

      @Override
      public List<DividendRow> dividendsSince(LocalDate from) {
        return List.of(new DividendRow("TN0001800457", days.get(10), 500));
      }
    };
    AiPanel p = new AiPanelLoader(warehouse, null, null, null).panel(AiMarket.TN);
    AiPanel.Series s = p.series().getFirst();
    assertThat(s.corporate()[5]).isTrue();
    assertThat(s.logClose()[5]).isEqualTo(s.logClose()[4]);
    assertThat(s.corporate()[10]).isFalse();
    // total return of the ex-date: (9.000 + 0.500) / 10.000 − 1 = −5 %
    assertThat(Math.expm1(s.logClose()[10] - s.logClose()[9])).isCloseTo(-0.05, org.assertj.core.data.Offset.offset(1e-12));
  }

  @Test
  void shapleyContributionsSumToPredictionMinusBaseline() {
    Map<String, Object> explanation = service.explanation("insight-dernier-test", "TN");
    assertThat(explanation.get("identityCheck")).isEqualTo(true);
    assertThat(explanation.get("method")).isEqualTo("shapley_interventional");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> contributions = (List<Map<String, Object>>) explanation.get("contributions");
    assertThat(contributions).hasSize(AiDataset.FEATURE_NAMES.length);
  }

  @Test
  @SuppressWarnings("unchecked")
  void aShareIsExplainedAndItsVariablesCanBeMoved() {
    for (String model : List.of(AiModelRegistry.MODEL_GBM, AiModelRegistry.MODEL_LINEAR)) {
      Map<String, Object> body = service.explainShare("S3", model, "TN", null);
      var rows = (List<Map<String, Object>>) body.get("variables");
      double sum = rows.stream().mapToDouble(r -> (Double) r.get("contribution")).sum();
      assertThat((Double) body.get("baseline") + sum).isCloseTo((Double) body.get("prediction"), within(1e-12));
      assertThat(body.get("prediction")).isEqualTo(body.get("actualPrediction"));

      // the end of a variable's curve is the answer the model gives when that variable is moved there
      List<Double> moved = new ArrayList<>(rows.stream().map(r -> (Double) r.get("value")).toList());
      moved.set(0, (Double) rows.getFirst().get("max"));
      Map<String, Object> whatIf = service.explainShare("S3", model, "TN", moved);
      double[] curve = (double[]) rows.getFirst().get("curve");
      assertThat((Double) whatIf.get("prediction")).isCloseTo(curve[curve.length - 1], within(1e-12));
      assertThat(whatIf.get("actualPrediction")).isEqualTo(body.get("prediction"));
    }
    assertThatThrownBy(() -> service.explainShare("S3", null, "TN", List.of(9.0, 0.0, 0.0, 0.0, 0.0, 1.0)))
        .hasMessageContaining("sort des valeurs");
    assertThatThrownBy(() -> service.explainShare("S3", null, "TN", List.of(0.0))).hasMessageContaining("chaque variable");
    assertThatThrownBy(() -> service.explainShare("INCONNU", null, "TN", null)).hasMessageContaining("inconnu");
  }

  @Test
  void agentProposesBuySellOrHoldAndIsJudgedOnEarlierYears() {
    Map<String, Object> insights = service.insights("TN");
    @SuppressWarnings("unchecked")
    Map<String, Object> agent = (Map<String, Object>) insights.get("agent");
    assertThat(agent.get("action").toString()).isIn("ACHETER", "VENDRE", "CONSERVER");
    assertThat(agent.get("humanInTheLoop")).isEqualTo(true);
    @SuppressWarnings("unchecked")
    Map<String, Object> eval = (Map<String, Object>) insights.get("agentEvaluation");
    assertThat(eval.get("method")).isEqualTo("walk_forward_annees_passees");
    assertThat(((Number) eval.get("samples")).intValue()).isPositive();
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> feed = (List<Map<String, Object>>) insights.get("sentimentFeed");
    // no invented headline any more: Tunis has no company news in base, and the insight says so
    assertThat(feed).isEmpty();
    @SuppressWarnings("unchecked")
    var items = (List<Map<String, Object>>) insights.get("insights");
    assertThat(items).anySatisfy(i -> assertThat(i.toString()).contains("Pas de nouvelles par société"));
  }

  @Test
  void anUnknownMarketIsRefused() {
    assertThatThrownBy(() -> service.overview("XX")).hasMessageContaining("Marché inconnu");
  }

  @Test
  void spearmanGivesMeanRanksToTies() {
    double rho = AiModelRegistry.spearman(List.of(new double[] {1, 1}, new double[] {2, 2}, new double[] {2, 3}));
    assertThat(rho).isCloseTo(0.866, org.assertj.core.data.Offset.offset(1e-3));
  }
}
