package com.pif.api.onboarding;

import com.pif.api.onboarding.PracticeScenario.Asset;
import com.pif.api.onboarding.PracticeScenario.Close;
import com.pif.api.onboarding.PracticeScenario.Listing;
import com.pif.api.onboarding.PracticeScenario.Market;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Lit une fois, en lecture seule, les vraies séances BVMT du scénario pratique : clôtures de 2019 (volatilité et
 * capitaux échangés), clôture du 28/02/2020 (achat), clôtures de mars 2020 (le choc).
 */
@Component
public class PracticeMarketData {

  private final JdbcClient jdbc;
  private volatile Market cached;

  public PracticeMarketData(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Market market() {
    Market m = cached;
    if (m == null) {
      m = load();
      cached = m;
    }
    return m;
  }

  record Bar(String code, LocalDate date, double close, double turnover) {}

  private Market load() {
    List<String> codes = PracticeScenario.LISTINGS.stream().map(Listing::historyCode).toList();
    List<Bar> bars = jdbc.sql("""
            SELECT source_symbol, session_date, close_millimes, coalesce(turnover_millimes, 0) AS turnover
            FROM market.market_price_bars
            WHERE source_id = 'CMF_BVMT_HIST' AND source_symbol IN (:codes)
              AND session_date BETWEEN DATE '2019-01-01' AND :shock AND close_millimes > 0
            ORDER BY source_symbol, session_date
            """)
        .param("codes", codes)
        .param("shock", PracticeScenario.SHOCK_DATE)
        .query((rs, i) -> new Bar(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getDouble(3), rs.getDouble(4)))
        .list();
    Map<String, List<Bar>> byCode = new LinkedHashMap<>();
    for (Bar b : bars) byCode.computeIfAbsent(b.code(), k -> new ArrayList<>()).add(b);

    List<Asset> assets = new ArrayList<>();
    for (Listing l : PracticeScenario.LISTINGS) {
      List<Bar> series = byCode.getOrDefault(l.historyCode(), List.of());
      assets.add(asset(l, series));
    }
    return new Market(assets);
  }

  static Asset asset(Listing l, List<Bar> series) {
    Bar entry = null;
    List<Close> path = new ArrayList<>();
    List<Double> closes2019 = new ArrayList<>();
    double turnover = 0;
    for (Bar b : series) {
      if (b.date().getYear() == 2019) {
        closes2019.add(b.close());
        turnover += b.turnover();
      }
      if (!b.date().isAfter(PracticeScenario.ENTRY_DATE)) entry = b;
      else path.add(new Close(b.date(), b.close()));
    }
    if (entry == null || path.isEmpty() || closes2019.size() < 100) {
      throw new IllegalStateException("Séances BVMT manquantes pour " + l.name() + " (2019 à mars 2020)");
    }
    return new Asset(l.historyCode(), l.name(), l.sector(), entry.close(), List.copyOf(path),
        annualVolatility(closes2019), turnover / closes2019.size() / 1000);
  }

  /** Écart type des rendements logarithmiques journaliers, annualisé par le nombre de séances de l'année. */
  static double annualVolatility(List<Double> closes) {
    int n = closes.size() - 1;
    double[] r = new double[n];
    double mean = 0;
    for (int i = 0; i < n; i++) {
      r[i] = Math.log(closes.get(i + 1) / closes.get(i));
      mean += r[i] / n;
    }
    double var = 0;
    for (double x : r) var += (x - mean) * (x - mean) / (n - 1);
    return Math.sqrt(var * closes.size());
  }
}
