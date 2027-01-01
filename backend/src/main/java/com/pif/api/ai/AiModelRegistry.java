package com.pif.api.ai;

import com.pif.api.stress.ml.Explanations;
import com.pif.api.stress.ml.GradientBoostedTrees;
import com.pif.api.stress.ml.LinearModel;
import com.pif.api.stress.ml.Metrics;
import com.pif.api.stress.ml.Regressor;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The prediction models of each market, one per year: the model of year Y has learned on the sessions before Y
 * only. Trained on first use and kept; the sessions are real and do not change while the server runs.
 */
final class AiModelRegistry {

  static final String MODEL_GBM = "market-return-gbm";
  static final String MODEL_LINEAR = "market-return-linear";
  /** Seed of the row subsampling of the boosted trees and of the permutations: the same models every run. */
  static final long SEED = 20261115L;
  /** Boosted trees: 120 rounds at most, rate 0.08, depth 3, 15 samples a leaf, 85 % of rows a round, stop after
   * 25 rounds without progress on validation. */
  static final GradientBoostedTrees.Params GBM = new GradientBoostedTrees.Params(120, 0.08, 3, 15, 0.85, 25, SEED);
  /** A session counts in the daily rank correlation when at least this many shares have a prediction. */
  static final int MIN_CROSS_SECTION = 5;

  record Fitted(String id, String title, AiMarket market, int year, Regressor model, double[] featureMeans,
      AiDataset.Split split, Map<String, Object> fit) {}

  /** The two models of one market and year. */
  record YearModels(AiMarket market, int year, AiDataset.Split split, Fitted linear, Fitted gbm,
      Regressor.MeanModel mean) {
    Fitted get(String id) {
      return MODEL_LINEAR.equals(id) ? linear : MODEL_GBM.equals(id) ? gbm : null;
    }
  }

  private final AiPanelLoader loader;
  private final Map<AiMarket, List<AiDataset.Sample>> samples = new ConcurrentHashMap<>();
  private final Map<String, Optional<YearModels>> models = new ConcurrentHashMap<>();

  AiModelRegistry(AiPanelLoader loader) {
    this.loader = loader;
  }

  AiPanel panel(AiMarket market) {
    return loader.panel(market);
  }

  List<AiDataset.Sample> samples(AiMarket market) {
    return samples.computeIfAbsent(market, m -> AiDataset.samples(loader.panel(m)));
  }

  /** The models of {@code year}, if enough sessions came before it. */
  Optional<YearModels> year(AiMarket market, int year) {
    String key = market + "-" + year;
    Optional<YearModels> m = models.get(key);
    if (m != null) return m;
    synchronized (this) {
      return models.computeIfAbsent(key, k -> train(market, year));
    }
  }

  /** The years with a model, in order. */
  List<Integer> years(AiMarket market) {
    List<Integer> out = new ArrayList<>();
    for (int y : AiDataset.years(samples(market))) if (year(market, y).isPresent()) out.add(y);
    return out;
  }

  private Optional<YearModels> train(AiMarket market, int year) {
    Optional<AiDataset.Split> found = AiDataset.split(samples(market), year);
    if (found.isEmpty()) return Optional.empty();
    AiDataset.Split split = found.get();
    double[][] xTrain = AiDataset.matrix(split.train());
    double[] yTrain = AiDataset.targets(split.train());
    double[][] xVal = AiDataset.matrix(split.validation());
    double[] yVal = AiDataset.targets(split.validation());
    Regressor.MeanModel mean = Regressor.MeanModel.fit(yTrain);
    LinearModel linear = LinearModel.fit(xTrain, yTrain);
    GradientBoostedTrees gbm = GradientBoostedTrees.fit(xTrain, yTrain, xVal, yVal, GBM);
    double[] means = featureMeans(xTrain);
    Fitted l = new Fitted(MODEL_LINEAR, title(MODEL_LINEAR), market, year, linear, means, split,
        fit(linear, xTrain, yTrain, xVal, yVal, mean));
    Fitted g = new Fitted(MODEL_GBM, title(MODEL_GBM), market, year, gbm, means, split,
        fit(gbm, xTrain, yTrain, xVal, yVal, mean));
    return Optional.of(new YearModels(market, year, split, l, g, mean));
  }

  static String title(String id) {
    return MODEL_GBM.equals(id) ? "Gradient boosting (rendement de la séance suivante)"
        : "Régression linéaire (rendement de la séance suivante)";
  }

  private static Map<String, Object> fit(Regressor model, double[][] xTrain, double[] yTrain, double[][] xVal,
      double[] yVal, Regressor.MeanModel mean) {
    Explanations.Importance[] importance = Explanations.permutationImportance(model, xVal, yVal, 8, SEED + 7);
    List<Map<String, Object>> global = new ArrayList<>();
    for (int i = 0; i < AiDataset.FEATURE_NAMES.length; i++) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("feature", AiDataset.FEATURE_NAMES[i]);
      row.put("importanceMean", round6(importance[i].mean()));
      row.put("importanceStd", round6(importance[i].std()));
      global.add(row);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("train", errors(model, xTrain, yTrain, mean.mean()));
    m.put("validation", errors(model, xVal, yVal, mean.mean()));
    m.put("globalImportance", global);
    return m;
  }

  /**
   * Out-of-sample scores of {@code model} on {@code samples}: errors, R² against the training mean (Campbell &amp;
   * Thompson 2008), share of right signs, and the mean daily rank correlation between predicted and real returns
   * across shares (information coefficient, Grinold &amp; Kahn 2000) with its t-statistic.
   */
  static Map<String, Object> outOfSample(Regressor model, List<AiDataset.Sample> samples, double trainMean) {
    double[] p = model.predictAll(AiDataset.matrix(samples));
    double[] base = new double[p.length];
    Arrays.fill(base, trainMean);
    return outOfSample(samples, p, base);
  }

