package com.pif.api.backtest;

import com.pif.api.backtest.BacktestDtos.RunRequest;
import com.pif.api.backtest.BacktestEngine.Result;
import com.pif.api.backtest.BacktestEngine.Trade;
import com.pif.api.backtest.Strategy.Bar;
import com.pif.api.backtest.Strategy.Line;
import com.pif.api.finance.Money;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.Provenance;
import com.pif.api.market.SessionClose;
import com.pif.api.trading.Accounts;
import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRules;
import com.pif.api.web.ApiException;
import com.pif.api.web.Messages;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Backtests on the real sessions of one replayed market, with the prices and the costs of the desk. The window stops at
 * the last close the game has shown: a strategy is never tested on prices the player has not seen yet.
 */
@Service
public class BacktestService {

  /** Sessions before the first decision: the window on which the desk measures an order's price impact (κ and V). */
  static final int LIQUIDITY_WINDOW = 21;

  private static final Provenance PROVENANCE = new Provenance("market-replay", "HISTORICAL", "MIXED",
      "Clôtures réelles des séances déjà rejouées, aux cours et aux coûts du desk.");

  private final TradingRepository trading;
  private final PriceFeed feed;
  private final Clock clock;

  public BacktestService(TradingRepository trading, PriceFeed feed, Clock clock) {
    this.trading = trading;
    this.feed = feed;
    this.clock = clock;
  }

  /** The sessions a backtest may use on each market: after the first liquidity window, up to the last known close. */
  public List<Map<String, Object>> periods() {
    Instant now = clock.instant();
    List<Map<String, Object>> out = new ArrayList<>();
    addPeriod(out, "TN", feed.replay().history(), feed.replay().session(now).map(s -> s.date()).orElse(null));
    addPeriod(out, "FR", feed.paris().calendar(), feed.paris().session(now).map(s -> s.date()).orElse(null));
    addPeriod(out, "US", feed.us().calendar(), feed.us().session(now).map(s -> s.date()).orElse(null));
    return out;
  }

  private static void addPeriod(List<Map<String, Object>> out, String market, List<LocalDate> calendar,
      LocalDate playing) {
    if (playing == null) return;
    List<LocalDate> known = calendar.stream().filter(d -> d.isBefore(playing)).toList();
    if (known.size() < LIQUIDITY_WINDOW + 2) return;
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("market", market);
    m.put("from", known.get(LIQUIDITY_WINDOW).toString());
    m.put("to", known.get(known.size() - 1).toString());
    m.put("sessions", known.size() - LIQUIDITY_WINDOW);
    out.add(m);
  }

