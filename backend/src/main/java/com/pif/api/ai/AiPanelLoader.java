package com.pif.api.ai;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EodReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.UsReplay;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Reads the real sessions of the three markets from the warehouse, once, into one {@link AiPanel} per market.
 *
 * <ul>
 *   <li>Tunis: every BVMT share (old code and ISIN merged), on the calendar of the continuous group; dividends
 *       added back on their ex-date. A change larger than the static threshold allows (6 % around the reference,
 *       plus two ticks of rounding) cannot be a market move under the BVMT rules: it is a corporate action.</li>
 *   <li>Paris and New York: the shares of the replay (the index left out), adjusted for splits and free shares by
 *       the replay's own corporate actions. Their single-share dividends are not in the base.</li>
 * </ul>
 */
@Component
public class AiPanelLoader {

  /** The widest BVMT static threshold, continuous trading (Imposé: BVMT rules, art. 3.7). */
  static final double BVMT_STATIC = 0.06;
  /** Two ticks of 0.010 TND, in millimes: rounding onto the grid, then one tick away (annex note). */
  static final long BVMT_ROUNDING = 20;

  private final MarketDataWarehouseRepository warehouse;
  private final UsReplay us;
  private final EuronextReplay paris;
  private final JdbcClient jdbc;
  private final Map<AiMarket, AiPanel> panels = new EnumMap<>(AiMarket.class);
  /** Tunis: per ISIN, the dividend yield of each ex-date, D / reference (the previous real close). */
  private final Map<String, Map<LocalDate, Double>> dividendYields = new HashMap<>();
  /** Paris: the shares under the French transaction tax (instrument metadata). */
  private final java.util.Set<String> ttf = new java.util.HashSet<>();

  @Autowired
  public AiPanelLoader(@Autowired(required = false) MarketDataWarehouseRepository warehouse,
      @Autowired(required = false) UsReplay us, @Autowired(required = false) EuronextReplay paris,
      @Autowired(required = false) JdbcClient jdbc) {
    this.warehouse = warehouse;
    this.us = us;
    this.paris = paris;
    this.jdbc = jdbc;
  }

  /** A loader that serves fixed panels, for tests. */
  static AiPanelLoader of(Map<AiMarket, AiPanel> fixed) {
    AiPanelLoader loader = new AiPanelLoader(null, null, null, null);
    loader.panels.putAll(fixed);
    return loader;
  }

  /** The dividend yield D / reference of a Tunisian share on {@code date}, 0 when none is detached. */
  synchronized double dividendYield(String symbol, LocalDate date) {
    panel(AiMarket.TN);
    return dividendYields.getOrDefault(symbol, Map.of()).getOrDefault(date, 0.0);
  }

  /** Whether a French share pays the transaction tax on purchases. */
  synchronized boolean ttf(String symbol) {
    panel(AiMarket.FR);
    return ttf.contains(symbol);
  }

  synchronized AiPanel panel(AiMarket market) {
    AiPanel p = panels.get(market);
    if (p != null) return p;
    p = warehouse == null || !warehouse.tablesPresent() ? AiPanel.empty(market) : switch (market) {
      case TN -> tunis();
      case FR -> eod(market, paris);
      case US -> eod(market, us);
    };
    panels.put(market, p);
    return p;
  }

  private Map<String, String[]> names() {
    Map<String, String[]> out = new HashMap<>();
    if (jdbc == null) return out;
    // a share may have two rows, its ticker (BIAT) and its ISIN: the ticker wins; a symbol that is not an ISIN
    // (AAPL) is a ticker too; a share known only by its ISIN is shown by its usual name
    jdbc.sql("SELECT provider_symbol, symbol, name, COALESCE(metadata->>'ttf', 'false') FROM market.instruments "
            + "WHERE fictional = false")
        .query((rs, n) -> {
          String provider = rs.getString(1);
          String symbol = rs.getString(2);
          String name = rs.getString(3);
          if ("true".equals(rs.getString(4))) ttf.add(provider);
          boolean ticker = !symbol.equals(provider) || !symbol.matches("[A-Z]{2}[A-Z0-9]{9}[0-9]");
          if (ticker || !out.containsKey(provider)) out.put(provider, new String[] {ticker ? symbol : name, name});
          return provider;
        })
        .list();
    return out;
  }