  /** The same scores for predictions {@code p} made beforehand, {@code base} being each sample's training mean. */
  static Map<String, Object> outOfSample(List<AiDataset.Sample> samples, double[] p, double[] base) {
    double[] y = AiDataset.targets(samples);
    Map<String, Object> m = errors(y, p, base);
    int signs = 0;
    int right = 0;
    int up = 0;
    for (int i = 0; i < y.length; i++) {
      if (y[i] == 0) continue;
      signs++;
      if (y[i] > 0) up++;
      if (Math.signum(p[i]) == Math.signum(y[i])) right++;
    }
    m.put("hitRate", signs == 0 ? null : round4(right / (double) signs));
    m.put("upShare", signs == 0 ? null : round4(up / (double) signs));
    // the hit rate of always saying the more frequent sign: the bar a model has to clear
    m.put("majorityHitRate", signs == 0 ? null : round4(Math.max(up, signs - up) / (double) signs));
    Map<LocalDate, List<double[]>> byDay = new LinkedHashMap<>();
    for (int i = 0; i < y.length; i++) {
      byDay.computeIfAbsent(samples.get(i).targetDate(), k -> new ArrayList<>()).add(new double[] {p[i], y[i]});
    }
    List<Double> ics = new ArrayList<>();
    for (List<double[]> day : byDay.values()) {
      if (day.size() < MIN_CROSS_SECTION) continue;
      double ic = spearman(day);
      if (!Double.isNaN(ic)) ics.add(ic);
    }
    if (ics.size() >= 2) {
      double mu = ics.stream().mapToDouble(Double::doubleValue).average().orElse(0);
      double var = ics.stream().mapToDouble(v -> (v - mu) * (v - mu)).sum() / (ics.size() - 1);
      m.put("ic", round4(mu));
      m.put("icT", var <= 0 ? null : round2(mu / Math.sqrt(var / ics.size())));
      m.put("icSessions", ics.size());
    } else {
      m.put("ic", null);
      m.put("icT", null);
      m.put("icSessions", ics.size());
    }
    return m;
  }

  private static Map<String, Object> errors(Regressor model, double[][] x, double[] y, double trainMean) {
    double[] base = new double[y.length];
    Arrays.fill(base, trainMean);
    return errors(y, y.length == 0 ? new double[0] : model.predictAll(x), base);
  }

  private static Map<String, Object> errors(double[] y, double[] p, double[] base) {
    Map<String, Object> m = new LinkedHashMap<>();
    if (y.length == 0) {
      m.put("n", 0);
      return m;
    }
    double sse = 0;
    double sst = 0;
    for (int i = 0; i < y.length; i++) {
      sse += (y[i] - p[i]) * (y[i] - p[i]);
      sst += (y[i] - base[i]) * (y[i] - base[i]);
    }
    m.put("rmse", round6(Metrics.rmse(y, p)));
    m.put("mae", round6(Metrics.mae(y, p)));
    m.put("r2", round6(Metrics.r2(y, p)));
    m.put("r2OutOfSample", sst <= 0 ? null : round6(1 - sse / sst));
    m.put("n", y.length);
    return m;
  }

  /** Spearman's rank correlation of the pairs (prediction, real return); ties get their mean rank. */
  static double spearman(List<double[]> pairs) {
    double[] a = ranks(pairs, 0);
    double[] b = ranks(pairs, 1);
    int n = a.length;
    double ma = Arrays.stream(a).average().orElse(0);
    double mb = Arrays.stream(b).average().orElse(0);
    double cov = 0;
    double va = 0;
    double vb = 0;
    for (int i = 0; i < n; i++) {
      cov += (a[i] - ma) * (b[i] - mb);
      va += (a[i] - ma) * (a[i] - ma);
      vb += (b[i] - mb) * (b[i] - mb);
    }
    return va <= 0 || vb <= 0 ? Double.NaN : cov / Math.sqrt(va * vb);
  }

  private static double[] ranks(List<double[]> pairs, int column) {
    int n = pairs.size();
    Integer[] order = new Integer[n];
    for (int i = 0; i < n; i++) order[i] = i;
    Arrays.sort(order, (i, j) -> Double.compare(pairs.get(i)[column], pairs.get(j)[column]));
    double[] r = new double[n];
    int i = 0;
    while (i < n) {
      int j = i;
      while (j + 1 < n && pairs.get(order[j + 1])[column] == pairs.get(order[i])[column]) j++;
      double rank = (i + j) / 2.0 + 1;
      for (int k = i; k <= j; k++) r[order[k]] = rank;
      i = j + 1;
    }
    return r;
  }

  private static double[] featureMeans(double[][] x) {
    int p = AiDataset.FEATURE_NAMES.length;
    double[] m = new double[p];
    for (double[] row : x) for (int j = 0; j < p; j++) m[j] += row[j] / x.length;
    return m;
  }

  /** Index of each symbol's series in the panel. */
  static Map<String, AiPanel.Series> bySymbol(AiPanel panel) {
    Map<String, AiPanel.Series> out = new HashMap<>();
    for (AiPanel.Series s : panel.series()) out.put(s.symbol(), s);
    return out;
  }

  static double round6(double v) {
    return Math.round(v * 1_000_000.0) / 1_000_000.0;
  }

  static double round4(double v) {
    return Math.round(v * 10_000.0) / 10_000.0;
  }

  static double round2(double v) {
    return Math.round(v * 100.0) / 100.0;
  }
}
