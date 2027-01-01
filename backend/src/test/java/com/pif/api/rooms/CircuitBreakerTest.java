package com.pif.api.rooms;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.Footprint;
import com.pif.api.market.BvmtReplay.SessionBar;
import com.pif.api.market.MarketQuote;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The circuit breaker (art. 3.7) reads the room's index and suspends the quotation as the regulation says. */
class CircuitBreakerTest {

  private static final long DAY_MS = BUCKET_MS * BUCKETS_PER_DAY;
  private static final List<LocalDate> CALENDAR = weekdays(LocalDate.of(2024, 1, 1), 40);
  private static final int SHARES = 25;

  /** 25 continuous shares; on session 20 each rises 3 % within the session, every other session is flat. */
  private static BvmtReplay replay() {
    Map<String, List<SessionBar>> bars = new HashMap<>();
    for (int k = 0; k < SHARES; k++) {
      List<SessionBar> list = new ArrayList<>();
      for (int t = 0; t < CALENDAR.size(); t++) {
        long close = t < 20 ? 10_000 : 10_300;
        long high = t == 20 ? 10_400 : close;
        long low = t == 20 ? 9_950 : close;
        list.add(new SessionBar(CALENDAR.get(t), high, low, close, 1_000));
      }
      bars.put("S" + k, list);
    }
    return BvmtReplay.of(CALENDAR, bars);
  }

  private static Instant day(long n, int period) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + n * DAY_MS + period * BUCKET_MS);
  }

  /** The same permanent shock on every share, reserving the first {@code reserved} of them for 10 minutes. */
  private static Map<String, List<Footprint>> shock(Instant at, double impact, int reserved) {
    Map<String, List<Footprint>> out = new HashMap<>();
    for (int k = 0; k < SHARES; k++) {
      Instant until = k < reserved ? at.plusMillis(BvmtReplay.RESERVATION_MS) : null;
      out.put("S" + k, List.of(new Footprint(at, impact, until, BvmtReplay.Decay.PERMANENT)));
    }
    return out;
  }

  @Test
  void theReplayAloneNeverStopsTheMarket() {
    // the worst real session of the loop (2022-2026) is −1.9 %: the replay never reaches −3 %
    assertThat(CircuitBreaker.scan(replay(), day(18, 0), day(22, 0), Map.of(), List.of())).isEmpty();
  }

  @Test
  void anIndexDownThreePercentSuspendsTheQuotationForOneHour() {
    BvmtReplay replay = replay();
    Instant at = day(10, 100);
    var shocks = shock(at, -0.04, 5);
    List<CircuitBreaker.Halt> halts = CircuitBreaker.scan(replay, at, day(12, 0), shocks, List.of());
    // −4 %: level 1 at the next period, once; −5 % is never crossed
    assertThat(halts).hasSize(1);
    CircuitBreaker.Halt h = halts.get(0);
    assertThat(h.level()).isEqualTo(1);
    assertThat(h.at()).isEqualTo(day(10, 101));
    assertThat(h.until()).isEqualTo(day(10, 101).plusMillis(CircuitBreaker.LEVEL_1_MS));
    assertThat(h.indexPct()).isCloseTo(-4.0, within(0.1));

    List<Footprint> reserved = with(shocks.get("S0"), h);
    List<Footprint> free = with(shocks.get("S9"), h);
    MarketQuote frozen = replay.quote("S9", h.at(), shocks.get("S9"));
    MarketQuote during = replay.quote("S9", day(10, 110), free);
    // no order during the hour, at the last price before the suspension
    assertThat(during.book().phase()).isEqualTo(MarketQuote.Phase.SUSPENDED);
    assertThat(during.book().last()).isEqualTo(frozen.book().last());
    assertThat(during.book().open()).isFalse();
    // resumption by an auction; a share reserved at the suspension opens 5 minutes later (art. 3.7)
    assertThat(during.book().opensAt()).isEqualTo(h.until());
    assertThat(replay.quote("S0", day(10, 110), reserved).book().opensAt())
        .isEqualTo(h.until().plusMillis(BvmtReplay.SUSPENSION_REOPENING_MS));
    assertThat(replay.quote("S9", h.until().plusMillis(1), free).book().phase()).isEqualTo(MarketQuote.Phase.AUCTION);
    assertThat(replay.quote("S0", h.until().plusMillis(1), reserved).book().phase())
        .isEqualTo(MarketQuote.Phase.RESERVED);
  }

  @Test
  void noCircuitBreakerBeforeTheTwentyTwentyOnePlatform() {
    // the same market in 2020: the circuit breaker came with the 2021 platform (CMF communiqué of 25/03/2021)
    List<LocalDate> before = weekdays(LocalDate.of(2020, 2, 3), 40);
    Map<String, List<SessionBar>> bars = new HashMap<>();
    for (int k = 0; k < SHARES; k++) {
      List<SessionBar> list = new ArrayList<>();
      for (LocalDate d : before) list.add(new SessionBar(d, 10_000, 10_000, 10_000, 1_000));
      bars.put("S" + k, list);
    }
    BvmtReplay replay = BvmtReplay.of(before, bars);
    Instant at = day(10, 100);
    assertThat(CircuitBreaker.scan(replay, at, day(12, 0), shock(at, -0.06, 0), List.of())).isEmpty();
    // and in 2024, the same fall stops the market
    assertThat(CircuitBreaker.scan(replay(), at, day(12, 0), shock(at, -0.06, 0), List.of())).isNotEmpty();
  }

  @Test
  void anIndexDownFivePercentEndsTheSessionAtTheLastPrice() {
    BvmtReplay replay = replay();
    // session 20 rises 3 % within the session; a −7 % shock early in it stops at the −6 % threshold
    Instant at = day(20, 20);
    var shocks = shock(at, -0.07, 0);
    List<CircuitBreaker.Halt> halts = CircuitBreaker.scan(replay, at, day(22, 0), shocks, List.of());
    assertThat(halts).hasSize(1);
    CircuitBreaker.Halt h = halts.get(0);
    assertThat(h.level()).isEqualTo(2);
    assertThat(h.until()).isEqualTo(day(21, 0));
    List<Footprint> fp = with(shocks.get("S3"), h);
    double last = replay.quote("S3", h.at(), shocks.get("S3")).book().last();
    // suspended to the end of the session, which closes at the last price before the suspension...
    MarketQuote closing = replay.quote("S3", day(20, 287), fp);
    assertThat(closing.book().phase()).isEqualTo(MarketQuote.Phase.SUSPENDED);
    assertThat(closing.book().opensAt()).isEqualTo(day(21, 0));
    assertThat(closing.book().last()).isEqualTo(last);
    // ...which is the next session's reference price, not the replayed close
    assertThat(replay.reference("S3", day(21, 10), fp)).isCloseTo(last, within(1e-6));
    assertThat(replay.reference("S3", day(21, 10), shocks.get("S3"))).isNotCloseTo(last, within(BvmtReplay.TICK * 1.0));
  }

  private static List<Footprint> with(List<Footprint> own, CircuitBreaker.Halt h) {
    List<Footprint> all = new ArrayList<>(own);
    all.add(h.footprint());
    return all;
  }

  private static List<LocalDate> weekdays(LocalDate from, int n) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; out.size() < n; d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    }
    return out;
  }
}
