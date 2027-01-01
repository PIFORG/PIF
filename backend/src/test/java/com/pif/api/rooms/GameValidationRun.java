package com.pif.api.rooms;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.SimulatedMarketProvider;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * Validation of the simulator (docs/CHECKLIST.md, section 3): plays {@value #GAMES} Arena games with the rooms' own
 * code and writes their prices, next to the real prices of the same sessions, for
 * market-data/calibration/validate-games.py, which compares their stylized facts (Cont 2001).
 *
 * <p>A game is an Arena room without players: the session drawn with the room's seed (RoomClock.arenaStart), then
 * {@value RoomClock#ARENA_HORIZON} sessions; shocks arrive as in the room's pulse (RoomShock.nextArrival, the
 * Poisson process of rate 0.014 per continuous share and session), each drawn by RoomShock.draw with the same seed
 * and index, stored with its static threshold, and quoted through RoomShock.byShare (displacement, reservation,
 * after-shock) and BvmtReplay.quote, as the room's screen and orders read them.
 *
 * <p>Not a unit test: it runs only when {@code -Dpif.validation.dir=<folder>} names the folder that holds the data
 * exported by validate-games.py (bars.csv, dividends.csv) and receives the series (daily.csv, intraday.csv).
 */
class GameValidationRun {

  static final int GAMES = 100;
  /** Games whose 5-minute prices are written too (the intraday facts). */
  static final int INTRADAY_GAMES = 20;

  @Test
  @EnabledIfSystemProperty(named = "pif.validation.dir", matches = ".+")
  void playTheGames() throws IOException {
    Path dir = Path.of(System.getProperty("pif.validation.dir"));
    BvmtReplay replay = load(dir);
    RoomClock clock = new RoomClock(replay);
    long dayMs = SimulatedMarketProvider.BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;
    int buckets = SimulatedMarketProvider.BUCKETS_PER_DAY;
    try (PrintWriter daily = new PrintWriter(Files.newBufferedWriter(dir.resolve("daily.csv"), StandardCharsets.UTF_8));
        PrintWriter intraday = new PrintWriter(Files.newBufferedWriter(dir.resolve("intraday.csv"),
            StandardCharsets.UTF_8));
        PrintWriter shocks = new PrintWriter(Files.newBufferedWriter(dir.resolve("shocks.csv"), StandardCharsets.UTF_8))) {
      daily.println("game,share,day,session,real,sim");
      intraday.println("game,share,day,period,sim");
      shocks.println("game,share,at,impact");
      for (int g = 1; g <= GAMES; g++) {
        String salt = "validation-" + g;
        LocalDate startDate = clock.arenaStart(salt).orElseThrow();
        Instant start = replay.sessionStart(startDate).orElseThrow();
        Instant end = start.plusMillis(RoomClock.ARENA_HORIZON * dayMs);
        Map<String, Object> state = play(replay, clock, salt, start, end);
        if (state.get("shocks") instanceof List<?> list) {
          for (Object o : list) {
            Map<?, ?> s = (Map<?, ?>) o;
            shocks.printf(Locale.ROOT, "%d,%s,%s,%.8f%n", g, s.get("share"), s.get("at"), (Double) s.get("impact"));
          }
        }
        Map<String, List<BvmtReplay.Footprint>> footprints = RoomShock.byShare(state, null);
        long firstDay = BvmtReplay.dayOf(start);
        for (String share : new TreeSet<>(replay.symbols())) {
          if (!replay.supports(share) || !replay.tradedBy(share, startDate)) continue;
          List<BvmtReplay.Footprint> fp = footprints.getOrDefault(share, List.of());
          for (long d = firstDay; d < firstDay + RoomClock.ARENA_HORIZON; d++) {
            // the close of day d: its last period
            Instant close = Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli()
                + ((d + 1) * buckets - 1) * SimulatedMarketProvider.BUCKET_MS);
            LocalDate session = clock.sessionDate(close);
            if (!replay.tradedBy(share, session)) continue;
            var real = replay.quote(share, close, List.of());
            var sim = replay.quote(share, close, fp);
            if (real == null || sim == null) continue;
            daily.printf(Locale.ROOT, "%d,%s,%d,%s,%.3f,%.3f%n", g, share, d - firstDay, session, real.mid(), sim.mid());
            if (g <= INTRADAY_GAMES && replay.continuous(share, close)) {
              for (int p = 0; p < buckets; p++) {
                Instant at = Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli()
                    + (d * buckets + p) * SimulatedMarketProvider.BUCKET_MS);
                var q = replay.quote(share, at, fp);
                if (q != null) intraday.printf(Locale.ROOT, "%d,%s,%d,%d,%.3f%n", g, share, d - firstDay, p, q.mid());
              }
            }
          }
        }
      }
    }
  }

  /** The shocks of an Arena room between {@code start} and {@code end}, drawn as its pulse draws them. */
  static Map<String, Object> play(BvmtReplay replay, RoomClock clock, String salt, Instant start, Instant end) {
    Map<String, Object> state = new LinkedHashMap<>();
    int tick = 0;
    Instant next = RoomShock.nextArrival(salt, tick + 1, start, candidates(replay, clock, start).size());
    while (next != null && next.isBefore(end)) {
      List<RoomShock.Candidate> candidates = candidates(replay, clock, next);
      Instant after = RoomShock.nextArrival(salt, tick + 2, next, Math.max(1, candidates.size()));
      if (!candidates.isEmpty()) {
        int index = tick + 1;
        RoomShock.Draw d = RoomShock.draw(salt, index, next, candidates);
        Instant reservedUntil = RoomShock.reserves(d.impact()) ? next.plusMillis(BvmtReplay.PROFILE.reservationMs()) : null;
        Map<String, Object> entry = new LinkedHashMap<>(RoomShock.stored(d, null, index, reservedUntil));
        entry.put("limit", clock.staticLimit(d.providerSymbol(), d.at()));
        state = RoomShock.append(state, entry, after);
        tick = index;
      }
      next = after;
    }
    return state;
  }

  /** The shares a shock can hit at {@code at}: quoted and continuous (the room's catalogue lists each once). */
  static List<RoomShock.Candidate> candidates(BvmtReplay replay, RoomClock clock, Instant at) {
    List<RoomShock.Candidate> out = new ArrayList<>();
    for (String s : new TreeSet<>(replay.symbols())) {
      if (clock.continuous(s, at)) out.add(new RoomShock.Candidate(s, s, s));
    }
    return out;
  }

  /** The replay built from the exported data, as BvmtReplay builds it from the database. */
  static BvmtReplay load(Path dir) throws IOException {
    TreeSet<LocalDate> calendar = new TreeSet<>();
    Map<String, List<BvmtReplay.SessionBar>> bars = new TreeMap<>();
    Map<String, String> groups = new HashMap<>();
    try (BufferedReader r = Files.newBufferedReader(dir.resolve("bars.csv"), StandardCharsets.UTF_8)) {
      r.readLine();
      String line;
      while ((line = r.readLine()) != null) {
        String[] f = line.split(",");
        LocalDate date = LocalDate.parse(f[2]);
        if ("11".equals(f[1])) calendar.add(date);
        groups.put(f[0], f[1]);
        bars.computeIfAbsent(f[0], k -> new ArrayList<>()).add(new BvmtReplay.SessionBar(date, Long.parseLong(f[3]),
            Long.parseLong(f[4]), Long.parseLong(f[5]), Long.parseLong(f[6])));
      }
    }
    Map<String, Map<LocalDate, Long>> dividends = new HashMap<>();
    try (BufferedReader r = Files.newBufferedReader(dir.resolve("dividends.csv"), StandardCharsets.UTF_8)) {
      r.readLine();
      String line;
      while ((line = r.readLine()) != null) {
        String[] f = line.split(",");
        dividends.computeIfAbsent(f[0], k -> new HashMap<>()).put(LocalDate.parse(f[1]), Long.parseLong(f[2]));
      }
    }
    return BvmtReplay.of(List.copyOf(calendar), bars, dividends, groups);
  }
}
