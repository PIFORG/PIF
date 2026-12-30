package com.pif.api.rooms;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.rooms.MarketRoomsRepository.RoomRow;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Clock of a room replaying BVMT sessions (an Archive episode). The room has its own game instant on the same
 * replay as the desk, in loop 0 (the real prices of the episode, no loop shift):
 * <pre>room time = anchor + k·(now − anchoredAt),   k = 1 440 / (real minutes per session)</pre>
 * One replayed session (a game day of 288 periods of 5 minutes) lasts the room's pace in real minutes, chosen at
 * creation and fixed for the game. k only shortens the time given to the players: the prices are the real path of
 * the session (replayed, not re-drawn), so no σ√Δt rescaling is involved, and every rule that reads the clock
 * (reservation, footprint decay, briefs) runs at the same pace. The clock runs from the moment the host starts the
 * room, and it does not stop: a real market does not wait. The host can only move it forward, to the opening of
 * a later session of the episode. It never passes the close of the episode's last session.
 */
@Component
public class RoomClock {

  private static final long DAY_MS = SimulatedMarketProvider.BUCKETS_PER_DAY * SimulatedMarketProvider.BUCKET_MS;

  /** The desk's pace: one session per real day. */
  public static final int DESK_SESSION_MINUTES = 1_440;
  /**
   * Default pace: the room screen refreshes every 4 s, so a session of 288 periods shown period by period needs
   * 288 × 4 s = 19.2 min; 20 min is the shortest round pace at which a player sees every 5-minute period.
   */
  public static final int DEFAULT_SESSION_MINUTES = 20;
  /** Paces offered at creation (real minutes per session); each divides 1 440, so k is a whole number. */
  public static final List<Integer> SESSION_MINUTES = List.of(10, 20, 60, DESK_SESSION_MINUTES);

  /** k: game time per unit of real time for this room. */
  public static long speed(RoomRow room) {
    Integer m = room.sessionMinutes();
    return m == null || m <= 0 ? 1 : DESK_SESSION_MINUTES / m;
  }

  private final BvmtReplay replay;

  public RoomClock(BvmtReplay replay) {
    this.replay = replay;
  }

  /** Opening of the first session on or after {@code date}, in room time. */
  public Optional<Instant> opening(LocalDate date) {
    return replay.sessionStart(date);
  }

  /** The room's game instant at real instant {@code now}, or null for a room that does not replay BVMT sessions. */
  public Instant at(RoomRow room, String episodeEnd, Instant now) {
    Instant anchor = room.clockAnchor();
    if (anchor == null) return null;
    Instant anchoredAt = room.clockAnchoredAt();
    Instant t = anchor;
    if (anchoredAt != null) {
      Instant realNow = "ENDED".equals(room.status()) && room.simEndedAt() != null ? room.simEndedAt() : now;
      Duration elapsed = Duration.between(anchoredAt, realNow);
      if (!elapsed.isNegative()) t = anchor.plus(elapsed.multipliedBy(speed(room)));
    }
    Instant last = lastInstant(episodeEnd);
    return last != null && t.isAfter(last) ? last : t;
  }

  /** The replayed session date at room time {@code at}. */
  public LocalDate sessionDate(Instant at) {
    return replay.session(at).map(BvmtReplay.Session::date).orElse(null);
  }

