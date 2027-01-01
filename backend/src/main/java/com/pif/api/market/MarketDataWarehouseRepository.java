package com.pif.api.market;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read-side access to the market data warehouse (CMF / Stooq / RSS / crises). */
@Repository
public class MarketDataWarehouseRepository {

  private final JdbcClient jdbc;

  public MarketDataWarehouseRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public boolean tablesPresent() {
    Integer n = jdbc.sql(
            "SELECT COUNT(*)::int FROM information_schema.tables WHERE table_schema = ANY (current_schemas(false)) AND table_name='market_price_bars'")
        .query(Integer.class).single();
    return n != null && n > 0;
  }

  public record Bar(LocalDate sessionDate, long open, long high, long low, long close, Long volume, String quality,
      String sourceId) {}

  public Optional<Bar> latestBar(String sourceSymbol) {
    return jdbc.sql("""
        SELECT session_date, open_millimes, high_millimes, low_millimes, close_millimes, volume, quality_flag, source_id
        FROM market_price_bars
        WHERE source_symbol = :sym
        ORDER BY session_date DESC
        LIMIT 1
        """)
        .param("sym", sourceSymbol)
        .query(this::bar)
        .optional();
  }

  /**
   * Latest close (+ previous session close) for many source symbols in one round-trip.
   * Used by the market tape / instrument list so real warehouse names are not left quote-less.
   */
  public record LatestQuote(Bar latest, Long previousCloseMillimes) {}

  public Map<String, LatestQuote> latestQuotesBySourceSymbols(List<String> sourceSymbols) {
    Map<String, LatestQuote> out = new LinkedHashMap<>();
    if (sourceSymbols == null || sourceSymbols.isEmpty() || !tablesPresent()) return out;
    List<String> unique = sourceSymbols.stream().filter(s -> s != null && !s.isBlank()).distinct().toList();
    if (unique.isEmpty()) return out;
    // Chunk to keep ANY() bindings bounded.
    final int chunk = 400;
    for (int i = 0; i < unique.size(); i += chunk) {
      List<String> slice = unique.subList(i, Math.min(i + chunk, unique.size()));
      jdbc.sql("""
          WITH ranked AS (
            SELECT source_symbol, session_date, open_millimes, high_millimes, low_millimes, close_millimes,
                   volume, quality_flag, source_id,
                   ROW_NUMBER() OVER (PARTITION BY source_symbol ORDER BY session_date DESC) AS rn
            FROM market_price_bars
            WHERE source_symbol = ANY(:syms)
          )
          SELECT a.source_symbol, a.session_date, a.open_millimes, a.high_millimes, a.low_millimes, a.close_millimes,
                 a.volume, a.quality_flag, a.source_id, b.close_millimes AS prev_close
          FROM ranked a
          LEFT JOIN ranked b ON b.source_symbol = a.source_symbol AND b.rn = 2
          WHERE a.rn = 1
          """)
          .param("syms", slice.toArray(String[]::new))
          .query((rs, n) -> {
            String sym = rs.getString("source_symbol");
            Bar latest = bar(rs, n);
            Long prev = (Long) rs.getObject("prev_close");
            if (prev != null) prev = toThousandths(latest.sourceId(), prev);
            out.put(sym, new LatestQuote(latest, prev));
            return sym;
          })
          .list();
    }
    return out;
  }

  public Optional<Bar> barOnOrBefore(String sourceSymbol, LocalDate asOf) {
    return jdbc.sql("""
        SELECT session_date, open_millimes, high_millimes, low_millimes, close_millimes, volume, quality_flag, source_id
        FROM market_price_bars
        WHERE source_symbol = :sym AND session_date <= :d
        ORDER BY session_date DESC
        LIMIT 1
        """)
        .param("sym", sourceSymbol)
        .param("d", Date.valueOf(asOf))
        .query(this::bar)
        .optional();
  }

