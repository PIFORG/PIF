package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CrisisTimelineCatalogTest {

  @Test
  void covidPackHasPeakTroughAndVixBriefs() {
    var pack = CrisisTimelineCatalog.get("COVID_2020");
    assertThat(pack).isNotNull();
    assertThat(pack.start()).isEqualTo("2020-02-19");
    assertThat(pack.phases()).hasSizeGreaterThanOrEqualTo(4);
    assertThat(CrisisTimelineCatalog.briefExactlyOn("COVID_2020", "2020-03-16")).isNotNull();
    assertThat(CrisisTimelineCatalog.briefExactlyOn("COVID_2020", "2020-03-23")).isNotNull();
  }

  @Test
  void normalizesCovidAliases() {
    assertThat(CrisisTimelineCatalog.normalizeId("covid-2020")).isEqualTo("COVID_2020");
    assertThat(CrisisTimelineCatalog.normalizeId("COVID_2020")).isEqualTo("COVID_2020");
  }

  @Test
  void randomEpisodeIsKnown() {
    String id = CrisisTimelineCatalog.randomEpisodeId(null);
    assertThat(CrisisTimelineCatalog.get(id)).isNotNull();
  }
}
