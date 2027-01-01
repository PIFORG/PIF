package com.pif.api.ai;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Samples of the real sessions of one market, for the walk-forward models.
 *
 * <p>A sample is a share on a session t. Its six features use the closes and volumes of sessions up to t only; its
 * target is the return of the next session, t → t+1. The model of year Y learns on the samples whose target falls
 * before 1 January of Y (purged: the last session of Y−1, whose target is the first of Y, stays out), keeps the last
 * fifth of those sessions, in time order, for early stopping, and is tested on the samples whose target falls in Y
 * (walk-forward, López de Prado 2018, ch. 7).
 *
 * <p>A share enters on session t only if it traded on at least 90 % of the {@value #WINDOW} sessions up to t: the
 * filter uses the past only, so a share that later stops trading is kept until it does (no survivorship bias). A
 * sample needs a trade on t, so that its last return is not a carried close. Whether the share trades on t+1 is
 * not known on t, so it does not select the sample: a session without a trade is a target of zero (the close stays
 * the previous one). Only a corporate action on t+1, which is no market return, removes it.
 */
final class AiDataset {

  static final String[] FEATURE_NAMES = {
      "rendement_1j", "rendement_5j", "volatilite_10j", "momentum_20j", "ecart_moyenne_20j", "volume_relatif"
  };
  /** Sessions looked back by the liquidity filter: one quarter of trading. */
  static final int WINDOW = 63;
  /** Share of those sessions with a trade. */
  static final double MIN_TRADED = 0.90;
  /** Sessions with a target needed before a year's model is trained. */
  static final int MIN_TRAIN_SESSIONS = 150;
  /** Share of the training sessions kept, at their end, for early stopping. */
  static final double VALIDATION_SHARE = 0.20;

  record Sample(double[] x, double y, LocalDate date, LocalDate targetDate, String symbol) {
    String day() {
      return date.toString();
    }
  }

  record Split(int year, List<Sample> train, List<Sample> validation, List<Sample> test) {
    LocalDate trainFrom() {
      return train.isEmpty() ? null : train.getFirst().targetDate();
    }

    LocalDate trainTo() {
      return validation.isEmpty() ? (train.isEmpty() ? null : train.getLast().targetDate())
          : validation.getLast().targetDate();
    }
  }

  private AiDataset() {}

  /** Every sample of the panel whose target is known, in time order. */
  static List<Sample> samples(AiPanel panel) {
    List<Sample> out = new ArrayList<>();
    int n = panel.calendar().size();
    for (AiPanel.Series s : panel.series()) {
      for (int t = WINDOW; t + 1 < n; t++) {
        if (!usable(s, t) || s.corporate()[t + 1]) continue;
        double y = Math.expm1(s.logClose()[t + 1] - s.logClose()[t]);
        out.add(new Sample(features(s, t), y, panel.calendar().get(t), panel.calendar().get(t + 1), s.symbol()));
      }
    }
    out.sort(Comparator.comparing(Sample::targetDate).thenComparing(Sample::symbol));
    return out;
  }

  /** The features of {@code s} on session index {@code t}, if the share is in the universe then. */
  static Optional<double[]> featuresAt(AiPanel.Series s, int t) {
    if (t < WINDOW || t >= s.logClose().length || !usable(s, t)) return Optional.empty();
    return Optional.of(features(s, t));
  }

  private static boolean usable(AiPanel.Series s, int t) {
    if (!s.traded()[t] || s.corporate()[t]) return false;
    for (int k = t - 20; k <= t; k++) if (Double.isNaN(s.logClose()[k])) return false;
    int traded = 0;
    for (int k = t - WINDOW + 1; k <= t; k++) if (s.traded()[k]) traded++;
    return traded >= MIN_TRADED * WINDOW;
  }

  private static double[] features(AiPanel.Series s, int t) {
    double[] x = s.logClose();
    double r1 = Math.expm1(x[t] - x[t - 1]);
    double r5 = Math.expm1(x[t] - x[t - 5]);
    double vol = 0;
    for (int k = 0; k < 10; k++) {
      double ri = Math.expm1(x[t - k] - x[t - k - 1]);
      vol += ri * ri;
    }
    vol = Math.sqrt(vol / 10);
    double mom = Math.expm1(x[t] - x[t - 20]);
    double sma = 0;
    for (int k = 0; k < 20; k++) sma += Math.exp(x[t - k] - x[t]);
    double gap = 20 / sma - 1;
    double meanVolume = 0;
    for (int k = 0; k < 10; k++) meanVolume += s.volume()[t - k] / 10;
    double vRel = meanVolume <= 0 ? 1 : s.volume()[t] / meanVolume;
    return new double[] {r1, r5, vol, mom, gap, vRel};
  }

  /** The walk-forward split of year {@code year}, if enough sessions came before it. */
  static Optional<Split> split(List<Sample> samples, int year) {
    LocalDate start = LocalDate.of(year, 1, 1);
    LocalDate end = LocalDate.of(year + 1, 1, 1);
    List<Sample> before = new ArrayList<>();
    List<Sample> test = new ArrayList<>();
    TreeSet<LocalDate> sessions = new TreeSet<>();
    for (Sample s : samples) {
      if (s.targetDate().isBefore(start)) {
        before.add(s);
        sessions.add(s.targetDate());
      } else if (s.targetDate().isBefore(end)) {
        test.add(s);
      }
    }
    if (sessions.size() < MIN_TRAIN_SESSIONS || test.isEmpty()) return Optional.empty();
    int keep = (int) Math.floor(sessions.size() * (1 - VALIDATION_SHARE));
    LocalDate validationFrom = new ArrayList<>(sessions).get(keep);
    List<Sample> train = new ArrayList<>();
    List<Sample> validation = new ArrayList<>();
    for (Sample s : before) (s.targetDate().isBefore(validationFrom) ? train : validation).add(s);
    return Optional.of(new Split(year, List.copyOf(train), List.copyOf(validation), List.copyOf(test)));
  }

  /** The years whose target sessions are in the samples, in order. */
  static List<Integer> years(List<Sample> samples) {
    TreeSet<Integer> out = new TreeSet<>();
    for (Sample s : samples) out.add(s.targetDate().getYear());
    return List.copyOf(out);
  }

  static double[][] matrix(List<Sample> samples) {
    double[][] x = new double[samples.size()][];
    for (int i = 0; i < samples.size(); i++) x[i] = samples.get(i).x();
    return x;
  }

  static double[] targets(List<Sample> samples) {
    double[] y = new double[samples.size()];
    for (int i = 0; i < samples.size(); i++) y[i] = samples.get(i).y();
    return y;
  }
}