  public Map<String, Object> run(RunRequest request) {
    Strategy strategy = BacktestDtos.strategyOf(request.strategy());
    List<InstrumentRow> instruments = instruments(request);
    List<String> symbols = instruments.stream().map(InstrumentRow::symbol).toList();
    List<Bar> bars = bars(instruments, request.end());
    int first = Math.max(LIQUIDITY_WINDOW, strategy.warmUp(request.params()) - 1);
    while (first < bars.size() && bars.get(first).date().isBefore(request.start())) first++;
    if (bars.size() - first < 2) throw refusal("HISTORY_UNAVAILABLE", Messages.get("backtest.history_insufficient"));

    Map<String, Integer> lots = new LinkedHashMap<>();
    for (InstrumentRow i : instruments) lots.put(i.symbol(), Math.max(1, i.lotSize()));
    double cash = Money.toAmount(request.initialCash());
    Result result = BacktestEngine.run(strategy, symbols, bars, first, request.params(), lots, cash);
    // the reference trades the same shares, on the same sessions, with the same costs
    Result reference = strategy instanceof BuyAndHoldStrategy ? null
        : BacktestEngine.run(new BuyAndHoldStrategy(), symbols, bars, first, Map.of(), lots, cash);

    Map<String, Object> m = new LinkedHashMap<>();
    m.put("provenance", PROVENANCE.toJson());
    m.put("assumptions", assumptions(Accounts.marketOf(instruments.get(0))));
    m.put("strategy", request.strategy());
    m.put("symbols", symbols);
    m.put("market", Accounts.marketOf(instruments.get(0)));
    m.put("currency", instruments.get(0).quoteCurrency());
    m.put("start", bars.get(first).date().toString());
    m.put("end", bars.get(bars.size() - 1).date().toString());
    m.put("initialCash", request.initialCash());
    m.put("finalEquity", Money.fromAmount(result.finalEquity()));
    m.put("params", request.params());
    m.put("metrics", metrics(BacktestMetrics.compute(result, cash)));
    m.put("reference", reference == null ? null : metrics(BacktestMetrics.compute(reference, cash)));
    m.put("fees", Money.fromAmount(result.fees()));
    m.put("impactCost", Money.fromAmount(result.impactCost()));
    m.put("dividends", Money.fromAmount(result.dividends()));
    List<Map<String, Object>> curve = new ArrayList<>();
    for (int i = 0; i < result.curve().size(); i++) {
      Map<String, Object> p = new LinkedHashMap<>();
      p.put("date", result.curve().get(i).date().toString());
      p.put("equity", Money.fromAmount(result.curve().get(i).equity()));
      p.put("drawdown", result.curve().get(i).drawdown());
      p.put("reference", reference == null ? null : Money.fromAmount(reference.curve().get(i).equity()));
      curve.add(p);
    }
    m.put("curve", curve);
    m.put("trades", result.trades().stream().map(BacktestService::trade).toList());
    return m;
  }

