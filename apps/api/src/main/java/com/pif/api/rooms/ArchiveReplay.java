package com.pif.api.rooms;

import com.pif.api.finance.Money;
import com.pif.api.market.MarketDataWarehouseRepository.Bar;
import com.pif.api.rooms.CrisisTimelineCatalog.Brief;
import com.pif.api.rooms.CrisisTimelineCatalog.EpisodePack;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Price path for an Archive room, clipped to the simulation clock (no look-ahead). */
public final class ArchiveReplay {

  private ArchiveReplay() {}

  /** Public reference closes when the warehouse has no series. Labeled REFERENCE, not a live tick. */
  private static final Map<String, List<Anchor>> ANCHORS = Map.of(
      "COVID_2020", List.of(
          new Anchor("2020-02-19", 3386),
          new Anchor("2020-02-24", 3226),
          new Anchor("2020-02-28", 2954),
          new Anchor("2020-03-09", 2746),
          new Anchor("2020-03-12", 2480),
          new Anchor("2020-03-16", 2386),
          new Anchor("2020-03-18", 2398),
          new Anchor("2020-03-23", 2237),
          new Anchor("2020-03-26", 2630),
          new Anchor("2020-04-09", 2790),
          new Anchor("2020-04-17", 2875),
          new Anchor("2020-04-30", 2912)),
      "GFC_2008", List.of(
          new Anchor("2008-09-02", 1278),
          new Anchor("2008-09-15", 1192),
          new Anchor("2008-09-29", 1106),
          new Anchor("2008-10-10", 899),
          new Anchor("2008-11-20", 752),
          new Anchor("2009-03-09", 677),
          new Anchor("2009-06-30", 919)),
      "BEAR_2022", List.of(
          new Anchor("2022-01-03", 4796),
          new Anchor("2022-06-16", 3667),
          new Anchor("2022-10-12", 3577),
          new Anchor("2022-12-30", 3839)));

  private record Anchor(String date, double close) {}

  public static Map<String, Object> build(EpisodePack pack, LocalDate clock, String symbol, String source, List<Bar> bars) {
    LocalDate from = LocalDate.parse(pack.start());
    LocalDate end = LocalDate.parse(pack.end());
    LocalDate to = clock == null ? from : (clock.isAfter(end) ? end : clock);
    if (to.isBefore(from)) to = from;

    List<Map<String, Object>> points = bars != null && bars.size() >= 2
        ? fromBars(bars, from, to)
        : fromAnchors(pack.id(), from, to);

    String usedSource = bars != null && bars.size() >= 2 ? source : "REFERENCE";
    String usedSymbol = "REFERENCE".equals(usedSource) ? "SPX" : symbol;

    double peak = 0;
    double last = 0;
    double trough = Double.POSITIVE_INFINITY;
    for (Map<String, Object> p : points) {
      double c = ((Number) p.get("close")).doubleValue();
      if (peak == 0) peak = c;
      peak = Math.max(peak, c);
      trough = Math.min(trough, c);
      last = c;
    }
    double drawdown = peak > 0 ? (last / peak - 1.0) * 100.0 : 0;
    double maxDd = peak > 0 && trough < Double.POSITIVE_INFINITY ? (trough / peak - 1.0) * 100.0 : 0;

    List<Map<String, Object>> shocks = new ArrayList<>();
    Brief next = null;
    for (Brief b : pack.briefs()) {
      LocalDate d = LocalDate.parse(b.date());
      if (!d.isAfter(to)) shocks.add(b.toJson());
      else if (next == null) next = b;
    }

    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", usedSymbol);
    m.put("source", usedSource);
    m.put("from", from.toString());
    m.put("to", to.toString());
    m.put("simClockDate", to.toString());
    m.put("episodeId", pack.id());
    m.put("episodeTitle", pack.titleFr());
    m.put("points", points);
    m.put("shocks", shocks);
    m.put("nextShock", next == null ? null : next.toJson());
    m.put("drawdownFromPeakPct", Math.round(drawdown * 10.0) / 10.0);
    m.put("maxDrawdownPct", Math.round(maxDd * 10.0) / 10.0);
    m.put("disclaimer", "REFERENCE".equals(usedSource)
        ? "Courbe de référence pédagogique (repères publics S&P), bornée à l’horloge — pas un flux live."
        : "Clôtures historiques warehouse, bornées à l’horloge de la salle — pas un marché en direct.");
    return m;
  }

  private static List<Map<String, Object>> fromBars(List<Bar> bars, LocalDate from, LocalDate to) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Bar b : bars) {
      if (b.sessionDate().isBefore(from) || b.sessionDate().isAfter(to)) continue;
      double open = Money.fromAmount(b.open());
      double high = Money.fromAmount(b.high());
      double low = Money.fromAmount(b.low());
      double close = Money.fromAmount(b.close());
      if (close <= 0) continue;
      out.add(point(b.sessionDate(), open > 0 ? open : close, high > 0 ? high : close, low > 0 ? low : close, close));
    }
    return out;
  }

  private static List<Map<String, Object>> fromAnchors(String episodeId, LocalDate from, LocalDate to) {
    List<Anchor> anchors = ANCHORS.getOrDefault(episodeId, ANCHORS.get("COVID_2020"));
    List<Anchor> clipped = new ArrayList<>();
    for (Anchor a : anchors) {
      LocalDate d = LocalDate.parse(a.date());
      if (!d.isBefore(from) && !d.isAfter(to)) clipped.add(a);
    }
    if (clipped.isEmpty()) {
      Anchor first = anchors.get(0);
      clipped.add(new Anchor(from.toString(), first.close()));
    }
    List<Map<String, Object>> out = new ArrayList<>();
    if (clipped.size() == 1) {
      Anchor only = clipped.get(0);
      LocalDate day = LocalDate.parse(only.date());
      for (int d = 8; d >= 0; d--) {
        out.add(point(day.minusDays(d), only.close(), only.close(), only.close(), only.close()));
      }
      return out;
    }
    for (int i = 0; i < clipped.size(); i++) {
      Anchor a = clipped.get(i);
      LocalDate start = LocalDate.parse(a.date());
      double startPx = a.close();
      if (i == clipped.size() - 1) {
        out.add(point(start, startPx, startPx, startPx, startPx));
        break;
      }
      Anchor b = clipped.get(i + 1);
      LocalDate end = LocalDate.parse(b.date());
      long days = Math.max(1, ChronoUnit.DAYS.between(start, end));
      for (int d = 0; d < days; d++) {
        LocalDate day = start.plusDays(d);
        if (day.isAfter(to)) return out;
        double t = d / (double) days;
        double close = startPx + (b.close() - startPx) * t;
        double prev = out.isEmpty() ? close : ((Number) out.get(out.size() - 1).get("close")).doubleValue();
        out.add(point(day, prev, Math.max(prev, close), Math.min(prev, close), close));
      }
    }
    return out;
  }

  private static Map<String, Object> point(LocalDate day, double open, double high, double low, double close) {
    Map<String, Object> p = new LinkedHashMap<>();
    String at = day + "T15:00:00Z";
    p.put("at", at);
    p.put("mid", round3(close));
    p.put("open", round3(open));
    p.put("high", round3(high));
    p.put("low", round3(low));
    p.put("close", round3(close));
    return p;
  }

  private static double round3(double v) {
    return Math.round(v * 1000.0) / 1000.0;
  }
}
