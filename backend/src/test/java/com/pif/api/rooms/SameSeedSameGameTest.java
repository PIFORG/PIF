package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.SimulatedMarketProvider;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Same seed, same game (docs/CHECKLIST.md, section 3): an Arena game is a pure function of its seed and of the
 * players' orders. Played twice, on two engines built apart (no shared cache), it gives the same shocks, the same
 * after-shocks and the same quote at every period; another seed gives another game. The game is played as the room's
 * pulse plays it (GameValidationRun.play: RoomClock.arenaStart, RoomShock.nextArrival / draw, RoomShock.byShare,
 * BvmtReplay.quote), on a synthetic market of 30 shares over 400 sessions.
 */
class SameSeedSameGameTest {

  private static final int SHARES = 30;
  private static final int SESSIONS = 400;
  private static final long DAY_MS = SimulatedMarketProvider.BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;

  @Test
  void theSameSeedPlaysTheSameGame() {
    Game a = play(engine(), "partie-42", List.of());
    Game b = play(engine(), "partie-42", List.of());
    assertThat(a.state()).isEqualTo(b.state());
    assertThat(a.shocks()).isPositive();
    assertThat(a.quotes()).isEqualTo(b.quotes());
  }

  @Test
  void anotherSeedPlaysAnotherGame() {
    Game a = play(engine(), "partie-42", List.of());
    Game c = play(engine(), "partie-43", List.of());
    assertThat(c.state()).isNotEqualTo(a.state());
    assertThat(c.quotes()).isNotEqualTo(a.quotes());
  }

  @Test
  void theSameOrdersOnTheSameSeedGiveTheSamePrices() {
    // a player's trade is a footprint of the portfolio: same seed and same orders, same market for that player
    BvmtReplay replay = engine();
    RoomClock clock = new RoomClock(replay);
    Instant start = replay.sessionStart(clock.arenaStart("partie-42").orElseThrow()).orElseThrow();
    List<BvmtReplay.Footprint> orders = List.of(
        new BvmtReplay.Footprint(start.plusMillis(DAY_MS + 3_600_000L), 0.012),
        new BvmtReplay.Footprint(start.plusMillis(5 * DAY_MS + 7_200_000L), -0.02, start.plusMillis(5 * DAY_MS + 7_800_000L)));
    Game a = play(replay, "partie-42", orders);
    Game b = play(engine(), "partie-42", orders);
    Game none = play(engine(), "partie-42", List.of());
    assertThat(a.quotes()).isEqualTo(b.quotes());
    assertThat(a.quotes()).isNotEqualTo(none.quotes());
  }

  /** What a game leaves: its stored state and the mid of every share at every hour of its sessions. */
  record Game(Map<String, Object> state, int shocks, List<Double> quotes) {}

  /** One Arena game of {@link RoomClock#ARENA_HORIZON} sessions; {@code orders} hit share S00 for the player. */
  static Game play(BvmtReplay replay, String salt, List<BvmtReplay.Footprint> orders) {
    RoomClock clock = new RoomClock(replay);
    Instant start = replay.sessionStart(clock.arenaStart(salt).orElseThrow()).orElseThrow();
    Instant end = start.plusMillis(RoomClock.ARENA_HORIZON * DAY_MS);
    Map<String, Object> state = GameValidationRun.play(replay, clock, salt, start, end);
    Map<String, List<BvmtReplay.Footprint>> footprints = new HashMap<>(RoomShock.byShare(state, null));
    if (!orders.isEmpty()) {
      List<BvmtReplay.Footprint> own = new ArrayList<>(footprints.getOrDefault("S00", List.of()));
      own.addAll(orders);
      footprints.put("S00", own);
    }
    List<Double> quotes = new ArrayList<>();
    for (String share : new TreeSet<>(replay.symbols())) {
      List<BvmtReplay.Footprint> fp = footprints.getOrDefault(share, List.of());
      for (long t = start.toEpochMilli(); t < end.toEpochMilli(); t += 3_600_000L) {
        MarketQuote q = replay.quote(share, Instant.ofEpochMilli(t), fp);
        quotes.add(q == null ? Double.NaN : q.mid());
        quotes.add(q == null ? Double.NaN : q.bid());
        quotes.add(q == null ? Double.NaN : q.ask());
      }
    }
    int shocks = state.get("shocks") instanceof List<?> l ? l.size() : 0;
    return new Game(state, shocks, quotes);
  }

  /** A synthetic market, built anew at each call (no cache shared between two games). */
  static BvmtReplay engine() {
    List<LocalDate> calendar = new ArrayList<>();
    for (LocalDate d = LocalDate.of(2023, 1, 2); calendar.size() < SESSIONS; d = d.plusDays(1)) {
      if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) calendar.add(d);
    }
    SplittableRandom rng = new SplittableRandom(2026);
    Map<String, List<BvmtReplay.SessionBar>> bars = new HashMap<>();
    for (int i = 0; i < SHARES; i++) {
      List<BvmtReplay.SessionBar> series = new ArrayList<>();
      double close = 5_000 + 1_000 * i;
      for (LocalDate d : calendar) {
        close *= Math.exp(0.015 * rng.nextGaussian());
        long c = Math.round(close / 10) * 10;
        long range = Math.max(10, Math.round(c * 0.01 * (1 + rng.nextDouble()) / 10) * 10);
        series.add(new BvmtReplay.SessionBar(d, c + range, c - range, c, 1_000 + rng.nextInt(5_000)));
      }
      bars.put(String.format("S%02d", i), series);
    }
    return BvmtReplay.of(calendar, bars);
  }
}
