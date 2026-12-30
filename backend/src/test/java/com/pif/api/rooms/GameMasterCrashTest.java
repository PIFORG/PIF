package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The game master's crash follows the measured market model and its review measures what players did. */
class GameMasterCrashTest {

  private static final Instant T = Instant.parse("2026-03-01T10:00:00Z");

  @Test
  void aMarketCrashMovesEachShareByItsMeasuredBeta() {
    // β measured for the 85 replayed shares (crash-betas.py), BIAT among them
    assertThat(GameMasterCrash.beta("TN0001800457")).isBetween(0.1, 2.0);
    // −10 % for the market, β = 1.2: ln(0.9) × 1.2 / β̄ in log, β̄ the mean β of the index's shares (0.734)
    assertThat(GameMasterCrash.indexBeta()).isCloseTo(0.734, within(0.001));
    assertThat(GameMasterCrash.marketImpact(1.2, 0.10))
        .isCloseTo(Math.expm1(1.2 / GameMasterCrash.indexBeta() * Math.log(0.9)), within(1e-12));
    // a share of mean β moves as the market
    assertThat(GameMasterCrash.marketImpact(GameMasterCrash.indexBeta(), 0.05)).isCloseTo(-0.05, within(1e-12));
    // a negative β (a share barely traded) does not rise in a crash
    assertThat(GameMasterCrash.marketImpact(-0.3, 0.10)).isZero();
  }

  @Test
  void aFallLargerThanTheThresholdTakesSeveralSessions() {
    assertThat(GameMasterCrash.sessionsToReach(-0.037, 0.06)).isEqualTo(1);
    assertThat(GameMasterCrash.sessionsToReach(-0.30, 0.06)).isEqualTo(6);
    assertThat(GameMasterCrash.sessionsToReach(-0.874, 0.06)).isEqualTo(34);
  }

  @Test
  void theBoundsAreTheWorstFallsMeasured() {
    // the COVID crash, 20/02 → 23/03/2020 (crash-betas.py: the index 2018-2026, history measured October to April)
    assertThat(GameMasterCrash.maxFall("MARKET")).isEqualTo(0.145);
    assertThat(GameMasterCrash.maxFall("SHARE")).isEqualTo(0.874);
    assertThat(GameMasterCrash.MARKERS).allSatisfy(m ->
        assertThat(m.fallPct() / 100).isLessThanOrEqualTo(GameMasterCrash.maxFall(m.scope()) + 1e-9));
  }

  @Test
  void everyReplayedShareHasItsOfficialSector() {
    // the BVMT's classification (bvmt-sectors.csv): BIAT is a bank, SFBT in food and drinks, Tunisair alone
    assertThat(GameMasterCrash.sector("TN0001800457")).isEqualTo("Banques");
    assertThat(GameMasterCrash.sector("TN0001100254")).isEqualTo("Agroalimentaire et boissons");
    assertThat(GameMasterCrash.sector("TN0001200401")).isEqualTo("Voyage et loisirs");
    // 16 sectors, 82 classified shares (3 without a verifiable sector: MIP, SITEX, STS)
    assertThat(GameMasterCrash.sectors()).hasSize(16);
    assertThat(GameMasterCrash.sectors().values().stream().mapToInt(GameMasterCrash.Sector::shares).sum())
        .isEqualTo(82);
    assertThat(GameMasterCrash.sector("TN0007660012")).isNull();
    assertThat(GameMasterCrash.sectors().get("Banques").shares()).isEqualTo(12);
  }

  @Test
  void aSectorCrashMovesTheSectorsIndexByExactlyM() {
    List<String> banks = List.of("TN0001300557", "TN0001600154", "TN0001800457", "TN0001900604", "TN0002200053",
        "TN0002400505", "TN0002600955", "TN0003100609", "TN0003400058", "TN0003600350", "TN0003900107",
        "TN0007200017");
    Map<String, Double> impacts = GameMasterCrash.sectorImpacts(banks, 0.10);
    assertThat(impacts).hasSize(12);
    // the sector's equal-weighted index (mean log return) falls by exactly 10 %
    double meanLog = impacts.values().stream().mapToDouble(Math::log1p).average().orElseThrow();
    assertThat(Math.expm1(meanLog)).isCloseTo(-0.10, within(1e-12));
    // each bank by its measured β against the sector: BTE (1.76) falls more than Wifak (0.13)
    assertThat(impacts.get("TN0001300557")).isLessThan(impacts.get("TN0007200017"));
    assertThat(impacts.values()).allSatisfy(v -> assertThat(v).isLessThanOrEqualTo(0));
    // only the shares quoted on the session count: the index of those falls by M
    Map<String, Double> two = GameMasterCrash.sectorImpacts(List.of("TN0001800457", "TN0003600350"), 0.10);
    assertThat(Math.expm1(two.values().stream().mapToDouble(Math::log1p).average().orElseThrow()))
        .isCloseTo(-0.10, within(1e-12));
    // a share alone in its sector is its index
    assertThat(GameMasterCrash.sectorImpacts(List.of("TN0001200401"), 0.20).get("TN0001200401"))
        .isCloseTo(-0.20, within(1e-12));
  }

