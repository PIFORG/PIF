package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.data.UserRow;
import com.pif.api.security.AuthUser;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A fictional player's massive order follows the square-root law of the engine and is told by the player's level. */
class MassiveOrderTest {

  private static final Instant T = Instant.parse("2026-03-01T10:00:00Z");

  @Test
  void anOrderOfRTimesTheVolumeMovesThePriceBySigmaRootR() {
    double sigma = 0.015;
    double volume = 10_000;
    double kappa = sigma / Math.sqrt(volume); // κ = Y·σ/√V, Y = 1
    // R = 9: σ·√9 = 4.5 %, up for a buy, down for a sale
    assertThat(MassiveOrder.impact(kappa, 9 * volume, true)).isCloseTo(0.045, within(1e-12));
    assertThat(MassiveOrder.impact(kappa, 9 * volume, false)).isCloseTo(-0.045, within(1e-12));
    // four times the size, twice the move
    assertThat(MassiveOrder.impact(kappa, 36 * volume, true) / MassiveOrder.impact(kappa, 9 * volume, true))
        .isCloseTo(2, within(1e-12));
    // a sale never takes the price to zero
    assertThat(MassiveOrder.impact(1, 4, false)).isGreaterThan(-1);
  }

  @Test
  void theSizesAreTheMeasuredOnesBoundedWhereTheLawWasVerified() {
    assertThat(MassiveOrder.MAX_MULTIPLE).isEqualTo(20);
    assertThat(MassiveOrder.MARKERS).extracting(MassiveOrder.Marker::multiple).containsExactly(2.6, 4.5, 6.8, 12.9);
    assertThat(MassiveOrder.MARKERS).allSatisfy(m -> assertThat(m.multiple()).isLessThanOrEqualTo(MassiveOrder.MAX_MULTIPLE));
  }

  @Test
  void eachLevelIsToldWhatItMayKnow() {
    Map<String, Object> event = new LinkedHashMap<>();
    event.put("headline", "Ordre massif fictif à l'achat sur BIAT : 6,8 × le volume moyen");
    event.put("side", "BUY");
    event.put("quantity", 68_000L);
    event.put("shockPct", 3.9);
    event.put("moves", List.of(Map.of("symbol", "BIAT", "shockPct", 3.9)));
    event.put("byLevel", MassiveOrder.byLevel("BIAT", true, 6.8, 68_000, 0.015, 0.039));

    Map<String, Object> advanced = MarketRoomsService.payloadFor(user("ADVANCED"), event);
    assertThat(advanced.get("headline")).isEqualTo("Volume inhabituel sur BIAT");
    assertThat(advanced).doesNotContainKeys("side", "shockPct", "moves", "quantity", "byLevel");
    assertThat(String.valueOf(advanced.get("body"))).doesNotContain("achat", "achète");

    Map<String, Object> intermediate = MarketRoomsService.payloadFor(user("INTERMEDIATE"), event);
    assertThat(intermediate.get("headline")).isEqualTo("Gros ordre à l'achat sur BIAT");
    assertThat(intermediate).containsKeys("side", "shockPct").doesNotContainKeys("quantity", "byLevel");

    Map<String, Object> beginner = MarketRoomsService.payloadFor(user("BEGINNER"), event);
    assertThat(beginner.get("headline")).isEqualTo("Un gros acheteur fictif entre sur BIAT");
    assertThat(String.valueOf(beginner.get("body"))).contains("68 000 titres", "√6,8", "+3,9 %");
    assertThat(beginner).containsKeys("side", "shockPct", "quantity");

    // an order aimed at other players is not seen at all
    Map<String, Object> aimed = new LinkedHashMap<>(event);
    aimed.put("audienceUserIds", List.of(UUID.randomUUID().toString()));
    assertThat(MarketRoomsService.payloadFor(user("BEGINNER"), aimed)).isNull();
  }

  @Test
  void aMassiveOrderIsATradeItsFootprintDecaysWithoutAfterShock() {
    Map<String, Object> order = Map.of("at", T.toString(), "share", "TN0001800457", "impact", 0.05, "decay", "TRADE",
        "orderId", "ord00001", "limit", 0.06);
    var fp = RoomShock.byShare(Map.of("shocks", List.of(order)), null).get("TN0001800457");
    assertThat(fp).hasSize(1);
    assertThat(fp.get(0).decay()).isEqualTo(com.pif.api.market.BvmtReplay.Decay.TRADE);
    // Bucci et al. (2019): 2/3 of the impact at the session's close
    Instant close = RoomClock.dayStart(T).plusMillis(24L * 3_600_000L);
    assertThat(com.pif.api.market.BvmtReplay.displacement(fp, close)).isCloseTo(0.05 * 2 / 3, within(1e-9));
  }

  @Test
  void anUnknownLevelReadsAsBeginner() {
    assertThat(MassiveOrder.level(null)).isEqualTo("BEGINNER");
    assertThat(MassiveOrder.level("EXPERT")).isEqualTo("BEGINNER");
    assertThat(MassiveOrder.level("ADVANCED")).isEqualTo("ADVANCED");
  }

  private static AuthUser user(String level) {
    UserRow row = new UserRow(UUID.randomUUID(), "a@b.test", "Ada", "Lovelace", "hash", "INVESTOR", level, true,
        Instant.now(), "ACTIVE", 0, null, false, null, null, null, 0, null, Instant.now(), Instant.now(), null, null);
    return new AuthUser(row, UUID.randomUUID());
  }
}
