package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchiveReplayTest {

  @Test
  void covidPathStaysAtThePeakUntilTheClockMoves() {
    var pack = CrisisTimelineCatalog.get("COVID_2020");
    var early = ArchiveReplay.build(pack, LocalDate.parse("2020-02-19"), "SPX", "REFERENCE", List.of());
    assertThat(early.get("to")).isEqualTo("2020-02-19");
    assertThat(((Number) early.get("drawdownFromPeakPct")).doubleValue()).isEqualTo(0.0);
    assertThat(early.get("nextShock")).isNotNull();
  }

  @Test
  void covidTroughIsVisibleOnceTheClockReachesMarch23() {
    var pack = CrisisTimelineCatalog.get("COVID_2020");
    var trough = ArchiveReplay.build(pack, LocalDate.parse("2020-03-23"), "SPX", "REFERENCE", List.of());
    assertThat(((Number) trough.get("maxDrawdownPct")).doubleValue()).isLessThan(-30.0);
    @SuppressWarnings("unchecked")
    var shocks = (List<java.util.Map<String, Object>>) trough.get("shocks");
    assertThat(shocks).anyMatch(s -> "2020-03-23".equals(s.get("date")));
    assertThat(shocks).noneMatch(s -> "2020-03-27".equals(s.get("date")));
  }
}
