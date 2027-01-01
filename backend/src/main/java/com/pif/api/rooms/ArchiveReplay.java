package com.pif.api.rooms;

import com.pif.api.rooms.CrisisTimelineCatalog.Brief;
import com.pif.api.rooms.CrisisTimelineCatalog.EpisodePack;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chart of an Archive room: the replayed BVMT share the player trades, one point per session of the episode, up to
 * the room clock (no look-ahead). The last point is the price in force now; the others are session closes.
 */
public final class ArchiveReplay {

  private ArchiveReplay() {}

  /** One session of the chart, prices in DT. */
  public record Point(LocalDate session, double open, double high, double low, double close) {}

  public static Map<String, Object> build(EpisodePack pack, LocalDate clock, String symbol, List<Point> path) {
    return build(pack, clock, symbol, path, false, false);
  }

  /**
   * {@code hidden}: a surprise episode, whose name stays unknown to the players. {@code over}: the game is finished, so
   * the marks set afterwards (peak, trough) show too.
   */
  public static Map<String, Object> build(EpisodePack pack, LocalDate clock, String symbol, List<Point> path,
      boolean hidden, boolean over) {
    LocalDate from = LocalDate.parse(pack.start());
    LocalDate to = clock == null || clock.isBefore(from) ? from : clock;

    List<Map<String, Object>> points = new ArrayList<>();
    double peak = 0;
    double last = 0;
    double trough = Double.POSITIVE_INFINITY;
    for (Point p : path) {
      if (p.session().isAfter(to)) break;
      points.add(point(p));
      peak = Math.max(peak, p.close());
      trough = Math.min(trough, p.close());
      last = p.close();
    }
    double drawdown = peak > 0 ? (last / peak - 1.0) * 100.0 : 0;
    double maxDd = peak > 0 && trough < Double.POSITIVE_INFINITY ? (trough / peak - 1.0) * 100.0 : 0;

    List<Map<String, Object>> shocks = pack.briefsSeen(to.toString(), over);
    boolean more = !over && pack.briefs().stream().filter(Brief::isNews)
        .anyMatch(b -> LocalDate.parse(b.date()).isAfter(to));

    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", symbol);
    m.put("source", "BVMT_REPLAY");
    m.put("from", from.toString());
    m.put("to", to.toString());
    m.put("simClockDate", to.toString());
    m.put("episodeId", hidden ? null : pack.id());
    m.put("episodeTitle", hidden ? CrisisTimelineCatalog.SURPRISE_TITLE : pack.titleFr());
    m.put("points", points);
    m.put("shocks", shocks);
    // whether something is still to come, never what nor when: the players do not know the future
    m.put("moreEvents", more);
    m.put("drawdownFromPeakPct", Math.round(drawdown * 10.0) / 10.0);
    m.put("maxDrawdownPct", Math.round(maxDd * 10.0) / 10.0);
    m.put("disclaimer", "Séances tunisiennes réelles rejouées sur l'horloge de la salle (cours ajustés des opérations sur "
        + "titres), bornées à la séance en cours : pas un marché en direct.");
    return m;
  }

  private static Map<String, Object> point(Point p) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("date", p.session().toString());
    m.put("at", p.session() + "T15:00:00Z");
    m.put("mid", round3(p.close()));
    m.put("open", round3(p.open()));
    m.put("high", round3(p.high()));
    m.put("low", round3(p.low()));
    m.put("close", round3(p.close()));
    return m;
  }

  private static double round3(double v) {
    return Math.round(v * 1000.0) / 1000.0;
  }
}
