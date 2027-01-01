package com.pif.api.rooms;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.Footprint;
import com.pif.api.market.SimulatedMarketProvider;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * The BVMT circuit breaker (Règlement de parquet, art. 3.7): "Lorsque l'indice phare franchit un palier de 3 % à la
 * baisse, la bourse procède à une suspension de la cotation pendant une heure [...] Lorsque l'indice phare franchit
 * un palier de 5 % à la baisse, la bourse procède à une suspension de la séance de cotation pour le reste de la
 * journée. Le cours de clôture sera alors le dernier cours coté."
 *
 * <p>The index is the one the calibration measures the market with (docs/CALIBRATION.md): the equal-weighted mean
 * of the log-returns of the shares quoted continuously (group 11) against their reference price, the previous close;
 * the TUNINDEX series itself is not in the database. A session counts when at least 20 shares are quoted, as in the
 * measurement. The index is read at every 5-minute period; a suspension starts at the period where it crosses a
 * level. The hour of suspension follows the convention of the 10-minute reservation: periods of 5 minutes of the
 * game session.
 */
public final class CircuitBreaker {

  public static final double LEVEL_1 = 0.03;
  public static final double LEVEL_2 = 0.05;
  public static final long LEVEL_1_MS = 3_600_000L;
  /** Shares needed for the index of a session, as in the measurement (market-data/crises/measure-episodes.py). */
  public static final int MIN_SHARES = 20;
  /**
   * The circuit breaker came with the BVMT's new trading platform (CMF communiqué of 25/03/2021: new platform, circuit
   * breakers, revised thresholds). A session replayed from before, the COVID crash of 2020 among them, had none.
   */
  public static final java.time.LocalDate IN_FORCE_FROM = java.time.LocalDate.of(2021, 3, 25);

  private static final long BUCKET_MS = SimulatedMarketProvider.BUCKET_MS;
  private static final long DAY_MS = BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;

  /** A suspension: level 1 (one hour) or 2 (rest of the session), and the index move that triggered it. */
  public record Halt(int level, Instant at, Instant until, double indexPct) {
    public Footprint footprint() {
      return new Footprint(at, 0, until, BvmtReplay.Decay.SUSPENDED);
    }
  }

  private CircuitBreaker() {}

  /** The index's log move from the reference prices at {@code at}, or empty with fewer than 20 shares quoted. */
  public static OptionalDouble indexMove(BvmtReplay replay, Instant at, Map<String, List<Footprint>> shocks,
      List<Footprint> suspensions) {
    return indexMove(replay, at, shocks, suspensions, new java.util.HashMap<>());
  }

  /** Same, with the sessions' reference displacements by share kept in {@code references} (one per session). */
  static OptionalDouble indexMove(BvmtReplay replay, Instant at, Map<String, List<Footprint>> shocks,
      List<Footprint> suspensions, Map<String, double[]> references) {
    long day = BvmtReplay.dayOf(at);
    var session = replay.session(at).orElse(null);
    if (session == null) return OptionalDouble.empty();
    double sum = 0;
    int n = 0;
    for (String symbol : replay.symbols()) {
      if (!replay.continuous(symbol, at) || !replay.tradedBy(symbol, session.date())) continue;
      List<Footprint> fp = with(shocks.getOrDefault(symbol, List.of()), suspensions);
      double[] known = references.get(symbol);
      if (known == null || known[0] != day) {
        known = new double[] {day, replay.referenceDisplacement(symbol, day, fp)};
        references.put(symbol, known);
      }
      var q = replay.quote(symbol, at, fp, known[1]);
      double ref = replay.reference(symbol, at, known[1]);
      if (q == null || ref <= 0 || q.book().last() <= 0) continue;
      sum += Math.log(q.book().last() / ref);
      n++;
    }
    return n < MIN_SHARES ? OptionalDouble.empty() : OptionalDouble.of(sum / n);
  }

  /**
   * The suspensions the index triggers after {@code from} and before {@code to}, given those already decided
   * ({@code known}): level 1 once per session, level 2 ending the session.
   */
  public static List<Halt> scan(BvmtReplay replay, Instant from, Instant to, Map<String, List<Footprint>> shocks,
      List<Halt> known) {
    long epoch = SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli();
    List<Halt> found = new ArrayList<>();
    Map<String, double[]> references = new java.util.HashMap<>();
    // A shock acts from the next period on: the first period read is the one after {@code from}.
    long t = epoch + Math.floorDiv(from.toEpochMilli() - epoch, BUCKET_MS) * BUCKET_MS + BUCKET_MS;
    while (t < to.toEpochMilli()) {
      long dayStart = epoch + Math.floorDiv(t - epoch, DAY_MS) * DAY_MS;
      long nextDay = dayStart + DAY_MS;
      List<Halt> all = new ArrayList<>(known);
      all.addAll(found);
      Halt active = null;
      boolean level1 = false;
      boolean level2 = false;
      for (Halt h : all) {
        long at = h.at().toEpochMilli();
        if (at <= t && t < h.until().toEpochMilli()) active = h;
        if (at >= dayStart && at < nextDay) {
          level1 |= h.level() == 1;
          level2 |= h.level() == 2;
        }
      }
      if (level2) {
        t = nextDay;
        continue;
      }
      if (active != null) {
        // Prices are frozen while suspended: read the index again at the resumption.
        t = epoch + Math.ceilDiv(active.until().toEpochMilli() - epoch, BUCKET_MS) * BUCKET_MS;
        continue;
      }
      Instant now = Instant.ofEpochMilli(t);
      var session = replay.session(now);
      if (session.isPresent() && session.get().date().isBefore(IN_FORCE_FROM)) {
        t = nextDay; // no circuit breaker before the 2021 platform
        continue;
      }
      OptionalDouble move = indexMove(replay, now, shocks, all.stream().map(Halt::footprint).toList(), references);
      if (move.isPresent() && move.getAsDouble() <= Math.log1p(-LEVEL_2)) {
        found.add(new Halt(2, now, Instant.ofEpochMilli(nextDay), Math.expm1(move.getAsDouble()) * 100));
        // the session closes at the last price: the next sessions' references change
        references.clear();
        t = nextDay;
        continue;
      }
      if (!level1 && move.isPresent() && move.getAsDouble() <= Math.log1p(-LEVEL_1)) {
        found.add(new Halt(1, now, Instant.ofEpochMilli(Math.min(nextDay, t + LEVEL_1_MS)),
            Math.expm1(move.getAsDouble()) * 100));
        continue;
      }
      t += BUCKET_MS;
    }
    return found;
  }

  static List<Footprint> with(List<Footprint> own, List<Footprint> suspensions) {
    if (suspensions == null || suspensions.isEmpty()) return own;
    List<Footprint> all = new ArrayList<>(own);
    all.addAll(suspensions);
    return all;
  }
}
