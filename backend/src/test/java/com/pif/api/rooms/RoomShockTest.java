package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.BvmtReplay;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The room shock follows the law measured on BVMT jumps (jump-aftermath.py), drawn from the room's seed. */
class RoomShockTest {

  private static final Instant T0 = Instant.parse("2026-02-01T00:00:00Z");
  private static final long DAY_MS = 24L * 3_600_000L;
  private static final List<RoomShock.Candidate> SHARES = List.of(
      new RoomShock.Candidate("BIAT", "TN0001800457", "BIAT"),
      new RoomShock.Candidate("SFBT", "TN0001100254", "SFBT"),
      new RoomShock.Candidate("SAH", "TNSAH", "SAH"));

  @Test
  void theSameRoomDrawsTheSameShocks() {
    RoomShock.Draw a = RoomShock.draw("salt", 4, T0, SHARES);
    RoomShock.Draw b = RoomShock.draw("salt", 4, T0, SHARES);
    assertThat(a).isEqualTo(b);
    assertThat(RoomShock.nextArrival("salt", 4, T0, 30)).isEqualTo(RoomShock.nextArrival("salt", 4, T0, 30));
  }

  @Test
  void sizesAndDirectionsFollowTheMeasuredDistribution() {
    int n = 20_000;
    int down = 0;
    double sumAbs = 0;
    List<Double> sizes = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      RoomShock.Draw d = RoomShock.draw("law", i, T0, SHARES);
      if (d.impact() < 0) down++;
      double abs = Math.abs(Math.log1p(d.impact()));
      sumAbs += abs;
      sizes.add(abs);
    }
    assertThat(down / (double) n).isCloseTo(RoomShock.NEGATIVE_SHARE, within(0.01));
    sizes.sort(Double::compare);
    // Median |J| = the measured 3.68 %; the drawn sizes stay within the measured range.
    assertThat(sizes.get(n / 2)).isCloseTo(0.0368, within(0.001));
    assertThat(sizes.get(0)).isGreaterThanOrEqualTo(0.0096);
    assertThat(sizes.get(n - 1)).isLessThanOrEqualTo(0.0658);
    assertThat(sumAbs / n).isCloseTo(0.0374, within(0.002));
  }

  @Test
  void arrivalsArePoissonAtTheMeasuredRate() {
    int n = 20_000;
    int shares = 30;
    double total = 0;
    for (int i = 0; i < n; i++) {
      total += (RoomShock.nextArrival("rate", i, T0, shares).toEpochMilli() - T0.toEpochMilli()) / (double) DAY_MS;
    }
    // Mean waiting time 1 / (0.014 × 30) = 2.38 sessions.
    assertThat(total / n).isCloseTo(1 / (RoomShock.RATE_PER_SHARE_PER_SESSION * shares), within(0.05));
    assertThat(RoomShock.nextArrival("rate", 1, T0, 0)).isNull();
  }

  @Test
  void falseNewsFadesOverAYearOtherNewsStays() {
    for (int i = 0; i < 200; i++) {
      RoomShock.Draw d = RoomShock.draw("decay", i, T0, SHARES);
      BvmtReplay.Decay expected = "FALSE".equals(d.news().verification())
          ? BvmtReplay.Decay.ONE_YEAR : BvmtReplay.Decay.PERMANENT;
      assertThat(d.decay()).isEqualTo(expected);
      // The news goes in the direction of the move.
      assertThat(d.news().up()).isEqualTo(d.impact() > 0);
    }
  }

  @Test
  void aShockBeyondTheDynamicThresholdReservesTheShare() {
    assertThat(RoomShock.reserves(-0.025)).isTrue();
    assertThat(RoomShock.reserves(0.015)).isFalse();
  }

  @Test
  void storedShocksComeBackAsEngineFootprints() {
    RoomShock.Draw d = new RoomShock.Draw(T0, "BIAT", "TN0001800457", -0.04, RoomShock.TEMPLATES.get(5));
    Instant reserved = T0.plusSeconds(600);
    Map<String, Object> state = RoomShock.append(null, RoomShock.stored(d, "BIAT", 1, reserved), T0.plusSeconds(3_600));
    // Keyed by the share's code: every catalogue line of BIAT (ticker or ISIN) sees the shock.
    var fps = RoomShock.byShare(state, null).get("TN0001800457");
    // the shock, then its after-shock on the next sessions (AfterShock)
    assertThat(fps.get(0).impact()).isEqualTo(-0.04);
    assertThat(fps.subList(1, fps.size())).allSatisfy(f -> assertThat(f.at()).isAfter(T0));
    assertThat(fps.get(0).reservedUntil()).isEqualTo(reserved);
    assertThat(fps.get(0).decay()).isEqualTo(d.decay());
    assertThat(RoomShock.nextAt(state)).isEqualTo(T0.plusSeconds(3_600));
    Map<String, Object> event = RoomShock.event(d, "BIAT", 1, reserved, "POISSON");
    assertThat(event.get("headline")).asString().contains("BIAT");
    assertThat(event.get("shockPct")).isEqualTo(-4.0);
  }
}