  public List<Bar> barsBetween(String sourceSymbol, LocalDate from, LocalDate to) {
    return jdbc.sql("""
        SELECT session_date, open_millimes, high_millimes, low_millimes, close_millimes, volume, quality_flag, source_id
        FROM market_price_bars
        WHERE source_symbol = :sym AND session_date >= :f AND session_date <= :t
        ORDER BY session_date ASC
        """)
        .param("sym", sourceSymbol)
        .param("f", Date.valueOf(from))
        .param("t", Date.valueOf(to))
        .query(this::bar)
        .list();
  }

  /** A share's session (millimes) with its BVMT listing group. */
  public record EquityBar(String sourceSymbol, String group, LocalDate date, long high, long low, long close,
      long volume) {}

  /** Every session since {@code from} of the shares listed in {@code groups}, by symbol then date. */
  public List<EquityBar> equityBarsSince(LocalDate from, List<String> groups) {
    return jdbc.sql("""
        SELECT b.source_symbol, e.metadata->>'group' AS grp, b.session_date, b.high_millimes, b.low_millimes,
               b.close_millimes, COALESCE(b.volume, 0) AS volume
        FROM market_price_bars b
        JOIN market_instruments_ext e ON e.source_symbol = b.source_symbol
        WHERE b.session_date >= :f AND e.metadata->>'group' IN (:groups)
        ORDER BY b.source_symbol, b.session_date
        """)
        .param("f", Date.valueOf(from))
        .param("groups", groups)
        .query((rs, n) -> new EquityBar(rs.getString(1), rs.getString(2), rs.getDate(3).toLocalDate(),
            rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7)))
        .list();
  }

  /** A session of an end-of-day source other than the BVMT (Euronext): prices in that market's smallest units. */
  public record EodBar(String symbol, LocalDate date, long open, long high, long low, long close, long volume,
      long trades) {}

  /** An instrument of an end-of-day source, with its metadata (JSON text). */
  public record EodInstrument(String symbol, String name, String assetClass, String metadata) {}

  /** Every session stored for the source {@code sourceId}, by symbol then date. */
  public List<EodBar> eodBars(String sourceId) {
    return jdbc.sql("""
        SELECT source_symbol, session_date, COALESCE(open_millimes, 0), COALESCE(high_millimes, 0),
               COALESCE(low_millimes, 0), close_millimes, COALESCE(volume, 0), COALESCE(trade_count, 0)
        FROM market_price_bars WHERE source_id = :src ORDER BY source_symbol, session_date
        """)
        .param("src", sourceId)
        .query((rs, n) -> new EodBar(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getLong(3), rs.getLong(4),
            rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8)))
        .list();
  }

  /** The instruments of the source {@code sourceId}. */
  public List<EodInstrument> eodInstruments(String sourceId) {
    return jdbc.sql("SELECT source_symbol, name, asset_class, metadata::text FROM market_instruments_ext "
            + "WHERE source_id = :src ORDER BY source_symbol")
        .param("src", sourceId)
        .query((rs, n) -> new EodInstrument(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  /** A cash dividend: gross amount per share in the prices of its ex-date. */
  public record DividendRow(String sourceSymbol, LocalDate exDate, long amount) {}

  /** Dividends detached since {@code from}; empty when the table does not exist yet. */
  public List<DividendRow> dividendsSince(LocalDate from) {
    Boolean present = jdbc.sql("SELECT to_regclass('market.market_dividends') IS NOT NULL").query(Boolean.class)
        .single();
    if (!Boolean.TRUE.equals(present)) return List.of();
    return jdbc.sql("SELECT source_symbol, ex_date, amount_millimes FROM market.market_dividends "
            + "WHERE ex_date >= :f ORDER BY source_symbol, ex_date")
        .param("f", Date.valueOf(from))
        .query((rs, n) -> new DividendRow(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getLong(3)))
        .list();
  }

  /** A daily series of {@code market_macro_observations} (VIX, DTB3…), by date; empty when absent. */
  public java.util.TreeMap<LocalDate, Double> macroSeries(String sourceId, String seriesId) {
    java.util.TreeMap<LocalDate, Double> out = new java.util.TreeMap<>();
    jdbc.sql("SELECT obs_date, value_numeric FROM market.market_macro_observations "
            + "WHERE source_id = :s AND series_id = :id ORDER BY obs_date")
        .param("s", sourceId)
        .param("id", seriesId)
        .query((rs, n) -> out.put(rs.getDate(1).toLocalDate(), rs.getDouble(2)))
        .list();
    return out;
  }

  /** One point of a day's zero-coupon curve: maturity in years and rate (0.0769 = 7.69 %). */
  public record CurveObservation(LocalDate date, double years, double rate) {}

  /**
   * Every point of the Tunisian zero-coupon curve (source TN_YIELD_CURVE: ZC_0D for one day, ZC_01Y … ZC_20Y),
   * oldest first; empty when not loaded.
   */
  public List<CurveObservation> tunisianCurve() {
    return jdbc.sql("SELECT obs_date, series_id, value_numeric FROM market.market_macro_observations "
            + "WHERE source_id = 'TN_YIELD_CURVE' AND series_id LIKE 'ZC\\_%' ORDER BY obs_date, series_id")
        .query((rs, n) -> {
          String id = rs.getString(2);
          double years = "ZC_0D".equals(id) ? 1.0 / 365 : Integer.parseInt(id.substring(3, 5));
          return new CurveObservation(rs.getDate(1).toLocalDate(), years, rs.getDouble(3));
        })
        .list();
  }

  /** A government bond line made tradable: its symbol, name and term sheet (metadata.bond, JSON text). */
  public record BondSheetRow(String symbol, String name, String sheet) {}

  /** The bond lines of the catalogue that carry a term sheet and are ACTIVE. */
  public List<BondSheetRow> bondSheets() {
    return jdbc.sql("SELECT provider_symbol, name, (metadata->'bond')::text FROM market.instruments "
            + "WHERE asset_class = 'BOND' AND status = 'ACTIVE' AND metadata->'bond' IS NOT NULL ORDER BY provider_symbol")
        .query((rs, n) -> new BondSheetRow(rs.getString(1), rs.getString(2), rs.getString(3)))
        .list();
  }

  /** Real (unadjusted) closes of one stored series, in thousandths, by session date. */
  public java.util.TreeMap<LocalDate, Long> closes(String sourceId, String symbol) {
    java.util.TreeMap<LocalDate, Long> out = new java.util.TreeMap<>();
    jdbc.sql("SELECT session_date, close_millimes FROM market.market_price_bars "
            + "WHERE source_id = :s AND source_symbol = :sym ORDER BY session_date")
        .param("s", sourceId)
        .param("sym", symbol)
        .query((rs, n) -> out.put(rs.getDate(1).toLocalDate(), rs.getLong(2)))
        .list();
    return out;
  }

  /** Cash dividends of one symbol, by ex-date (thousandths per share). */
  public java.util.TreeMap<LocalDate, Long> dividendsOf(String symbol) {
    java.util.TreeMap<LocalDate, Long> out = new java.util.TreeMap<>();
    jdbc.sql("SELECT ex_date, amount_millimes FROM market.market_dividends WHERE source_symbol = :sym ORDER BY ex_date")
        .param("sym", symbol)
        .query((rs, n) -> out.put(rs.getDate(1).toLocalDate(), rs.getLong(2)))
        .list();
    return out;
  }

  public List<Map<String, Object>> crisisEpisodes() {
    return jdbc.sql("""
        SELECT id, title_fr, start_date, end_date, summary_fr, references_json, instruments_hint
        FROM market_crisis_episodes ORDER BY start_date
        """)
        .query((rs, n) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getString("id"));
          m.put("title", rs.getString("title_fr"));
          m.put("startDate", rs.getDate("start_date").toLocalDate().toString());
          m.put("endDate", rs.getDate("end_date").toLocalDate().toString());
          m.put("summary", rs.getString("summary_fr"));
          m.put("references", rs.getString("references_json"));
          m.put("instrumentsHint", rs.getString("instruments_hint"));
          m.put("kind", "HISTORICAL_EPISODE");
          return m;
        })
        .list();
  }

  public List<Map<String, Object>> realNews(int limit) {
    return realNews(limit, false);
  }

  /** Prefer French items when {@code frenchOnly} is true; otherwise French first then others. */
  public List<Map<String, Object>> realNews(int limit, boolean frenchOnly) {
    String sql = """
        SELECT id::text AS id, source_id, title, summary, original_url, published_at, language, market, category, verification
        FROM market_news_items_real
        WHERE (:frOnly = false OR language ILIKE 'fr%' OR market = 'TN')
        ORDER BY CASE WHEN language ILIKE 'fr%' THEN 0 WHEN market = 'TN' THEN 1 ELSE 2 END,
                 published_at DESC
        LIMIT :lim
        """;
    return jdbc.sql(sql)
        .param("lim", limit)
        .param("frOnly", frenchOnly)
        .query((rs, n) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getString("id"));
          m.put("title", rs.getString("title"));
          m.put("summary", rs.getString("summary"));
          m.put("symbol", null);
          m.put("sector", MarketDisplay.sectorLabel(rs.getString("category")));
          Instant published = rs.getTimestamp("published_at").toInstant();
          m.put("publishedAt", published.toString());
          m.put("provenance", "REAL_RSS");
          m.put("sourceId", rs.getString("source_id"));
          m.put("originalUrl", rs.getString("original_url"));
          m.put("fetchedAt", Instant.now().toString());
          m.put("availability", "AVAILABLE");
          m.put("verification", rs.getString("verification"));
          m.put("language", rs.getString("language"));
          m.put("market", rs.getString("market"));
          return m;
        })
        .list();
  }

  public Map<String, Object> coverageSummary() {
    Map<String, Object> m = new LinkedHashMap<>();
    if (!tablesPresent()) {
      m.put("available", false);
      return m;
    }
    m.put("available", true);
    m.put("bars", jdbc.sql("SELECT COUNT(*)::bigint AS n FROM market_price_bars").query(Long.class).single());
    m.put("instruments", jdbc.sql("SELECT COUNT(*)::bigint AS n FROM market_instruments_ext").query(Long.class).single());
    m.put("news", jdbc.sql("SELECT COUNT(*)::bigint AS n FROM market_news_items_real").query(Long.class).single());
    m.put("crises", jdbc.sql("SELECT COUNT(*)::bigint AS n FROM market_crisis_episodes").query(Long.class).single());
    List<Map<String, Object>> bySource = jdbc.sql("""
        SELECT source_id, COUNT(*)::bigint AS bars, MIN(session_date) AS min_d, MAX(session_date) AS max_d
        FROM market_price_bars GROUP BY source_id ORDER BY source_id
        """)
        .query((rs, n) -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("sourceId", rs.getString("source_id"));
          row.put("bars", rs.getLong("bars"));
          row.put("minDate", rs.getDate("min_d") == null ? null : rs.getDate("min_d").toLocalDate().toString());
          row.put("maxDate", rs.getDate("max_d") == null ? null : rs.getDate("max_d").toLocalDate().toString());
          return row;
        })
        .list();
    m.put("bySource", bySource);
    return m;
  }

  /**
   * Instruments with at least one bar inside [start, end], for crisis exploration.
   * Limited to a readable sample of liquid names per source.
   */
  public List<Map<String, Object>> crisisSeriesCoverage(LocalDate start, LocalDate end) {
    // At most 20 series per source, so one large source never crowds another (BVMT vs US archive) out.
    return jdbc.sql("""
        SELECT source_id, source_symbol, bars, min_d, max_d, min_close, max_close
        FROM (
          SELECT b.source_id,
                 b.source_symbol,
                 COUNT(*)::bigint AS bars,
                 MIN(b.session_date) AS min_d,
                 MAX(b.session_date) AS max_d,
                 MIN(b.close_millimes) AS min_close,
                 MAX(b.close_millimes) AS max_close,
                 ROW_NUMBER() OVER (PARTITION BY b.source_id ORDER BY COUNT(*) DESC, b.source_symbol) AS rn
          FROM market_price_bars b
          WHERE b.session_date >= :f AND b.session_date <= :t
            AND b.source_symbol IN (
              SELECT provider_symbol FROM instruments WHERE fictional = false AND provider_symbol IS NOT NULL
              UNION
              SELECT source_symbol FROM market_instruments_ext WHERE source_id = 'YAHOO'
            )
          GROUP BY b.source_id, b.source_symbol
          HAVING COUNT(*) >= 3
        ) s
        WHERE rn <= 20
        ORDER BY source_id, bars DESC, source_symbol
        """)
        .param("f", Date.valueOf(start))
        .param("t", Date.valueOf(end))
        .query((rs, n) -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("sourceId", rs.getString("source_id"));
          row.put("sourceSymbol", rs.getString("source_symbol"));
          row.put("bars", rs.getLong("bars"));
          row.put("from", rs.getDate("min_d").toLocalDate().toString());
          row.put("to", rs.getDate("max_d").toLocalDate().toString());
          long minC = rs.getLong("min_close");
          long maxC = rs.getLong("max_close");
          row.put("minCloseMillimes", minC);
          row.put("maxCloseMillimes", maxC);
          if (minC > 0) {
            row.put("rangePct", Math.round((maxC / (double) minC - 1.0) * 10_000.0) / 100.0);
          }
          return row;
        })
        .list();
  }

  /** Resolve warehouse source_symbol for a trading instrument via provider_symbol or symbol. */
  public Optional<String> resolveSourceSymbol(String providerSymbol, String symbol) {
    Optional<String> byProvider = jdbc.sql("""
        SELECT source_symbol FROM market_instruments_ext
        WHERE source_symbol = :p OR trading_symbol = :p OR trading_symbol = :s
        ORDER BY CASE WHEN source_id = 'CMF_BVMT_HIST' THEN 0 ELSE 1 END
        LIMIT 1
        """)
        .param("p", providerSymbol)
        .param("s", symbol)
        .query(String.class)
        .optional();
    return byProvider;
  }

  /**
   * Bars come out in thousandths of the currency, the platform's money unit (millimes of the dinar). Euronext prices
   * are stored in 0.0001 € (Euronext's precision): they are read in thousandths of a euro, like the replay.
   */
  static long toThousandths(String sourceId, long stored) {
    return EuronextReplay.SOURCE.equals(sourceId) ? Math.round(stored / 10.0) : stored;
  }

  private Bar bar(ResultSet rs, int n) throws SQLException {
    String src = rs.getString("source_id");
    Long open = (Long) rs.getObject("open_millimes");
    Long high = (Long) rs.getObject("high_millimes");
    Long low = (Long) rs.getObject("low_millimes");
    long close = toThousandths(src, rs.getLong("close_millimes"));
    if (open != null) open = toThousandths(src, open);
    if (high != null) high = toThousandths(src, high);
    if (low != null) low = toThousandths(src, low);
    Long vol = (Long) rs.getObject("volume");
    return new Bar(
        rs.getDate("session_date").toLocalDate(),
        open == null ? close : open,
        high == null ? close : high,
        low == null ? close : low,
        close,
        vol,
        rs.getString("quality_flag"),
        rs.getString("source_id"));
  }
}