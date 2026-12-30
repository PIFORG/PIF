package com.pif.api.ai;

import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.UsReplay;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Plays the agent and the two reference strategies on every past year of the real sessions, read only. Not part of
 * the suite: run like {@link AiWalkForwardReport}. Writes {@code target/agent-walk-forward.md}.
 */
@EnabledIfSystemProperty(named = "pif.ai.report", matches = "true")
class AgentReport {

  @Test
  @SuppressWarnings("unchecked")
  void report() throws Exception {
    String url = System.getProperty("pif.ai.url");
    DriverManagerDataSource ds = new DriverManagerDataSource(url + (url.contains("?") ? "&" : "?") + "readOnly=true",
        System.getProperty("pif.ai.user"), System.getProperty("pif.ai.password"));
    JdbcClient jdbc = JdbcClient.create(ds);
    MarketDataWarehouseRepository warehouse = new MarketDataWarehouseRepository(jdbc);
    UsReplay us = new UsReplay(warehouse);
    EuronextReplay paris = new EuronextReplay(warehouse);
    BvmtReplay tunis = new BvmtReplay(warehouse);
    AiPanelLoader loader = new AiPanelLoader(warehouse, us, paris, jdbc);
    // a game date after the data: every year is a past year
    AiService ai = new AiService(loader, null, null, m -> Optional.of(LocalDate.of(2027, 1, 4)));
    AgentService agents = new AgentService(ai, loader, tunis, paris, us);
    StringBuilder out = new StringBuilder("# L'agent de trading face aux stratégies de référence, années passées\n\n"
        + "Capital 100 000 dans la monnaie du marché ; ordres à l'enchère d'ouverture ; commission, taxes et impact "
        + "comme un joueur.\n\n");
    for (AiMarket market : AiMarket.values()) {
      long started = System.nanoTime();
      Map<String, Object> body = agents.agent(market.name());
      out.append("## ").append(market.label).append("\n\n")
          .append("| Année | Stratégie | Rendement | Volatilité | Sharpe | Perte max. | Ordres | Rotation | Frais | Impact |"
              + " Dividendes |\n|---|---|---|---|---|---|---|---|---|---|---|\n");
      for (Map<String, Object> year : (List<Map<String, Object>>) body.get("pastYears")) {
        for (Map<String, Object> s : (List<Map<String, Object>>) year.get("strategies")) {
          out.append("| ").append(year.get("year")).append(" | ").append(s.get("label")).append(" | ")
              .append(s.get("totalReturn")).append(" | ").append(s.get("volatility")).append(" | ")
              .append(s.get("sharpe")).append(" | ").append(s.get("maxDrawdown")).append(" | ")
              .append(s.get("trades")).append(" | ").append(s.get("turnover")).append(" | ")
              .append(s.get("fees")).append(" | ").append(s.get("impact")).append(" | ").append(s.get("dividends"))
              .append(" |\n");
        }
      }
      out.append("\nDurée : ").append((System.nanoTime() - started) / 1_000_000).append(" ms\n\n");
    }
    Files.writeString(Path.of("target", "agent-walk-forward.md"), out.toString());
    System.out.println(out);
  }
}
