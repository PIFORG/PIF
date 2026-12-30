package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.rooms.ArchiveReplay.Point;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ArchiveReplayTest {

  private static final List<Point> PATH = List.of(
      new Point(LocalDate.parse("2022-02-21"), 10, 10, 10, 10),
      new Point(LocalDate.parse("2022-02-24"), 10, 10, 9.5, 9.6),
      new Point(LocalDate.parse("2022-03-09"), 9.6, 9.6, 9.0, 9.0),
      new Point(LocalDate.parse("2022-05-25"), 9.0, 10.2, 9.0, 10.1));

  @Test
  void theChartStopsAtTheRoomClock() {
    var pack = CrisisTimelineCatalog.get("UKRAINE_2022");
    var early = ArchiveReplay.build(pack, LocalDate.parse("2022-02-24"), "BIAT", PATH);
    assertThat((List<?>) early.get("points")).hasSize(2);
    // 9.6 / 10 − 1 = −4 %: the drawdown so far, nothing of what follows.
    assertThat(((Number) early.get("drawdownFromPeakPct")).doubleValue()).isEqualTo(-4.0);
    @SuppressWarnings("unchecked")
    var shocks = (List<Map<String, Object>>) early.get("shocks");
    assertThat(shocks).anyMatch(s -> "2022-02-24".equals(s.get("date")));
    assertThat(shocks).noneMatch(s -> "2022-03-09".equals(s.get("date")));
    // the day before, something is still to come; neither what nor when is said
    assertThat(ArchiveReplay.build(pack, LocalDate.parse("2022-02-23"), "BIAT", PATH).get("moreEvents")).isEqualTo(true);
    assertThat(early).doesNotContainKey("nextShock");
  }

  @Test
  void aSurpriseEpisodeKeepsItsName() {
    var pack = CrisisTimelineCatalog.get("UKRAINE_2022");
    var hidden = ArchiveReplay.build(pack, LocalDate.parse("2022-02-24"), "BIAT", PATH, true, false);
    assertThat(hidden.get("episodeId")).isNull();
    assertThat(hidden.get("episodeTitle")).isEqualTo(CrisisTimelineCatalog.SURPRISE_TITLE);
  }

  @Test
  @SuppressWarnings("unchecked")
  void theEpisodeTellsNothingOfWhatFollows() {
    var pack = CrisisTimelineCatalog.get("UKRAINE_2022");
    String clock = "2022-02-24";
    var seen = pack.revealed(clock, false, false);
    assertThat(seen).doesNotContainKeys("endDate", "summary", "references");
    assertThat((List<Map<String, Object>>) seen.get("briefs"))
        .isNotEmpty().allMatch(b -> String.valueOf(b.get("date")).compareTo(clock) <= 0);
    assertThat((List<?>) seen.get("phases")).isEmpty();
    assertThat(pack.revealed(clock, true, true).get("title")).isEqualTo(pack.titleFr());
    assertThat((List<Map<String, Object>>) (List<?>) CrisisTimelineCatalog.catalogJson())
        .noneMatch(e -> e.containsKey("briefs") || e.containsKey("summary"));
  }

  @Test
  void thePeakAndTheTroughAreMarkedOnlyAfterwards() {
    var pack = CrisisTimelineCatalog.get("COVID_2020");
    String day = "2020-03-23";
    // while the game runs, the day of the trough is the day of the lockdown, and the peak is a session like another
    assertThat(pack.briefsSeen(day, false)).noneMatch(b -> String.valueOf(b).toLowerCase().contains("creux"))
        .noneMatch(b -> "2020-02-20".equals(b.get("date"))).noneMatch(b -> b.containsKey("lesson"))
        .anyMatch(b -> "Confinement général en Tunisie".equals(b.get("title")));
    assertThat(pack.briefsSeen(day, true)).anyMatch(b -> String.valueOf(b.get("title")).startsWith("Creux"))
        .anyMatch(b -> "2020-02-20".equals(b.get("date")));
    // a slow decline had no news of its own: nothing is told until the end
    assertThat(CrisisTimelineCatalog.get("BVMT_2023_H2").briefsSeen("2024-01-31", false)).isEmpty();
  }

  @Test
  void theTroughShowsOnceReached() {
    var pack = CrisisTimelineCatalog.get("UKRAINE_2022");
    var trough = ArchiveReplay.build(pack, LocalDate.parse("2022-03-09"), "BIAT", PATH);
    assertThat(((Number) trough.get("maxDrawdownPct")).doubleValue()).isEqualTo(-10.0);
    assertThat(trough.get("source")).isEqualTo("BVMT_REPLAY");
  }
}
