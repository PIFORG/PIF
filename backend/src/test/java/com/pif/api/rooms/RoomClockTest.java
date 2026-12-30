package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.BvmtReplay.SessionBar;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.rooms.MarketRoomsRepository.RoomRow;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Room time = anchor + (now − anchoredAt), forward only, never past the episode's last close. */
class RoomClockTest {

  private static final List<LocalDate> CALENDAR = List.of(LocalDate.parse("2022-02-21"),
      LocalDate.parse("2022-02-22"), LocalDate.parse("2022-02-23"), LocalDate.parse("2022-02-24"),
      LocalDate.parse("2022-02-25"));
  private static final long DAY = Duration.ofDays(1).toMillis();
  private static final Instant EPOCH = SimulatedMarketProvider.SIMULATION_EPOCH;
  private static final Instant REAL = Instant.parse("2026-12-22T19:00:00Z");

  private static RoomClock clock() {
    List<SessionBar> bars = new ArrayList<>();
    for (LocalDate d : CALENDAR) bars.add(new SessionBar(d, 10_100, 9_900, 10_000, 1_000));
    return new RoomClock(BvmtReplay.of(CALENDAR, Map.of("BIAT", bars)));
  }

  private static RoomRow room(String status, Instant anchor, Instant anchoredAt, Instant endedAt) {
    return paced(status, anchor, anchoredAt, endedAt, null);
  }

  private static RoomRow paced(String status, Instant anchor, Instant anchoredAt, Instant endedAt, Integer minutes) {
    return new RoomRow(UUID.randomUUID(), "C", "t", "d", "PRIVATE", "LEARNING", status, UUID.randomUUID(), "{}",
        "HISTORICAL", "UKRAINE_2022", null, null, endedAt, null, 1, 12, null, REAL, anchor, anchoredAt, minutes);
  }

  @Test
  void aPacedRoomPlaysOneSessionInItsRealMinutes() {
    RoomClock c = clock();
    // 20 real minutes per session: k = 72, so 10 real minutes are half a session (12 game hours, 144 periods).
    RoomRow room = paced("ACTIVE", EPOCH, REAL, null, 20);
    assertThat(RoomClock.speed(room)).isEqualTo(72);
    assertThat(c.at(room, "2022-02-25", REAL.plus(Duration.ofMinutes(10)))).isEqualTo(EPOCH.plusMillis(DAY / 2));
    // After 20 minutes the second session opens; a 10-minute BVMT reservation lasts 600 000 / 72 ms ≈ 8.3 s of real time.
    assertThat(c.sessionDate(c.at(room, "2022-02-25", REAL.plus(Duration.ofMinutes(20)))))
        .isEqualTo(LocalDate.parse("2022-02-22"));
    // The pace never carries the room past the episode's last close.
    assertThat(c.at(room, "2022-02-23", REAL.plus(Duration.ofHours(5)))).isEqualTo(EPOCH.plusMillis(3 * DAY - 1));
    // A room without a stored pace keeps the desk's (rooms created before the pace existed).
    assertThat(RoomClock.speed(room("ACTIVE", EPOCH, REAL, null))).isEqualTo(1);
    // Every offered pace divides a day: k is a whole number.
    for (int m : RoomClock.SESSION_MINUTES) assertThat(RoomClock.DESK_SESSION_MINUTES % m).isZero();
  }

  @Test
  void aShareFirstTradedLaterHasNoPriceInTheRoomBeforeThatSession() {
    List<SessionBar> biat = new ArrayList<>();
    List<SessionBar> late = new ArrayList<>();
    for (LocalDate d : CALENDAR) {
      biat.add(new SessionBar(d, 10_100, 9_900, 10_000, 1_000));
      if (!d.isBefore(LocalDate.parse("2022-02-23"))) late.add(new SessionBar(d, 5_050, 4_950, 5_000, 500));
    }
    RoomClock c = new RoomClock(BvmtReplay.of(CALENDAR, Map.of("BIAT", biat, "LATE", late)));
    // 2022-02-22 (game day 1): LATE has not been traded yet, its first close is not carried back into the room.
    assertThat(c.mid("LATE", EPOCH.plusMillis(DAY + 1))).isEmpty();
    assertThat(c.mid("BIAT", EPOCH.plusMillis(DAY + 1))).isPresent();
    // From its first session (2022-02-23, game day 2) it is quoted.
    assertThat(c.mid("LATE", EPOCH.plusMillis(2 * DAY + 1))).isPresent();
  }

  @Test
  void anEpisodeOpensAtTheOpeningOfItsFirstSession() {
    RoomClock c = clock();
    // 2022-02-23 is the third session: loop-0 game day 2.
    assertThat(c.opening(LocalDate.parse("2022-02-23"))).contains(EPOCH.plusMillis(2 * DAY));
    // A date without a session opens on the next one (2022-02-20 → 2022-02-21).
    assertThat(c.opening(LocalDate.parse("2022-02-20"))).contains(EPOCH);
    assertThat(c.opening(LocalDate.parse("2022-03-01"))).isEmpty();
  }

  @Test
  void roomTimeRunsAtTheDeskPaceFromTheStartAndNeverPassesTheEpisodeEnd() {
    RoomClock c = clock();
    Instant anchor = EPOCH.plusMillis(DAY);
    // Lobby: not started, the clock waits at the opening.
    assertThat(c.at(room("LOBBY", anchor, null, null), "2022-02-24", REAL.plusSeconds(3600))).isEqualTo(anchor);
    // Started at REAL: two hours later the room is two hours into the session (24 periods of 5 minutes).
    RoomRow active = room("ACTIVE", anchor, REAL, null);
    assertThat(c.at(active, "2022-02-24", REAL.plus(Duration.ofHours(2)))).isEqualTo(anchor.plus(Duration.ofHours(2)));
    // A pause does not stop the market.
    assertThat(c.at(room("PAUSED", anchor, REAL, null), "2022-02-24", REAL.plus(Duration.ofHours(2))))
        .isEqualTo(anchor.plus(Duration.ofHours(2)));
    // Ten days later: held at the last period of 2022-02-24 (game day 3).
    assertThat(c.at(active, "2022-02-24", REAL.plus(Duration.ofDays(10))))
        .isEqualTo(EPOCH.plusMillis(4 * DAY - 1));
    // Ended: frozen at the end.
    assertThat(c.at(room("ENDED", anchor, REAL, REAL.plusSeconds(600)), "2022-02-24", REAL.plus(Duration.ofDays(1))))
        .isEqualTo(anchor.plusSeconds(600));
  }

  @Test
  void theHostMovesOnlyToTheNextOpeningWithinTheEpisode() {
    RoomClock c = clock();
    Instant midSession = EPOCH.plusMillis(DAY + DAY / 2);
    assertThat(c.nextOpening(midSession, "2022-02-24")).contains(EPOCH.plusMillis(2 * DAY));
    assertThat(c.sessionDate(EPOCH.plusMillis(2 * DAY))).isEqualTo(LocalDate.parse("2022-02-23"));
    assertThat(c.nextOpening(EPOCH.plusMillis(3 * DAY + 10), "2022-02-24")).isEmpty();
  }

  @Test
  void theChartHasOnePointPerSessionUpToNow() {
    RoomClock c = clock();
    var path = c.path("BIAT", LocalDate.parse("2022-02-21"), EPOCH.plusMillis(2 * DAY + 3600_000));
    assertThat(path).extracting(ArchiveReplay.Point::session)
        .containsExactly(CALENDAR.get(0), CALENDAR.get(1), CALENDAR.get(2));
  }
}