  private AiPanel tunis() {
    TreeSet<LocalDate> days = new TreeSet<>();
    Map<String, TreeMap<LocalDate, MarketDataWarehouseRepository.EquityBar>> bySeries = new HashMap<>();
    for (var b : warehouse.equityBarsSince(BvmtReplay.HISTORY_START, List.of("11", "12", "13", "99"))) {
      if ("11".equals(b.group())) days.add(b.date());
      String isin = BvmtReplay.isinOf(b.sourceSymbol());
      var series = bySeries.computeIfAbsent(isin, k -> new TreeMap<>());
      // the ISIN line wins when a session is stored under both codes
      if (isin.equals(b.sourceSymbol()) || !series.containsKey(b.date())) series.put(b.date(), b);
    }
    Map<String, Map<LocalDate, Long>> dividends = new HashMap<>();
    for (var d : warehouse.dividendsSince(BvmtReplay.HISTORY_START)) {
      dividends.computeIfAbsent(BvmtReplay.isinOf(d.sourceSymbol()), k -> new HashMap<>())
          .merge(d.exDate(), d.amount(), Long::sum);
    }
    List<LocalDate> calendar = List.copyOf(days);
    Map<String, String[]> names = names();
    List<AiPanel.Series> out = new ArrayList<>();
    for (var e : bySeries.entrySet()) {
      int n = calendar.size();
      double[] x = new double[n];
      double[] volume = new double[n];
      boolean[] traded = new boolean[n];
      boolean[] corporate = new boolean[n];
      // a dividend detached on a day without a session counts on the next session
      long[] dividendOn = new long[n];
      for (var d : dividends.getOrDefault(e.getKey(), Map.of()).entrySet()) {
        int t = java.util.Collections.binarySearch(calendar, d.getKey());
        if (t < 0) t = -t - 1;
        if (t < n) dividendOn[t] += d.getValue();
      }
      double level = Double.NaN;
      long previousClose = 0;
      boolean any = false;
      for (int t = 0; t < n; t++) {
        var b = e.getValue().get(calendar.get(t));
        boolean session = b != null && b.close() > 0 && b.volume() > 0;
        if (!session) {
          x[t] = level;
          // a dividend on a session without trades still moves the reference: the next trade is measured from it
          if (dividendOn[t] > 0 && previousClose > 0) previousClose = Math.max(1, previousClose - dividendOn[t]);
          corporate[t] = dividendOn[t] > 0;
          continue;
        }
        any = true;
        traded[t] = true;
        volume[t] = b.volume();
        if (previousClose <= 0) {
          level = Math.log(b.close());
          corporate[t] = true;
        } else {
          long reference = Math.max(1, previousClose - dividendOn[t]);
          if (dividendOn[t] > 0) {
            dividendYields.computeIfAbsent(e.getKey(), k -> new HashMap<>())
                .put(calendar.get(t), (double) dividendOn[t] / previousClose);
          }
          boolean possible = Math.abs(b.close() - reference) <= BVMT_STATIC * reference + BVMT_ROUNDING;
          if (possible) {
            // total return: the dividend paid is added back to the change
            level += Math.log((double) (b.close() + dividendOn[t]) / previousClose);
          } else {
            corporate[t] = true;
          }
        }
        previousClose = b.close();
        x[t] = level;
      }
      if (!any) continue;
      String[] name = names.getOrDefault(e.getKey(), new String[] {e.getKey(), e.getKey()});
      out.add(new AiPanel.Series(e.getKey(), name[0], name[1], x, volume, traded, corporate));
    }
    out.sort(java.util.Comparator.comparing(AiPanel.Series::ticker));
    return new AiPanel(AiMarket.TN, calendar, List.copyOf(out));
  }

  private AiPanel eod(AiMarket market, EodReplay replay) {
    if (replay == null) return AiPanel.empty(market);
    List<LocalDate> calendar = replay.calendar();
    Map<LocalDate, Integer> index = new HashMap<>();
    for (int t = 0; t < calendar.size(); t++) index.put(calendar.get(t), t);
    String source = market == AiMarket.US ? UsReplay.SOURCE : EuronextReplay.SOURCE;
    Map<String, List<MarketDataWarehouseRepository.EodBar>> bars = new HashMap<>();
    for (var b : warehouse.eodBars(source)) bars.computeIfAbsent(b.symbol(), k -> new ArrayList<>()).add(b);
    Map<String, String[]> names = names();
    List<AiPanel.Series> out = new ArrayList<>();
    for (String symbol : replay.symbols()) {
      if (replay.isIndex(symbol) || !bars.containsKey(symbol)) continue;
      int n = calendar.size();
      double[] x = new double[n];
      double[] volume = new double[n];
      boolean[] traded = new boolean[n];
      boolean[] corporate = new boolean[n];
      java.util.Arrays.fill(x, Double.NaN);
      int firstSession = -1;
      for (var b : bars.get(symbol)) {
        Integer t = index.get(b.date());
        if (t == null || b.close() <= 0) continue;
        x[t] = Math.log(b.close() * replay.adjustment(symbol, b.date()));
        traded[t] = b.volume() > 0;
        volume[t] = b.volume();
        if (firstSession < 0 || t < firstSession) firstSession = t;
      }
      if (firstSession < 0) continue;
      // the first session has no change; a session without a bar keeps the previous close
      corporate[firstSession] = true;
      for (int t = firstSession + 1; t < n; t++) if (Double.isNaN(x[t])) x[t] = x[t - 1];
      String[] name = names.getOrDefault(symbol, new String[] {symbol, replay.name(symbol)});
      out.add(new AiPanel.Series(symbol, name[0], name[1], x, volume, traded, corporate));
    }
    out.sort(java.util.Comparator.comparing(AiPanel.Series::ticker));
    return new AiPanel(market, calendar, List.copyOf(out));
  }
}
