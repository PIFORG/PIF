package com.pif.api.ai;

import com.pif.api.security.AuthUser;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Financial AI lab: models trained on the real sessions of a market (TN, FR or US, Tunis by default) before the
 * year of the game date, with explanations.
 */
@RestController
@RequestMapping("/ai")
@Throttle(limit = 60, ttlSeconds = 60)
@Tag(name = "Intelligence artificielle")
public class AiController {

  private final AiService service;
  private final AgentService agent;

  public AiController(AiService service, AgentService agent) {
    this.service = service;
    this.agent = agent;
  }

  @GetMapping("/sentiment")
  @Operation(summary = "Ton des vraies nouvelles connues à la dernière clôture du jeu, et ce qu'il vaut mesuré")
  public Map<String, Object> sentiment(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.sentiment(market);
  }

  @GetMapping("/news-reaction")
  @Operation(summary = "Étude d'événement : les cours avant, pendant et après les vraies nouvelles des sociétés")
  public Map<String, Object> newsReaction(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.newsReaction(market);
  }

  @GetMapping("/agent")
  @Operation(summary = "Agent de trading : son portefeuille dans le rejeu, ses décisions et les stratégies de référence")
  public Map<String, Object> agent(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return agent.agent(market);
  }

  @GetMapping
  @Operation(summary = "Vue d'ensemble des modèles IA")
  public Map<String, Object> overview(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.overview(market);
  }

  @GetMapping("/insights")
  @Operation(summary = "Insights, agent et ton des vraies nouvelles")
  public Map<String, Object> insights(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    return service.insights(AuthUser.from(req), market);
  }

  @GetMapping("/insights/{id}/explanation")
  @Operation(summary = "Attribution locale Shapley pour un insight")
  public Map<String, Object> explanation(HttpServletRequest req, @PathVariable("id") String id,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.explanation(id, market);
  }

  @GetMapping("/models/{id}")
  @Operation(summary = "Fiche modèle avec métriques hors échantillon")
  public Map<String, Object> model(HttpServletRequest req, @PathVariable("id") String id,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.model(id, market);
  }

  @GetMapping("/models/{id}/importance")
  @Operation(summary = "Importance globale des variables")
  public Map<String, Object> importance(HttpServletRequest req, @PathVariable("id") String id,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.importance(id, market);
  }

  @GetMapping("/predictions/{symbol}/explanation")
  @Throttle(limit = 120, ttlSeconds = 60)
  @Operation(summary = "Pourquoi cette prédiction d'un titre, et ce qu'elle deviendrait si ses variables changeaient")
  public Map<String, Object> explainShare(HttpServletRequest req, @PathVariable("symbol") String symbol,
      @RequestParam(name = "market", required = false) String market,
      @RequestParam(name = "model", required = false) String model,
      @RequestParam(name = "x", required = false) List<Double> x) {
    AuthUser.from(req);
    return service.explainShare(symbol, model, market, x);
  }

  @GetMapping("/predictions/latest")
  @Operation(summary = "Prédictions de la séance de jeu en cours, par titre")
  public Map<String, Object> predict(HttpServletRequest req,
      @RequestParam(name = "market", required = false) String market) {
    AuthUser.from(req);
    return service.predictLatest(market);
  }
}