  /** Opening of the session after the one in force at {@code at}, if it is still within the episode. */
  public Optional<Instant> nextOpening(Instant at, String episodeEnd) {
    long day = Math.floorDiv(at.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(), DAY_MS);
    Instant next = Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli() + (day + 1) * DAY_MS);
    Instant last = lastInstant(episodeEnd);
    if (last != null && next.isAfter(last)) return Optional.empty();
    if (replay.session(next).map(s -> s.loop() > 0).orElse(true)) return Optional.empty();
    return Optional.of(next);
  }

  /**
   * The share's path over the episode up to room time {@code now}: per session its opening and closing mids (the
   * current session: the mid in force now), in DT. Market prices, without any portfolio's footprint.
   */
  public List<ArchiveReplay.Point> path(String providerSymbol, LocalDate from, Instant now) {
    return path(providerSymbol, from, now, List.of());
  }

  /** Same, displaced by the room's shocks on that share (an Arena room). */
  public List<ArchiveReplay.Point> path(String providerSymbol, LocalDate from, Instant now,
      List<BvmtReplay.Footprint> shocks) {
    List<ArchiveReplay.Point> out = new java.util.ArrayList<>();
    Instant first = opening(from).orElse(null);
    if (first == null || now == null || !replay.supports(providerSymbol)) return out;
    long epoch = SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli();
    for (long start = first.toEpochMilli(); start <= now.toEpochMilli(); start += DAY_MS) {
      Instant open = Instant.ofEpochMilli(start);
      Instant close = Instant.ofEpochMilli(Math.min(start + DAY_MS - 1, now.toEpochMilli()));
      var o = replay.quote(providerSymbol, open, shocks);
      var c = replay.quote(providerSymbol, close, shocks);
      LocalDate session = sessionDate(open);
      if (o == null || c == null || session == null) continue;
      double po = o.last() / 1000.0;
      double pc = c.last() / 1000.0;
      out.add(new ArchiveReplay.Point(session, po, Math.max(po, pc), Math.min(po, pc), pc));
    }
    return out;
  }

  /**
   * The market mid (DT) of a replayed share at room time {@code at}, without any portfolio's footprint; empty if the
   * share had not yet been traded at the BVMT on that session (no real price to replay).
   */
  public Optional<Double> mid(String providerSymbol, Instant at) {
    return mid(providerSymbol, at, List.of());
  }

  /** Same, displaced by the room's shocks on that share. */
  public Optional<Double> mid(String providerSymbol, Instant at, List<BvmtReplay.Footprint> shocks) {
    if (at == null || !replay.supports(providerSymbol)) return Optional.empty();
    if (!replay.tradedBy(providerSymbol, sessionDate(at))) return Optional.empty();
    var q = replay.quote(providerSymbol, at, shocks);
    return q == null ? Optional.empty() : Optional.of(q.mid() / 1000.0);
  }

  /** Whether the share trades continuously on the session at {@code at} (and has been traded by then). */
  public boolean continuous(String providerSymbol, Instant at) {
    return replay.supports(providerSymbol) && replay.tradedBy(providerSymbol, sessionDate(at))
        && replay.continuous(providerSymbol, at);
  }

  /** The share's static threshold on the session at {@code at}. */
  public double staticLimit(String providerSymbol, Instant at) {
    return replay.staticLimit(providerSymbol, at);
  }

  /** Whether the share has a real price on the session at {@code at}. */
  public boolean quoted(String providerSymbol, Instant at) {
    return replay.supports(providerSymbol) && replay.tradedBy(providerSymbol, sessionDate(at));
  }

  /** The session's reference price at {@code at} (DT): the previous close as these shocks left it. */
  public double reference(String providerSymbol, Instant at, List<BvmtReplay.Footprint> shocks) {
    return replay.reference(providerSymbol, at, shocks) / 1000.0;
  }

  /** The circuit-breaker suspensions the room's index triggers between {@code from} and {@code to}. */
  public List<CircuitBreaker.Halt> breaches(Instant from, Instant to, java.util.Map<String, List<BvmtReplay.Footprint>> shocks,
      List<CircuitBreaker.Halt> known) {
    return CircuitBreaker.scan(replay, from, to, shocks, known);
  }

  /** The room's index move (log, from the previous close) at {@code at}, as this view of the market has it. */
  public java.util.OptionalDouble indexMove(Instant at, RoomShock.RoomShocks view) {
    if (at == null) return java.util.OptionalDouble.empty();
    return CircuitBreaker.indexMove(replay, at, view.byShare(), view.suspensions());
  }

  /** The start of the room day holding {@code at}. */
  public static Instant dayStart(Instant at) {
    long epoch = SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli();
    return Instant.ofEpochMilli(epoch + Math.floorDiv(at.toEpochMilli() - epoch, DAY_MS) * DAY_MS);
  }

  /** Sessions an Arena room has before it, at least: the horizon of the Archive episodes (63 sessions). */
  public static final int ARENA_HORIZON = 63;

  /**
   * First session of an Arena room: drawn uniformly with the room's seed among the sessions followed by at least
   * {@link #ARENA_HORIZON} others, so the players cannot recognise a date and the room never runs out of data.
   */
  public Optional<LocalDate> arenaStart(String salt) {
    List<LocalDate> calendar = replay.calendar();
    int choices = calendar.size() - ARENA_HORIZON;
    if (choices <= 0) return Optional.empty();
    int i = new java.util.Random((salt == null ? "arena" : salt).hashCode() * 31L + 17).nextInt(choices);
    return Optional.of(calendar.get(i));
  }

  /**
   * Hamilton regime of each session: the smoothed probability of the turbulent state of the two-state model fitted
   * on the index (market-data/calibration/calibrate.py, step 9; σ turbulent = 2.0 × σ calm).
   */
  private static final java.util.Map<LocalDate, Double> TURBULENT = loadRegimes();

  /** Whether the Hamilton model puts the session in the calm regime (turbulent probability below one half). */
  public static boolean calm(LocalDate session) {
    Double p = TURBULENT.get(session);
    return p != null && p < 0.5;
  }

  /**
   * First session of a Forecast room of {@code sessions} sessions: drawn uniformly with the room's seed among the
   * sessions followed by enough others, and, when {@code calm}, among those whose whole stretch is in the calm regime.
   */
  public Optional<LocalDate> forecastStart(String salt, int sessions, boolean calm) {
    List<LocalDate> calendar = replay.calendar();
    List<Integer> choices = new java.util.ArrayList<>();
    for (int i = 0; i + sessions <= calendar.size(); i++) {
      if (calm && !calmStretch(calendar, i, sessions)) continue;
      choices.add(i);
    }
    if (choices.isEmpty()) return Optional.empty();
    int pick = new java.util.Random((salt == null ? "forecast" : salt).hashCode() * 31L + 29).nextInt(choices.size());
    return Optional.of(calendar.get(choices.get(pick)));
  }

  private static boolean calmStretch(List<LocalDate> calendar, int from, int sessions) {
    for (int i = from; i < from + sessions; i++) if (!calm(calendar.get(i))) return false;
    return true;
  }

  /** The session {@code n} sessions after {@code date} (or the last one). */
  public LocalDate sessionsAfter(LocalDate date, int n) {
    List<LocalDate> calendar = replay.calendar();
    int p = java.util.Collections.binarySearch(calendar, date);
    if (p < 0) p = -p - 1;
    return calendar.isEmpty() ? date : calendar.get(Math.max(0, Math.min(calendar.size() - 1, p + n)));
  }

  /** V: the share's mean daily volume over the 21 sessions before the one at {@code at} (shares). */
  public double meanVolume(String providerSymbol, Instant at) {
    return replay.meanVolume(providerSymbol, at);
  }

  /** κ = Y·σ/√V of the latent book on the session at {@code at}. */
  public double kappa(String providerSymbol, Instant at) {
    return replay.kappa(providerSymbol, at);
  }

  private static java.util.Map<LocalDate, Double> loadRegimes() {
    java.util.Map<LocalDate, Double> out = new java.util.HashMap<>();
    var in = RoomClock.class.getResourceAsStream("/market/bvmt-regimes.csv");
    if (in == null) return out;
    try (var r = new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
      String line;
      while ((line = r.readLine()) != null) {
        if (line.isBlank() || line.startsWith("session")) continue;
        String[] f = line.split(",");
        out.put(LocalDate.parse(f[0].trim()), Double.parseDouble(f[1].trim()));
      }
    } catch (java.io.IOException e) {
      return out;
    }
    return out;
  }

  /** The session {@code n} sessions before {@code date} (or the first one). */
  public LocalDate sessionsBefore(LocalDate date, int n) {
    List<LocalDate> calendar = replay.calendar();
    int p = java.util.Collections.binarySearch(calendar, date);
    if (p < 0) p = -p - 1;
    return calendar.isEmpty() ? date : calendar.get(Math.max(0, Math.min(calendar.size() - 1, p) - n));
  }

  /** The last replayed session (an Arena room may run until the data ends). */
  public Optional<LocalDate> lastSession() {
    List<LocalDate> calendar = replay.calendar();
    return calendar.isEmpty() ? Optional.empty() : Optional.of(calendar.get(calendar.size() - 1));
  }

  public boolean replays(String providerSymbol) {
    return replay.supports(providerSymbol);
  }

  /** The last period of the episode's last session (its closing auction), or null without an end date. */
  /** The room's last instant: the last period of the session {@code episodeEnd} (null without an end). */
  public Instant endOf(String episodeEnd) {
    return lastInstant(episodeEnd);
  }

  private Instant lastInstant(String episodeEnd) {
    if (episodeEnd == null) return null;
    // the whole stored calendar: an episode of the history (2018-2021) ends on a negative game day
    List<LocalDate> calendar = replay.history();
    LocalDate end = LocalDate.parse(episodeEnd);
    int p = java.util.Collections.binarySearch(calendar, end);
    if (p < 0) p = -p - 2; // last session on or before the end
    if (p < 0) return null;
    long day = p + replay.firstDay();
    return Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli() + (day + 1) * DAY_MS - 1);
  }
}
