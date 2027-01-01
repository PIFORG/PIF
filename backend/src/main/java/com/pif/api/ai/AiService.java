package com.pif.api.ai;

import com.pif.api.admin.PlatformAdminStore;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.UsReplay;
import com.pif.api.security.AuthUser;
import com.pif.api.stress.ml.Explanations;
import com.pif.api.trading.PortfoliosService;
import com.pif.api.web.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The prediction models on the real sessions, seen from the game date.
 *
 * <p>The game date of a market is the session its replay is playing now. Its close is not known yet: the models
 * predict it from the sessions before. The model in use is the one of the game date's year, trained on the sessions
 * before 1 January of that year; the scores shown are those of earlier years only, each measured on a year its
 * model had never seen. Nothing after the game date is ever read.
 */
@Service
public class AiService {

  private static final Logger LOG = LoggerFactory.getLogger(AiService.class);

  private final AiModelRegistry registry;
  private final PortfoliosService portfolios;
  private final PlatformAdminStore platformFlags;
  private final Function<AiMarket, Optional<LocalDate>> gameDates;
  private final NewsSentiment news;

  @Autowired
  public AiService(AiPanelLoader loader, @Autowired(required = false) PortfoliosService portfolios,
      @Autowired(required = false) PlatformAdminStore platformFlags, @Autowired(required = false) Clock clock,
      @Autowired(required = false) BvmtReplay tunis, @Autowired(required = false) EuronextReplay paris,
      @Autowired(required = false) UsReplay newYork, @Autowired(required = false) NewsSentiment news) {
    this(loader, portfolios, platformFlags, market -> {
      if (clock == null) return Optional.empty();
      var now = clock.instant();
      return switch (market) {
        case TN -> tunis == null ? Optional.empty() : tunis.session(now).map(BvmtReplay.Session::date);
        case FR -> paris == null ? Optional.empty() : paris.session(now).map(s -> s.date());
        case US -> newYork == null ? Optional.empty() : newYork.session(now).map(s -> s.date());
      };
    }, news == null ? NewsSentiment.of(List.of()) : news);
  }

  /** For tests: fixed panels and game dates. */
  AiService(AiPanelLoader loader, PortfoliosService portfolios, PlatformAdminStore platformFlags,
      Function<AiMarket, Optional<LocalDate>> gameDates) {
    this(loader, portfolios, platformFlags, gameDates, NewsSentiment.of(List.of()));
  }

  /** For tests: fixed panels, game dates and news. */
  AiService(AiPanelLoader loader, PortfoliosService portfolios, PlatformAdminStore platformFlags,
      Function<AiMarket, Optional<LocalDate>> gameDates, NewsSentiment news) {
    this.registry = new AiModelRegistry(loader);
    this.portfolios = portfolios;
    this.platformFlags = platformFlags;
    this.gameDates = gameDates;
    this.news = news;
  }

  /**
   * Trains every year's models of the three markets in the background once the server is up (about half a minute
   * on the real base), so that no player waits on the first page.
   */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.ops.JobJournal journal;

  @EventListener(ApplicationReadyEvent.class)
  public void warmUp() {
    Thread.ofVirtual().name("ai-walk-forward-training").start(() -> {
      java.util.function.Supplier<com.pif.api.ops.JobJournal.Outcome> work = () -> {
        int trained = 0;
        int failed = 0;
        for (AiMarket market : AiMarket.values()) {
          try {
            registry.years(market);
            trained++;
          } catch (RuntimeException e) {
            failed++;
            LOG.warn("Could not train the prediction models of {}.", market, e);
          }
        }
        return new com.pif.api.ops.JobJournal.Outcome(failed == 0 ? "SUCCESS" : trained == 0 ? "FAILURE" : "PARTIAL",
            (long) AiMarket.values().length, (long) trained, (long) failed,
            trained + " marché(s) entraîné(s) en walk-forward, " + failed + " en échec");
      };
      if (journal == null) work.get();
      else journal.run("AI_TRAINING", "STARTUP", null, work);
    });
  }

  AiModelRegistry registry() {
    return registry;
  }

  NewsSentiment news() {
    return news;
  }

  // ------------------------------------------------------------------ the game date and its model

  /** Where a market stands in the game: the session played, the last close known, the model in use. */
  record Context(AiMarket market, LocalDate gameDate, int lastIndex, Optional<AiModelRegistry.YearModels> models,
      String reason) {
    LocalDate lastClose(AiPanel panel) {
      return lastIndex < 0 ? null : panel.calendar().get(lastIndex);
    }
  }

  Context context(AiMarket market) {
    AiPanel panel = registry.panel(market);
    if (panel.calendar().isEmpty()) {
      return new Context(market, null, -1, Optional.empty(), "Aucune séance réelle de ce marché dans la base.");
    }
    Optional<LocalDate> date = gameDates.apply(market);
    if (date.isEmpty()) {
      return new Context(market, null, -1, Optional.empty(), "Le rejeu de ce marché n'a pas commencé.");
    }
    LocalDate d = date.get();
    int p = java.util.Collections.binarySearch(panel.calendar(), d);
    int last = (p >= 0 ? p : -p - 1) - 1;
    var models = registry.year(market, d.getYear());
    String reason = models.isPresent() ? null
        : "Pas assez de séances réelles avant le 1er janvier " + d.getYear() + " pour entraîner un modèle (il en faut "
            + AiDataset.MIN_TRAIN_SESSIONS + ").";
    return new Context(market, d, last, models, reason);
  }

