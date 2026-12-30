package com.pif.api.actuarial;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.actuarial.PumpEvents.Event;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MarketIntegrityTest {

  private static final Simulation.Deadline NONE = Simulation.Deadline.NONE;
  /** Loss law of a synthetic history: 80 % of events lose, positive rates of mean 0.3 and cv 0.5. */
  private static final MarketIntegrity.LossLaw LAW =
      new MarketIntegrity.LossLaw(100, 80, 0.8, 0.3, 0.5, "GAMMA", 0.05, 0.08, 1e-6);

  private static MarketIntegrity.Input input(double exposure, Double lambda, long seed) {
    return new MarketIntegrity.Input(exposure, 12, 20_000, 0.99, seed, lambda);
  }

  private static MarketIntegrity.Outcome run(double exposure, Double lambda, long seed) {
    return MarketIntegrity.simulate(input(exposure, lambda, seed), 2.0, LAW, NONE);
  }

  /** Flat price with small noise; from the pump bar on, the price jumps by {@code jump} and volume by ×20. */
  private static Event event(Instant tau, double jump, double exitRatio) {
    int n = PumpEvents.HOURS_BEFORE + 48;
    double[] close = new double[n];
    double[] quote = new double[n];
    double p = 1e-5;
    for (int i = 0; i < n; i++) {
      double wiggle = i % 2 == 0 ? 0.01 : -0.01;
      p *= Math.exp(wiggle);
      close[i] = i == PumpEvents.PUMP_BAR ? p * (1 + jump) : p;
      quote[i] = (i == PumpEvents.PUMP_BAR ? 20 : 1) * Math.exp(wiggle);
    }
    close[PumpEvents.EXIT_BAR] = close[PumpEvents.PUMP_BAR - 1] * exitRatio;
    Instant start = tau.minus(Duration.ofHours(PumpEvents.HOURS_BEFORE));
    return new Event("X-" + tau, "X", tau, 3, start, close, quote, close[PumpEvents.PUMP_BAR - 1],
        close[PumpEvents.PUMP_BAR - 1], close[PumpEvents.PUMP_BAR - 1] * (1 + jump));
  }

  @Test
  void zeroFrequencyGivesZeroLoss() {
    MarketIntegrity.Outcome o = run(10_000, 0.0, 1);
    assertEquals(0, o.expectedLoss());
    assertEquals(0, o.risk().valueAtRisk());
    assertEquals(0, o.risk().tailValueAtRisk());
    assertEquals(0, o.probabilityOfLoss());
  }

  @Test
  void zeroExposureGivesZeroLoss() {
    MarketIntegrity.Outcome o = run(0, null, 1);
    assertEquals(0, o.expectedLoss());
    assertEquals(0, o.risk().valueAtRisk());
  }

  @Test
  void lossesAreNonNegativeAndMeanMatchesTheModel() {
    MarketIntegrity.Outcome o = run(10_000, null, 42);
    // E[S] = λ·p·t·exposure·m = 2 × 0.8 × 1 × 10 000 × 0.3 = 4 800.
    assertEquals(4_800, o.analyticExpectedLoss(), 1e-9);
    assertTrue(o.meanInterval().lower() <= 4_800 && 4_800 <= o.meanInterval().upper());
    assertTrue(o.histogram().from() >= 0);
  }

  @Test
  void varAndTvarAreFiniteOrderedAndCloseToTheExactDistribution() {
    MarketIntegrity.Risk r = run(10_000, null, 42).risk();
    assertTrue(Double.isFinite(r.valueAtRisk()) && Double.isFinite(r.tailValueAtRisk()));
    assertTrue(r.valueAtRisk() > 0);
    assertTrue(r.tailValueAtRisk() >= r.valueAtRisk());
    assertNotNull(r.exactValueAtRisk());
    assertEquals(r.exactValueAtRisk(), r.valueAtRisk(), r.exactValueAtRisk() * 0.05);
    assertEquals(r.exactTailValueAtRisk(), r.tailValueAtRisk(), r.exactTailValueAtRisk() * 0.05);
    assertEquals(Math.max(0, r.valueAtRisk() - run(10_000, null, 42).expectedLoss()), r.economicCapital(), 1e-9);
  }

  @Test
  void sameSeedSameResultOtherSeedOtherDraws() {
    MarketIntegrity.Outcome a = run(10_000, null, 5);
    MarketIntegrity.Outcome b = run(10_000, null, 5);
    assertEquals(a.expectedLoss(), b.expectedLoss());
    assertEquals(a.risk(), b.risk());
    assertArrayEquals(a.histogram().counts(), b.histogram().counts());
    assertTrue(run(10_000, null, 5).expectedLoss() != run(10_000, null, 6).expectedLoss());
  }

  @Test
  void lossScalesWithExposureAndGrowsWithFrequency() {
    MarketIntegrity.Outcome one = run(10_000, null, 9);
    MarketIntegrity.Outcome two = run(20_000, null, 9);
    assertEquals(2 * one.expectedLoss(), two.expectedLoss(), 1e-6 * two.expectedLoss());
    assertEquals(2 * one.risk().valueAtRisk(), two.risk().valueAtRisk(), 1e-6 * two.risk().valueAtRisk());
    assertTrue(run(10_000, 4.0, 9).expectedLoss() > one.expectedLoss());
  }

  @Test
  void serverRejectsInvalidParameters() {
    assertThrows(AssumptionException.class, () -> MarketIntegrity.validate(input(-1, null, 1)));
    assertThrows(AssumptionException.class, () -> MarketIntegrity.validate(input(10, -1.0, 1)));
    assertThrows(AssumptionException.class,
        () -> MarketIntegrity.validate(new MarketIntegrity.Input(10, 12, 20_000, 0.9, 1, null)));
    assertThrows(AssumptionException.class,
        () -> MarketIntegrity.validate(new MarketIntegrity.Input(10, 0, 20_000, 0.95, 1, null)));
    assertThrows(AssumptionException.class,
        () -> MarketIntegrity.validate(new MarketIntegrity.Input(10, 12, 10, 0.95, 1, null)));
  }

  @Test
  void lossLawSeparatesZeroLossesAndPicksTheCloserLaw() {
    Random rng = new Random(3);
    double[] rates = new double[400];
    for (int i = 0; i < rates.length; i++) rates[i] = i % 4 == 0 ? 0 : Math.exp(Math.log(0.25) + 0.6 * rng.nextGaussian());
    MarketIntegrity.LossLaw law = MarketIntegrity.lossLaw(rates);
    assertEquals(0.75, law.lossShare(), 1e-12);
    assertEquals("LOGNORMAL", law.family());
    assertTrue(law.ksLognormal() < law.ksGamma());
    assertThrows(AssumptionException.class, () -> MarketIntegrity.lossLaw(new double[] {0, 0.1, 0.2}));
  }

  @Test
  void calibrationUsesOnlyEarlierEvents() {
    Instant t0 = Instant.parse("2020-01-01T17:00:00Z");
    List<Event> events = new ArrayList<>();
    for (int i = 0; i < 4; i++) events.add(event(t0.plus(Duration.ofDays(30L * i)), 1.0, 0.5 + 0.1 * i));
    Instant cut = events.get(2).tau();
    double[] past = MarketIntegrity.pastLossRates(events, cut);
    assertArrayEquals(new double[] {events.get(0).lossRate(), events.get(1).lossRate()}, past, 1e-12);

    List<Instant> announced = events.stream().map(Event::tau).toList();
    PumpEvents.Dataset d = new PumpEvents.Dataset("test", t0, announced, events);
    double lambda = MarketIntegrity.referenceLambda(d, cut);
    double years = Duration.ofDays(60).toSeconds() / 86_400.0 / 365.25;
    assertEquals(2 / years / MarketIntegrity.CANDIDATES, lambda, 1e-12);
  }

  @Test
  void pumpHourIsSignalledWithoutAnEarlySignal() {
    Event e = event(Instant.parse("2021-06-01T17:00:00Z"), 1.0, 0.6);
    MarketIntegrity.Monitor m = MarketIntegrity.monitor(e);
    assertTrue(m.sufficient());
    assertEquals(-1, m.firstSignal(PumpEvents.ESTIMATION_END, PumpEvents.PUMP_BAR));
    assertEquals(PumpEvents.PUMP_BAR, m.firstSignal(PumpEvents.ESTIMATION_END, PumpEvents.PUMP_BAR + 1));
    assertEquals(0.4, e.lossRate(), 1e-12);
    MarketIntegrity.Detection d = MarketIntegrity.detection(List.of(e));
    assertEquals(1, d.atPump());
    assertEquals(0, d.early());
  }

  @Test
  void lossRateIsNeverNegative() {
    assertEquals(0, event(Instant.parse("2021-06-01T17:00:00Z"), 1.0, 1.5).lossRate());
  }
}
