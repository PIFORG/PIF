package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CrisisTimelineCatalogTest {

  @Test
  void everyEpisodeIsInTheBvmtDataAndOrdered() {
    // BVMT sessions in base: 2018-01-02 to 2026-10-30 (the history 2018-2021, then the loop).
    for (var pack : CrisisTimelineCatalog.all()) {
      assertThat(pack.start()).isGreaterThanOrEqualTo("2018-01-02");
      assertThat(pack.end()).isLessThanOrEqualTo("2026-10-30");
      assertThat(pack.start()).isLessThan(pack.end());
      for (var b : pack.briefs()) assertThat(b.date()).isBetween(pack.start(), pack.end());
    }
  }

  @Test
  void ukraineEpisodeHasTheInvasionDayAndATrough() {
    var pack = CrisisTimelineCatalog.get("UKRAINE_2022");
    assertThat(pack).isNotNull();
    assertThat(CrisisTimelineCatalog.briefExactlyOn("UKRAINE_2022", "2022-02-24")).isNotNull();
    assertThat(CrisisTimelineCatalog.briefExactlyOn("UKRAINE_2022", "2022-03-09").severity()).isEqualTo("CRITICAL");
    assertThat(CrisisTimelineCatalog.normalizeId("ukraine-2022")).isEqualTo("UKRAINE_2022");
  }

  @Test
  void theCovidCrashIsReplayedFromTheHistory() {
    var pack = CrisisTimelineCatalog.get("COVID_2020");
    assertThat(pack).isNotNull();
    // measure-episodes.py --history: peak 20/02/2020, trough 23/03/2020 (−14.5 %), worst session 16/03 (−3.5 %)
    assertThat(pack.start()).isEqualTo("2020-02-13");
    assertThat(pack.end()).isEqualTo("2020-06-24");
    assertThat(CrisisTimelineCatalog.briefExactlyOn("COVID_2020", "2020-03-23").severity()).isEqualTo("CRITICAL");
    // the BVMT's COVID regime is dated by its notices, as the replay applies it
    assertThat(CrisisTimelineCatalog.briefExactlyOn("COVID_2020", "2020-03-18").bodyFr()).contains("3 %");
    assertThat(com.pif.api.market.BvmtReplay.COVID_REGIME_FROM).hasToString("2020-03-18");
    assertThat(com.pif.api.market.BvmtReplay.COVID_REGIME_UNTIL).hasToString("2020-06-08");
    assertThat(pack.references()).hasSizeGreaterThan(4);
  }

  @Test
  void randomEpisodeIsKnown() {
    String id = CrisisTimelineCatalog.randomEpisodeId(null, "a1b2c3d4e5f6");
    assertThat(CrisisTimelineCatalog.get(id)).isNotNull();
  }

  @Test
  void theSameRoomSaltDrawsTheSameEpisode() {
    String salt = "a1b2c3d4e5f6";
    assertThat(CrisisTimelineCatalog.randomEpisodeId(null, salt))
        .isEqualTo(CrisisTimelineCatalog.randomEpisodeId(null, salt));
    String first = CrisisTimelineCatalog.randomEpisodeId(null, salt);
    assertThat(CrisisTimelineCatalog.randomEpisodeId(first, salt)).isNotEqualTo(first);
  }
}
