package com.pif.api.actuarial;

import com.pif.api.actuarial.PumpEvents.Dataset;
import com.pif.api.actuarial.PumpEvents.Event;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Market Integrity: statistical monitoring of real pump-and-dump events and an actuarial measure of the loss of a
 * late participant. Pure functions over {@link PumpEvents}; the Monte Carlo, VaR, TVaR, the exact (Panjer)
 * distribution and the severity laws are those of the Actuarial Lab.
 *
 * <p>Monitoring. Two CUSUMs per event on hourly bars: the log return (two-sided) and the log volume (upward only).
 * μ̂ and σ̂ come from [τ − 30 d, τ − 72 h]; the monitor runs from τ − 72 h. A signal is a statistical anomaly, never a
 * proof of manipulation, and an early signal is not guaranteed.
 *
 * <p>Loss. The exposure is the amount a participant commits at the average price of the first five minutes of a
 * pump; the loss rate is the share lost when selling 24 hours later, measured on every earlier event. N ~ Poisson(λ·t)
 * events over t years, each costing X = exposure × rate. Events with no loss are removed by Poisson thinning
 * (λ' = λ·p, p the measured share of events with a loss), and the positive rates follow the Gamma or lognormal law,
 * whichever is closer to them by the Kolmogorov–Smirnov distance.
 */
final class MarketIntegrity {

  /** Conception: one false signal per 30 days for each monitor on calm N(0, 1) data. */
  static final double ARL0_HOURS = 720;
  /** Conception: at least 75 % of the hourly returns of the estimation window must exist. */
  static final double MIN_ESTIMATION_SHARE = 0.75;
  /** [A1]: about 200 candidate coins on Binance at each event. */
  static final int CANDIDATES = 200;
  /** Hours shown before the pump on the chart (the estimation window itself is longer). */
  static final int CHART_HOURS_BEFORE = 7 * 24;
  static final List<Double> CONFIDENCE_LEVELS = List.of(0.95, 0.99);
  static final double MAX_EXPOSURE = 1_000_000_000;
  static final double MAX_LAMBDA = 52;
  static final int MAX_HORIZON_MONTHS = 60;
  static final String CAPITAL_CONVENTION = "max(0, VaR − E[S])";
  static final String VAR_CONVENTION = "VaR_α = plus petite perte s telle que P(S ≤ s) ≥ α";
  static final String TVAR_CONVENTION = "TVaR_α = moyenne des pertes de la queue de probabilité 1 − α, "
      + "atome en VaR compris : (E[S·1{S>VaR}] + VaR·(P(S ≤ VaR) − α)) / (1 − α)";

  private static final double DAYS_PER_YEAR = 365.25;

  private MarketIntegrity() {}

  // ---------------------------------------------------------------- monitoring

  static double returnThreshold() {
    return Cusum.threshold(Cusum.K, 2 * ARL0_HOURS);
  }

  static double volumeThreshold() {
    return Cusum.threshold(Cusum.K, ARL0_HOURS);
  }

  static int requiredEstimation() {
    return (int) Math.ceil(MIN_ESTIMATION_SHARE * (PumpEvents.ESTIMATION_END - 1));
  }

  record Monitor(Cusum.Result returns, Cusum.Result volumes) {
    boolean sufficient() {
      return returns.sufficient() && volumes.sufficient();
    }

    /** First signal of either monitor in [from, to), or −1. */
    int firstSignal(int from, int to) {
      int first = -1;
      for (Cusum.Result r : List.of(returns, volumes)) {
        for (int i : r.signals()) if (i >= from && i < to && (first < 0 || i < first)) first = i;
      }
      return first;
    }
  }

  static Monitor monitor(Event e) {
    return new Monitor(
        Cusum.run(e.logReturns(), PumpEvents.ESTIMATION_END, requiredEstimation(), Cusum.K, returnThreshold(), true),
        Cusum.run(e.logVolumes(), PumpEvents.ESTIMATION_END, requiredEstimation(), Cusum.K, volumeThreshold(), false));
  }

  /**
   * Chance that calm Gaussian data alone gives at least one signal in the 72 hours before τ: signals of the two
   * monitors arrive at rate 2/ARL₀ per hour, so 1 − exp(−72·2/ARL₀). An early-signal share near this value says
   * nothing about the pump.
   */
  static double chanceEarlySignal() {
    return 1 - Math.exp(-72 * 2 / ARL0_HOURS);
  }

  /**
   * Control window, measured on the same coins far from the pump: estimation on [τ − 30 d, τ − 14 d], monitoring on
   * [τ − 14 d, τ − 11 d], 72 hours like the pre-pump window but before the insiders' 60 hours. Its signal share is
   * the false-signal rate of real, heavy-tailed returns, the baseline an early signal must beat.
   */
  static final int CONTROL_ESTIMATION_END = PumpEvents.HOURS_BEFORE - 14 * 24;
  static final int CONTROL_END = CONTROL_ESTIMATION_END + 72;

  /** True or false for a signal in the control window; null when its estimation window is too thin. */
  static Boolean controlSignal(Event e) {
    double[] r = Arrays.copyOf(e.logReturns(), CONTROL_END);
    double[] v = Arrays.copyOf(e.logVolumes(), CONTROL_END);
    int required = (int) Math.ceil(MIN_ESTIMATION_SHARE * (CONTROL_ESTIMATION_END - 1));
    Cusum.Result cr = Cusum.run(r, CONTROL_ESTIMATION_END, required, Cusum.K, returnThreshold(), true);
    Cusum.Result cv = Cusum.run(v, CONTROL_ESTIMATION_END, required, Cusum.K, volumeThreshold(), false);
    if (!cr.sufficient() || !cv.sufficient()) return null;
    return !(cr.signals().isEmpty() && cv.signals().isEmpty());
  }

  record Detection(int events, int evaluable, int early, Simulation.Interval earlyInterval, int atPump,
      Simulation.Interval atPumpInterval, Double medianLeadHours, double chanceEarly, int controlEvaluable,
      int control, Simulation.Interval controlInterval) {}

  /**
   * Over every event with enough data: share signalled in [τ − 72 h, τ), share signalled by the pump hour, and share
   * signalled in the control window.
   */
  static Detection detection(List<Event> events) {
    int evaluable = 0;
    int early = 0;
    int atPump = 0;
    int control = 0;
    int controlEvaluable = 0;
    List<Double> leads = new ArrayList<>();
    for (Event e : events) {
      Monitor m = monitor(e);
      if (!m.sufficient()) continue;
      evaluable++;
      int first = m.firstSignal(PumpEvents.ESTIMATION_END, PumpEvents.PUMP_BAR);
      if (first >= 0) {
        early++;
        leads.add((double) (PumpEvents.PUMP_BAR - first));
      }
      if (m.firstSignal(PumpEvents.ESTIMATION_END, PumpEvents.PUMP_BAR + 1) >= 0) atPump++;
      Boolean c = controlSignal(e);
      if (c != null) {
        controlEvaluable++;
        if (c) control++;
      }
    }
    Double median = leads.isEmpty() ? null : median(leads);
    return new Detection(events.size(), evaluable, early,
        evaluable > 0 ? Simulation.wilson(early, evaluable) : null, atPump,
        evaluable > 0 ? Simulation.wilson(atPump, evaluable) : null, median, chanceEarlySignal(), controlEvaluable,
        control, controlEvaluable > 0 ? Simulation.wilson(control, controlEvaluable) : null);
  }

  // ---------------------------------------------------------------- calibration (past events only)

  record LossLaw(int measured, int withLoss, double lossShare, double meanRate, double cvRate, String family,
      double ksGamma, double ksLognormal, double probabilityAboveOne) {}

  /** Loss rates of the events strictly before {@code tau}: no later information enters the calibration. */
  static double[] pastLossRates(List<Event> events, Instant tau) {
    return events.stream().filter(e -> e.tau().isBefore(tau)).map(Event::lossRate)
        .filter(r -> r != null).mapToDouble(Double::doubleValue).toArray();
  }

  static LossLaw lossLaw(double[] rates) {
    double[] positive = Arrays.stream(rates).filter(r -> r > 0).sorted().toArray();
    if (positive.length < 30) throw new AssumptionException("moins de 30 événements passés avec une perte mesurée");
    double mean = Arrays.stream(positive).average().orElseThrow();
    double var = Arrays.stream(positive).map(r -> (r - mean) * (r - mean)).sum() / (positive.length - 1);
    double cv = Math.sqrt(var) / mean;
    var gamma = Severity.model(new Severity.Assumptions("GAMMA", mean, cv));
    var lognormal = Severity.model(
        new Severity.Assumptions("LOGNORMAL", mean, cv));
    double ksG = ks(positive, gamma);
    double ksL = ks(positive, lognormal);
    var chosen = ksG <= ksL ? gamma : lognormal;
    return new LossLaw(rates.length, positive.length, (double) positive.length / rates.length, mean, cv,
        chosen.family(), ksG, ksL, 1 - chosen.cdf().applyAsDouble(1));
  }

  /** Kolmogorov–Smirnov distance between sorted data and a law: max over i of |F_n − F| on both sides of x_i. */
  static double ks(double[] sorted, Severity.Model law) {
    int n = sorted.length;
    double d = 0;
    for (int i = 0; i < n; i++) {
      double f = law.cdf().applyAsDouble(sorted[i]);
      d = Math.max(d, Math.max((i + 1.0) / n - f, f - (double) i / n));
    }
    return d;
  }

  /**
   * Reference frequency for one coin: logged Binance BTC events before {@code tau}, per year of log, divided by the
   * ~{@value #CANDIDATES} candidate coins. A base rate of the log, not a probability that a given coin is pumped.
   */
  static double referenceLambda(Dataset d, Instant tau) {
    List<Instant> past = d.announced().stream().filter(t -> t.isBefore(tau)).toList();
    if (past.size() < 2) throw new AssumptionException("historique d'événements insuffisant avant ce scénario");
    double years = Duration.between(past.getFirst(), tau).toSeconds() / 86_400.0 / DAYS_PER_YEAR;
    return past.size() / years / CANDIDATES;
  }

  // ---------------------------------------------------------------- simulation

  record Input(double exposure, int horizonMonths, int simulations, double confidence, long seed, Double lambda) {}

  record Risk(double level, double valueAtRisk, Simulation.Interval valueAtRiskInterval, double tailValueAtRisk,
      Simulation.Interval tailValueAtRiskInterval, Double exactValueAtRisk, Double exactTailValueAtRisk,
      double economicCapital) {}

  record Outcome(double lambdaPerYear, double thinnedLambda, double horizonYears, double expectedCount,
      double probabilityOfLoss, double expectedLoss, double analyticExpectedLoss, Simulation.Interval meanInterval,
      Risk risk, Simulation.Histogram histogram, int simulations, long seed) {}

  static void validate(Input in) {
    if (!(in.exposure() >= 0 && in.exposure() <= MAX_EXPOSURE)) {
      throw new AssumptionException("l'exposition doit être comprise entre 0 et 1 000 000 000 DT");
    }
    if (in.horizonMonths() < 1 || in.horizonMonths() > MAX_HORIZON_MONTHS) {
      throw new AssumptionException("l'horizon doit être compris entre 1 et 60 mois");
    }
    if (in.simulations() < Simulation.MIN_SIMULATIONS || in.simulations() > Simulation.MAX_SIMULATIONS) {
      throw new AssumptionException("le nombre de simulations doit être compris entre 1 000 et 200 000");
    }
    if (!CONFIDENCE_LEVELS.contains(in.confidence())) {
      throw new AssumptionException("le niveau de confiance doit être 95 % ou 99 %");
    }
    if (in.seed() < 1 || in.seed() > Simulation.MAX_SEED) throw new AssumptionException("graine invalide");
    if (in.lambda() != null && !(in.lambda() >= 0 && in.lambda() <= MAX_LAMBDA)) {
      throw new AssumptionException("la fréquence doit être comprise entre 0 et 52 événements par an");
    }
  }

  static Outcome simulate(Input in, double referenceLambda, LossLaw sev, Simulation.Deadline deadline) {
    validate(in);
    double lambda = in.lambda() != null ? in.lambda() : referenceLambda;
    double years = in.horizonMonths() / 12.0;
    double thinned = lambda * sev.lossShare();
    double expectedCount = thinned * years;
    double analytic = expectedCount * in.exposure() * sev.meanRate();
    double[] losses;
    Double exactVar = null;
    Double exactTvar = null;
    if (expectedCount == 0 || in.exposure() == 0) {
      losses = new double[in.simulations()];
      exactVar = 0.0;
      exactTvar = 0.0;
    } else {
      Frequency.Model freq = Frequency.model(new Frequency.Assumptions("POISSON", 1.0, years, null, thinned));
      Severity.Model law = Severity.model(
          new Severity.Assumptions(sev.family(), in.exposure() * sev.meanRate(), sev.cvRate()));
      losses = Simulation.simulateLosses(freq, law, in.simulations(), in.seed(), deadline).losses();
      Aggregate.Distribution exact = Aggregate.distribution(freq, law);
      if (exact.available()) {
        exactVar = Aggregate.quantile(exact.lattice(), in.confidence());
        exactTvar = Aggregate.tvar(exact.lattice(), in.confidence());
      }
    }
    double[] sorted = losses.clone();
    Arrays.sort(sorted);
    double mean = Arrays.stream(sorted).average().orElse(0);
    double sd = Math.sqrt(Arrays.stream(sorted).map(x -> (x - mean) * (x - mean)).sum() / Math.max(1, sorted.length - 1));
    double half = 1.959963984540054 * sd / Math.sqrt(sorted.length);
    double var = Simulation.empiricalQuantile(sorted, in.confidence());
    Simulation.Tvar tvar = Simulation.empiricalTvar(sorted, in.confidence(), var);
    Risk risk = new Risk(in.confidence(), var, Simulation.quantileInterval(sorted, in.confidence()), tvar.value(),
        tvar.interval(), exactVar, exactTvar, Math.max(0, var - mean));
    return new Outcome(lambda, thinned, years, expectedCount, 1 - Math.exp(-expectedCount), mean, analytic,
        new Simulation.Interval(mean - half, mean + half), risk, Simulation.histogram(sorted, null), in.simulations(),
        in.seed());
  }

  private static double median(List<Double> values) {
    double[] v = values.stream().mapToDouble(Double::doubleValue).sorted().toArray();
    int n = v.length;
    return n % 2 == 1 ? v[n / 2] : (v[n / 2 - 1] + v[n / 2]) / 2;
  }
}
