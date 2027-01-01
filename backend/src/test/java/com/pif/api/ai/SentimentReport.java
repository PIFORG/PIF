package com.pif.api.ai;

import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.UsReplay;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Measures, on the real company news of New York, whether their Loughran-McDonald tone goes with the same session's
 * return and with the next one. Read only; not part of the suite: run like {@link AiWalkForwardReport}. Writes
 * {@code target/sentiment.md}.
 */
@EnabledIfSystemProperty(named = "pif.ai.report", matches = "true")
class SentimentReport {

  @Test
  void report() throws Exception {
    String url = System.getProperty("pif.ai.url");
    DriverManagerDataSource ds = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "readOnly=true",
        System.getProperty("pif.ai.user"), System.getProperty("pif.ai.password"));
    JdbcClient jdbc = JdbcClient.create(ds);
    MarketDataWarehouseRepository warehouse = new MarketDataWarehouseRepository(jdbc);
    UsReplay us = new UsReplay(warehouse);
    AiPanelLoader loader = new AiPanelLoader(warehouse, us, new EuronextReplay(warehouse), jdbc);
    AiPanel panel = loader.panel(AiMarket.US);
    NewsSentiment news = new NewsSentiment(jdbc);
    var days = news.days(panel);
    int headlines = 0;
    int withWord = 0;
    int positive = 0;
    int negative = 0;
    for (var bySymbol : days.values()) {
      for (var day : bySymbol.values()) {
        for (var s : day.items()) {
          headlines++;
          if (s.tone().positive() + s.tone().negative() > 0) withWord++;
          if (s.tone().tone() > 0) positive++;
          if (s.tone().tone() < 0) negative++;
        }
      }
    }
    var points = SentimentMeasure.points(panel, days, panel.calendar().size() - 1);
    Map<String, Object> m = SentimentMeasure.measure(points);
    var coverage = news.coverage(panel).orElseThrow();
    String out = "# Le ton des nouvelles et les rendements, New York\n\n"
        + "Nouvelles par société (Alpaca), séances " + coverage[0] + " → " + coverage[1] + ".\n\n"
        + "- titres rattachés à une valeur du Dow Jones (un titre citant deux sociétés compte deux fois) : " + headlines
        + "\n- titres contenant au moins un mot des listes : " + withWord + " (" + positive + " positifs, " + negative
        + " négatifs)\n- couples (titre, séance) avec les deux rendements connus : " + points.size() + "\n\n"
        + "| Question | Séances | Corrélation de rang moyenne | t |\n|---|---|---|---|\n"
        + row("Même séance (le ton lit-il quelque chose ?)", m.get("sameSession"))
        + row("Séance suivante (le ton prédit-il ?)", m.get("nextSession"))
        + "\nRendement moyen de la séance suivante : " + m.get("nextSessionBySign") + "\n";
    Files.writeString(Path.of("target", "sentiment.md"), out);
    System.out.println(out);
  }

  @SuppressWarnings("unchecked")
  private static String row(String label, Object o) {
    Map<String, Object> r = (Map<String, Object>) o;
    return "| " + label + " | " + r.get("sessions") + " | " + r.get("ic") + " | " + r.get("icT") + " |\n";
  }
}
