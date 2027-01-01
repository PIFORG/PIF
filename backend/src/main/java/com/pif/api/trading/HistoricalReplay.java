package com.pif.api.trading;

import static com.pif.api.trading.TradingViews.dt;

import com.pif.api.data.Db;
import com.pif.api.market.MarketDataWarehouseRepository.Bar;
import com.pif.api.market.Provenance;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Accelerated replay of REAL daily bars (market_price_bars). The payload only reorders and reformats stored
 * sessions: no bar is interpolated, extrapolated or simulated. Clients play it back faster than real time and
 * must label it "rejeu historique".
 */
public final class HistoricalReplay {

  /** Kind exposed to clients; distinct from HISTORICAL (static closes) and FICTIONAL (simulator). */
  public static final String DATA_KIND = "HISTORICAL_REPLAY";
  /** Playback speeds offered: ×N = N recorded sessions per second of playback. */
  public static final List<Integer> SPEEDS = List.of(1, 10, 60);
  public static final int DEFAULT_SPEED = 60;
  /** Bars stored with only a close (e.g. the US 30-year archive): open/high/low are not sent, never invented. */
  public static final String CLOSE_ONLY = "CLOSE_ONLY";
  /** Upper bound on bars per payload (~20 years of sessions). Older sessions are dropped first. */
  public static final int MAX_BARS = 5000;

  private HistoricalReplay() {}

  /**
   * Builds the replay payload from warehouse bars.
   *
   * @param bars real bars in any order; sorted by session date and de-duplicated (last one wins)
   */
  public static Map<String, Object> payload(String symbol, String currency, List<Bar> bars, Provenance provenance) {
    return payload(symbol, currency, bars, provenance, DEFAULT_SPEED);
  }

  /** Delay between two bars at speed ×N (×60 → 16 ms, ×10 → 100 ms, ×1 → 1000 ms). */
  public static int intervalMs(int speed) {
    return Math.max(1, 1000 / Math.max(1, speed));
  }

  public static Map<String, Object> payload(String symbol, String currency, List<Bar> bars, Provenance provenance,
      int speed) {
    List<Bar> ordered = chronological(bars);
    if (ordered.size() > MAX_BARS) ordered = ordered.subList(ordered.size() - MAX_BARS, ordered.size());
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", symbol);
    m.put("dataKind", DATA_KIND);
    m.put("resolution", "1d");
    m.put("currency", currency);
    m.put("provenance", provenance.toJson());
    m.put("source", ordered.isEmpty() ? null : ordered.get(ordered.size() - 1).sourceId());
    m.put("from", ordered.isEmpty() ? null : ordered.get(0).sessionDate().toString());
    m.put("to", ordered.isEmpty() ? null : ordered.get(ordered.size() - 1).sessionDate().toString());
    m.put("count", ordered.size());
    m.put("speed", speed);
    m.put("speeds", SPEEDS);
    m.put("intervalMs", intervalMs(speed));
    m.put("disclaimer", "Rejeu accéléré de clôtures journalières réelles enregistrées. "
        + "Aucune barre n'est inventée ; ce n'est ni un flux en direct ni une prévision.");
    m.put("points", ordered.stream().map(HistoricalReplay::point).toList());
    return m;
  }

  static List<Bar> chronological(List<Bar> bars) {
    List<Bar> sorted = new ArrayList<>(bars);
    sorted.sort(Comparator.comparing(Bar::sessionDate));
    List<Bar> out = new ArrayList<>(sorted.size());
    for (Bar b : sorted) {
      if (!out.isEmpty() && out.get(out.size() - 1).sessionDate().equals(b.sessionDate())) {
        out.set(out.size() - 1, b);
      } else {
        out.add(b);
      }
    }
    return out;
  }

  /** Same shape as a history point: OHLC in DT, mid = close, session close stamped 15:00 UTC. */
  static Map<String, Object> point(Bar b) {
    Instant at = sessionInstant(b.sessionDate());
    Map<String, Object> point = new LinkedHashMap<>();
    point.put("at", Db.iso(at));
    point.put("mid", dt(b.close()));
    if (!CLOSE_ONLY.equals(b.quality())) {
      point.put("open", dt(b.open()));
      point.put("high", dt(b.high()));
      point.put("low", dt(b.low()));
    }
    point.put("close", dt(b.close()));
    if (b.volume() != null) point.put("volume", b.volume());
    return point;
  }

  static Instant sessionInstant(LocalDate d) {
    return d.atTime(15, 0).toInstant(ZoneOffset.UTC);
  }
}
