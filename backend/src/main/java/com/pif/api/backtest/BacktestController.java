package com.pif.api.backtest;

import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiDocs;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** Backtests on the real sessions of the replayed markets. Signed-in users only; nothing is stored. */
@RestController
@RequestMapping("/backtests")
@Throttle(limit = 60, ttlSeconds = 60)
@Tag(name = "Backtesting")
public class BacktestController {

  private final BacktestService backtests;
  private final ObjectMapper mapper;

  public BacktestController(BacktestService backtests, ObjectMapper mapper) {
    this.backtests = backtests;
    this.mapper = mapper;
  }

  @GetMapping("/strategies")
  @Operation(summary = "Catalogue des strategies de backtest")
  public Map<String, Object> strategies(HttpServletRequest req) {
    AuthUser.from(req);
    return Map.of(
        "strategies", List.of(
            strategy(BuyAndHoldStrategy.ID, "Acheter et conserver",
                "Parts égales achetées une fois, puis plus aucun ordre."),
            strategy(MovingAverageCrossoverStrategy.ID, "Croisement de moyennes",
                "Détient le titre tant que sa moyenne courte dépasse sa moyenne longue, reste en cash sinon."),
            strategy(PeriodicRebalancingStrategy.ID, "Rééquilibrage périodique",
                "Parts égales, remises à égalité à intervalle fixe.")),
        "markets", backtests.periods(),
        "note", "Chaque stratégie se teste sur les clôtures réelles des séances déjà rejouées, aux coûts du desk.");
  }

  @PostMapping("/run")
  @Operation(summary = "Run a historical backtest",
      description = "Replays a rule-based strategy on the real sessions already shown by the game, with the prices and the "
          + "costs of the desk. Nothing is stored.")
  @ApiDocs.Body("RunBacktestDto")
  public Map<String, Object> run(HttpServletRequest req) {
    AuthUser.from(req); // require authenticated principal
    return backtests.run(BacktestDtos.run(JsonBodyCache.get(req, mapper)));
  }

  private static Map<String, Object> strategy(String id, String title, String description) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", id);
    m.put("title", title);
    m.put("description", description);
    m.put("runPath", "/backtests/run");
    return m;
  }
}