  private AiModelRegistry.YearModels requireModels(Context ctx) {
    return ctx.models().orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE", ctx.reason()));
  }

  private AiModelRegistry.Fitted fitted(Context ctx, String id) {
    if (platformFlags != null && platformFlags.isDisabled(PlatformAdminStore.FLAG_AI_PREFIX + id)) {
      throw new ApiException(HttpStatus.FORBIDDEN, "MODEL_DISABLED",
          "Ce modèle a été désactivé par un administrateur.");
    }
    if (!AiModelRegistry.MODEL_GBM.equals(id) && !AiModelRegistry.MODEL_LINEAR.equals(id)) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Modèle introuvable : " + id);
    }
    return requireModels(ctx).get(id);
  }

  /** One prediction: a share, the session predicted, what each model expects of it. */
  record Prediction(AiPanel.Series series, double[] x, double gbm, double linear) {}

  /** The predictions of the game date's session for every share in the universe then, best first. */
  List<Prediction> predictions(Context ctx) {
    if (ctx.models().isEmpty() || ctx.lastIndex() < 0) return List.of();
    var m = ctx.models().get();
    List<Prediction> out = new ArrayList<>();
    for (AiPanel.Series s : registry.panel(ctx.market()).series()) {
      AiDataset.featuresAt(s, ctx.lastIndex()).ifPresent(x ->
          out.add(new Prediction(s, x, m.gbm().model().predict(x), m.linear().model().predict(x))));
    }
    out.sort(Comparator.comparingDouble(Prediction::gbm).reversed());
    return out;
  }

  /** The earlier years' models, each scored on its own year, all before the game date. */
  record Past(List<Map<String, Object>> rows, List<AiDataset.Sample> samples, double[] predicted, double[] base) {}

  Past past(Context ctx, String id) {
    List<Map<String, Object>> rows = new ArrayList<>();
    List<AiDataset.Sample> samples = new ArrayList<>();
    List<Double> predicted = new ArrayList<>();
    List<Double> base = new ArrayList<>();
    if (ctx.gameDate() != null) {
      for (int year : registry.years(ctx.market())) {
        if (year >= ctx.gameDate().getYear()) break;
        var m = registry.year(ctx.market(), year).orElseThrow();
        var f = m.get(id);
        var test = m.split().test();
        double[] p = f.model().predictAll(AiDataset.matrix(test));
        double[] b = new double[p.length];
        java.util.Arrays.fill(b, m.mean().mean());
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("year", year);
        row.put("trainFrom", String.valueOf(m.split().trainFrom()));
        row.put("trainTo", String.valueOf(m.split().trainTo()));
        row.putAll(AiModelRegistry.outOfSample(test, p, b));
        rows.add(row);
        samples.addAll(test);
        for (int i = 0; i < p.length; i++) {
          predicted.add(p[i]);
          base.add(b[i]);
        }
      }
    }
    return new Past(rows, samples, predicted.stream().mapToDouble(Double::doubleValue).toArray(),
        base.stream().mapToDouble(Double::doubleValue).toArray());
  }

  private Map<String, Object> pooled(Past past) {
    if (past.samples().isEmpty()) return null;
    return AiModelRegistry.outOfSample(past.samples(), past.predicted(), past.base());
  }

  // ------------------------------------------------------------------ endpoints

  /** The overview of the default market (Tunis). */
  public Map<String, Object> overview() {
    return overview(null);
  }

  /** The model card on the default market (Tunis). */
  public Map<String, Object> model(String id) {
    return model(id, null);
  }

  public Map<String, Object> overview(String marketCode) {
    Context ctx = context(AiMarket.of(marketCode));
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("title", "Analyses IA — Market Trading Room");
    body.put("disclaimer",
        "Les modèles apprennent sur les vraies séances du marché, jusqu'au 31 décembre de l'année précédant la date de "
            + "jeu. Ce n'est pas un conseil en investissement.");
    body.putAll(where(ctx));
    List<Map<String, Object>> models = new ArrayList<>();
    for (String id : List.of(AiModelRegistry.MODEL_LINEAR, AiModelRegistry.MODEL_GBM)) {
      Map<String, Object> pooled = ctx.models().isPresent() ? pooled(past(ctx, id)) : null;
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("id", id);
      row.put("title", AiModelRegistry.title(id));
      row.put("testR2", pooled == null ? null : pooled.get("r2OutOfSample"));
      models.add(row);
    }
    body.put("models", models);
    body.put("markets", marketList());
    body.put("capabilities", List.of("predictions", "recommendations", "agent", "sentiment", "explanations"));
    body.put("modelKinds", List.of(
        Map.of("id", "linear", "label", "Régression linéaire", "trained", true),
        Map.of("id", "gbm", "label", "Gradient boosting", "trained", true),
        Map.of("id", "sentiment-loughran-mcdonald", "label", "Ton des vraies nouvelles (Loughran-McDonald)",
            "trained", false),
        Map.of("id", "rule-agent", "label", "Agent à règles sur prédiction GBM", "trained", false)));
    return body;
  }

  private static List<Map<String, Object>> marketList() {
    List<Map<String, Object>> out = new ArrayList<>();
    for (AiMarket m : AiMarket.values()) out.add(Map.of("id", m.name(), "label", m.label, "currency", m.currency));
    return out;
  }

  private Map<String, Object> where(Context ctx) {
    Map<String, Object> m = new LinkedHashMap<>();
    AiPanel panel = registry.panel(ctx.market());
    m.put("market", ctx.market().name());
    m.put("marketLabel", ctx.market().label);
    m.put("gameDate", ctx.gameDate() == null ? null : ctx.gameDate().toString());
    m.put("lastClose", ctx.lastIndex() < 0 ? null : ctx.lastClose(panel).toString());
    m.put("modelYear", ctx.models().map(AiModelRegistry.YearModels::year).orElse(null));
    m.put("available", ctx.models().isPresent());
    m.put("reason", ctx.reason());
    return m;
  }

  public Map<String, Object> model(String id, String marketCode) {
    Context ctx = context(AiMarket.of(marketCode));
    AiModelRegistry.Fitted f = fitted(ctx, id);
    Past past = past(ctx, id);
    Map<String, Object> pooled = pooled(past);
    Map<String, Object> pooledMean = null;
    if (!past.samples().isEmpty()) {
      pooledMean = AiModelRegistry.outOfSample(past.samples(), past.base(), past.base());
    }
    AiDataset.Split split = f.split();
    AiPanel panel = registry.panel(ctx.market());
    Map<String, Object> card = new LinkedHashMap<>();
    card.put("id", f.id());
    card.put("title", f.title());
    card.put("method", AiModelRegistry.MODEL_GBM.equals(id)
        ? "Arbres boostés, arrêt anticipé sur la validation" : "Moindres carrés sur variables standardisées");
    card.put("target", "Rendement de la séance suivante, dividende compris quand la base le connaît");
    card.putAll(where(ctx));
    card.put("dataProvenance", ctx.market().label + " : " + panel.series().size() + " titres, séances réelles du "
        + split.trainFrom() + " au " + split.trainTo() + " pour ce modèle (année de jeu " + f.year() + ").");
    Map<String, Object> splitView = new LinkedHashMap<>();
    splitView.put("train", split.train().size());
    splitView.put("validation", split.validation().size());
    splitView.put("test", past.samples().size());
    splitView.put("protocol", "Walk-forward : le modèle de l'année " + f.year()
        + " apprend sur les séances d'avant le 1er janvier " + f.year()
        + " (dernier cinquième gardé pour l'arrêt anticipé) ; le test réunit les années passées, chacune jugée par "
        + "le modèle qui ne l'avait jamais vue.");
    card.put("split", splitView);
    Map<String, Object> metrics = new LinkedHashMap<>();
    metrics.put("train", f.fit().get("train"));
    metrics.put("validation", f.fit().get("validation"));
    metrics.put("test", pooled == null ? Map.of("n", 0) : pooled);
    metrics.put("baselineMeanTest", pooledMean == null ? Map.of("n", 0) : pooledMean);
    card.put("metrics", metrics);
    card.put("walkForward", past.rows());
    card.put("globalImportance", f.fit().get("globalImportance"));
    card.put("limitations", List.of(
        "Le rendement d'une séance est presque imprévisible : un R² hors échantillon proche de zéro est le résultat "
            + "attendu sur un marché efficient, et il est montré tel quel.",
        "Le modèle prédit un rendement, ce n'est pas un conseil d'investissement.",
        "L'importance par permutation est mesurée sur la validation, avant la date de jeu ; elle décrit le modèle, "
            + "pas une causalité économique.",
        ctx.market() == AiMarket.TN ? "Seuls les titres échangés sur au moins 90 % des 63 séances passées entrent."
            : "Les dividendes des actions de ce marché ne sont pas dans la base : la cible est le rendement du prix."));
    return card;
  }

  public Map<String, Object> importance(String id, String marketCode) {
    Context ctx = context(AiMarket.of(marketCode));
    AiModelRegistry.Fitted fitted = fitted(ctx, id);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("modelId", fitted.id());
    body.put("method", "permutation_importance");
    body.put("features", fitted.fit().get("globalImportance"));
    body.put("note", "Hausse du RMSE sur la validation (avant la date de jeu) quand la variable est mélangée.");
    return body;
  }

  public Map<String, Object> predictLatest(String marketCode) {
    Context ctx = context(AiMarket.of(marketCode));
    requireModels(ctx);
    fitted(ctx, AiModelRegistry.MODEL_GBM);
    Map<String, Object> body = new LinkedHashMap<>(where(ctx));
    List<Map<String, Object>> rows = new ArrayList<>();
    for (Prediction p : predictions(ctx)) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("symbol", p.series().symbol());
      row.put("ticker", p.series().ticker());
      row.put("name", p.series().name());
      row.put("predictionGbm", round6(p.gbm()));
      row.put("predictionLinear", round6(p.linear()));
      row.put("features", featureMap(p.x()));
      newsOf(ctx, p.series().symbol()).ifPresent(d -> {
        row.put("newsTone", round4(d.tone()));
        row.put("newsCount", d.count());
      });
      rows.add(row);
    }
    body.put("predictions", rows);
    body.put("note", "Prédiction de la séance du " + ctx.gameDate() + " à partir des clôtures jusqu'au "
        + ctx.lastClose(registry.panel(ctx.market())) + ". Le résultat réel n'est pas montré : il est dans le futur du "
        + "jeu.");
    return body;
  }

  public Map<String, Object> insights(String marketCode) {
    return insights(null, marketCode);
  }

  public Map<String, Object> insights(AuthUser user, String marketCode) {
    Context ctx = context(AiMarket.of(marketCode));
    AiModelRegistry.Fitted gbm = fitted(ctx, AiModelRegistry.MODEL_GBM);
    List<Prediction> predictions = predictions(ctx);
    if (predictions.isEmpty()) {
      throw new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE",
          "Aucun titre assez échangé avant le " + ctx.gameDate() + " pour une prédiction.");
    }
    Prediction top = predictions.getFirst();
    AiDataset.Sample last = new AiDataset.Sample(top.x(), Double.NaN, ctx.lastClose(registry.panel(ctx.market())),
        ctx.gameDate(), top.series().symbol());
    Past past = past(ctx, AiModelRegistry.MODEL_GBM);
    Map<String, Object> pooled = pooled(past);
    List<Map<String, Object>> items = new ArrayList<>();
    items.add(insight("insight-dernier-test", "PREDICTION",
        "Prédiction de la séance du " + ctx.gameDate(),
        "Parmi " + predictions.size() + " titres, le modèle GBM attend le meilleur rendement de " + top.series().ticker()
            + " : " + pct(top.gbm()) + " (le moins bon : " + predictions.getLast().series().ticker() + ", "
            + pct(predictions.getLast().gbm()) + ")." + hitRateText(pooled),
        confidence(pooled), gbm.id(), last));

    Map<String, Object> portfolioCtx = portfolioContext(user);
    items.add(recommendationInsight(gbm, last, portfolioCtx));

    Map<String, Object> agent = agentProposal(gbm, last, portfolioCtx, top.series().ticker());
    items.add(insight("insight-agent", "AGENT",
        "Proposition de l'agent à règles",
        (String) agent.get("rationale"),
        (Double) agent.get("confidence"), gbm.id(), last));

    Map<String, Object> sentiment = sentiment(ctx);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> headlines = (List<Map<String, Object>>) sentiment.getOrDefault("headlines", List.of());
    List<Map<String, Object>> sentiments = headlines.stream().limit(8).toList();
    items.add(insight("insight-sentiment", "SENTIMENT", "Ton des vraies nouvelles (Loughran-McDonald)",
        (String) sentiment.get("summary"), 0.5, null, null));

    Map<String, Object> body = new LinkedHashMap<>(where(ctx));
    body.put("insights", items);
    body.put("sentimentFeed", sentiments);
    body.put("agent", agent);
    body.put("agentEvaluation", agentWalkForward(past));
    body.put("portfolioContext", portfolioCtx);
    body.put("disclaimer",
        "Les prédictions viennent de modèles entraînés sur les vraies séances d'avant l'année de jeu, complétés "
            + "éventuellement par le portefeuille simulé de l'utilisateur.");
    return body;
  }

  // ------------------------------------------------------------------ the tone of the real news (§3.4.3)

  /** The minimum t of a next-session correlation before the tone could weigh on a trade (Harvey, Liu &amp; Zhu 2016). */
  static final double SIGNIFICANT_T = 3;

  private Map<String, Object> newsReactionCache;
  private String newsReactionKey;

  /**
   * What prices did around the real news, before, on and after their session ({@link NewsReaction}). A laboratory
   * study of real history, like the Actuarial Lab: it reads every real session in base, not the replay clock, and
   * shows only averages over thousands of events, never the path of a share. New York only: Tunis and Paris have no
   * company news in base.
   */
  public synchronized Map<String, Object> newsReaction(String marketCode) {
    AiMarket market = AiMarket.of(marketCode);
    AiPanel panel = registry.panel(market);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("market", market.name());
    body.put("marketLabel", market.label);
    body.put("method", "Étude d'événement (MacKinlay 1997) : rendement anormal = rendement − (α + β × SPY), α et β "
        + "estimés sur les séances −130 à −11. Ton des titres : liste de Loughran et McDonald (2011). Moyennes "
        + "testées sur les moyennes par séance ; écart positif − négatif testé par "
        + String.format(java.util.Locale.FRANCE, "%,d", NewsReaction.PERMUTATIONS) + " permutations des tons (graine fixe).");
    body.put("scope", "Étude rétrospective sur les séances réelles en base, indépendante de l'horloge du rejeu : "
        + "elle ne montre que des moyennes sur des milliers d'événements, jamais le cours d'une action.");
    if (!NewsSentiment.covers(market)) {
      body.put("available", false);
      body.put("summary", "Pas de nouvelles par société en base pour ce pays : "
          + "l'étude n'est faite qu'aux États-Unis.");
      return body;
    }
    int lastIndex = panel.calendar().size() - 1;
    if (lastIndex >= 0) body.put("lastSession", panel.calendar().get(lastIndex).toString());
    String key = market + ":" + lastIndex;
    if (!key.equals(newsReactionKey)) {
      NewsReaction.Sample sample = lastIndex < 0 ? new NewsReaction.Sample(List.of(), List.of())
          : NewsReaction.sample(panel, news.days(panel), lastIndex);
      newsReactionCache = sample.events().size() < NewsReaction.MIN_EVENTS ? null : NewsReaction.measure(sample);
      newsReactionKey = key;
    }
    if (newsReactionCache == null) {
      body.put("available", false);
      body.put("summary", "Trop peu de séances avec des nouvelles et une fenêtre complète (il en faut "
          + NewsReaction.MIN_EVENTS + ").");
      return body;
    }
    body.put("available", true);
    body.putAll(newsReactionCache);
    return body;
  }

  public Map<String, Object> sentiment(String marketCode) {
    return sentiment(context(AiMarket.of(marketCode)));
  }

  /** The news of a share on the last close known, if any. */
  Optional<NewsSentiment.Day> newsOf(Context ctx, String symbol) {
    if (ctx.lastIndex() < 0) return Optional.empty();
    AiPanel panel = registry.panel(ctx.market());
    return Optional.ofNullable(news.days(panel).getOrDefault(symbol, Map.of()).get(ctx.lastClose(panel)));
  }

  /**
   * The real news known at the last close of the game, their tone, and what the tone was measured to be worth on the
   * sessions before: nothing published after that close is read, and the measure uses only returns already known.
   */
  Map<String, Object> sentiment(Context ctx) {
    Map<String, Object> body = new LinkedHashMap<>(where(ctx));
    body.put("method", "Liste de mots de Loughran et McDonald (2011), dictionnaire 1993-2025 de l'université "
        + "Notre-Dame : ton = (positifs − négatifs) / (positifs + négatifs), 0 sans mot des listes ; un mot positif "
        + "précédé d'une négation à moins de trois mots ne compte pas. Rien n'est ajusté sur nos données.");
    AiPanel panel = registry.panel(ctx.market());
    if (!NewsSentiment.covers(ctx.market())) {
      body.put("available", false);
      body.put("summary", "Pas de nouvelles par société en base pour ce pays : aucune source "
          + "gratuite ne les donne avec un historique. Le ton n'est mesuré qu'aux États-Unis.");
      return body;
    }
    if (ctx.lastIndex() < 0) {
      body.put("available", false);
      body.put("summary", ctx.reason());
      return body;
    }
    LocalDate lastClose = ctx.lastClose(panel);
    var days = news.days(panel);
    Map<String, Map<LocalDate, NewsSentiment.Day>> known = new HashMap<>();
    List<NewsSentiment.Scored> items = new ArrayList<>();
    Map<String, String> tickers = new HashMap<>();
    for (AiPanel.Series s : panel.series()) tickers.put(s.symbol(), s.ticker());
    for (var bySymbol : days.entrySet()) {
      for (var d : bySymbol.getValue().entrySet()) {
        if (d.getKey().isAfter(lastClose)) continue;
        known.computeIfAbsent(bySymbol.getKey(), k -> new HashMap<>()).put(d.getKey(), d.getValue());
        for (NewsSentiment.Scored sc : d.getValue().items()) items.add(sc);
      }
    }
    Optional<LocalDate[]> coverage = news.coverage(panel);
    coverage.ifPresent(c -> body.put("coverage", Map.of("from", c[0].toString(), "to", c[1].toString())));
    if (items.isEmpty()) {
      body.put("available", false);
      body.put("summary", "Les nouvelles par société commencent le " + coverage.map(c -> c[0].toString()).orElse("—")
          + " : à la clôture du " + lastClose + ", aucune n'est encore publiée. Rien d'après la date de jeu n'est lu.");
      return body;
    }
    body.put("available", true);
    // a headline citing two companies is shown once
    Map<String, NewsSentiment.Scored> distinct = new LinkedHashMap<>();
    items.sort((a, b) -> b.headline().publishedAt().compareTo(a.headline().publishedAt()));
    for (NewsSentiment.Scored sc : items) distinct.putIfAbsent(sc.headline().title() + sc.headline().publishedAt(), sc);
    List<Map<String, Object>> headlines = new ArrayList<>();
    for (NewsSentiment.Scored sc : distinct.values()) {
      if (headlines.size() >= 30) break;
      Map<String, Object> h = new LinkedHashMap<>();
      h.put("headline", sc.headline().title());
      h.put("tickers", sc.headline().symbols().stream()
          .map(x -> tickers.get(NewsSentiment.ALIASES.getOrDefault(x, x))).filter(java.util.Objects::nonNull)
          .distinct().toList());
      h.put("publishedAt", sc.headline().publishedAt().toString());
      h.put("url", sc.headline().url());
      h.put("score", round4(sc.tone().tone()));
      h.put("label", sc.tone().label());
      List<String> tokens = new ArrayList<>(sc.tone().positiveWords());
      for (String w : sc.tone().negativeWords()) tokens.add("−" + w);
      h.put("tokens", tokens);
      h.put("source", NewsSentiment.SOURCE);
      h.put("note", "Vraie nouvelle (titre et lien seulement), publiée avant la clôture du " + lastClose + ".");
      headlines.add(h);
    }
    body.put("headlines", headlines);
    List<Map<String, Object>> lastSession = new ArrayList<>();
    for (var e : known.entrySet()) {
      NewsSentiment.Day d = e.getValue().get(lastClose);
      if (d == null) continue;
      lastSession.add(Map.of("ticker", tickers.get(e.getKey()), "tone", round4(d.tone()), "count", d.count()));
    }
    lastSession.sort((a, b) -> Double.compare((Double) b.get("tone"), (Double) a.get("tone")));
    body.put("lastSession", lastSession);
    Map<String, Object> measure = SentimentMeasure.measure(SentimentMeasure.points(panel, known, ctx.lastIndex()));
    body.put("measure", measure);
    @SuppressWarnings("unchecked")
    Map<String, Object> next = (Map<String, Object>) measure.get("nextSession");
    @SuppressWarnings("unchecked")
    Map<String, Object> same = (Map<String, Object>) measure.get("sameSession");
    Double nextT = (Double) next.get("icT");
    boolean predicts = nextT != null && nextT >= SIGNIFICANT_T;
    body.put("predictsNextSession", predicts);
    String verdict;
    if (nextT == null) {
      verdict = "Trop peu de séances avec des nouvelles avant le " + lastClose + " pour juger le ton.";
    } else if (predicts) {
      verdict = "Sur les séances passées, le ton prédit la séance suivante (t = " + nextT + ").";
    } else {
      verdict = "Sur " + next.get("sessions") + " séances passées, le ton ne prédit pas la séance suivante "
          + "(corrélation de rang " + next.get("ic") + ", t = " + nextT + ") : il éclaire la décision mais "
          + "n'entre pas dans les ordres de l'agent." + (same.get("icT") == null ? ""
          : " Il suit en revanche le rendement de la même séance (t = " + same.get("icT") + ").");
    }
    body.put("verdict", verdict);
    body.put("summary", distinct.size() + " vraies nouvelles connues à la clôture du " + lastClose + ". " + verdict);
    body.put("sentimentFeedSource", NewsSentiment.SOURCE);
    return body;
  }

  public Map<String, Object> explanation(String insightId, String marketCode) {
    if (!insightId.startsWith("insight-")) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Insight introuvable.");
    }
    Context ctx = context(AiMarket.of(marketCode));
    AiModelRegistry.Fitted gbm = fitted(ctx, AiModelRegistry.MODEL_GBM);
    List<Prediction> predictions = predictions(ctx);
    if (predictions.isEmpty()) {
      throw new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE", "Aucune prédiction à expliquer.");
    }
    Prediction top = predictions.getFirst();
    double[] x = top.x();
    double[] reference = gbm.featureMeans();
    int[] players = new int[x.length];
    for (int i = 0; i < players.length; i++) players[i] = i;
    double[] phi = Explanations.shapley(gbm.model(), x, reference, players);
    double pred = gbm.model().predict(x);
    double base = gbm.model().predict(reference);
    double sum = 0;
    List<Map<String, Object>> contributions = new ArrayList<>();
    for (int i = 0; i < phi.length; i++) {
      sum += phi[i];
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("feature", AiDataset.FEATURE_NAMES[i]);
      row.put("value", round6(x[i]));
      row.put("contribution", round6(phi[i]));
      row.put("direction", phi[i] >= 0 ? "HAUSSE_PREDICTION" : "BAISSE_PREDICTION");
      contributions.add(row);
    }
    contributions.sort((a, b) -> Double.compare(Math.abs((Double) b.get("contribution")),
        Math.abs((Double) a.get("contribution"))));

    Map<String, Object> body = new LinkedHashMap<>(where(ctx));
    body.put("insightId", insightId);
    body.put("modelId", gbm.id());
    body.put("symbol", top.series().ticker());
    body.put("method", "shapley_interventional");
    body.put("prediction", round6(pred));
    body.put("baseline", round6(base));
    body.put("sumContributions", round6(sum));
    body.put("identityCheck", Math.abs((pred - base) - sum) < 1e-9);
    body.put("contributions", contributions);
    body.put("summary", top.series().ticker() + " : " + summaryFr(contributions, pred));
    body.put("limitations", List.of(
        "Valeurs de Shapley exactes sur les six variables, avec pour référence la moyenne d'entraînement.",
        "Elles expliquent le modèle, pas le marché réel."));
    return body;
  }

  /** Points of each response curve. */
  static final int CURVE_POINTS = 41;
  /** The curves and the sliders cover this share of the training values: the extremes are single sessions. */
  static final double CURVE_TAIL = 0.01;

  /**
   * Why a model expects this return of this share: exact Shapley values of the six variables, and what the model
   * would answer if one variable were different, the others unchanged (individual conditional expectation,
   * Goldstein et al. 2015). {@code moved}, when given, replaces the six variables of the share: "what if".
   */
  public Map<String, Object> explainShare(String symbol, String modelId, String marketCode, List<Double> moved) {
    Context ctx = context(AiMarket.of(marketCode));
    AiModelRegistry.Fitted f = fitted(ctx, modelId == null ? AiModelRegistry.MODEL_GBM : modelId);
    AiPanel.Series share = registry.panel(ctx.market()).series().stream()
        .filter(s -> s.symbol().equals(symbol) || s.ticker().equals(symbol)).findFirst()
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Titre inconnu sur ce marché."));
    double[] real = (ctx.lastIndex() < 0 ? Optional.<double[]>empty() : AiDataset.featuresAt(share, ctx.lastIndex()))
        .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE",
            "Ce titre n'est pas assez échangé pour être prédit."));
    int n = real.length;
    double[][] train = AiDataset.matrix(f.split().train());
    double[] low = new double[n];
    double[] high = new double[n];
    for (int i = 0; i < n; i++) {
      double[] column = new double[train.length];
      for (int k = 0; k < train.length; k++) column[k] = train[k][i];
      java.util.Arrays.sort(column);
      low[i] = Math.min(real[i], column[(int) Math.round(CURVE_TAIL * (column.length - 1))]);
      high[i] = Math.max(real[i], column[(int) Math.round((1 - CURVE_TAIL) * (column.length - 1))]);
    }
    double[] x = real.clone();
    if (moved != null && !moved.isEmpty()) {
      if (moved.size() != n) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Il faut une valeur pour chaque variable.");
      }
      for (int i = 0; i < n; i++) {
        double v = moved.get(i) == null ? Double.NaN : moved.get(i);
        // the learned range, with the rounding of a value sent back by the screen
        double slack = 1e-6 * Math.max(1, high[i] - low[i]);
        if (!(v >= low[i] - slack && v <= high[i] + slack)) {
          throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
              "Une variable sort des valeurs que le modèle a connues.");
        }
        x[i] = v;
      }
    }
    int[] players = new int[n];
    for (int i = 0; i < n; i++) players[i] = i;
    double[] phi = Explanations.shapley(f.model(), x, f.featureMeans(), players);
    List<Map<String, Object>> variables = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      double[] at = x.clone();
      double[] curve = new double[CURVE_POINTS];
      for (int k = 0; k < CURVE_POINTS; k++) {
        at[i] = low[i] + (high[i] - low[i]) * k / (CURVE_POINTS - 1);
        curve[k] = f.model().predict(at);
      }
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("feature", AiDataset.FEATURE_NAMES[i]);
      row.put("value", x[i]);
      row.put("actual", real[i]);
      row.put("average", f.featureMeans()[i]);
      row.put("contribution", phi[i]);
      row.put("min", low[i]);
      row.put("max", high[i]);
      row.put("curve", curve);
      variables.add(row);
    }
    Map<String, Object> body = new LinkedHashMap<>(where(ctx));
    body.put("modelId", f.id());
    body.put("symbol", share.symbol());
    body.put("ticker", share.ticker());
    body.put("name", share.name());
    body.put("prediction", f.model().predict(x));
    body.put("actualPrediction", f.model().predict(real));
    body.put("baseline", f.model().predict(f.featureMeans()));
    body.put("variables", variables);
    return body;
  }

  // ------------------------------------------------------------------ portfolio, recommendation, agent

  @SuppressWarnings("unchecked")
  private Map<String, Object> portfolioContext(AuthUser user) {
    Map<String, Object> ctx = new LinkedHashMap<>();
    ctx.put("available", false);
    if (user == null || portfolios == null) {
      ctx.put("reason", "Aucun portefeuille chargé pour cette requête.");
      return ctx;
    }
    try {
      Map<String, Object> list = portfolios.list(user);
      List<Map<String, Object>> items = (List<Map<String, Object>>) list.get("portfolios");
      if (items == null || items.isEmpty()) {
        ctx.put("reason", "Créez un portefeuille simulé pour lier les recommandations à vos positions.");
        return ctx;
      }
      Map<String, Object> pf = items.get(0);
      List<Map<String, Object>> positions = (List<Map<String, Object>>) pf.get("positions");
      double maxWeight = 0;
      String topSymbol = null;
      int count = positions == null ? 0 : positions.size();
      if (positions != null) {
        for (Map<String, Object> p : positions) {
          Number w = (Number) p.get("weight");
          double weight = w == null ? 0 : w.doubleValue();
          if (weight > maxWeight) {
            maxWeight = weight;
            topSymbol = (String) p.get("symbol");
          }
        }
      }
      ctx.put("available", true);
      ctx.put("portfolioId", pf.get("id"));
      ctx.put("name", pf.get("name"));
      ctx.put("equity", pf.get("equity"));
      ctx.put("positionCount", count);
      ctx.put("maxWeight", round4(maxWeight));
      ctx.put("topSymbol", topSymbol);
      ctx.put("cashWeight", equityCashWeight(pf));
      return ctx;
    } catch (RuntimeException ex) {
      ctx.put("reason", "Impossible de lire le portefeuille pour la recommandation.");
      return ctx;
    }
  }

  private static double equityCashWeight(Map<String, Object> pf) {
    Number equity = (Number) pf.get("equity");
    Number cash = (Number) pf.get("cash");
    if (equity == null || cash == null || equity.doubleValue() <= 0) return 0;
    return round4(cash.doubleValue() / equity.doubleValue());
  }

  private static Map<String, Object> recommendationInsight(AiModelRegistry.Fitted gbm, AiDataset.Sample last,
      Map<String, Object> portfolioCtx) {
    boolean linked = Boolean.TRUE.equals(portfolioCtx.get("available"));
    String detail;
    double confidence = 0.55;
    String prediction = " Prédiction GBM de la séance = " + pct(gbm.model().predict(last.x())) + ".";
    if (linked) {
      double maxW = ((Number) portfolioCtx.get("maxWeight")).doubleValue();
      String top = (String) portfolioCtx.get("topSymbol");
      int n = ((Number) portfolioCtx.get("positionCount")).intValue();
      if (maxW > 0.35) {
        detail = "Portefeuille « " + portfolioCtx.get("name") + " » : " + top + " pèse " + pct(maxW)
            + " de l'actif net. Au-delà de 35 %, la règle pédagogique recommande de réduire la concentration "
            + "(aucune opération réelle)." + prediction;
        confidence = 0.7;
      } else if (n < 3) {
        detail = "Portefeuille lié avec " + n
            + " position(s). Objectif pédagogique : viser au moins trois lignes pour limiter le risque idiosyncratique."
            + prediction;
      } else {
        detail = "Portefeuille lié (« " + portfolioCtx.get("name") + " », " + n + " positions, poids max " + pct(maxW)
            + "). Aucun dépassement de concentration critique." + prediction;
        confidence = 0.6;
      }
    } else {
      detail = "Sans portefeuille connecté : " + portfolioCtx.getOrDefault("reason", "")
          + " En simulation, limitez la concentration sur un seul titre.";
    }
    return insight("insight-reco-concentration", "RECOMMENDATION",
        linked ? "Recommandation liée au portefeuille simulé" : "Recommandation pédagogique de diversification",
        detail, confidence, gbm.id(), last);
  }

  private static Map<String, Object> agentProposal(AiModelRegistry.Fitted gbm, AiDataset.Sample last,
      Map<String, Object> portfolioCtx, String ticker) {
    double pred = gbm.model().predict(last.x());
    String action = pred > 0.002 ? "ACHETER" : pred < -0.002 ? "VENDRE" : "CONSERVER";
    double confidence = Math.min(0.85, 0.45 + Math.abs(pred) * 40);
    if (Boolean.TRUE.equals(portfolioCtx.get("available"))) {
      double maxW = ((Number) portfolioCtx.get("maxWeight")).doubleValue();
      if ("ACHETER".equals(action) && maxW > 0.4) {
        action = "CONSERVER";
        confidence = Math.min(confidence, 0.5);
      }
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("action", action);
    m.put("symbol", ticker);
    m.put("confidence", round4(confidence));
    m.put("predictedReturn", round6(pred));
    m.put("policy", "regle_seuil_gbm_plus_contrainte_concentration");
    m.put("rationale", "L'agent à règles propose " + action.toLowerCase(Locale.ROOT) + " " + ticker
        + " car la prédiction GBM de la séance vaut " + pct(pred)
        + (Boolean.TRUE.equals(portfolioCtx.get("available"))
            ? " et la contrainte de concentration du portefeuille simulé a été appliquée."
            : ".")
        + " Décision informative uniquement — aucun accès aux cours futurs.");
    m.put("humanInTheLoop", true);
    m.put("kind", "RULE_AGENT");
    return m;
  }

  /** The rule agent replayed on the earlier years, each with the model that had not seen it. */
  private static Map<String, Object> agentWalkForward(Past past) {
    int correct = 0;
    int actionable = 0;
    double signed = 0;
    double long_ = 0;
    for (int i = 0; i < past.samples().size(); i++) {
      double y = past.samples().get(i).y();
      long_ += y;
      double pred = past.predicted()[i];
      if (Math.abs(pred) <= 0.002) continue;
      actionable++;
      if (Math.signum(pred) == Math.signum(y)) correct++;
      signed += pred > 0 ? y : -y;
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("method", "walk_forward_annees_passees");
    m.put("samples", past.samples().size());
    m.put("actionable", actionable);
    m.put("directionalAccuracy", actionable == 0 ? null : round4(correct / (double) actionable));
    m.put("ruleAgentMeanSignedReturn", actionable == 0 ? null : round6(signed / actionable));
    m.put("alwaysLongMeanReturn", past.samples().isEmpty() ? null : round6(long_ / past.samples().size()));
    m.put("note", "Évaluation hors échantillon sur les années d'avant la date de jeu, sans frais ni fourchette.");
    return m;
  }

  private static Map<String, Object> insight(String id, String kind, String title, String detail, double confidence,
      String modelId, AiDataset.Sample sample) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", id);
    m.put("kind", kind);
    m.put("title", title);
    m.put("detail", detail);
    m.put("confidence", round4(confidence));
    m.put("modelId", modelId);
    m.put("hasExplanation", modelId != null);
    if (sample != null) m.put("day", sample.targetDate().toString());
    return m;
  }

  /** The share of right signs of the earlier years, the measured confidence; one half when none is known. */
  private static double confidence(Map<String, Object> pooled) {
    Object hit = pooled == null ? null : pooled.get("hitRate");
    return hit == null ? 0.5 : round4(((Number) hit).doubleValue());
  }

  private static String hitRateText(Map<String, Object> pooled) {
    Object hit = pooled == null ? null : pooled.get("hitRate");
    if (hit == null) return " Aucune année passée pour mesurer sa fiabilité.";
    return " Sur les années passées, il a trouvé le bon sens " + String.format(Locale.FRANCE, "%.1f",
        ((Number) hit).doubleValue() * 100) + " % du temps.";
  }

  private static Map<String, Object> featureMap(double[] x) {
    Map<String, Object> m = new LinkedHashMap<>();
    for (int i = 0; i < AiDataset.FEATURE_NAMES.length; i++) m.put(AiDataset.FEATURE_NAMES[i], round6(x[i]));
    return m;
  }

  private static String summaryFr(List<Map<String, Object>> contributions, double pred) {
    String top = (String) contributions.get(0).get("feature");
    double c = (Double) contributions.get(0).get("contribution");
    return "prédiction " + pct(pred) + ". Principale contribution : " + top + " (" + (c >= 0 ? "+" : "") + round6(c)
        + ").";
  }

  private static String pct(double v) {
    return String.format(Locale.FRANCE, "%+.2f %%", v * 100);
  }

  private static double round4(double v) {
    return Math.round(v * 10_000.0) / 10_000.0;
  }

  private static double round6(double v) {
    return Math.round(v * 1_000_000.0) / 1_000_000.0;
  }
}