  private List<InstrumentRow> instruments(RunRequest request) {
    List<InstrumentRow> out = new ArrayList<>();
    for (String symbol : request.symbols().stream().map(s -> s.toUpperCase(Locale.ROOT)).distinct().toList()) {
      InstrumentRow row = trading.instrumentBySymbol(symbol).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
          "INSTRUMENT_NOT_FOUND", Messages.format("portfolio.instrument_not_found_symbol", symbol)));
      if (row.fictional()) {
        throw refusal("FICTIONAL_RETIRED", "Le backtest porte sur les séances réelles rejouées ; " + symbol
            + " est un ancien titre fictif.");
      }
      if ("BOND".equals(row.assetClass())) {
        throw refusal("BOND_NOT_SUPPORTED", "Le backtest porte sur les actions et les fonds. Un bon du Trésor rapporte "
            + "surtout des coupons : son rendement se lit sur la page des BTA.");
      }
      if (!out.isEmpty() && !Accounts.marketOf(row).equals(Accounts.marketOf(out.get(0)))) {
        throw refusal("ONE_MARKET_ONLY", "Un backtest porte sur un seul marché, comme un compte : on n'additionne pas "
            + "des dinars, des euros et des dollars.");
      }
      out.add(row);
    }
    if (MovingAverageCrossoverStrategy.ID.equals(request.strategy()) && out.size() > 1) {
      throw refusal("ONE_SHARE_ONLY", "Le croisement de moyennes se teste sur un seul titre à la fois.");
    }
    if (PeriodicRebalancingStrategy.ID.equals(request.strategy()) && out.size() < 2) {
      throw refusal("TWO_SHARES_NEEDED", "Rééquilibrer demande au moins deux titres.");
    }
    return out;
  }

  /** The sessions every share has, up to {@code end}: one market has one calendar, so none is lost in the middle. */
  private List<Bar> bars(List<InstrumentRow> instruments, LocalDate end) {
    Instant now = clock.instant();
    TreeMap<LocalDate, Map<String, Line>> byDate = new TreeMap<>();
    for (InstrumentRow i : instruments) {
      for (SessionClose s : feed.knownSessions(i.providerSymbol(), now)) {
        if (s.date().isAfter(end)) break;
        byDate.computeIfAbsent(s.date(), d -> new LinkedHashMap<>()).put(i.symbol(), new Line(s, fees(i, s.date())));
      }
    }
    List<Bar> out = new ArrayList<>();
    byDate.forEach((date, lines) -> {
      if (lines.size() == instruments.size()) out.add(new Bar(date, lines));
    });
    return out;
  }

  /** What the desk charges on that session: commission, French transaction tax, SEC fee. */
  private static FeeSchedule fees(InstrumentRow i, LocalDate session) {
    FeeSchedule f = TradingRules.FEE_SCHEDULES.get(i.assetClass());
    return new FeeSchedule(f.feeBps(), f.minFee(), Accounts.buyTaxBps(i, session), Accounts.sellTaxBps(i, session));
  }

  private static ApiException refusal(String code, String message) {
    return new ApiException(HttpStatus.BAD_REQUEST, code, message);
  }

  private static Map<String, Object> metrics(BacktestMetrics.Metrics x) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("sessions", x.sessions());
    m.put("totalReturn", x.totalReturn());
    m.put("annualizedReturn", x.annualizedReturn());
    m.put("volatility", x.volatility());
    m.put("sharpe", x.sharpe());
    m.put("sharpeStandardError", x.sharpeStandardError());
    m.put("maxDrawdown", x.maxDrawdown());
    m.put("sales", x.sales());
    m.put("winningSales", x.winningSales());
    return m;
  }

  private static Map<String, Object> trade(Trade t) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("date", t.date().toString());
    m.put("symbol", t.symbol());
    m.put("side", t.side().name());
    m.put("quantity", t.quantity());
    m.put("price", Money.fromAmount(t.price()));
    m.put("fee", Money.fromAmount(t.fee()));
    m.put("impactCost", Money.fromAmount(t.impactCost()));
    m.put("gain", t.gain() == null ? null : Money.fromAmount(t.gain()));
    return m;
  }

  static List<String> assumptions(String market) {
    List<String> list = new ArrayList<>();
    list.add("La décision se prend après la clôture d'une séance ; l'ordre passe à la clôture de la séance suivante. "
        + "Aucun cours futur n'est utilisé, et le test s'arrête à la veille de la séance rejouée.");
    list.add("Les cours sont ceux du desk : les divisions d'actions et les actions gratuites sont corrigées.");
    list.add("Un ordre fait bouger le prix comme au desk : clôture × (1 ± κ√Q), avec κ = σ/√V mesuré sur les 21 séances "
        + "précédentes.");
    list.add("Un ordre ne dépasse pas le volume moyen d'une séance ; le reste passe les séances suivantes (choix de "
        + "conception). Rien ne passe un jour où le titre n'a pas coté.");
    list.add(switch (market) {
      case "FR" -> "Frais du desk : 0,25 % avec un minimum de 0,500 €, plus la taxe française sur les achats.";
      case "US" -> "Frais du desk : 0,25 % (0,10 % pour un fonds) avec un minimum de 0,500 $, plus les frais de la SEC sur "
          + "les ventes.";
      default -> "Frais du desk : 0,25 % avec un minimum de 0,500 DT.";
    });
    list.add("TN".equals(market)
        ? "Les dividendes connus depuis 2022 sont versés en cash, comme au desk. Avant 2022, ils manquent : le rendement "
            + "est un peu sous-estimé."
        : "Les dividendes ordinaires ne sont pas versés, comme au desk : le rendement est un peu sous-estimé.");
    if (!"TN".equals(market)) {
      list.add("Les titres proposés sont ceux de l'indice d'aujourd'hui : ceux qui en sont sortis manquent, ce qui embellit "
          + "le passé (biais du survivant).");
    }
    list.add("Le cash ne rapporte rien, comme dans le jeu. Les mesures annuelles comptent 252 séances.");
    return list;
  }
}
