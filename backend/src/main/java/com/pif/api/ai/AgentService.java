package com.pif.api.ai;

import com.pif.api.finance.Money;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.EodReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.market.UsReplay;
import com.pif.api.stress.ml.Explanations;
import com.pif.api.trading.Accounts;
import com.pif.api.trading.TradingRules;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The trading agent (cahier §3.4.2): a portfolio of its own that trades the replay on the walk-forward predictions,
 * with a player's prices and costs, set against buying and holding and against a moving average.
 *
 * <p>Its rule: after each close, it ranks the shares of the universe by the return the model of the next session's
 * year expects. It buys a share only if that return pays the whole round trip (commission and tax both ways, and the
 * price impact of the order at the auction, κ√Q each way). It keeps a share held while the next session is expected
 * to gain: the cost of the sale is paid whenever the sale happens, so it does not argue for keeping a share expected
 * to fall. It holds {@value #MAX_LINES} lines at most, each a fifth of the portfolio. It never touches a player's
 * money: the player sees each decision and its reasons, and may follow it or not.
 *
 * <p>Everything is a pure function of the sessions up to the last close of the game: the agent's portfolio is
 * recomputed from 1 January of the game year, the same every time, and nothing is stored.
 */
@Service
public class AgentService {

  /** Capital of the agent and of the references, in the market's currency (Conception: a player's usual stake). */
  static final double CAPITAL = Money.toAmount(100_000);
  /** Lines held at most (Conception: 20 % each, below the platform's 35 % concentration alert). */
  static final int MAX_LINES = 5;

  private final AiService ai;
  private final Function<AiMarket, AgentSimulator.Exchange> exchanges;
  private final Map<String, Map<String, Object>> pastYears = new ConcurrentHashMap<>();

  @Autowired
  public AgentService(AiService ai, AiPanelLoader loader, @Autowired(required = false) BvmtReplay tunis,
      @Autowired(required = false) EuronextReplay paris, @Autowired(required = false) UsReplay newYork) {
    this(ai, market -> switch (market) {
      case TN -> tunis == null ? null : tunisExchange(tunis, loader);
      case FR -> paris == null ? null : eodExchange(paris, market, loader);
      case US -> newYork == null ? null : eodExchange(newYork, market, loader);
    });
  }

  AgentService(AiService ai, Function<AiMarket, AgentSimulator.Exchange> exchanges) {
    this.ai = ai;
    this.exchanges = exchanges;
  }

  // ------------------------------------------------------------------ the agent's rule

  /** One decision of the agent on one share, with its reasons. */
  record Decision(String symbol, String action, double expected, double threshold, String reason) {}

  /** The agent: walk-forward predictions, cost-aware entries and exits, five lines at most. */
  final class Agent implements AgentSimulator.Strategy {
    private final AiMarket market;
    private final AiPanel panel;
    private final AgentSimulator.Exchange exchange;
    final Map<Integer, List<Decision>> decisions = new HashMap<>();

    Agent(AiMarket market, AiPanel panel, AgentSimulator.Exchange exchange) {
      this.market = market;
      this.panel = panel;
      this.exchange = exchange;
    }

    public String id() {
      return "agent";
    }

    public String label() {
      return "Agent (prédiction GBM, coûts compris)";
    }

    public int lines(int index) {
      return MAX_LINES;
    }

    public Set<String> hold(int index, Set<String> held, AgentSimulator.Book book) {
      List<Decision> out = decide(index, held, book.lastEquity());
      decisions.put(index, out);
      Set<String> keep = new LinkedHashSet<>();
      for (Decision d : out) {
        if (d.action().equals("ACHETER") || d.action().equals("CONSERVER")) {
          keep.add(d.symbol());
          book.reasons.put(d.symbol(), d.reason());
        } else if (d.action().equals("VENDRE")) {
          book.reasons.put(d.symbol(), d.reason());
        }
      }
      return keep;
    }

    List<Decision> decide(int index, Set<String> held, double equity) {
      List<Decision> out = new ArrayList<>();
      if (index + 1 >= panel.calendar().size()) return out;
      int year = panel.calendar().get(index + 1).getYear();
      var models = ai.registry().year(market, year);
      if (models.isEmpty()) {
        for (String s : held) out.add(new Decision(s, "CONSERVER", 0, 0, "Pas de modèle pour " + year + "."));
        return out;
      }
      var gbm = models.get().gbm().model();
      Map<String, double[]> features = new LinkedHashMap<>();
      for (AiPanel.Series s : panel.series()) {
        AiDataset.featuresAt(s, index).ifPresent(x -> features.put(s.symbol(), x));
      }
      LocalDate decidedOn = panel.calendar().get(index);
      double slot = equity / MAX_LINES;
      List<Map.Entry<String, Double>> ranked = new ArrayList<>();
      for (var e : features.entrySet()) ranked.add(Map.entry(e.getKey(), gbm.predict(e.getValue())));
      ranked.sort(Map.Entry.<String, Double>comparingByValue().reversed());
      int lines = 0;
      for (String s : held) {
        Double p = features.containsKey(s) ? gbm.predict(features.get(s)) : null;
        if (p == null) {
          out.add(new Decision(s, "VENDRE", 0, 0,
              "Sorti de l'univers liquide : plus de prédiction pour justifier la ligne."));
        } else if (p > 0) {
          out.add(new Decision(s, "CONSERVER", p, 0, "Rendement attendu " + pct(p)
              + " : la prochaine séance devrait encore rapporter."));
          lines++;
        } else {
          out.add(new Decision(s, "VENDRE", p, 0, "Rendement attendu " + pct(p)
              + " : plus de gain attendu, la vente (qu'il faudra payer tôt ou tard) se fait maintenant."));
        }
      }
      for (var e : ranked) {
        if (held.contains(e.getKey())) continue;
        double p = e.getValue();
        double roundTrip = roundTrip(e.getKey(), decidedOn, slot);
        if (p > roundTrip && lines < MAX_LINES) {
          out.add(new Decision(e.getKey(), "ACHETER", p, roundTrip, "Rendement attendu " + pct(p) + ", au-dessus du "
              + "coût aller-retour de " + pct(roundTrip) + " (commission, taxe et impact à l'enchère)."));
          lines++;
        } else if (out.size() < MAX_LINES * 3) {
          out.add(new Decision(e.getKey(), "ATTENDRE", p, roundTrip, p > roundTrip
              ? "Rendement attendu " + pct(p) + " suffisant, mais les " + MAX_LINES + " lignes sont prises."
              : "Rendement attendu " + pct(p) + ", sous le coût aller-retour de " + pct(roundTrip) + "."));
        }
      }
      return out;
    }

    private double roundTrip(String symbol, LocalDate on, double slot) {
      FeeSchedule f = exchange.fees(symbol, on);
      return (2 * f.feeBps() + f.buyTaxBps() + f.sellTaxBps()) / 10_000 + 2 * impact(symbol, on, slot);
    }

    /** κ√Q of a line of {@code slot}, with κ and the price of the session decided on (the past). */
    private double impact(String symbol, LocalDate on, double slot) {
      MarketQuote q = exchange.open(symbol, on);
      if (q == null || q.last() <= 0) return 0;
      return q.book().kappa() * Math.sqrt(slot / q.last());
    }
  }

  // ------------------------------------------------------------------ the endpoint

  public Map<String, Object> agent(String marketCode) {
    AiMarket market = AiMarket.of(marketCode);
    AiService.Context ctx = ai.context(market);
    if (ctx.gameDate() == null || ctx.lastIndex() < 0) {
      throw new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE", ctx.reason());
    }
    AgentSimulator.Exchange exchange = exchanges.apply(market);
    if (exchange == null) {
      throw new ApiException(HttpStatus.CONFLICT, "MODEL_UNAVAILABLE", "Le rejeu de ce marché n'est pas chargé.");
    }
    AiPanel panel = ai.registry().panel(market);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("market", market.name());
    body.put("marketLabel", market.label);
    body.put("currency", market.currency);
    body.put("gameDate", ctx.gameDate().toString());
    body.put("lastClose", panel.calendar().get(ctx.lastIndex()).toString());
    body.put("capital", Money.fromAmount(CAPITAL));
    body.put("rules", rules());

    // this year, from its first session to the last close of the game
    int year = ctx.gameDate().getYear();
    int from = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(year, 1, 1));
    Map<String, Object> ytd = new LinkedHashMap<>();
    ytd.put("year", year);
    Agent agent = new Agent(market, panel, exchange);
    if (from <= ctx.lastIndex() && from > 0) {
      ytd.put("from", panel.calendar().get(from).toString());
      ytd.put("to", panel.calendar().get(ctx.lastIndex()).toString());
      AgentSimulator sim = new AgentSimulator(panel, cached(exchange));
      AgentSimulator.Book agentBook = sim.run(agent, from, ctx.lastIndex(), CAPITAL);
      ytd.put("strategies", List.of(
          strategy(agent, agentBook),
          strategy(sim.buyAndHold(), sim.run(sim.buyAndHold(), from, ctx.lastIndex(), CAPITAL)),
          strategy(sim.movingAverage(), sim.run(sim.movingAverage(), from, ctx.lastIndex(), CAPITAL))));
      ytd.put("positions", positions(agentBook, panel, exchange, panel.calendar().get(ctx.lastIndex())));
      ytd.put("journal", journal(agentBook, panel));
      body.put("decisions", explained(market, agent.decide(ctx.lastIndex(),
          Set.copyOf(agentBook.positions.keySet()), agentBook.lastEquity()), panel, ctx));
    } else {
      ytd.put("strategies", List.of());
      body.put("decisions", explained(market, agent.decide(ctx.lastIndex(), Set.of(), CAPITAL), panel, ctx));
    }
    body.put("yearToDate", ytd);

    // the earlier years, each with the model that had not seen it
    List<Map<String, Object>> past = new ArrayList<>();
    for (int y : ai.registry().years(market)) {
      if (y >= year) break;
      past.add(pastYears.computeIfAbsent(market + "-" + y, k -> pastYear(market, panel, exchange, y)));
    }
    body.put("pastYears", past);
    body.put("note", "L'agent a son propre portefeuille et ne touche jamais à celui du joueur. Ses ordres de la "
        + "séance du " + ctx.gameDate() + " ont été décidés après la clôture du "
        + panel.calendar().get(ctx.lastIndex()) + " ; leur prix sera connu à l'ouverture.");
    return body;
  }

  private Map<String, Object> pastYear(AiMarket market, AiPanel panel, AgentSimulator.Exchange exchange, int year) {
    int from = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(year, 1, 1));
    int to = AgentSimulator.indexOf(panel.calendar(), LocalDate.of(year + 1, 1, 1)) - 1;
    AgentSimulator sim = new AgentSimulator(panel, cached(exchange));
    Agent agent = new Agent(market, panel, exchange);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("year", year);
    m.put("strategies", List.of(
        strategy(agent, sim.run(agent, from, to, CAPITAL)),
        strategy(sim.buyAndHold(), sim.run(sim.buyAndHold(), from, to, CAPITAL)),
        strategy(sim.movingAverage(), sim.run(sim.movingAverage(), from, to, CAPITAL))));
    return m;
  }

  private static Map<String, Object> strategy(AgentSimulator.Strategy s, AgentSimulator.Book book) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", s.id());
    m.put("label", s.label());
    Map<String, Object> perf = AgentSimulator.performance(book, CAPITAL);
    for (String k : List.of("finalEquity", "fees", "impact", "dividends")) {
      perf.put(k, Money.fromAmount(((Number) perf.get(k)).doubleValue()));
    }
    m.putAll(perf);
    List<Map<String, Object>> curve = new ArrayList<>();
    for (int i = 0; i < book.dates.size(); i++) {
      curve.add(Map.of("date", book.dates.get(i).toString(), "equity", Money.fromAmount(book.equity.get(i))));
    }
    m.put("curve", curve);
    return m;
  }

  private List<Map<String, Object>> positions(AgentSimulator.Book book, AiPanel panel,
      AgentSimulator.Exchange exchange, LocalDate day) {
    Map<String, AiPanel.Series> series = AiModelRegistry.bySymbol(panel);
    List<Map<String, Object>> out = new ArrayList<>();
    for (var p : book.positions.entrySet()) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("ticker", series.get(p.getKey()).ticker());
      m.put("quantity", p.getValue());
      m.put("value", Money.fromAmount(p.getValue() * exchange.close(p.getKey(), day)));
      out.add(m);
    }
    return out;
  }

  private static List<Map<String, Object>> journal(AgentSimulator.Book book, AiPanel panel) {
    Map<String, AiPanel.Series> series = AiModelRegistry.bySymbol(panel);
    List<Map<String, Object>> out = new ArrayList<>();
    List<AgentSimulator.Trade> trades = book.trades;
    for (int i = trades.size() - 1; i >= 0 && out.size() < 20; i--) {
      AgentSimulator.Trade t = trades.get(i);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("date", t.date().toString());
      m.put("ticker", series.get(t.symbol()).ticker());
      m.put("side", t.side().name());
      m.put("quantity", t.quantity());
      m.put("price", Money.fromAmount(t.price()));
      m.put("fees", Money.fromAmount(t.fees()));
      m.put("impact", Money.fromAmount(t.impact()));
      m.put("reason", t.reason());
      out.add(m);
    }
    return out;
  }

  /** The decisions for the game session, each with the model's reasons (exact Shapley values) on a trade. */
  private List<Map<String, Object>> explained(AiMarket market, List<Decision> decisions, AiPanel panel,
      AiService.Context ctx) {
    Map<String, AiPanel.Series> series = AiModelRegistry.bySymbol(panel);
    var models = ctx.models();
    List<Map<String, Object>> out = new ArrayList<>();
    for (Decision d : decisions) {
      Map<String, Object> m = new LinkedHashMap<>();
      AiPanel.Series s = series.get(d.symbol());
      m.put("ticker", s.ticker());
      m.put("name", s.name());
      m.put("action", d.action());
      m.put("expected", round6(d.expected()));
      m.put("threshold", round6(d.threshold()));
      m.put("reason", d.reason());
      // the news of the share known at the last close: context for the player, not a reason of the agent
      ai.newsOf(ctx, d.symbol()).ifPresent(day -> {
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("tone", round6(day.tone()));
        n.put("count", day.count());
        n.put("latest", day.items().getFirst().headline().title());
        m.put("news", n);
      });
      Optional<double[]> x = AiDataset.featuresAt(s, ctx.lastIndex());
      if (models.isPresent() && x.isPresent() && !d.action().equals("ATTENDRE")) {
        var gbm = models.get().gbm();
        int[] players = {0, 1, 2, 3, 4, 5};
        double[] phi = Explanations.shapley(gbm.model(), x.get(), gbm.featureMeans(), players);
        List<Map<String, Object>> why = new ArrayList<>();
        for (int i = 0; i < phi.length; i++) {
          why.add(Map.of("feature", AiDataset.FEATURE_NAMES[i], "contribution", round6(phi[i])));
        }
        why.sort((a, b) -> Double.compare(Math.abs((Double) b.get("contribution")),
            Math.abs((Double) a.get("contribution"))));
        m.put("contributions", why.subList(0, 3));
      }
      out.add(m);
    }
    return out;
  }

  private static Map<String, Object> rules() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("maxLines", MAX_LINES);
    m.put("entry", "Achat si le rendement attendu dépasse le coût aller-retour : commission et taxe à l'achat et à "
        + "la vente, plus deux fois l'impact κ√Q de l'enchère.");
    m.put("exit", "Vente dès que la séance suivante n'est plus attendue en hausse : le coût de la vente sera payé de "
        + "toute façon, il ne justifie pas de garder un titre attendu en baisse.");
    m.put("execution", "Ordres à l'enchère d'ouverture de la séance suivante, au prix qu'aurait un joueur.");
    m.put("references", List.of("Acheter et conserver l'univers à parts égales",
        "Moyenne mobile 50 séances (Brock, Lakonishok et LeBaron 1992)"));
    return m;
  }

  // ------------------------------------------------------------------ the replays as exchanges

  private static AgentSimulator.Exchange cached(AgentSimulator.Exchange e) {
    Map<String, MarketQuote> opens = new HashMap<>();
    Map<String, Double> closes = new HashMap<>();
    return new AgentSimulator.Exchange() {
      public MarketQuote open(String symbol, LocalDate date) {
        String k = symbol + date;
        if (!opens.containsKey(k)) opens.put(k, e.open(symbol, date));
        return opens.get(k);
      }

      public double close(String symbol, LocalDate date) {
        return closes.computeIfAbsent(symbol + date, k -> e.close(symbol, date));
      }

      public double dividend(String symbol, LocalDate date) {
        return e.dividend(symbol, date);
      }

      public FeeSchedule fees(String symbol, LocalDate date) {
        return e.fees(symbol, date);
      }

      public double withholding() {
        return e.withholding();
      }
    };
  }

  private static final long DAY_MS = SimulatedMarketProvider.BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;
  private static final long LAST_PERIOD_MS = SimulatedMarketProvider.BUCKET_MS
      * (SimulatedMarketProvider.BUCKETS_PER_DAY - 1);
  private static final FeeSchedule EQUITY = TradingRules.FEE_SCHEDULES.get("EQUITY");

  /** Tunis: the BVMT replay at the real date (history or loop 0), BVMT dividends net of 10 % withholding. */
  static AgentSimulator.Exchange tunisExchange(BvmtReplay replay, AiPanelLoader loader) {
    return new AgentSimulator.Exchange() {
      private Instant start(LocalDate date) {
        return replay.sessionStart(date).orElse(null);
      }

      public MarketQuote open(String symbol, LocalDate date) {
        Instant at = start(date);
        return at == null ? null : replay.quote(symbol, at);
      }

      public double close(String symbol, LocalDate date) {
        Instant at = start(date);
        MarketQuote q = at == null ? null : replay.quote(symbol, at.plusMillis(LAST_PERIOD_MS));
        return q == null ? 0 : q.last();
      }

      public double dividend(String symbol, LocalDate date) {
        double y = loader.dividendYield(symbol, date);
        if (y <= 0) return 0;
        List<LocalDate> calendar = replay.calendar();
        int p = AgentSimulator.indexOf(calendar, date);
        return p <= 0 ? 0 : y * close(symbol, calendar.get(p - 1));
      }

      public FeeSchedule fees(String symbol, LocalDate date) {
        return EQUITY;
      }

      public double withholding() {
        return BvmtReplay.PROFILE.dividendWithholding();
      }
    };
  }

  /** Paris and New York: the replay's loop 0 (the real prices), French tax on purchases, SEC fee on sales. */
  static AgentSimulator.Exchange eodExchange(EodReplay replay, AiMarket market, AiPanelLoader loader) {
    return new AgentSimulator.Exchange() {
      private Instant start(LocalDate date) {
        List<LocalDate> calendar = replay.calendar();
        int p = java.util.Collections.binarySearch(calendar, date);
        return p < 0 ? null : Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli() + p * DAY_MS);
      }

      public MarketQuote open(String symbol, LocalDate date) {
        Instant at = start(date);
        return at == null ? null : replay.quote(symbol, at);
      }

      public double close(String symbol, LocalDate date) {
        Instant at = start(date);
        MarketQuote q = at == null ? null : replay.quote(symbol, at.plusMillis(LAST_PERIOD_MS));
        return q == null ? 0 : q.last();
      }

      public double dividend(String symbol, LocalDate date) {
        return 0;
      }

      public FeeSchedule fees(String symbol, LocalDate date) {
        double buyTax = market == AiMarket.FR && loader.ttf(symbol)
            ? (date.isBefore(Accounts.TTF_RATE_CHANGE) ? Accounts.TTF_BPS_BEFORE : Accounts.TTF_BPS) : 0;
        double sellTax = 0;
        if (market == AiMarket.US) {
          var rate = Accounts.SEC_FEE_PER_MILLION.floorEntry(date);
          sellTax = rate == null ? 0 : rate.getValue() / 100;
        }
        return new FeeSchedule(EQUITY.feeBps(), EQUITY.minFee(), buyTax, sellTax);
      }

      public double withholding() {
        return 0;
      }
    };
  }

  private static String pct(double v) {
    return String.format(Locale.FRANCE, "%.2f %%", v * 100);
  }

  private static double round6(double v) {
    return Math.round(v * 1_000_000.0) / 1_000_000.0;
  }
}
