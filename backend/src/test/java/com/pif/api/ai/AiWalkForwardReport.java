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
 * Measures the walk-forward models on the real sessions of the local base, read only. Not part of the suite: run
 * with {@code -Dpif.ai.report=true -Dpif.ai.url=… -Dpif.ai.user=… -Dpif.ai.password=…}. Writes
 * {@code target/ai-walk-forward.md}.
 */
@EnabledIfSystemProperty(named = "pif.ai.report", matches = "true")
class AiWalkForwardReport {

  @Test
  void report() throws Exception {
    String url = System.getProperty("pif.ai.url");
    // the session is read only: nothing can be written to the base
    DriverManagerDataSource ds = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "readOnly=true",
        System.getProperty("pif.ai.user"), System.getProperty("pif.ai.password"));
    JdbcClient jdbc = JdbcClient.create(ds);
    MarketDataWarehouseRepository warehouse = new MarketDataWarehouseRepository(jdbc);
    AiPanelLoader loader = new AiPanelLoader(warehouse, new UsReplay(warehouse), new EuronextReplay(warehouse), jdbc);
    AiModelRegistry registry = new AiModelRegistry(loader);
    StringBuilder out = new StringBuilder("# Walk-forward des modèles de prédiction, données réelles\n\n");
    for (AiMarket market : AiMarket.values()) {
      long started = System.nanoTime();
      AiPanel panel = registry.panel(market);
      var samples = registry.samples(market);
      out.append("## ").append(market.label).append("\n\n")
          .append("Titres : ").append(panel.series().size()).append(" ; séances : ").append(panel.calendar().size())
          .append(" (").append(panel.calendar().isEmpty() ? "-" : panel.calendar().getFirst()).append(" → ")
          .append(panel.calendar().isEmpty() ? "-" : panel.calendar().getLast()).append(") ; échantillons : ")
          .append(samples.size()).append("\n\n")
          .append("| Année | Apprentissage | n test | Modèle | RMSE | R² hors éch. | Bon sens | Sens majoritaire | IC | t(IC) |\n")
          .append("|---|---|---|---|---|---|---|---|---|---|\n");
      for (int year : registry.years(market)) {
        var m = registry.year(market, year).orElseThrow();
        for (var f : new AiModelRegistry.Fitted[] {m.linear(), m.gbm()}) {
          Map<String, Object> s = AiModelRegistry.outOfSample(f.model(), m.split().test(), m.mean().mean());
          out.append("| ").append(year).append(" | ").append(m.split().trainFrom()).append(" → ")
              .append(m.split().trainTo()).append(" | ").append(s.get("n")).append(" | ")
              .append(f.id().endsWith("gbm") ? "GBM" : "Linéaire").append(" | ").append(s.get("rmse")).append(" | ")
              .append(s.get("r2OutOfSample")).append(" | ").append(s.get("hitRate")).append(" | ")
              .append(s.get("majorityHitRate")).append(" | ").append(s.get("ic")).append(" | ").append(s.get("icT"))
              .append(" |\n");
        }
      }
      var years = registry.years(market);
      if (!years.isEmpty()) {
        var latest = registry.year(market, years.getLast()).orElseThrow();
        out.append("\nImportance par permutation (validation), modèle GBM ").append(years.getLast()).append(" : ")
            .append(latest.gbm().fit().get("globalImportance")).append("\n");
      }
      out.append("\nDurée : ").append((System.nanoTime() - started) / 1_000_000).append(" ms\n\n");
    }
    Path file = Path.of("target", "ai-walk-forward.md");
    Files.writeString(file, out.toString());
    System.out.println(out);
  }
}