  @Test
  void aSectorCrashIsBoundedByTheWorstFallOfItsIndex() {
    assertThat(GameMasterCrash.maxFall("SECTOR", "Banques")).isEqualTo(0.134);
    assertThat(GameMasterCrash.maxFall("SECTOR", "Technologie")).isEqualTo(0.605);
    assertThat(GameMasterCrash.maxFall("SECTOR", "Inconnu")).isZero();
    assertThat(GameMasterCrash.sectors().values()).allSatisfy(sec -> {
      assertThat(sec.worstSession()).isPositive().isLessThanOrEqualTo(sec.worstFall());
      assertThat(sec.worstFall()).isLessThanOrEqualTo(GameMasterCrash.maxFall("SECTOR", sec.name()) + 5e-4);
    });
  }

  @Test
  void aSectorCrashsAfterShockMovesItsSharesTogether() {
    String id = "sect0001";
    Map<String, Object> crash = Map.of("crashId", id, "scope", "SECTOR", "sector", "Banques", "fallPct", 10.0,
        "at", T.toString());
    Map<String, Object> biat = Map.of("at", T.toString(), "share", "TN0001800457", "impact", -0.05, "decay",
        "PERMANENT", "crashId", id, "limit", 0.06);
    Map<String, Object> atb = Map.of("at", T.toString(), "share", "TN0003600350", "impact", -0.10, "decay",
        "PERMANENT", "crashId", id, "limit", 0.06);
    var fp = RoomShock.byShare(Map.of("shocks", List.of(biat, atb), "crashes", List.of(crash)), null);
    var a = fp.get("TN0001800457").subList(1, fp.get("TN0001800457").size());
    var b = fp.get("TN0003600350").subList(1, fp.get("TN0003600350").size());
    assertThat(a).isNotEmpty();
    // one common draw, each share scaled by its own move (c·J²): same sign at every step
    for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
      assertThat(Math.signum(a.get(i).impact())).isEqualTo(Math.signum(b.get(i).impact()));
      assertThat(a.get(i).at()).isEqualTo(b.get(i).at());
    }
  }

  @Test
  void theReviewMeasuresExposureAndTheReactionAtTheEndOfTheWindow() {
    Instant end = T.plusSeconds(2 * 86_400);
    List<GameMasterCrash.Fill> fills = List.of(
        new GameMasterCrash.Fill("BIAT", "BUY", 100, 60.0, T.minusSeconds(3_600)),
        new GameMasterCrash.Fill("BIAT", "SELL", 100, 57.0, T.plusSeconds(600)));
    Map<String, Object> r = GameMasterCrash.review(T, end, Map.of("BIAT", -0.06), Map.of("BIAT", 60.0),
        Map.of("BIAT", 54.0), fills, false);
    assertThat(r.get("reaction")).isEqualTo("SOLD_INTO_FALL");
    assertThat(r.get("exposure")).isEqualTo(6000.0);
    assertThat(r.get("hit")).isEqualTo(-360.0);
    // sold at 57, worth 54 at the end of the window: the sale saved 3 DT a share
    assertThat(r.get("reactionEffect")).isEqualTo(300.0);
  }

  @Test
  void buyingAfterAFalseNewsIsNamedAsSuch() {
    Map<String, Object> r = GameMasterCrash.review(T, T.plusSeconds(86_400), Map.of("SFBT", 0.04),
        Map.of("SFBT", 12.0), Map.of("SFBT", 12.4), List.of(
            new GameMasterCrash.Fill("SFBT", "BUY", 50, 12.6, T.plusSeconds(60))), true);
    assertThat(r.get("reaction")).isEqualTo("BOUGHT_FALSE_NEWS");
    assertThat(r.get("reactionEffect")).isEqualTo(-10.0);
    Map<String, Object> idle = GameMasterCrash.review(T, T.plusSeconds(86_400), Map.of("SFBT", -0.04),
        Map.of(), Map.of(), List.of(), false);
    assertThat(idle.get("reaction")).isEqualTo("NOT_EXPOSED");
  }

  @Test
  void aCrashAimedAtSomePlayersIsSeenByThemOnly() {
    String mine = "11111111-1111-1111-1111-111111111111";
    Map<String, Object> shock = Map.of("at", T.toString(), "share", "TN0001800457", "impact", -0.1,
        "decay", "PERMANENT", "portfolios", List.of(mine));
    Map<String, Object> state = Map.of("shocks", List.of(shock));
    assertThat(RoomShock.byShare(state, java.util.UUID.fromString(mine))).containsKey("TN0001800457");
    assertThat(RoomShock.byShare(state, java.util.UUID.randomUUID())).isEmpty();
    assertThat(RoomShock.byShare(state, null)).isEmpty();
  }
}
