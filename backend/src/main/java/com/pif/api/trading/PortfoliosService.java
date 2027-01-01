package com.pif.api.trading;

import static com.pif.api.trading.TradingViews.dt;
import static com.pif.api.trading.TradingViews.enrichQuoteMeta;
import static com.pif.api.trading.TradingViews.enrichReplayMeta;
import static com.pif.api.trading.TradingViews.evaluationView;
import static com.pif.api.trading.TradingViews.executionView;
import static com.pif.api.trading.TradingViews.orderView;
import static com.pif.api.trading.TradingViews.quoteView;

import com.pif.api.admin.AdminDtos;
import com.pif.api.data.Db;
import com.pif.api.finance.Holding;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.Money;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.finance.Valuation;
import com.pif.api.market.BtaMarket;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.PricePoint;
import com.pif.api.market.Provenance;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.options.OptionBook;
import com.pif.api.options.OptionMarket;
import com.pif.api.options.OptionPricer;
import com.pif.api.options.OptionsRepository;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.Analytics.AnalyticsInput;
import com.pif.api.trading.Analytics.CashEntryInput;
import com.pif.api.trading.Analytics.EquityPoint;
import com.pif.api.trading.Analytics.ExecutionInput;
import com.pif.api.trading.Analytics.FlowPoint;
import com.pif.api.trading.Analytics.HoldingInput;
import com.pif.api.trading.Engine.Book;
import com.pif.api.trading.Engine.Evaluation;
import com.pif.api.trading.Engine.Fill;
import com.pif.api.trading.Engine.InstrumentTerms;
import com.pif.api.trading.Engine.OrderRequest;
import com.pif.api.trading.Engine.Period;
import com.pif.api.trading.Engine.WorkingOrder;
import com.pif.api.trading.TradingRepository.CashEntryRow;
import com.pif.api.trading.TradingRepository.ExecutionRow;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRepository.NewExecution;
import com.pif.api.trading.TradingRepository.NewOrder;
import com.pif.api.trading.TradingRepository.NewSnapshot;
import com.pif.api.trading.TradingRepository.OrderRow;
import com.pif.api.trading.TradingRepository.PortfolioRow;
import com.pif.api.trading.TradingRepository.Sequences;
import com.pif.api.web.ApiException;
import com.pif.api.web.NumberText;
import com.pif.api.web.Messages;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Portfolio use cases. Every operation runs in one database transaction that first takes the
 * portfolio's row lock (SELECT … FOR UPDATE), so concurrent requests on the same portfolio are serialized by
 * PostgreSQL rather than by an application lock; then it loads the book, matches working orders against every quote
 * period since the last match, persists the result and only then performs the operation.
 */
@Service
public class PortfoliosService {

  private static final int RISK_WINDOW_DAYS = 250;
  private static final java.util.regex.Pattern NOT_TRADABLE =
      java.util.regex.Pattern.compile("\"tradable\"\\s*:\\s*false");
  private static final Duration DAY = Duration.ofDays(1);
  private static final Duration QUOTE_PERIOD = Duration.ofMillis(SimulatedMarketProvider.BUCKET_MS);

  private final TradingRepository repo;
  private final SimulatedMarketProvider provider;
  private final com.pif.api.market.PriceFeed feed;
  private final InstrumentCatalog catalog;
  private final com.pif.api.market.MarketDataWarehouseRepository warehouse;
  private final Clock clock;
  private final TransactionTemplate tx;

  public PortfoliosService(TradingRepository repo, SimulatedMarketProvider provider,
      com.pif.api.market.PriceFeed feed, InstrumentCatalog catalog,
      com.pif.api.market.MarketDataWarehouseRepository warehouse, Clock clock, PlatformTransactionManager txManager,
      com.pif.api.market.LiveUsFeed live, OptionMarket options, OptionsRepository optionsRepo,
      com.pif.api.turbos.TurboMarket turbos, com.pif.api.turbos.TurbosRepository turbosRepo,
      com.pif.api.bank.Bank bank, com.pif.api.orderbook.OrderBookRepository playerBook,
      com.pif.api.bank.ForeignExchange exchange, com.pif.api.market.MarketSessionControl sessions) {
    this.sessions = sessions;
    this.exchange = exchange;
    this.playerBook = playerBook;
    this.bank = bank;
    this.live = live;
    this.turbos = turbos;
    this.turbosRepo = turbosRepo;
    this.options = options;
    this.optionsRepo = optionsRepo;
    this.repo = repo;
    this.catalog = catalog;
    this.provider = provider;
    this.feed = feed;
    this.warehouse = warehouse;
    this.clock = clock;
    this.tx = new TransactionTemplate(txManager);
    this.tx.setTimeout(20);
  }

  private final com.pif.api.market.LiveUsFeed live;
  /** Closures of a whole replayed market by the operator: no order accepted, no resting order filled meanwhile. */
  private final com.pif.api.market.MarketSessionControl sessions;
  private final com.pif.api.bank.Bank bank;
  /** The bank's exchange desk: conversions between the holder's accounts in dinars, euros and dollars. */
  private final com.pif.api.bank.ForeignExchange exchange;
  /** The peer-to-peer book: its resting orders hold back cash and shares of the portfolio, as the desk's do. */
  private final com.pif.api.orderbook.OrderBookRepository playerBook;
  private final OptionMarket options;
  private final OptionsRepository optionsRepo;
  private final com.pif.api.turbos.TurboMarket turbos;
  private final com.pif.api.turbos.TurbosRepository turbosRepo;

  private record OrderMeta(String clientOrderId, String requestHash, UUID instrumentId, MarketQuote quote) {}

  /** In a « Direct » room, an American share trades and is valued at its real price, not on the game clock. */
  private boolean liveQuoted(InstrumentRow instrument) {
    return com.pif.api.rooms.RoomQuoteContext.live() && !instrument.fictional()
        && live.supports(instrument.providerSymbol());
  }

  /** One locked unit of work on a portfolio. */
  private static final class Ctx {
    final Instant now;
    PortfolioRow row;
    final Book book;
    final Map<String, InstrumentRow> bySymbol;
    final Map<String, MarketQuote> quotes = new HashMap<>();
    /** SPY option positions (dollar accounts on the desk). */
    final OptionBook optionBook = new OptionBook();
    /** Turbos on the CAC 40 (euro accounts on the desk). */
    final com.pif.api.turbos.TurboBook turboBook = new com.pif.api.turbos.TurboBook();
    /** Cash held back by resting buys of the player book (limit × remaining + brokerage). */
    double playerBookCash;
    /** Shares offered by resting sells of the player book, by symbol. */
    final Map<String, Double> playerBookShares = new HashMap<>();
    /** Past trades on replayed shares, by symbol: they displace the prices this portfolio sees. Loaded on demand. */
    Map<String, List<BvmtReplay.Footprint>> footprints;

    Ctx(Instant now, PortfolioRow row, Book book, Map<String, InstrumentRow> bySymbol) {
      this.now = now;
      this.row = row;
      this.book = book;
      this.bySymbol = bySymbol;
    }
  }

  private static ApiException notFound() {
    return new ApiException(HttpStatus.NOT_FOUND, "PORTFOLIO_NOT_FOUND", Messages.get("portfolio.not_found"));
  }

  /** Real time on the desk; in a room replaying BVMT sessions, the room's game instant. */
  private Instant now() {
    Instant room = com.pif.api.rooms.RoomQuoteContext.now();
    if (room != null) return room.truncatedTo(ChronoUnit.MILLIS);
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  // ------------------------------------------------------------------ portfolios

  public Map<String, Object> create(AuthUser user, TradingDtos.CreatePortfolio dto) {
    long capital = (long) Money.toAmount(dto.initialCapital());
    if ("PEA".equals(dto.accountType()) && !"EUR".equals(dto.currency())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "Un PEA est un plan français : il se tient en euros (currency EUR).");
    }
    if ("PEA".equals(dto.accountType()) && capital > Accounts.PEA_CONTRIBUTION_CAP) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTRIBUTION_LIMIT",
          "Les versements sur un PEA sont plafonnés à 150 000 € (art. L221-30 CMF).");
    }
    Instant now = now();
    UUID id;
    try {
      id = tx.execute(status -> {
        repo.lockUserPortfolios(user.id());
        if (repo.countPortfolios(user.id()) >= TradingRules.MAX_PORTFOLIOS_PER_USER) {
          throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_LIMIT",
              Messages.format("portfolio.limit", TradingRules.MAX_PORTFOLIOS_PER_USER));
        }
        UUID portfolioId = Db.newId();
        int weight = dto.maxPositionWeightPct() != null ? dto.maxPositionWeightPct()
            : TradingRules.DEFAULT_MAX_POSITION_WEIGHT_PCT;
        repo.insertPortfolio(portfolioId, user.id(), dto.name(), capital, weight, dto.currency(), dto.accountType(),
            now);
        repo.insertCashEntry(portfolioId, 1, "DEPOSIT", capital, null,
            Messages.get("portfolio.cash.initial"), now);
        repo.insertSnapshot(new NewSnapshot(portfolioId, "OPENING", 0, 0, 0, capital, capital, now));
        return portfolioId;
      });
    } catch (DuplicateKeyException e) {
      throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_NAME_TAKEN", Messages.get("portfolio.name_taken"));
    }
    return get(user, id);
  }

  public Map<String, Object> list(AuthUser user) {
    List<Object> portfolios = new ArrayList<>();
    for (UUID id : repo.portfolioIds(user.id())) portfolios.add(run(user, id, this::summary));
    return Map.of("portfolios", portfolios);
  }

  public Map<String, Object> get(AuthUser user, UUID id) {
    return run(user, id, this::summary);
  }

  // ------------------------------------------------------------------ quotes

  /** Price levels shown on each side of the order book. */
  private static final int BOOK_LEVELS = 10;

  private static List<Map<String, Object>> levelsView(List<Engine.Level> levels) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Engine.Level l : levels) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("price", dt(l.price()));
      m.put("quantity", l.quantity());
      m.put("cumulative", l.cumulative());
      out.add(m);
    }
    return out;
  }

  /** The quote this portfolio trades on: its footprint and reservations applied (same as the order preview). */
  public Map<String, Object> quote(AuthUser user, UUID id, String symbol) {
    return run(user, id, ctx -> {
      InstrumentRow instrument = instrument(ctx, symbol);
      MarketQuote quote = quote(ctx, instrument.symbol());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("symbol", instrument.symbol());
      m.putAll(quoteView(quote, ctx.now));
      if (onGameClock(instrument) && !instrument.fictional()) {
        enrichReplayMeta(m, feed.session(instrument.providerSymbol(), quote.asOf()),
            feed.place(instrument.providerSymbol()));
      } else {
        enrichQuoteMeta(m, !instrument.fictional(), quote.asOf());
      }
      // The order book this portfolio trades against: offers a buy walks, bids a sell walks, after what it already
      // took in this period.
      double usedBuying = depthUsed(ctx, instrument.id(), OrderSide.BUY, quote);
      double usedSelling = depthUsed(ctx, instrument.id(), OrderSide.SELL, quote);
      Map<String, Object> book = new LinkedHashMap<>();
      book.put("kind", quote.book().flat() ? "FLAT" : "LATENT");
      book.put("asks", levelsView(Engine.bookLevels(quote, OrderSide.BUY, usedBuying, BOOK_LEVELS)));
      book.put("bids", levelsView(Engine.bookLevels(quote, OrderSide.SELL, usedSelling, BOOK_LEVELS)));
      m.put("book", book);
      if (quote.book().open()) {
        // Depth left for this portfolio: what it already took in the period is gone (same as the book above).
        m.put("depth", Math.min(Engine.liquidityLeft(quote, OrderSide.BUY, null, usedBuying),
            Engine.liquidityLeft(quote, OrderSide.SELL, null, usedSelling)));
      }
      return m;
    });
  }

  // ------------------------------------------------------------------ orders

  public Map<String, Object> preview(AuthUser user, UUID id, TradingDtos.OrderTerms dto) {
    OrderRequest request = toRequest(dto);
    return run(user, id, ctx -> {
      InstrumentRow instrument = instrument(ctx, request.symbol());
      assertTradable(instrument);
      assertBondOrder(instrument, request);
      assertAccountHolds(ctx, instrument);
      MarketQuote quote = quote(ctx, instrument.symbol());
      double depthUsed = depthUsed(ctx, instrument.id(), request.side(), quote);
      Function<String, InstrumentTerms> termsOf = termsOf(ctx);
      Evaluation evaluation = Engine.evaluateOrder(ctx.book, request, termsOf.apply(request.symbol()), quote, termsOf,
          s -> quote(ctx, s).mid(), depthUsed);
      Map<String, Object> quoteJson = new LinkedHashMap<>();
      quoteJson.put("symbol", instrument.symbol());
      quoteJson.putAll(quoteView(quote, ctx.now));
      if (onGameClock(instrument) && !instrument.fictional()) {
        enrichReplayMeta(quoteJson, feed.session(instrument.providerSymbol(), quote.asOf()),
            feed.place(instrument.providerSymbol()));
      } else {
        enrichQuoteMeta(quoteJson, !instrument.fictional(), quote.asOf());
      }
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("portfolioVersion", ctx.row.version());
      m.put("quote", quoteJson);
      m.put("provenance", provenanceOf(instrument).toJson());
      m.putAll(evaluationView(evaluation));
      FeeSchedule fees = termsOf.apply(request.symbol()).fees();
      if (fees.buyTaxBps() > 0 && ctx.book.transactionTax() != null && m.get("estimate") instanceof Map<?, ?> e) {
        // The tax on the day's net purchase position: what this order adds (a purchase) or takes back (a sale).
        @SuppressWarnings("unchecked")
        Map<String, Object> estimate = (Map<String, Object>) e;
        double notional = evaluation.estimate().notional();
        double commission = fees.commission(notional);
        double tax = ctx.book.transactionTax().preview(request.symbol(), quote.asOf(), request.side(),
            request.quantity(), notional, fees.buyTaxBps());
        double fee = commission + tax;
        estimate.put("fee", dt(fee));
        estimate.put("total", dt(request.side() == OrderSide.BUY ? notional + fee : notional - fee));
        estimate.put("commission", dt(commission));
        estimate.put("transactionTax", dt(tax));
        estimate.put("transactionTaxPct", fees.buyTaxBps() / 100.0);
      }
      if (fees.sellTaxBps() > 0 && request.side() == OrderSide.SELL && m.get("estimate") instanceof Map<?, ?> e) {
        // The SEC's Section 31 fee, at the rate in force at the replayed session, already in the fee.
        @SuppressWarnings("unchecked")
        Map<String, Object> estimate = (Map<String, Object>) e;
        estimate.put("secFee", dt(fees.sellTax(evaluation.estimate().notional())));
        estimate.put("secFeePerMillion", fees.sellTaxBps() * 100);
      }
      return m;
    });
  }

  public Map<String, Object> submit(AuthUser user, UUID id, TradingDtos.SubmitOrder dto) {
    OrderRequest request = toRequest(dto.terms());
    String requestHash = requestHash(request);
    try {
      return run(user, id, ctx -> {
        OrderRow existing = repo.orderByClientId(ctx.row.id(), dto.clientOrderId()).orElse(null);
        if (existing != null) {
          if (!existing.requestHash().equals(requestHash)) {
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                Messages.get("portfolio.idempotency_reused"));
          }
          return submitted(true, existing, null, ctx);
        }
        if (ctx.row.version() != dto.expectedVersion()) {
          throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_CHANGED", Messages.get("portfolio.changed_loaded"),
              Map.of("currentVersion", ctx.row.version()));
        }
        InstrumentRow instrument = instrument(ctx, request.symbol());
        assertTradable(instrument);
        assertBondOrder(instrument, request);
        assertAccountHolds(ctx, instrument);
        if (request.side() == OrderSide.SELL && OptionMarket.UNDERLYING.equals(instrument.symbol())
            && ctx.optionBook.lockedShares() > 0 && freeShares(ctx) < request.quantity()) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SHARES_LOCKED_BY_CALLS",
              ctx.optionBook.lockedShares() + " actions SPY couvrent des calls vendus : seules "
                  + NumberText.toText(Math.max(0, freeShares(ctx))) + " peuvent être vendues.");
        }
        double offered = ctx.playerBookShares.getOrDefault(instrument.symbol(), 0.0);
        if (request.side() == OrderSide.SELL && offered > 0
            && Ledger.heldQuantity(ctx.book.ledger(), instrument.symbol()) - offered < request.quantity()) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SHARES_IN_PLAYER_BOOK",
              NumberText.toText(offered) + " titres " + instrument.symbol() + " sont offerts dans le carnet entre "
                  + "joueurs : seuls " + NumberText.toText(Math.max(0,
                      Ledger.heldQuantity(ctx.book.ledger(), instrument.symbol()) - offered))
                  + " peuvent être vendus ici.");
        }
        MarketQuote quote = quote(ctx, instrument.symbol());
        Instant previewed = AdminDtos.parseIsoDateOrNull(dto.quoteAsOf());
        if (previewed == null || !quote.asOf().equals(previewed)) {
          throw new ApiException(HttpStatus.CONFLICT, "QUOTE_CHANGED", Messages.get("portfolio.quote_changed"),
              Map.of("quote", quoteView(quote, ctx.now)));
        }
        double depthUsed = depthUsed(ctx, instrument.id(), request.side(), quote);
        Function<String, InstrumentTerms> termsOf = termsOf(ctx);
        InstrumentTerms terms = termsOf.apply(request.symbol());
        Evaluation evaluation = Engine.evaluateOrder(ctx.book, request, terms, quote, termsOf,
            s -> quote(ctx, s).mid(), depthUsed);
        OrderMeta meta = new OrderMeta(dto.clientOrderId(), requestHash, instrument.id(), quote);

        if (evaluation.rejection() != null) {
          WorkingOrder rejected = WorkingOrder.open(UUID.randomUUID().toString(), request, ctx.now);
          rejected.status = "REJECTED";
          rejected.statusReason = evaluation.rejection().message();
          rejected.closedAt = ctx.now;
          repo.insertOrder(orderData(ctx, rejected, meta, repo.nextSequences(ctx.row.id()).order(),
              evaluation.rejection().code()));
          OrderRow saved = repo.order(ctx.row.id(), UUID.fromString(rejected.id)).orElseThrow();
          return submitted(false, saved, evaluation, ctx);
        }

        if (request.side() == OrderSide.BUY) consultBank(ctx, evaluation.estimate().total());
        WorkingOrder order = WorkingOrder.open(UUID.randomUUID().toString(), request, ctx.now);
        Map<String, Double> depth = new HashMap<>();
        depth.put(request.symbol() + ":" + request.side().name(), depthUsed);
        List<Fill> fills = Engine.placeOrder(ctx.book, order, terms, quote, depth, ctx.now);
        persist(ctx, fills, Map.of(order.id, meta), true);
        OrderRow saved = repo.order(ctx.row.id(), UUID.fromString(order.id)).orElseThrow();
        return submitted(false, saved, evaluation, ctx);
      });
    } catch (DuplicateKeyException e) {
      throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_SUBMISSION", Messages.get("portfolio.duplicate_submission"));
    }
  }

  /** What the desk holds back on a portfolio: cash (working buys, option collateral) and shares, by symbol. */
  public record DeskReservation(double cash, Map<String, Double> shares) {}

  /**
   * The desk's reservations, for the player book: same transaction as the caller (the portfolio row is already
   * locked by it), working orders matched first. The player book's own resting orders are left out: it counts them
   * itself.
   */
  public DeskReservation deskReservation(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      double cash = ctx.book.ledger().cash() - Engine.availableCash(ctx.book, termsOf(ctx)) - ctx.playerBookCash;
      Map<String, Double> shares = new HashMap<>();
      for (WorkingOrder o : ctx.book.orders()) {
        if (o.side == OrderSide.SELL && Engine.isWorking(o.status)) {
          shares.merge(o.symbol, o.quantity - o.filledQuantity, Double::sum);
        }
      }
      if (ctx.optionBook.lockedShares() > 0) {
        shares.merge(OptionMarket.UNDERLYING, (double) ctx.optionBook.lockedShares(), Double::sum);
      }
      return new DeskReservation(Math.max(0, cash), shares);
    });
  }

  private Map<String, Object> submitted(boolean replayed, OrderRow order, Evaluation evaluation, Ctx ctx) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("replayed", replayed);
    m.put("order", orderView(order));
    m.put("executions", repo.executionsOfOrder(order.id()).stream().map(TradingViews::executionView).toList());
    m.put("evaluation", evaluation == null ? null : evaluationView(evaluation));
    m.put("portfolio", summary(ctx));
    return m;
  }

  /** {@code rawOrderId} is compared as sent with the in-memory ids, as the original compares strings. */
  public Map<String, Object> cancel(AuthUser user, UUID id, UUID orderId, String rawOrderId) {
    return run(user, id, ctx -> {
      WorkingOrder order = ctx.book.orders().stream()
          .filter(o -> o.id.equals(rawOrderId) && Engine.isWorking(o.status)).findFirst().orElse(null);
      if (order == null) {
        OrderRow row = repo.order(ctx.row.id(), orderId).orElseThrow(() ->
            new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", Messages.get("portfolio.order_not_found")));
        String statusLabel = row.status().toLowerCase(java.util.Locale.FRENCH).replace('_', ' ');
        throw new ApiException(HttpStatus.CONFLICT, "ORDER_NOT_OPEN",
            Messages.format("portfolio.order_not_open", statusLabel));
      }
      Engine.cancelWorkingOrder(order, ctx.now);
      persist(ctx, List.of(), Map.of(), true);
      OrderRow saved = repo.order(ctx.row.id(), orderId).orElseThrow();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("order", orderView(saved));
      m.put("portfolio", summary(ctx));
      return m;
    });
  }

  public Map<String, Object> orders(AuthUser user, UUID id, TradingDtos.OrderListQuery query) {
    return run(user, id, ctx -> {
      String status = query.status() == null ? "all" : query.status();
      List<OrderRow> rows = repo.orders(ctx.row.id(), status, query.limit() == null ? 100 : query.limit());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("portfolioVersion", ctx.row.version());
      m.put("orders", rows.stream().map(TradingViews::orderView).toList());
      return m;
    });
  }

  public Map<String, Object> order(AuthUser user, UUID id, UUID orderId) {
    return run(user, id, ctx -> {
      OrderRow row = repo.order(ctx.row.id(), orderId).orElseThrow(() ->
          new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", Messages.get("portfolio.order_not_found")));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("order", orderView(row));
      m.put("executions", repo.executionsOfOrder(row.id()).stream().map(TradingViews::executionView).toList());
      return m;
    });
  }

  public Map<String, Object> executions(AuthUser user, UUID id, TradingDtos.LimitQuery query) {
    return run(user, id, ctx -> Map.of("executions", repo.executionsNewestFirst(ctx.row.id(),
        query.limit() == null ? 100 : query.limit()).stream().map(TradingViews::executionView).toList()));
  }

  // ------------------------------------------------------------------ cash

  /**
   * Consults the bank before money may leave: the amounts already promised to open buy orders plus this one. The bank
   * answers yes or no, never the balance. The courtier has checked its own ledger first; the bank is the second,
   * independent check (« on contrôle chez le courtier, on prouve à la banque »).
   */
  private void consultBank(Ctx ctx, double outflow) {
    if (outflow <= 0) return;
    double reserved = Math.max(0, ctx.book.ledger().cash() - Engine.availableCash(ctx.book, termsOf(ctx)));
    if (!bank.fundsAvailable(ctx.row.id(), Math.round(reserved + outflow))) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "BANK_REFUSED",
          "La banque refuse : la provision du compte espèces ne couvre pas cette opération.");
    }
  }

  public Map<String, Object> cashFlow(AuthUser user, UUID id, TradingDtos.CashFlow dto) {
    double amount = Money.toAmount(dto.amount());
    if (amount <= 0 || amount > TradingRules.MAX_CASH_FLOW) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", Messages.get("portfolio.amount_range"));
    }
    return run(user, id, ctx -> {
      if (ctx.row.version() != dto.expectedVersion()) {
        throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_CHANGED", Messages.get("portfolio.changed"),
            Map.of("currentVersion", ctx.row.version()));
      }
      double contributions = ctx.row.netContributions();
      boolean deposit = "DEPOSIT".equals(dto.type());
      if (deposit && contributions + amount > TradingRules.MAX_NET_CONTRIBUTIONS) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTRIBUTION_LIMIT",
            Messages.format("portfolio.contribution_limit",
                amountText(dt(TradingRules.MAX_NET_CONTRIBUTIONS)), ctx.row.baseCurrency()));
      }
      if (deposit && "PEA".equals(ctx.row.accountType()) && contributions + amount > Accounts.PEA_CONTRIBUTION_CAP) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTRIBUTION_LIMIT",
            "Les versements sur un PEA sont plafonnés à 150 000 € (art. L221-30 CMF).");
      }
      String peaRefusal = deposit ? null
          : Accounts.withdrawalRefusal(ctx.row, ctx.now, feed.paris().sessionsPerYear());
      if (peaRefusal != null) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PEA_WITHDRAWAL", peaRefusal);
      }
      double free = Engine.availableCash(ctx.book, termsOf(ctx));
      if (!deposit && amount > free) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_CASH",
            Messages.format("portfolio.insufficient_cash", amountText(dt(free)), ctx.row.baseCurrency()));
      }
      if (!deposit) consultBank(ctx, amount);
      bookFlow(ctx, dto.type(), (long) (deposit ? amount : -amount),
          deposit ? Messages.get("portfolio.cash.deposit") : Messages.get("portfolio.cash.withdrawal"));
      return summary(ctx);
    });
  }

  /**
   * Books money coming in or going out of the account (a deposit, a withdrawal, one side of a currency conversion):
   * the snapshot that keeps it out of performance, the cash entry with its advice to the bank, the portfolio row.
   */
  private void bookFlow(Ctx ctx, String type, long signed, String label) {
    double contributions = ctx.row.netContributions();
    double equityBefore = Engine.bookEquity(ctx.book, s -> quote(ctx, s).mid())
        + derivativesValue(ctx, ctx.now);
    double positionsValue = equityBefore - ctx.book.ledger().cash();
    ctx.book.ledger().addCash(signed);
    repo.insertSnapshot(new NewSnapshot(ctx.row.id(), "CASH_FLOW", (long) equityBefore,
        (long) (ctx.book.ledger().cash() - signed), (long) positionsValue, (long) (contributions + signed),
        signed, ctx.now));
    repo.insertCashEntry(ctx.row.id(), repo.nextSequences(ctx.row.id()).cash(), type, signed, null, label, ctx.now);
    ctx.row = repo.updateAfterCashFlow(ctx.row.id(), (long) ctx.book.ledger().cash(), signed);
  }

  // ------------------------------------------------------------------ currency exchange

  /**
   * Both accounts of a conversion, locked in a fixed order (the smaller id first) so that two conversions between the
   * same two accounts, in opposite directions, wait for each other instead of deadlocking. Each must be the caller's
   * and a desk account.
   */
  private <T> T runPair(AuthUser user, UUID fromId, UUID toId, java.util.function.BiFunction<Ctx, Ctx, T> fn) {
    if (fromId.equals(toId)) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FX_SAME_ACCOUNT",
          "Choisissez un autre compte : on ne change pas des devises d'un compte vers lui-même.");
    }
    return tx.execute(status -> {
      UUID first = fromId.compareTo(toId) < 0 ? fromId : toId;
      UUID second = first.equals(fromId) ? toId : fromId;
      if (!repo.lockPortfolio(first, user.id()) || !repo.lockPortfolio(second, user.id())) throw notFound();
      if (repo.isRoomPortfolio(fromId) || repo.isRoomPortfolio(toId)) throw notFound();
      Instant now = now();
      Ctx from = load(fromId, now);
      Ctx to = load(toId, now);
      sync(from);
      sync(to);
      String a = from.row.baseCurrency();
      String b = to.row.baseCurrency();
      if (a.equals(b)) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FX_SAME_CURRENCY",
            "Les deux comptes sont en " + a + " : il n'y a rien à changer.");
      }
      if (!exchange.available()) {
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "FX_UNAVAILABLE",
            "Les cours de change de la BCT ne sont pas chargés.");
      }
      return fn.apply(from, to);
    });
  }

  /** The day's rates as the bank shows them, and the conversions of this account. */
  public Map<String, Object> exchangeDesk(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("currency", ctx.row.baseCurrency());
      m.put("available", exchange.available());
      if (exchange.available()) m.put("fixing", fixingView(exchange.fixing(ctx.now)));
      m.put("conversions", repo.fxConversions(ctx.row.id(), 50).stream().map(c -> conversionView(c, ctx.row.id()))
          .toList());
      m.put("rules", List.of(
          Map.of("label", "Cours de référence", "value", "Cours moyen interbancaire publié par la BCT pour le jour "
              + "rejoué (dollar et euro ; euro contre dollar : croisé des deux)", "status", "MEASURED",
              "source", "BCT, série PL203130, circulaire 2016-01 art. 14"),
          Map.of("label", "Fourchette", "value", "± 7,5 pips autour du cours moyen (15 pips entre achat et vente)",
              "status", "IMPOSED", "source", "Circulaire BCT 2016-01, art. 17 : écart maximal d'un teneur de marché "
                  + "sur EUR/TND et USD/TND"),
          Map.of("label", "Commission", "value", "2 ‰ du montant converti", "status", "MEASURED",
              "source", "Tarif général BTK en vigueur au 16/06/2025 : achat et vente de devises"),
          Map.of("label", "Calendrier", "value", "Un cours par jour de jeu, rejoué en boucle sur les "
              + "jours publiés par la BCT, comme chaque marché sur le sien", "status", "DESIGN",
              "source", "Choix du modèle")));
      return m;
    });
  }

  /** What converting {@code amount} of this account into the other would give, before it is asked. */
  public Map<String, Object> exchangeQuote(AuthUser user, UUID id, TradingDtos.ExchangeQuery q) {
    UUID toId = com.pif.api.web.PathParams.uuid(q.toPortfolioId());
    return runPair(user, id, toId, (from, to) -> {
      var quote = exchange.quote(from.row.baseCurrency(), to.row.baseCurrency(),
          Math.round(Money.toAmount(q.amount())), from.now);
      ApiException refusal = exchangeRefusal(from, to, quote);
      Map<String, Object> m = exchangeQuoteView(quote, from, to);
      m.put("refusal", refusal == null ? null : refusal.getMessage());
      return m;
    });
  }

  /** Why the courtier would refuse this conversion, or null: said with the quote, and enforced when it is asked. */
  private ApiException exchangeRefusal(Ctx from, Ctx to, com.pif.api.bank.ForeignExchange.Quote quote) {
    if (quote.credited() <= 0) {
      return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "FX_AMOUNT_TOO_SMALL",
          "Le montant est trop petit : après commission, il ne fait pas un millième de la devise d'arrivée.");
    }
    String peaRefusal = Accounts.withdrawalRefusal(from.row, from.now, feed.paris().sessionsPerYear());
    if (peaRefusal != null) return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PEA_WITHDRAWAL", peaRefusal);
    double free = Engine.availableCash(from.book, termsOf(from));
    if (quote.debited() > free) {
      return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_CASH",
          Messages.format("portfolio.insufficient_cash", amountText(dt(free)), from.row.baseCurrency()));
    }
    double contributions = to.row.netContributions();
    if (contributions + quote.credited() > TradingRules.MAX_NET_CONTRIBUTIONS) {
      return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTRIBUTION_LIMIT",
          Messages.format("portfolio.contribution_limit",
              amountText(dt(TradingRules.MAX_NET_CONTRIBUTIONS)), to.row.baseCurrency()));
    }
    if ("PEA".equals(to.row.accountType()) && contributions + quote.credited() > Accounts.PEA_CONTRIBUTION_CAP) {
      return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CONTRIBUTION_LIMIT",
          "Les versements sur un PEA sont plafonnés à 150 000 € (art. L221-30 CMF).");
    }
    return null;
  }

  /**
   * Converts {@code amount} of this account's currency into the other account's. The courtier checks its own ledger
   * (free cash, PEA rules, contribution limits), consults the bank for the debit, then informs it of both movements;
   * the two entries and the exchange advice are written together or not at all.
   */
  public Map<String, Object> exchange(AuthUser user, UUID id, TradingDtos.Exchange dto) {
    UUID toId = com.pif.api.web.PathParams.uuid(dto.toPortfolioId());
    return runPair(user, id, toId, (from, to) -> {
      if (from.row.version() != dto.expectedVersion()) {
        throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_CHANGED", Messages.get("portfolio.changed"),
            Map.of("currentVersion", from.row.version()));
      }
      var quote = exchange.quote(from.row.baseCurrency(), to.row.baseCurrency(),
          Math.round(Money.toAmount(dto.amount())), from.now);
      if (!quote.fixingDate().toString().equals(dto.fixingDate())) {
        throw new ApiException(HttpStatus.CONFLICT, "FX_RATE_CHANGED",
            "Le cours du jour a changé depuis votre devis : vérifiez le nouveau cours avant de confirmer.",
            Map.of("fixingDate", quote.fixingDate().toString()));
      }
      ApiException refusal = exchangeRefusal(from, to, quote);
      if (refusal != null) throw refusal;
      consultBank(from, quote.debited());
      String label = "Change " + quote.from() + " → " + quote.to() + " · " + quote.rateText() + " · BCT du "
          + quote.fixingDate().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
      bookFlow(from, "FX_CONVERSION", -quote.debited(), label);
      bookFlow(to, "FX_CONVERSION", quote.credited(), label);
      var row = new TradingRepository.FxConversionRow(Db.newId(), from.row.id(), to.row.id(), quote.from(),
          quote.to(), quote.debited(), quote.commission(), quote.credited(), quote.mid(), quote.rate(),
          quote.fixingDate(), from.now);
      repo.insertFxConversion(row, user.id());
      Map<String, Object> m = new LinkedHashMap<>(exchangeQuoteView(quote, from, to));
      m.put("conversion", conversionView(row, from.row.id()));
      m.put("portfolio", summary(from));
      return m;
    });
  }

  /** An amount to the thousandth, French style (« 1 234,567 »), for a message. */
  static String amountText(double v) {
    return String.format(java.util.Locale.FRANCE, "%,.3f", v).replace('\u202f', ' ').replace('\u00a0', ' ');
  }

  private Map<String, Object> fixingView(com.pif.api.bank.ForeignExchange.Fixing f) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("date", f.date().toString());
    m.put("source", "Banque Centrale de Tunisie, cours moyens du marché interbancaire");
    List<Map<String, Object>> pairs = new ArrayList<>();
    for (String c : List.of("USD", "EUR")) {
      double mid = "USD".equals(c) ? f.usd() : f.eur();
      pairs.add(Map.of("pair", c + "/TND", "mid", mid, "bid", mid - com.pif.api.bank.ForeignExchange.SPREAD / 2,
          "ask", mid + com.pif.api.bank.ForeignExchange.SPREAD / 2));
    }
    double cross = f.eur() / f.usd();
    pairs.add(Map.of("pair", "EUR/USD", "mid", cross,
        "bid", (f.eur() - com.pif.api.bank.ForeignExchange.SPREAD / 2) / (f.usd() + com.pif.api.bank.ForeignExchange.SPREAD / 2),
        "ask", (f.eur() + com.pif.api.bank.ForeignExchange.SPREAD / 2) / (f.usd() - com.pif.api.bank.ForeignExchange.SPREAD / 2)));
    m.put("pairs", pairs);
    return m;
  }

  private Map<String, Object> exchangeQuoteView(com.pif.api.bank.ForeignExchange.Quote q, Ctx from, Ctx to) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("fromPortfolioId", from.row.id().toString());
    m.put("toPortfolioId", to.row.id().toString());
    m.put("from", q.from());
    m.put("to", q.to());
    m.put("fixingDate", q.fixingDate().toString());
    m.put("midRate", q.mid());
    m.put("appliedRate", q.rate());
    m.put("rateText", q.rateText());
    m.put("debited", dt(q.debited()));
    m.put("commission", dt(q.commission()));
    m.put("spreadCost", dt(q.spreadCost()));
    m.put("credited", dt(q.credited()));
    m.put("availableCash", dt(Engine.availableCash(from.book, termsOf(from))));
    return m;
  }

  private Map<String, Object> conversionView(TradingRepository.FxConversionRow c, UUID seenFrom) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", c.id().toString());
    m.put("direction", c.fromPortfolioId().equals(seenFrom) ? "OUT" : "IN");
    m.put("fromPortfolioId", c.fromPortfolioId().toString());
    m.put("toPortfolioId", c.toPortfolioId().toString());
    m.put("from", c.fromCurrency());
    m.put("to", c.toCurrency());
    m.put("debited", dt(c.debited()));
    m.put("commission", dt(c.commission()));
    m.put("credited", dt(c.credited()));
    m.put("midRate", c.midRate());
    m.put("appliedRate", c.appliedRate());
    m.put("fixingDate", c.fixingDate().toString());
    m.put("occurredAt", Db.iso(c.occurredAt()));
    return m;
  }

  public Map<String, Object> cashEntries(AuthUser user, UUID id, TradingDtos.LimitQuery query) {
    return run(user, id, ctx -> {
      List<CashEntryRow> rows = repo.cashEntriesNewestFirst(ctx.row.id(), query.limit() == null ? 100 : query.limit());
      return Map.of("entries", rows.stream().map(e -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.id().toString());
        m.put("type", e.type());
        m.put("amount", dt(e.amount()));
        m.put("balanceAfter", dt(e.balanceAfter()));
        m.put("executionId", e.executionId() == null ? null : e.executionId().toString());
        m.put("description", e.description());
        m.put("occurredAt", Db.iso(e.occurredAt()));
        m.put("sequence", e.sequence());
        return m;
      }).toList());
    });
  }

  /**
   * The player's bank statement for this compte-titres: balance and the advices the bank received. Read through the
   * portfolio (ownership checked, pending executions and dividends booked first), so it is never behind the ledger.
   */
  public Map<String, Object> bankStatement(AuthUser user, UUID id, TradingDtos.LimitQuery query) {
    return run(user, id, ctx -> {
      Map<String, Object> m = new LinkedHashMap<>(bank.statement(ctx.row.id(),
          query.limit() == null ? 100 : query.limit(), v -> dt(v)));
      m.put("portfolioCash", dt(ctx.book.ledger().cash()));
      return m;
    });
  }

  // ------------------------------------------------------------------ analytics

  /** A dividend or a coupon detached at the opening of {@code at}, per share or bond, in price units. */
  record Detached(Instant at, double amount) {}

  private List<Detached> payments(String symbol, Instant from, Instant to) {
    Instant after = from.minusMillis(1); // a session opens at the very instant the previous one closes
    if (feed.bond(symbol)) {
      return feed.bonds().events(symbol, after, to).stream().map(e -> new Detached(e.at(), e.coupon())).toList();
    }
    return feed.dividends(symbol, after, to).stream().map(d -> new Detached(d.exAt(), d.perShare())).toList();
  }

  /** Close-to-close simple returns, what was detached in between given back: a detachment is not a loss. */
  static double[] totalReturns(List<PricePoint> closes, List<Detached> detached) {
    double[] out = new double[Math.max(0, closes.size() - 1)];
    for (int i = 0; i < out.length; i++) {
      Instant from = closes.get(i).at();
      Instant to = closes.get(i + 1).at();
      double paid = 0;
      for (Detached d : detached) if (!d.at().isBefore(from) && d.at().isBefore(to)) paid += d.amount();
      out[i] = (closes.get(i + 1).mid() + paid) / closes.get(i).mid() - 1;
    }
    return out;
  }

  public Map<String, Object> analytics(AuthUser user, UUID id, String rawId) {
    return run(user, id, ctx -> {
      List<FlowPoint> flowPoints = repo.flowSnapshots(ctx.row.id()).stream()
          .map(s -> new FlowPoint(s.equity(), s.externalFlow(), s.asOf())).toList();
      List<CashEntryRow> cashEntries = repo.cashEntriesOldestFirst(ctx.row.id());
      List<ExecutionRow> executions = repo.executionsOldestFirst(ctx.row.id());
      long ledgerSum = repo.cashLedgerSum(ctx.row.id());
      List<HoldingInput> holdings = new ArrayList<>();
      for (Holding p : ctx.book.ledger().positions().values()) {
        InstrumentRow instrument = instrument(ctx, p.symbol());
        MarketQuote quote = quote(ctx, p.symbol());
        holdings.add(new HoldingInput(p.symbol(), instrument.name(), instrument.assetClass(), instrument.sector(),
            p.quantity(), p.costBasis(), quote.mid(), quote.bid(),
            TradingRules.FEE_SCHEDULES.get(instrument.assetClass())));
      }
      List<EquityPoint> dailyEquity = dailyEquity(ctx, cashEntries, executions);
      Map<String, double[]> instrumentReturns = new LinkedHashMap<>();
      for (HoldingInput h : holdings) {
        String providerSymbol = instrument(ctx, h.symbol()).providerSymbol();
        List<PricePoint> closes = feed.dailyCloses(providerSymbol,
            ctx.now.minus(DAY.multipliedBy(RISK_WINDOW_DAYS + 1)), ctx.now);
        double[] returns = totalReturns(closes, closes.isEmpty() ? List.of() : payments(providerSymbol,
            closes.get(0).at(), ctx.now));
        instrumentReturns.put(h.symbol(), returns);
      }
      Ledger ledger = ctx.book.ledger();
      Map<String, Object> result = Analytics.portfolioAnalytics(new AnalyticsInput(ctx.now, ctx.row.createdAt(),
          ledger.cash(), ledger.cash() - Engine.availableCash(ctx.book, termsOf(ctx)), ctx.row.netContributions(),
          ledger.realizedPnl(), ledger.feesPaid(), ledger.spreadCostPaid(), holdings, flowPoints, dailyEquity,
          instrumentReturns, ledgerSum, StressScenarios.of(feed, ctx.row.baseCurrency(), ctx.now,
              sym -> instrument(ctx, sym).providerSymbol()), TradingViews::dt,
          derivativesValue(ctx, ctx.now),
          ctx.optionBook.open().stream().mapToDouble(OptionBook.Position::cost).sum()
              + ctx.turboBook.open().stream().mapToDouble(com.pif.api.turbos.TurboBook.Position::cost).sum(),
          cashEntries.stream().filter(e -> "DIVIDEND".equals(e.type())).mapToDouble(CashEntryRow::amount).sum()));
      Map<String, Double> values = new LinkedHashMap<>();
      for (HoldingInput h : holdings) values.put(h.symbol(), Money.notional(h.mid(), h.quantity()));
      int observations = 0;
      Object risk = result.get("risk");
      if (risk instanceof Map<?, ?> riskMap && riskMap.get("observations") instanceof Number n) {
        observations = n.intValue();
      }
      List<String> symbols = new ArrayList<>(values.keySet());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("portfolioId", rawId);
      m.put("asOf", Db.iso(ctx.now));
      m.put("currency", ctx.row.baseCurrency());
      m.put("provenance", (symbols.isEmpty() ? provider.provenance()
          : feed.provenance(instrument(ctx, symbols.get(0)).providerSymbol())).toJson());
      m.putAll(result);
      m.put("methodology", RiskStudio.methodology(ctx.row.baseCurrency(), observations, symbols.size()));
      m.put("riskContributions", RiskStudio.riskContributions(values, instrumentReturns, ledger.cash()
          + Valuation.totalValue(values) + derivativesValue(ctx, ctx.now), TradingViews::dt));
      m.put("diversification", RiskStudio.diversification(instrumentReturns, symbols));
      return m;
    });
  }

  /**
   * Hypothetical fill impact for the Risk Studio: current vs proposed exposure, concentration, cash and weights.
   * Does not place an order. Uses mid for valuation weights and ask/bid for cash movement (same as the desk).
   */
  public Map<String, Object> preTradeRisk(AuthUser user, UUID id, TradingDtos.OrderTerms dto) {
    OrderRequest request = toRequest(dto);
    return run(user, id, ctx -> {
      InstrumentRow instrument = instrument(ctx, request.symbol());
      MarketQuote quote = quote(ctx, instrument.symbol());
      double depthUsed = depthUsed(ctx, instrument.id(), request.side(), quote);
      Function<String, InstrumentTerms> termsOf = termsOf(ctx);
      Evaluation evaluation = Engine.evaluateOrder(ctx.book, request, termsOf.apply(request.symbol()), quote, termsOf,
          s -> quote(ctx, s).mid(), depthUsed);

      Map<String, Double> currentValues = new LinkedHashMap<>();
      for (Holding p : ctx.book.ledger().positions().values()) {
        currentValues.put(p.symbol(), Money.notional(quote(ctx, p.symbol()).mid(), p.quantity()));
      }
      double currentCash = ctx.book.ledger().cash();
      double derivatives = derivativesValue(ctx, ctx.now);
      Double weightCap = (double) ctx.row.maxPositionWeightPct();
      Map<String, Object> current = RiskStudio.snapshot(currentCash, currentValues, derivatives, weightCap);

      Map<String, Object> proposed = null;
      Map<String, Object> delta = null;
      if (evaluation.rejection() == null) {
        Map<String, Double> proposedValues = new LinkedHashMap<>(currentValues);
        double qty = request.quantity();
        double fillPrice = request.side() == OrderSide.BUY ? quote.ask() : quote.bid();
        double notional = Money.notional(fillPrice, qty);
        double fee = termsOf(ctx).apply(request.symbol()).fees().fee(request.side(), notional);
        double proposedCash = request.side() == OrderSide.BUY ? currentCash - notional - fee : currentCash + notional - fee;
        Holding existing = ctx.book.ledger().positions().get(request.symbol());
        double held = existing == null ? 0 : existing.quantity();
        double newQty = request.side() == OrderSide.BUY ? held + qty : held - qty;
        if (newQty <= 1e-12) proposedValues.remove(request.symbol());
        else proposedValues.put(request.symbol(), Money.notional(quote.mid(), newQty));
        proposed = RiskStudio.snapshot(proposedCash, proposedValues, derivatives, weightCap);
        delta = new LinkedHashMap<>();
        for (String key : List.of("cash", "positionsValue", "equity", "exposure", "largestWeight")) {
          delta.put(key, ((Number) proposed.get(key)).doubleValue() - ((Number) current.get(key)).doubleValue());
        }
      }

      Map<String, Object> quoteJson = new LinkedHashMap<>();
      quoteJson.put("symbol", instrument.symbol());
      quoteJson.putAll(quoteView(quote, ctx.now));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("portfolioId", id.toString());
      m.put("asOf", Db.iso(ctx.now));
      m.put("currency", ctx.row.baseCurrency());
      m.put("provenance", provenanceOf(instrument).toJson());
      m.put("hypothetical", true);
      m.put("note", "Calcul sans passer d'ordre, au prix affiché. La VaR n'est pas recalculée ; l'ordre réel est revérifié "
          + "à son envoi.");
      m.put("quote", quoteJson);
      m.put("evaluation", evaluationView(evaluation));
      m.put("current", moneySnapshot(current));
      m.put("proposed", proposed == null ? null : moneySnapshot(proposed));
      m.put("delta", delta == null ? null : moneyDelta(delta));
      return m;
    });
  }

  private static Map<String, Object> moneySnapshot(Map<String, Object> raw) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("cash", dt(((Number) raw.get("cash")).doubleValue()));
    m.put("positionsValue", dt(((Number) raw.get("positionsValue")).doubleValue()));
    m.put("equity", dt(((Number) raw.get("equity")).doubleValue()));
    m.put("exposure", raw.get("exposure"));
    m.put("largestWeight", raw.get("largestWeight"));
    m.put("hhi", raw.get("hhi"));
    m.put("effectiveHoldings", raw.get("effectiveHoldings"));
    m.put("maxPositionWeightPct", raw.get("maxPositionWeightPct"));
    m.put("withinPositionLimit", raw.get("withinPositionLimit"));
    return m;
  }

  private static Map<String, Object> moneyDelta(Map<String, Object> raw) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("cash", dt(((Number) raw.get("cash")).doubleValue()));
    m.put("positionsValue", dt(((Number) raw.get("positionsValue")).doubleValue()));
    m.put("equity", dt(((Number) raw.get("equity")).doubleValue()));
    m.put("exposure", raw.get("exposure"));
    m.put("largestWeight", raw.get("largestWeight"));
    return m;
  }

  public Map<String, Object> history(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      List<EquityPoint> points = dailyEquity(ctx, repo.cashEntriesOldestFirst(ctx.row.id()),
          repo.executionsOldestFirst(ctx.row.id()));
      double equity = Engine.bookEquity(ctx.book, s -> quote(ctx, s).mid())
          + derivativesValue(ctx, ctx.now);
      List<Object> out = new ArrayList<>();
      for (EquityPoint p : points) out.add(historyPoint(p.at(), p.equity(), p.netContributions(), false));
      out.add(historyPoint(ctx.now, equity, ctx.row.netContributions(), true));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("convention", "Capitaux propres de fin de journée reconstruits depuis le journal de trésorerie et les exécutions ; "
          + "positions valorisées à chaque clôture quotidienne ; le dernier point est la valorisation actuelle.");
      m.put("points", out);
      return m;
    });
  }

  private static Map<String, Object> historyPoint(Instant at, double equity, double netContributions,
      boolean current) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("at", Db.iso(at));
    m.put("equity", dt(equity));
    m.put("netContributions", dt(netContributions));
    m.put("current", current);
    return m;
  }

  // ------------------------------------------------------------------ options

  /**
   * An option trade or settlement waiting to be written: its row, the position after it, the cash it moved and the
   * balance after. {@code afterFills}: how many of the sync's fills were booked before it, to write the cash entries
   * in the order the cash moved.
   */
  private record OptionEvent(Instant at, OptionsRepository.TradeRow trade, OptionBook.Position position,
      double cashIn, double cashAfter, String label, int afterFills) {}

  /** A dollar amount (thousandths) the French way: 27 000,00 $. */
  private static String usdFr(double thousandths) {
    return String.format(java.util.Locale.FRANCE, "%,.2f $", dt(thousandths));
  }

  /** Options trade on the desk, in a dollar account, on the American replay (docs/CALIBRATION.md). */
  private void assertOptionsDesk(Ctx ctx) {
    if (com.pif.api.rooms.RoomQuoteContext.inRoom()) {
      throw new ApiException(HttpStatus.CONFLICT, "OPTIONS_DESK_ONLY",
          "Les options se traitent sur le bureau, pas dans une salle.");
    }
    if (!"USD".equalsIgnoreCase(ctx.row.baseCurrency())) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "OPTIONS_USD_ONLY",
          "Les options sur SPY se traitent depuis un compte en dollars.");
    }
    if (!options.available()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "OPTIONS_UNAVAILABLE",
          "Les données des options (VIX, bons du Trésor, cours de SPY) ne sont pas chargées.");
    }
  }

  private static Map<String, Object> optionQuoteView(OptionMarket.OptionQuote q) {
    Map<String, Object> m = new LinkedHashMap<>();
    OptionMarket.Contract c = q.contract();
    m.put("contract", c.code());
    m.put("right", c.right().name());
    m.put("strike", dt(c.strike()));
    m.put("expiry", c.expiryDate().toString());
    m.put("bid", dt(q.bid()));
    m.put("ask", dt(q.ask()));
    m.put("mid", dt(q.mid()));
    m.put("halfSpread", dt(q.halfSpread()));
    m.put("delta", q.greeks().delta());
    // per dollar of SPY (prices are in thousandths)
    m.put("gamma", q.greeks().gamma() * 1000);
    m.put("vega", dt(q.greeks().vega()));
    m.put("theta", dt(q.greeks().theta()));
    m.put("rho", dt(q.greeks().rho()));
    m.put("sigma", q.sigma());
    m.put("days", q.days());
    m.put("tradable", q.tradable());
    m.put("closedReason", q.closedReason());
    m.put("asOf", Db.iso(q.asOf()));
    return m;
  }

  private static Map<String, Object> inputsView(OptionMarket.Inputs in) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("session", in.session().toString());
    m.put("eve", in.eve().toString());
    m.put("vix9d", in.vix9d());
    m.put("vix", in.vix());
    m.put("vix3m", in.vix3m());
    m.put("ivToVix", OptionMarket.IV_TO_VIX);
    m.put("dtb3", in.dtb3());
    m.put("rate", in.rate());
    m.put("dividends12m", dt(in.dividends12m()));
    m.put("eveClose", dt(in.eveClose()));
    m.put("dividendYield", in.dividendYield());
    m.put("multiplier", OptionMarket.MULTIPLIER);
    m.put("commissionPerContract", dt(OptionMarket.COMMISSION_PER_CONTRACT));
    return m;
  }

  private List<Object> optionPositionsView(Ctx ctx) {
    List<Object> out = new ArrayList<>();
    for (OptionBook.Position p : ctx.optionBook.open()) {
      OptionMarket.OptionQuote q = options.quote(p.contract(), ctx.now).orElse(null);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("contract", p.contract().code());
      m.put("right", p.contract().right().name());
      m.put("strike", dt(p.contract().strike()));
      m.put("expiry", p.contract().expiryDate().toString());
      m.put("quantity", p.quantity());
      m.put("averagePrice", dt(p.cost() / OptionMarket.MULTIPLIER / p.quantity()));
      m.put("cost", dt(p.cost()));
      double value = q == null ? 0 : q.mid() * OptionMarket.MULTIPLIER * p.quantity();
      m.put("marketValue", dt(value));
      m.put("unrealizedPnl", dt(value - p.cost()));
      m.put("quote", q == null ? null : optionQuoteView(q));
      m.put("cover", p.quantity() > 0 ? null : p.contract().right() == OptionPricer.Right.PUT
          ? "Cash réservé : " + usdFr(p.contract().strike() * OptionMarket.MULTIPLIER * -p.quantity())
          : "Actions SPY bloquées : " + OptionMarket.MULTIPLIER * -p.quantity());
      out.add(m);
    }
    return out;
  }

  private double optionsValue(Ctx ctx, Instant at) {
    return ctx.optionBook.value(c -> options.quote(c, at).map(OptionMarket.OptionQuote::mid).orElse(0.0));
  }

  /** Turbos at the issuer's bid, what selling them would bring (0 once knocked out). */
  private double turbosValue(Ctx ctx, Instant at) {
    return ctx.turboBook.value(p -> turbos.quote(p, at).map(com.pif.api.turbos.TurboMarket.TurboQuote::bid)
        .orElse(0.0));
  }

  /** Options at the model price and turbos at the bid. */
  private double derivativesValue(Ctx ctx, Instant at) {
    return (ctx.optionBook.open().isEmpty() ? 0 : optionsValue(ctx, at))
        + (ctx.turboBook.open().isEmpty() ? 0 : turbosValue(ctx, at));
  }

  /** The chain of the replayed session: three monthly expiries, strikes every 5 $ within ±10 % of SPY. */
  public Map<String, Object> optionChain(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      assertOptionsDesk(ctx);
      OptionMarket.Chain chain = options.chain(ctx.now).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
          "OPTIONS_CLOSED", "Pas de séance américaine rejouée à cet instant."));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("session", chain.session().toString());
      Map<String, Object> spot = new LinkedHashMap<>();
      spot.put("symbol", OptionMarket.UNDERLYING);
      spot.put("price", dt(chain.spot().mid()));
      spot.put("asOf", Db.iso(chain.spot().asOf()));
      spot.put("phase", chain.spot().book() == null ? null : chain.spot().book().phase().name());
      m.put("spot", spot);
      m.put("inputs", inputsView(chain.inputs()));
      m.put("expiries", chain.expiries().stream().map(e -> {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("expiry", e.date().toString());
        x.put("days", e.rows().isEmpty() ? null : e.rows().get(0).call().days());
        x.put("sigma", e.rows().isEmpty() ? null : e.rows().get(0).call().sigma());
        x.put("rows", e.rows().stream().map(r -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("strike", dt(r.strike()));
          row.put("call", optionQuoteView(r.call()));
          row.put("put", optionQuoteView(r.put()));
          return (Object) row;
        }).toList());
        return (Object) x;
      }).toList());
      m.put("positions", optionPositionsView(ctx));
      m.put("portfolio", summary(ctx));
      return m;
    });
  }

  public Map<String, Object> optionTrades(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      assertOptionsDesk(ctx);
      List<Object> trades = new ArrayList<>();
      for (OptionsRepository.TradeRow t : optionsRepo.trades(ctx.row.id()).reversed()) trades.add(optionTradeView(t));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("positions", optionPositionsView(ctx));
      m.put("trades", trades);
      return m;
    });
  }

  private static Map<String, Object> optionTradeView(OptionsRepository.TradeRow t) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", t.id().toString());
    m.put("kind", t.kind());
    m.put("contract", t.contract().code());
    m.put("quantity", t.quantity());
    m.put("price", dt(t.price()));
    m.put("premium", dt(t.premium()));
    m.put("fee", dt(t.fee()));
    m.put("secFee", dt(t.secFee()));
    m.put("realizedPnl", dt(t.realizedPnl()));
    m.put("spot", dt(t.spot()));
    m.put("modelPrice", t.modelPrice() == null ? null : dt(t.modelPrice()));
    m.put("sigma", t.sigma());
    m.put("rate", t.rate());
    m.put("dividendYield", t.dividendYield());
    m.put("days", t.days());
    m.put("executedAt", Db.iso(t.executedAt()));
    return m;
  }

  /** SPY shares the account holds that neither a short call nor a working sell order already uses. */
  private double freeShares(Ctx ctx) {
    double held = Ledger.heldQuantity(ctx.book.ledger(), OptionMarket.UNDERLYING);
    double selling = 0;
    for (WorkingOrder o : ctx.book.orders()) {
      if (o.side == OrderSide.SELL && Engine.isWorking(o.status) && OptionMarket.UNDERLYING.equals(o.symbol)) {
        selling += o.quantity - o.filledQuantity;
      }
    }
    return held - selling - ctx.optionBook.lockedShares();
  }

  /**
   * A trade with the market maker at its quote: bought at the ask, sold at the bid. Opening a short position needs
   * its cover (cash for a put, 100 shares per call); closing is always allowed.
   */
  public Map<String, Object> optionTrade(AuthUser user, UUID id, TradingDtos.OptionTrade dto) {
    try {
      return run(user, id, ctx -> {
        assertOptionsDesk(ctx);
        var existing = optionsRepo.tradeByClientId(ctx.row.id(), dto.clientOrderId());
        if (existing.isPresent()) {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("replayed", true);
          m.put("trade", optionTradeView(existing.get()));
          m.put("portfolio", summary(ctx));
          return m;
        }
        assertMarketOpen("US", ctx.now);
        if (ctx.row.version() != dto.expectedVersion()) {
          throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_CHANGED", Messages.get("portfolio.changed_loaded"),
              Map.of("currentVersion", ctx.row.version()));
        }
        OptionMarket.Contract c = options.contract(dto.contract(), ctx.now).orElseThrow(() -> new ApiException(
            HttpStatus.NOT_FOUND, "OPTION_NOT_LISTED", "Ce contrat n'est pas coté (échéance passée ou inconnue)."));
        int held = ctx.optionBook.quantity(c);
        int signed = "BUY".equals(dto.side()) ? dto.quantity() : -dto.quantity();
        int after = held + signed;
        boolean opening = Math.abs(after) > Math.abs(held) || Integer.signum(after) * Integer.signum(held) < 0;
        OptionMarket.OptionQuote q = options.quote(c, ctx.now).orElseThrow(() -> new ApiException(
            HttpStatus.CONFLICT, "OPTIONS_CLOSED", "Pas de cotation de ce contrat à cet instant."));
        if (opening) {
          var session = feed.us().session(ctx.now).orElseThrow();
          boolean listed = options.expiries(session).stream().anyMatch(e -> e.expiryDay() == c.expiryDay());
          double spot = q.spot();
          if (!listed || c.strike() % 1_000 != 0 || c.strike() < spot * (1 - OptionMarket.STRIKE_RANGE)
              || c.strike() > spot * (1 + OptionMarket.STRIKE_RANGE)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "OPTION_NOT_LISTED",
                "Ouverture limitée aux trois prochaines échéances mensuelles et aux prix d'exercice à ±10 % de SPY.");
          }
        }
        if (!q.tradable()) throw new ApiException(HttpStatus.CONFLICT, "OPTIONS_CLOSED", q.closedReason());
        Instant previewed = AdminDtos.parseIsoDateOrNull(dto.quoteAsOf());
        if (previewed == null || !q.asOf().equals(previewed)) {
          throw new ApiException(HttpStatus.CONFLICT, "QUOTE_CHANGED", Messages.get("portfolio.quote_changed"),
              Map.of("quote", optionQuoteView(q)));
        }
        boolean buy = signed > 0;
        double price = buy ? q.ask() : q.bid();
        if (!buy && price <= 0) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_BID",
              "Le teneur de marché n'achète pas ce contrat : il ne vaut presque plus rien.");
        }
        double premium = price * OptionMarket.MULTIPLIER * dto.quantity();
        double commission = OptionMarket.COMMISSION_PER_CONTRACT * dto.quantity();
        double secFee = buy ? 0 : termsOf(ctx).apply(OptionMarket.UNDERLYING).fees().sellTax(premium);
        double fee = commission + secFee;
        double cashIn = buy ? -(premium + fee) : premium - fee;
        // cover of the short positions after the trade
        double collateralChange = c.right() == OptionPricer.Right.PUT
            ? (double) c.strike() * OptionMarket.MULTIPLIER * (Math.max(0, -after) - Math.max(0, -held)) : 0;
        double free = Engine.availableCash(ctx.book, termsOf(ctx));
        if (free + cashIn - collateralChange < 0) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_CASH", collateralChange > 0
              ? "Un put vendu doit être garanti en cash : " + usdFr(collateralChange)
                  + " (prix d'exercice × 100) à réserver, disponible " + usdFr(free) + "."
              : "Cash disponible insuffisant : " + usdFr(-cashIn) + " nécessaires, "
                  + usdFr(free) + " disponibles.");
        }
        consultBank(ctx, -cashIn + collateralChange);
        if (c.right() == OptionPricer.Right.CALL) {
          int lock = OptionMarket.MULTIPLIER * (Math.max(0, -after) - Math.max(0, -held));
          if (lock > 0 && freeShares(ctx) < lock) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "CALL_NOT_COVERED",
                "Un call vendu doit être couvert : " + lock + " actions SPY libres nécessaires, "
                    + NumberText.toText(Math.max(0, freeShares(ctx))) + " disponibles.");
          }
        }
        OptionBook.Applied applied = ctx.optionBook.apply(c, signed, buy ? premium : -premium, ctx.now);
        double spreadCost = Math.abs(price - q.mid()) * OptionMarket.MULTIPLIER * dto.quantity();
        ctx.book.ledger().bookOption(cashIn, fee, Math.round(spreadCost), applied.realizedPnl());
        OptionsRepository.TradeRow trade = new OptionsRepository.TradeRow(Db.newId(),
            optionsRepo.nextSequence(ctx.row.id()), buy ? "BUY" : "SELL", c, signed, (long) price,
            (long) premium, (long) commission, (long) secFee, (long) applied.realizedPnl(), Math.round(q.spot()),
            Math.round(q.mid()), q.sigma(), q.rate(), q.dividendYield(), q.days(), dto.clientOrderId(), ctx.now);
        writeOptionEvent(ctx, repo.nextSequences(ctx.row.id()).cash(), new OptionEvent(ctx.now, trade,
            applied.position(), cashIn, ctx.book.ledger().cash(), (buy ? "Achat " : "Vente ") + dto.quantity()
                + " " + c.code() + " à " + usdFr(price) + " (frais "
                + usdFr(fee) + ")", 0));
        persist(ctx, List.of(), Map.of(), true);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("replayed", false);
        m.put("trade", optionTradeView(trade));
        m.put("positions", optionPositionsView(ctx));
        m.put("portfolio", summary(ctx));
        return m;
      });
    } catch (DuplicateKeyException e) {
      throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_SUBMISSION", Messages.get("portfolio.duplicate_submission"));
    }
  }

  private void writeOptionEvent(Ctx ctx, int cashSequence, OptionEvent e) {
    optionsRepo.insertTrade(ctx.row.id(), e.trade());
    OptionBook.Position p = e.position();
    optionsRepo.savePosition(ctx.row.id(), p.contract(), p.quantity(), Math.round(p.cost()), p.openedAt(), e.at());
    repo.insertCashEntry(ctx.row.id(), cashSequence, "SETTLEMENT".equals(e.trade().kind()) ? "OPTION_SETTLEMENT"
        : "OPTION_TRADE", Math.round(e.cashIn()), null, e.label(), e.at());
  }

  /**
   * Settles the contracts expiring at {@code at} on SPY's reference close: long positions first (their cash comes
   * in), then short puts (paid from the cash they reserved), then short calls. When the cash does not cover a short
   * call's settlement, the shares it locked are sold at the close for the shortfall, as a broker covers a debit in a
   * cash account (Regulation T, 12 CFR 220.8).
   */
  private void settleOptions(Ctx ctx, Instant at, List<OptionBook.Position> expired, List<OptionEvent> events,
      List<Fill> fills, Map<String, OrderMeta> coverSales) {
    List<OptionBook.Position> ordered = new ArrayList<>(expired);
    ordered.sort(java.util.Comparator.comparingInt((OptionBook.Position p) -> p.quantity() > 0 ? 0
        : p.contract().right() == OptionPricer.Right.PUT ? 1 : 2));
    for (OptionBook.Position p : ordered) {
      OptionMarket.Contract c = p.contract();
      int quantity = p.quantity();
      if (quantity == 0) continue;
      double close = Math.round(options.settlementPrice(c) / OptionMarket.TICK) * OptionMarket.TICK;
      double payoff = OptionPricer.payoff(c.right(), close, c.strike());
      double amount = payoff * OptionMarket.MULTIPLIER * quantity; // received (> 0) or paid (< 0)
      if (amount < 0) {
        double free = Engine.availableCash(ctx.book, termsOf(ctx));
        if (c.right() == OptionPricer.Right.PUT) free += (double) c.strike() * OptionMarket.MULTIPLIER * -quantity;
        double shortfall = -amount - Math.max(0, free);
        if (shortfall > 0) coverSale(ctx, at, close, shortfall, c, fills, coverSales);
      }
      OptionBook.Applied applied = ctx.optionBook.apply(c, -quantity, -amount, at);
      ctx.book.ledger().bookOption(amount, 0, 0, applied.realizedPnl());
      OptionsRepository.TradeRow trade = new OptionsRepository.TradeRow(Db.newId(),
          optionsRepo.nextSequence(ctx.row.id()) + events.size(), "SETTLEMENT", c, -quantity, (long) payoff,
          (long) Math.abs(amount), 0, 0, (long) applied.realizedPnl(), (long) close, null, null, null, null, 0.0,
          null, at);
      events.add(new OptionEvent(at, trade, applied.position(), amount, ctx.book.ledger().cash(),
          "Échéance " + c.code() + " : SPY à la clôture " + usdFr(close) + ", "
              + (payoff <= 0 ? "expire sans valeur"
              : "valeur " + usdFr(payoff) + " × 100 × " + Math.abs(quantity)
                  + (quantity > 0 ? " reçus" : " payés")), fills.size()));
    }
  }

  /** Sells, at the settlement close, the fewest locked SPY shares whose proceeds net of fees cover {@code owed}. */
  private void coverSale(Ctx ctx, Instant at, double close, double owed, OptionMarket.Contract c, List<Fill> fills,
      Map<String, OrderMeta> coverSales) {
    InstrumentRow spy = instrument(ctx, OptionMarket.UNDERLYING);
    FeeSchedule fees = termsOf(ctx).apply(OptionMarket.UNDERLYING).fees();
    double held = Ledger.heldQuantity(ctx.book.ledger(), OptionMarket.UNDERLYING);
    int n = 1;
    while (n < held && n * close - fees.fee(OrderSide.SELL, n * close) < owed) n++;
    double fee = fees.fee(OrderSide.SELL, n * close);
    var booking = Ledger.bookExecution(ctx.book.ledger(),
        new com.pif.api.finance.Execution(OptionMarket.UNDERLYING, OrderSide.SELL, close, n, fee, close));
    String orderId = UUID.randomUUID().toString();
    WorkingOrder order = new WorkingOrder(orderId, OptionMarket.UNDERLYING, OrderSide.SELL, OrderType.MARKET, n, n,
        n * close, null, null, false, "FILLED", "Vente au cours de clôture pour régler le call " + c.code(), at,
        null, at, true);
    ctx.book.orders().add(order);
    MarketQuote quote = new MarketQuote(OptionMarket.UNDERLYING, at, close, close, close, 0);
    coverSales.put(orderId, new OrderMeta("settle-" + c.code() + "-" + at.toEpochMilli(), "option-settlement",
        spy.id(), quote));
    fills.add(new Fill(orderId, OptionMarket.UNDERLYING, OrderSide.SELL, n, close, n * close, fee,
        booking.spreadCost(), booking.realizedPnl(), quote, ctx.book.ledger().cash(), 0, null, 0));
  }

  // ------------------------------------------------------------------ turbos

  /** A euro amount (thousandths) the French way: 1 234,56 €. */
  private static String eurFr(double thousandths) {
    return String.format(java.util.Locale.FRANCE, "%,.2f €", dt(thousandths));
  }

  /** A level of the index (thousandths of a point): 8 241,65. */
  private static String pointsFr(double thousandths) {
    return String.format(java.util.Locale.FRANCE, "%,.2f", dt(thousandths));
  }

  /**
   * Turbos trade on the desk, in a euro securities account (CTO): they are not eligible to the PEA (the issuers'
   * brochures), nor subject to the French transaction tax (not shares: CGI art. 235 ter ZD).
   */
  private void assertTurbosDesk(Ctx ctx) {
    if (com.pif.api.rooms.RoomQuoteContext.inRoom()) {
      throw new ApiException(HttpStatus.CONFLICT, "TURBOS_DESK_ONLY",
          "Les turbos se traitent sur le bureau, pas dans une salle.");
    }
    if (!"EUR".equalsIgnoreCase(ctx.row.baseCurrency())) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TURBOS_EUR_ONLY",
          "Les turbos sur le CAC 40 se traitent depuis un compte en euros.");
    }
    if ("PEA".equals(ctx.row.accountType())) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TURBOS_NOT_PEA",
          "Les turbos ne sont pas éligibles au PEA : ils se traitent sur un compte-titres ordinaire.");
    }
    if (!turbos.available()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "TURBOS_UNAVAILABLE",
          "Les données des turbos (€STR, CAC 40 dividendes réinvestis) ne sont pas chargées.");
    }
  }

  private static Map<String, Object> turboQuoteView(com.pif.api.turbos.TurboMarket.TurboQuote q) {
    Map<String, Object> m = new LinkedHashMap<>();
    var p = q.product();
    m.put("product", p.code());
    m.put("side", p.side().name());
    m.put("issueDate", p.issueDate().toString());
    m.put("initialStrike", dt(p.initialStrike()));
    m.put("strike", dt(q.strike()));
    m.put("index", dt(q.index()));
    m.put("distance", q.distance());
    m.put("intrinsic", dt(q.intrinsic()));
    m.put("gap", dt(q.gap()));
    m.put("mid", dt(q.mid()));
    m.put("bid", dt(q.bid()));
    m.put("ask", dt(q.ask()));
    m.put("leverage", q.leverage());
    m.put("financingRate", q.rate());
    m.put("tradable", q.tradable());
    m.put("closedReason", q.closedReason());
    m.put("knockedOutAt", q.knockedOutAt() == null ? null : Db.iso(q.knockedOutAt()));
    m.put("asOf", Db.iso(q.asOf()));
    return m;
  }

  private List<Object> turboPositionsView(Ctx ctx) {
    List<Object> out = new ArrayList<>();
    for (com.pif.api.turbos.TurboBook.Position x : ctx.turboBook.open()) {
      var q = turbos.quote(x.product(), ctx.now).orElse(null);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("product", x.product().code());
      m.put("side", x.product().side().name());
      m.put("quantity", x.quantity());
      m.put("averagePrice", dt(x.averagePrice()));
      m.put("cost", dt(x.cost()));
      double value = q == null ? 0 : q.bid() * x.quantity();
      m.put("marketValue", dt(value));
      m.put("unrealizedPnl", dt(value - x.cost()));
      m.put("change", x.cost() > 0 ? value / x.cost() - 1 : null);
      m.put("alertedThreshold", x.alerted());
      m.put("openedAt", Db.iso(x.openedAt()));
      m.put("quote", q == null ? null : turboQuoteView(q));
      out.add(m);
    }
    return out;
  }

  private static Map<String, Object> turboTradeView(com.pif.api.turbos.TurbosRepository.TradeRow t) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", t.id().toString());
    m.put("kind", t.kind());
    m.put("product", t.product().code());
    m.put("side", t.product().side().name());
    m.put("quantity", t.quantity());
    m.put("price", dt(t.price()));
    m.put("amount", dt(t.amount()));
    m.put("fee", dt(t.fee()));
    m.put("realizedPnl", dt(t.realizedPnl()));
    m.put("index", dt(t.index()));
    m.put("strike", dt(t.strike()));
    m.put("gap", t.gap() == null ? null : dt(t.gap()));
    m.put("financingRate", t.rate());
    m.put("executedAt", Db.iso(t.executedAt()));
    return m;
  }

  private static Map<String, Object> turboAlertView(com.pif.api.turbos.TurbosRepository.AlertRow a) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", a.id().toString());
    m.put("product", a.product());
    m.put("threshold", a.threshold());
    m.put("lossPct", a.threshold() * 10);
    m.put("initial", dt(a.initial()));
    m.put("value", dt(a.value()));
    m.put("index", dt(a.index()));
    m.put("crossedAt", Db.iso(a.crossedAt()));
    return m;
  }

  /** The day's issue: the session, the index, the inputs of the price and every product of the side asked. */
  public Map<String, Object> turboRange(AuthUser user, UUID id, String side) {
    return run(user, id, ctx -> {
      assertTurbosDesk(ctx);
      var s = feed.paris().session(ctx.now).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
          "TURBOS_CLOSED", "Pas de séance parisienne rejouée à cet instant."));
      var chosen = "PUT".equalsIgnoreCase(side) ? com.pif.api.turbos.TurboMarket.Side.PUT
          : com.pif.api.turbos.TurboMarket.Side.CALL;
      double[] levels = feed.paris().levels(com.pif.api.turbos.TurboMarket.UNDERLYING, s.day());
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("session", s.date().toString());
      m.put("side", chosen.name());
      MarketQuote index = feed.paris().quote(com.pif.api.turbos.TurboMarket.UNDERLYING, ctx.now);
      m.put("index", dt(index.mid()));
      m.put("open", dt(levels[0]));
      m.put("asOf", Db.iso(index.asOf()));
      Map<String, Object> rules = new LinkedHashMap<>();
      rules.put("parity", com.pif.api.turbos.TurboMarket.PARITY);
      rules.put("spread", dt(com.pif.api.turbos.TurboMarket.SPREAD));
      rules.put("grid", dt(com.pif.api.turbos.TurboMarket.GRID));
      rules.put("minDistance", com.pif.api.turbos.TurboMarket.MIN_DISTANCE);
      rules.put("maxDistance", com.pif.api.turbos.TurboMarket.MAX_DISTANCE);
      rules.put("margin", com.pif.api.turbos.TurboMarket.MARGIN);
      rules.put("estr", turbos.estrOn(s.date()));
      FeeSchedule fees = TradingRules.FEE_SCHEDULES.get("EQUITY");
      rules.put("feeBps", fees.feeBps());
      rules.put("minFee", dt(fees.minFee()));
      m.put("rules", rules);
      List<Object> products = new ArrayList<>();
      for (var p : turbos.issue(ctx.now, chosen)) {
        turbos.quote(p, ctx.now).ifPresent(q -> products.add(turboQuoteView(q)));
      }
      m.put("products", products);
      m.put("positions", turboPositionsView(ctx));
      m.put("portfolio", summary(ctx));
      return m;
    });
  }

  public Map<String, Object> turboBook(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      assertTurbosDesk(ctx);
      List<Object> trades = new ArrayList<>();
      for (var t : turbosRepo.trades(ctx.row.id()).reversed()) trades.add(turboTradeView(t));
      List<Object> alerts = new ArrayList<>();
      for (var a : turbosRepo.alerts(ctx.row.id()).reversed()) alerts.add(turboAlertView(a));
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("positions", turboPositionsView(ctx));
      m.put("trades", trades);
      m.put("alerts", alerts);
      m.put("portfolio", summary(ctx));
      return m;
    });
  }

  /**
   * A trade with the issuer at its quote: bought at the ask (the day's issue only), sold at the bid (any turbo held
   * and not knocked out). Brokerage of the simulated broker as for shares; no transaction tax.
   */
  public Map<String, Object> turboTrade(AuthUser user, UUID id, TradingDtos.TurboTrade dto) {
    try {
      return run(user, id, ctx -> {
        assertTurbosDesk(ctx);
        var existing = turbosRepo.tradeByClientId(ctx.row.id(), dto.clientOrderId());
        if (existing.isPresent()) {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("replayed", true);
          m.put("trade", turboTradeView(existing.get()));
          m.put("portfolio", summary(ctx));
          return m;
        }
        assertMarketOpen("FR", ctx.now);
        if (ctx.row.version() != dto.expectedVersion()) {
          throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_CHANGED", Messages.get("portfolio.changed_loaded"),
              Map.of("currentVersion", ctx.row.version()));
        }
        var p = turbos.product(dto.product(), ctx.now).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
            "TURBO_NOT_LISTED", "Ce turbo n'existe pas (code inconnu ou pas encore émis)."));
        boolean buy = "BUY".equals(dto.side());
        var session = feed.paris().session(ctx.now).orElseThrow();
        if (buy && !turbos.issuedOn(p, session.day())) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TURBO_NOT_ISSUED",
              "L'émetteur ne vend que l'émission du jour : prix d'exercice tous les 5 points, de 1 % à 50 % du "
                  + "CAC 40 à l'ouverture.");
        }
        int held = ctx.turboBook.quantity(p);
        if (!buy && dto.quantity() > held) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "TURBO_NOT_HELD",
              "Un turbo ne se vend pas à découvert : " + held + " détenus.");
        }
        var q = turbos.quote(p, ctx.now).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
            "TURBOS_CLOSED", "Pas de cotation de ce turbo à cet instant."));
        if (q.knockedOut()) {
          throw new ApiException(HttpStatus.CONFLICT, "TURBO_KNOCKED_OUT", q.closedReason());
        }
        if (!q.tradable()) throw new ApiException(HttpStatus.CONFLICT, "TURBOS_CLOSED", q.closedReason());
        Instant previewed = AdminDtos.parseIsoDateOrNull(dto.quoteAsOf());
        if (previewed == null || !q.asOf().equals(previewed)) {
          throw new ApiException(HttpStatus.CONFLICT, "QUOTE_CHANGED", Messages.get("portfolio.quote_changed"),
              Map.of("quote", turboQuoteView(q)));
        }
        double price = buy ? q.ask() : q.bid();
        if (!buy && price <= 0) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_BID",
              "L'émetteur n'achète pas ce turbo : il ne vaut presque plus rien.");
        }
        double amount = price * dto.quantity();
        double fee = TradingRules.FEE_SCHEDULES.get("EQUITY").commission(amount);
        double cashIn = buy ? -(amount + fee) : amount - fee;
        double free = Engine.availableCash(ctx.book, termsOf(ctx));
        if (free + cashIn < 0) {
          throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_CASH",
              "Cash disponible insuffisant : " + eurFr(-cashIn) + " nécessaires, " + eurFr(free) + " disponibles.");
        }
        if (buy) consultBank(ctx, -cashIn);
        var applied = buy ? ctx.turboBook.buy(p, dto.quantity(), amount, q.bid(), ctx.now)
            : ctx.turboBook.sell(p, dto.quantity(), amount);
        double spreadCost = Math.abs(price - q.mid()) * dto.quantity();
        ctx.book.ledger().bookOption(cashIn, fee, Math.round(spreadCost), applied.realizedPnl());
        var trade = new com.pif.api.turbos.TurbosRepository.TradeRow(Db.newId(),
            turbosRepo.nextSequence(ctx.row.id()), buy ? "BUY" : "SELL", p, buy ? dto.quantity() : -dto.quantity(),
            (long) price, (long) amount, (long) fee, (long) applied.realizedPnl(), Math.round(q.index()),
            Math.round(q.strike()), Math.round(q.gap()), q.rate(), dto.clientOrderId(), ctx.now);
        turbosRepo.insertTrade(ctx.row.id(), trade);
        turbosRepo.savePosition(ctx.row.id(), applied.position(), ctx.now);
        repo.insertCashEntry(ctx.row.id(), repo.nextSequences(ctx.row.id()).cash(), "TURBO_TRADE",
            Math.round(cashIn), null, (buy ? "Achat " : "Vente ")
                + dto.quantity() + " turbos " + p.code() + " à " + eurFr(price) + " (frais " + eurFr(fee) + ")",
            ctx.now);
        persist(ctx, List.of(), Map.of(), true);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("replayed", false);
        m.put("trade", turboTradeView(trade));
        m.put("positions", turboPositionsView(ctx));
        m.put("portfolio", summary(ctx));
        return m;
      });
    } catch (DuplicateKeyException e) {
      throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_SUBMISSION", Messages.get("portfolio.duplicate_submission"));
    }
  }

  /**
   * Since the last match: the 10 % thresholds of loss each turbo position crossed, period by period at the issuer's
   * bid (article 62 § 2 of Delegated Regulation (EU) 2017/565: notified the day the threshold is crossed), and the
   * knock-outs, the position closed at 0. Positions only change through a persisted request, which moves
   * matched_through, so they are known from there on. Whether anything was written.
   */
  private boolean syncTurbos(Ctx ctx) {
    if (ctx.turboBook.open().isEmpty() || !turbos.available()) return false;
    boolean changed = false;
    int sequence = turbosRepo.nextSequence(ctx.row.id());
    for (var x : ctx.turboBook.open()) {
      var p = x.product();
      boolean touched = false;
      Instant ko = turbos.knockOut(p, ctx.now).orElse(null);
      Instant from = x.openedAt().isAfter(ctx.row.matchedThrough()) ? x.openedAt() : ctx.row.matchedThrough();
      long first = Math.floorDiv(from.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(),
          SimulatedMarketProvider.BUCKET_MS) + 1;
      Instant end = ko != null ? ko : ctx.now;
      long last = Math.floorDiv(end.toEpochMilli() - SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli(),
          SimulatedMarketProvider.BUCKET_MS) - (ko != null ? 1 : 0);
      double initial = x.averagePrice();
      for (long b = first; b <= last; b++) {
        Instant at = Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli()
            + b * SimulatedMarketProvider.BUCKET_MS);
        var q = turbos.quote(p, at).orElse(null);
        if (q == null || q.knockedOut()) break;
        int threshold = com.pif.api.turbos.TurboBook.threshold(q.bid(), initial);
        if (threshold > x.alerted() && threshold > 0) {
          turbosRepo.insertAlert(ctx.row.id(), new com.pif.api.turbos.TurbosRepository.AlertRow(Db.newId(),
              p.code(), threshold, Math.round(initial), Math.round(q.bid()), Math.round(q.index()), at));
          ctx.turboBook.markAlerted(p, threshold);
          touched = true;
        }
      }
      if (ko != null && !ko.isBefore(x.openedAt())) {
        var q = turbos.quote(p, ko).orElseThrow();
        int quantity = x.quantity();
        var applied = ctx.turboBook.sell(p, quantity, 0);
        ctx.book.ledger().bookOption(0, 0, 0, applied.realizedPnl());
        turbosRepo.insertTrade(ctx.row.id(), new com.pif.api.turbos.TurbosRepository.TradeRow(Db.newId(),
            sequence++, "KNOCK_OUT", p, -quantity, 0, 0, 0, (long) applied.realizedPnl(), Math.round(q.index()),
            Math.round(q.strike()), null, q.rate(), null, ko));
        touched = true;
      }
      if (touched) turbosRepo.savePosition(ctx.row.id(), x, ctx.now);
      changed |= touched;
    }
    return changed;
  }

  /**
   * The challenge result read on the server: market value, money put in and the risk-adjusted standing
   * ({@link RiskAdjusted}) of the account, after its resting orders are caught up.
   */
  public ChallengeReading challengeReading(AuthUser user, UUID id) {
    return run(user, id, ctx -> {
      Map<String, Object> summary = summary(ctx);
      return new ChallengeReading(((Number) summary.get("equity")).doubleValue(),
          ((Number) summary.get("netContributions")).doubleValue(), riskAdjusted(ctx));
    });
  }

  public record ChallengeReading(double equity, double contributions, RiskAdjusted.Score risk) {}

  /** Session returns net of deposits and withdrawals, and today's position values: the inputs of {@link RiskAdjusted}. */
  private RiskAdjusted.Score riskAdjusted(Ctx ctx) {
    List<EquityPoint> daily = dailyEquity(ctx, repo.cashEntriesOldestFirst(ctx.row.id()),
        repo.executionsOldestFirst(ctx.row.id()));
    Map<String, Double> values = new LinkedHashMap<>();
    for (Holding p : ctx.book.ledger().positions().values()) {
      if (!(p.quantity() > 0)) continue;
      try {
        values.put(p.symbol(), Money.notional(quote(ctx, p.symbol()).mid(), p.quantity()));
      } catch (ApiException e) {
        // a share without a quote leaves the diversification measure; the returns already count it
      }
    }
    return RiskAdjusted.of(Analytics.periodReturns(daily), values);
  }

  /**
   * Brings a room portfolio up to the room's clock without its owner's visit: resting orders are matched period by
   * period over every elapsed quote (a stop fills where the last price reached it), dividends are paid. The room ranking
   * calls it for every member, so an absent player is valued after his triggered stops, not on shares he no longer
   * holds. Only inside a room; deterministic, so repeating it changes nothing.
   */
  public RiskAdjusted.Score catchUpRoomPortfolio(UUID id) {
    if (!com.pif.api.rooms.RoomQuoteContext.inRoom()) {
      throw new IllegalStateException("A room portfolio is caught up on its room's clock only");
    }
    return tx.execute(status -> {
      if (!repo.lockPortfolio(id) || !repo.isRoomPortfolio(id)) return null;
      Ctx ctx = load(id, now());
      sync(ctx);
      return riskAdjusted(ctx);
    });
  }

  // ------------------------------------------------------------------ internals

  private <T> T run(AuthUser user, UUID id, Function<Ctx, T> fn) {
    return tx.execute(status -> {
      // A room portfolio lives on its room's clock: it is reached through the room, never from the desk. The room has
      // already checked the caller's place in it, so a committee's portfolio opens to its members, not to its owner only.
      boolean throughRoom = id.equals(com.pif.api.rooms.RoomQuoteContext.portfolio()) && repo.isRoomPortfolio(id);
      if (!(throughRoom ? repo.lockPortfolio(id) : repo.lockPortfolio(id, user.id()))) throw notFound();
      if (!throughRoom && repo.isRoomPortfolio(id)) throw notFound();
      Ctx ctx = load(id, now());
      sync(ctx);
      return fn.apply(ctx);
    });
  }

  private Ctx load(UUID id, Instant now) {
    PortfolioRow row = repo.portfolio(id);
    Map<String, InstrumentRow> bySymbol = new HashMap<>();
    Map<UUID, InstrumentRow> byId = new HashMap<>();
    for (InstrumentRow i : repo.instruments()) {
      bySymbol.put(i.symbol(), i);
      byId.put(i.id(), i);
    }
    Map<String, Holding> holdings = new LinkedHashMap<>();
    for (TradingRepository.PositionRow p : repo.positions(id)) {
      String symbol = byId.get(p.instrumentId()).symbol();
      holdings.put(symbol, new Holding(symbol, p.quantity(), p.costBasis()));
    }
    List<OrderRow> orders = repo.workingOrders(id);
    Map<UUID, Long> filledValue = repo.filledValues(orders.stream().map(OrderRow::id).toList());
    List<WorkingOrder> working = new ArrayList<>();
    for (OrderRow o : orders) {
      working.add(new WorkingOrder(o.id().toString(), o.symbol(), OrderSide.valueOf(o.side()),
          OrderType.valueOf(o.type()), o.quantity(), o.filledQuantity(), filledValue.getOrDefault(o.id(), 0L),
          o.limitPrice() == null ? null : o.limitPrice().doubleValue(),
          o.stopPrice() == null ? null : o.stopPrice().doubleValue(), o.triggered(), o.status(), o.statusReason(),
          o.submittedAt(), o.expiresAt(), o.closedAt(), false));
    }
    Ledger ledger = new Ledger(row.cash(), holdings, row.realizedPnl(), row.feesPaid(), row.spreadCost());
    // A market buy waiting in the book (next fixing, reservation, threshold) reserves cash at the session's upper
    // threshold, the highest price it can execute at today.
    Ctx[] self = new Ctx[1];
    Ctx ctx = new Ctx(now, row, new Book(ledger, working, row.maxPositionWeightPct(), symbol -> {
      MarketQuote q = quote(self[0], symbol);
      return Double.isFinite(q.book().staticUpper()) ? q.book().staticUpper() : q.ask();
    }, transactionTax(row, now), () -> self[0].optionBook.collateral() + self[0].playerBookCash), bySymbol);
    self[0] = ctx;
    List<com.pif.api.orderbook.MatchingEngine.BookOrder> resting = playerBook.restingOfPortfolio(id);
    for (var o : resting) {
      if (o.side == OrderSide.SELL) ctx.playerBookShares.merge(o.symbol, (double) o.remaining(), Double::sum);
    }
    ctx.playerBookCash = com.pif.api.orderbook.OrderBookRules.reservedCash(resting,
        s -> com.pif.api.orderbook.OrderBookRules.fees(bySymbol.get(s).assetClass()));
    if ("USD".equalsIgnoreCase(row.baseCurrency())) {
      for (OptionsRepository.PositionRow p : optionsRepo.positions(id)) {
        ctx.optionBook.load(p.contract(), p.quantity(), p.cost(), p.openedAt());
      }
    }
    if ("EUR".equalsIgnoreCase(row.baseCurrency())) {
      for (com.pif.api.turbos.TurbosRepository.PositionRow p : turbosRepo.positions(id)) {
        ctx.turboBook.load(p.product(), p.quantity(), p.cost(), p.openedAt(), p.alerted());
      }
    }
    return ctx;
  }

  /**
   * The day's trades of a euro account, rebuilt from its journal: the French transaction tax is due on each day's net
   * purchase position. From the start of the game day of the last match: matching may fill orders from there on.
   * Null for a dinar account (no such tax).
   */
  private TransactionTax transactionTax(PortfolioRow row, Instant now) {
    if (!"EUR".equalsIgnoreCase(row.baseCurrency())) return null;
    Instant from = row.matchedThrough().isBefore(now) ? row.matchedThrough() : now;
    long dayMs = SimulatedMarketProvider.BUCKET_MS * SimulatedMarketProvider.BUCKETS_PER_DAY;
    Instant dayStart = Instant.ofEpochMilli(SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli()
        + TransactionTax.dayOf(from) * dayMs);
    TransactionTax tax = new TransactionTax();
    for (TradingRepository.ExecutionRow e : repo.executionsSince(row.id(), dayStart)) {
      tax.record(e.symbol(), e.executedAt(), OrderSide.valueOf(e.side()), e.quantity(), e.notional());
    }
    return tax;
  }

  /**
   * A dividend credited to the portfolio: shares held at the opening of the ex session, gross amount per share, the
   * withholding tax held at payment and the net amount credited ({@link TradingRules#DIVIDEND_WITHHOLDING_RATE}).
   */
  private record DividendPayment(String symbol, Instant at, java.time.LocalDate session, double quantity,
      double perShare, double gross, double withholding, double amount, double cashAfter, boolean coupon) {}

  /** Matches working orders against every quote period since the last match. Deterministic, so safe to repeat. */
  private void sync(Ctx ctx) {
    boolean turbosChanged = syncTurbos(ctx);
    List<WorkingOrder> working = ctx.book.orders().stream().filter(o -> Engine.isWorking(o.status)).toList();
    // Dividends detached since the last payment, for the shares held or that working orders may buy. Holdings only
    // change through a persisted request, which moves matched_through, so they are known from there on.
    Instant dividendsFrom = ctx.row.dividendsThrough() == null
        || ctx.row.dividendsThrough().isBefore(ctx.row.matchedThrough())
        ? ctx.row.matchedThrough() : ctx.row.dividendsThrough();
    Set<String> income = new LinkedHashSet<>(ctx.book.ledger().positions().keySet());
    for (WorkingOrder o : working) if (o.side == OrderSide.BUY) income.add(o.symbol);
    TreeMap<Instant, List<BvmtReplay.Dividend>> detachments = new TreeMap<>();
    Map<BvmtReplay.Dividend, String> symbolOf = new HashMap<>();
    for (String symbol : income) {
      InstrumentRow instrument = ctx.bySymbol.get(symbol);
      if (instrument == null || !onGameClock(instrument)) continue;
      for (BvmtReplay.Dividend d : feed.dividends(instrument.providerSymbol(), dividendsFrom, ctx.now)) {
        detachments.computeIfAbsent(d.exAt(), k -> new ArrayList<>()).add(d);
        symbolOf.put(d, symbol);
      }
    }
    // BTA coupons, repayments and the loop's end, for the lines held or that working orders may buy.
    TreeMap<Instant, List<Map.Entry<String, BtaMarket.Event>>> bondEvents = new TreeMap<>();
    for (String symbol : income) {
      InstrumentRow instrument = ctx.bySymbol.get(symbol);
      if (instrument == null || !feed.bond(instrument.providerSymbol())) continue;
      for (BtaMarket.Event e : feed.bonds().events(instrument.providerSymbol(), dividendsFrom, ctx.now)) {
        bondEvents.computeIfAbsent(e.at(), k -> new ArrayList<>()).add(Map.entry(symbol, e));
      }
    }
    // Option contracts whose expiry session has closed: settled at its closing auction, in time order.
    TreeMap<Instant, List<OptionBook.Position>> expiring = new TreeMap<>();
    for (OptionBook.Position p : ctx.optionBook.open()) {
      if (!p.contract().settlesAt().isAfter(ctx.now)) {
        expiring.computeIfAbsent(p.contract().settlesAt(), k -> new ArrayList<>()).add(p);
      }
    }
    if (working.isEmpty() && detachments.isEmpty() && expiring.isEmpty() && bondEvents.isEmpty()) {
      if (turbosChanged) persist(ctx, List.of(), Map.of(), true);
      return;
    }
    TreeMap<Instant, Map<String, MarketQuote>> periods = new TreeMap<>();
    Set<String> symbols = new LinkedHashSet<>();
    for (WorkingOrder o : working) symbols.add(o.symbol);
    for (String symbol : symbols) {
      InstrumentRow instrument = instrument(ctx, symbol);
      // Prices that do not move on the game clock (rooms replaying a date, consultation series) have no periods.
      if (!onGameClock(instrument)) continue;
      for (MarketQuote q : feed.quotesBetween(instrument.providerSymbol(), ctx.row.matchedThrough(), ctx.now)) {
        periods.computeIfAbsent(q.asOf(), k -> new HashMap<>()).put(symbol, q.withSymbol(symbol));
      }
    }
    // Period by period, so that a fill displaces the quotes of the following periods (its footprint).
    Map<String, WorkingOrder> byId = new HashMap<>();
    for (WorkingOrder o : ctx.book.orders()) byId.put(o.id, o);
    List<Fill> fills = new ArrayList<>();
    List<DividendPayment> payments = new ArrayList<>();
    java.util.TreeSet<Instant> timeline = new java.util.TreeSet<>(periods.keySet());
    timeline.addAll(detachments.keySet());
    timeline.addAll(expiring.keySet());
    timeline.addAll(bondEvents.keySet());
    List<OptionEvent> settlements = new ArrayList<>();
    Map<String, OrderMeta> coverSales = new HashMap<>();
    for (Instant at : timeline) {
      // A share bought in the ex session's first period is bought ex-dividend: pay before matching.
      for (BvmtReplay.Dividend d : detachments.getOrDefault(at, List.of())) {
        String symbol = symbolOf.get(d);
        double held = Ledger.heldQuantity(ctx.book.ledger().positions(), symbol);
        if (held <= 0) continue;
        double gross = Math.round(d.perShare() * held);
        if (gross <= 0) continue;
        double withholding = TradingRules.dividendWithholding(gross);
        double amount = gross - withholding;
        ctx.book.ledger().addCash(amount);
        payments.add(new DividendPayment(symbol, at, d.session(), held, d.perShare(), gross, withholding, amount,
            ctx.book.ledger().cash(), false));
      }
      for (Map.Entry<String, BtaMarket.Event> e : bondEvents.getOrDefault(at, List.of())) {
        bondEvent(ctx, e.getKey(), e.getValue(), payments, fills, coverSales);
      }
      Map<String, MarketQuote> period = periods.get(at);
      if (period != null && ctx.book.orders().stream().anyMatch(o -> Engine.isWorking(o.status))) {
        fills.addAll(matchPeriod(ctx, Map.entry(at, period), byId));
      }
      List<OptionBook.Position> expired = expiring.get(at);
      if (expired != null) settleOptions(ctx, at, expired, settlements, fills, coverSales);
    }
    if (!detachments.isEmpty() || !bondEvents.isEmpty()) repo.updateDividendsThrough(ctx.row.id(), ctx.now);
    persist(ctx, fills, coverSales, turbosChanged || !fills.isEmpty() || !payments.isEmpty()
        || !settlements.isEmpty() || ctx.book.orders().stream().anyMatch(o -> o.changed), payments, settlements);
  }

  /**
   * A BTA coupon, repayment or loop end for the bonds held at the opening of its session: the coupon credited net of
   * the 20 % withholding (Code de l'IRPP et de l'IS, art. 52-I-c; décret 2007-1870, art. 2: withheld when the interest
   * is paid), then the capital repaid by a sale of the whole line at the repayment price, without commission.
   */
  private void bondEvent(Ctx ctx, String symbol, BtaMarket.Event e, List<DividendPayment> payments, List<Fill> fills,
      Map<String, OrderMeta> newOrders) {
    double held = Ledger.heldQuantity(ctx.book.ledger().positions(), symbol);
    if (held <= 0) return;
    if (e.coupon() > 0) {
      double gross = Math.round(e.coupon() * held);
      double withholding = TradingRules.couponWithholding(gross);
      ctx.book.ledger().addCash(gross - withholding);
      payments.add(new DividendPayment(symbol, e.at(), e.paymentDate(), held, e.coupon(), gross, withholding,
          gross - withholding, ctx.book.ledger().cash(), true));
    }
    if (e.principal() <= 0) return;
    double price = e.principal();
    var booking = Ledger.bookExecution(ctx.book.ledger(),
        new com.pif.api.finance.Execution(symbol, OrderSide.SELL, price, held, 0, price));
    String orderId = UUID.randomUUID().toString();
    String date = e.paymentDate().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    String reason = e.kind() == BtaMarket.Event.Kind.REDEMPTION
        ? "Remboursement au pair à l'échéance du " + date
        : "Fin de la boucle de rejeu : ligne rachetée à sa valeur de la séance du " + date;
    WorkingOrder order = new WorkingOrder(orderId, symbol, OrderSide.SELL, OrderType.MARKET, held, held,
        held * price, null, null, false, "FILLED", reason, e.at(), null, e.at(), true);
    ctx.book.orders().add(order);
    MarketQuote quote = new MarketQuote(symbol, e.at(), price, price, price, 0);
    newOrders.put(orderId, new OrderMeta("bta-" + e.kind().name().toLowerCase(java.util.Locale.ROOT) + "-" + symbol + "-"
        + e.at().toEpochMilli(), "bond-" + e.kind().name().toLowerCase(java.util.Locale.ROOT),
        instrument(ctx, symbol).id(), quote));
    fills.add(new Fill(orderId, symbol, OrderSide.SELL, held, price, held * price, 0, booking.spreadCost(),
        booking.realizedPnl(), quote, ctx.book.ledger().cash(), 0, null, 0));
  }

  /** Matches the working orders against one quote period, displaced by the portfolio's footprint. */
  private List<Fill> matchPeriod(Ctx ctx, Map.Entry<Instant, Map<String, MarketQuote>> period,
      Map<String, WorkingOrder> byId) {
    List<Fill> fills = new ArrayList<>();
    {
      Map<String, MarketQuote> quotes = new HashMap<>();
      for (Map.Entry<String, MarketQuote> e : period.getValue().entrySet()) {
        List<BvmtReplay.Footprint> marks = footprints(ctx, e.getKey());
        quotes.put(e.getKey(), marks.isEmpty() ? e.getValue()
            : feed.quote(instrument(ctx, e.getKey()).providerSymbol(), period.getKey(), marks).withSymbol(e.getKey()));
      }
      for (Fill fill : Engine.matchWorkingOrders(ctx.book, List.of(new Period(period.getKey(), quotes)),
          termsAt(ctx, period.getKey()))) {
        if (fill.impact() != 0) {
          ctx.footprints.computeIfAbsent(fill.symbol(), k -> new ArrayList<>())
              .add(new BvmtReplay.Footprint(Engine.executedAt(fill, byId.get(fill.orderId())), fill.impact(),
                  fill.reservedUntil()));
        }
        fills.add(fill);
      }
    }
    return fills;
  }

  /** Writes changed orders, fills, positions and balances; bumps the version when anything a decision depends on changed. */
  private void persist(Ctx ctx, List<Fill> fills, Map<String, OrderMeta> newOrders, boolean bump) {
    persist(ctx, fills, newOrders, bump, List.of(), List.of());
  }

  private void persist(Ctx ctx, List<Fill> fills, Map<String, OrderMeta> newOrders, boolean bump,
      List<DividendPayment> payments, List<OptionEvent> optionEvents) {
    Book book = ctx.book;
    UUID portfolioId = ctx.row.id();
    Sequences next = !fills.isEmpty() || !newOrders.isEmpty() || !payments.isEmpty() || !optionEvents.isEmpty()
        ? repo.nextSequences(portfolioId)
        : new Sequences(0, 0, 0);
    int nextOrder = next.order();
    int nextExecution = next.execution();
    int nextCash = next.cash();
    for (WorkingOrder order : book.orders()) {
      if (!order.changed) continue;
      OrderMeta meta = newOrders.get(order.id);
      if (meta != null) {
        repo.insertOrder(orderData(ctx, order, meta, nextOrder++, null));
      } else {
        repo.updateOrder(UUID.fromString(order.id), order.status, (int) order.filledQuantity,
            toLong(Engine.averagePrice(order)), order.triggered, order.statusReason, order.closedAt);
      }
      order.changed = false;
    }

    Map<String, WorkingOrder> byId = new HashMap<>();
    for (WorkingOrder o : book.orders()) byId.put(o.id, o);
    Instant lastAt = null;
    int paid = 0;
    int settled = 0;
    for (int f = 0; f < fills.size(); f++) {
      Fill fill = fills.get(f);
      WorkingOrder order = byId.get(fill.orderId());
      Instant at = Engine.executedAt(fill, order);
      // Cash entries in the order the cash moved: a dividend detached at or before this fill comes first, an option
      // settled before it was booked too.
      while (paid < payments.size() && !payments.get(paid).at().isAfter(at)) {
        insertDividend(portfolioId, nextCash++, payments.get(paid++));
      }
      while (settled < optionEvents.size() && optionEvents.get(settled).afterFills() <= f) {
        writeOptionEvent(ctx, nextCash++, optionEvents.get(settled++));
      }
      InstrumentRow instrument = instrument(ctx, fill.symbol());
      boolean buy = fill.side() == OrderSide.BUY;
      UUID executionId = repo.insertExecution(new NewExecution(UUID.fromString(fill.orderId()), portfolioId,
          nextExecution++, instrument.id(), fill.side().name(), (int) fill.quantity(), (long) fill.price(),
          (long) fill.notional(), (long) fill.fee(), (long) fill.spreadCost(), (long) fill.realizedPnl(),
          (long) fill.quote().mid(), (long) fill.quote().bid(), (long) fill.quote().ask(),
          provenanceOf(instrument).providerId(), at, fill.impact() != 0 ? fill.impact() : null,
          fill.reservedUntil()));
      repo.insertCashEntry(portfolioId, nextCash++, fill.side().name(),
          (long) (buy ? -(fill.notional() + fill.fee()) : fill.notional() - fill.fee()),
          executionId, (buy ? "Achat de " : "Vente de ") + NumberText.toText(fill.quantity()) + " " + fill.symbol()
              + " à " + NumberText.toFixed(dt(fill.price()), 3).replace('.', ',') + switch (ctx.row.baseCurrency()) {
                case "EUR" -> " €";
                case "USD" -> " $";
                default -> " DT";
              },
          at);
      if (fill.taxRefund() > 0) {
        // its own entry, not tied to the execution (one trade entry per execution)
        repo.insertCashEntry(portfolioId, nextCash++, "TAX_REFUND", (long) fill.taxRefund(), null,
            "Taxe sur les transactions financières remboursée : " + fill.symbol()
                + " acheté et revendu dans la séance (solde net du jour, BOI-TCA-FIN-10-30)", at);
      }
      lastAt = at;
    }
    while (paid < payments.size()) insertDividend(portfolioId, nextCash++, payments.get(paid++));
    while (settled < optionEvents.size()) writeOptionEvent(ctx, nextCash++, optionEvents.get(settled++));

    Set<String> traded = new LinkedHashSet<>();
    for (Fill fill : fills) traded.add(fill.symbol());
    for (String symbol : traded) {
      UUID instrumentId = instrument(ctx, symbol).id();
      Holding position = book.ledger().positions().get(symbol);
      if (position == null || position.quantity() == 0) {
        repo.deletePosition(portfolioId, instrumentId);
      } else {
        repo.upsertPosition(portfolioId, instrumentId, (int) position.quantity(), (long) position.costBasis(),
            lastAt != null ? lastAt : ctx.now);
      }
    }

    Ledger ledger = book.ledger();
    ctx.row = repo.updateAfterTrading(portfolioId, (long) ledger.cash(), (long) ledger.realizedPnl(),
        (long) ledger.feesPaid(), (long) ledger.spreadCostPaid(), ctx.now, bump);

    if (lastAt != null) {
      double positionsValue = 0;
      for (Holding p : ledger.positions().values()) {
        MarketQuote q = quoteAt(ctx, p.symbol(), lastAt);
        if (q != null) positionsValue += Money.notional(q.mid(), p.quantity());
      }
      positionsValue += derivativesValue(ctx, lastAt);
      repo.insertSnapshot(new NewSnapshot(portfolioId, "POST_TRADE", (long) (ledger.cash() + positionsValue),
          (long) ledger.cash(), (long) positionsValue, ctx.row.netContributions(), 0, lastAt));
    }
  }

  private Map<String, Object> summary(Ctx ctx) {
    record Line(Holding p, InstrumentRow instrument, MarketQuote quote, double value) {}
    double cash = ctx.book.ledger().cash();
    double free = Engine.availableCash(ctx.book, termsOf(ctx));
    List<Line> lines = new ArrayList<>();
    for (Holding p : ctx.book.ledger().positions().values()) {
      if (!(p.quantity() > 0)) continue;
      MarketQuote quote = quote(ctx, p.symbol());
      lines.add(new Line(p, instrument(ctx, p.symbol()), quote, Money.notional(quote.mid(), p.quantity())));
    }
    double positionsValue = 0;
    for (Line l : lines) positionsValue += l.value();
    double optionsValue = ctx.optionBook.open().isEmpty() ? 0 : optionsValue(ctx, ctx.now);
    double turbosValue = ctx.turboBook.open().isEmpty() ? 0 : turbosValue(ctx, ctx.now);
    double equity = cash + positionsValue + optionsValue + turbosValue;
    double costBasis = 0;
    for (Line l : lines) costBasis += l.p().costBasis();
    double contributions = ctx.row.netContributions();
    long openOrders = ctx.book.orders().stream().filter(o -> Engine.isWorking(o.status)).count();
    List<Line> sorted = new ArrayList<>(lines);
    sorted.sort((a, b) -> {
      double d = b.value() - a.value();
      return d > 0 ? 1 : d < 0 ? -1 : 0;
    });
    final double totalEquity = equity;
    List<Object> positions = sorted.stream().map(l -> {
      Holding p = l.p();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("symbol", p.symbol());
      m.put("name", l.instrument().name());
      m.put("assetClass", l.instrument().assetClass());
      m.put("sector", l.instrument().sector());
      m.put("quantity", p.quantity());
      m.put("averageCost", dt(Money.divRound(p.costBasis(), p.quantity())));
      m.put("costBasis", dt(p.costBasis()));
      m.put("price", dt(l.quote().mid()));
      m.put("bid", dt(l.quote().bid()));
      m.put("ask", dt(l.quote().ask()));
      m.put("marketValue", dt(l.value()));
      m.put("unrealizedPnl", dt(l.value() - p.costBasis()));
      m.put("unrealizedPct", p.costBasis() > 0 ? (l.value() - p.costBasis()) / p.costBasis() : null);
      m.put("weight", totalEquity > 0 ? l.value() / totalEquity : null);
      m.put("quoteAsOf", Db.iso(l.quote().asOf()));
      return (Object) m;
    }).toList();

    PortfolioRow row = ctx.row;
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", row.id().toString());
    m.put("name", row.name());
    m.put("baseCurrency", row.baseCurrency());
    m.put("accountType", row.accountType());
    m.put("market", Accounts.marketOf(row.baseCurrency()));
    m.put("status", row.status());
    m.put("version", row.version());
    m.put("createdAt", Db.iso(row.createdAt()));
    m.put("asOf", Db.iso(ctx.now));
    m.put("valuationConvention", Messages.get("portfolio.valuation_convention"));
    m.put("initialCapital", dt(row.initialCapital()));
    m.put("netContributions", dt(contributions));
    m.put("cash", dt(cash));
    m.put("reservedCash", dt(cash - free));
    m.put("availableCash", dt(free));
    m.put("positionsValue", dt(positionsValue));
    if (!ctx.optionBook.open().isEmpty()) {
      m.put("optionsValue", dt(optionsValue));
      m.put("optionCollateral", dt(ctx.optionBook.collateral()));
      m.put("lockedShares", ctx.optionBook.lockedShares());
      m.put("optionPositions", ctx.optionBook.open().size());
    }
    if (!ctx.turboBook.open().isEmpty()) {
      m.put("turbosValue", dt(turbosValue));
      m.put("turboPositions", ctx.turboBook.open().size());
    }
    m.put("equity", dt(equity));
    m.put("profit", dt(equity - contributions));
    m.put("realizedPnl", dt(ctx.book.ledger().realizedPnl()));
    m.put("unrealizedPnl", dt(positionsValue - costBasis));
    m.put("feesPaid", dt(ctx.book.ledger().feesPaid()));
    m.put("spreadCost", dt(ctx.book.ledger().spreadCostPaid()));
    m.put("maxPositionWeightPct", row.maxPositionWeightPct());
    Accounts.TaxEstimate tax = Accounts.tax(row, equity, ctx.book.ledger().realizedPnl(), ctx.now,
        feed.paris().sessionsPerYear());
    if (tax != null) {
      Map<String, Object> t = new LinkedHashMap<>();
      t.put("account", tax.account());
      t.put("ratePct", Math.round(tax.rate() * 1000) / 10.0);
      t.put("base", dt(tax.base()));
      t.put("tax", dt(tax.tax()));
      if ("PEA".equals(tax.account())) {
        t.put("sessionsHeld", tax.sessionsHeld());
        t.put("sessionsForExemption", tax.sessionsForExemption());
        t.put("label", tax.sessionsHeld() < tax.sessionsForExemption()
            ? "Impôt si le plan était clos aujourd'hui (avant 5 ans) : 12,8 % + 18,6 % de prélèvements sociaux sur le gain"
            : "Impôt si le plan était clos aujourd'hui (après 5 ans) : 18,6 % de prélèvements sociaux sur le gain");
      } else {
        t.put("label", "Prélèvement forfaitaire unique sur les plus-values réalisées : 12,8 % + 18,6 %");
      }
      m.put("frenchTax", t);
    }
    m.put("openOrders", openOrders);
    m.put("positions", positions);
    return m;
  }

  private List<EquityPoint> dailyEquity(Ctx ctx, List<CashEntryRow> cashEntries, List<ExecutionRow> executions) {
    List<ExecutionInput> fills = new ArrayList<>(executions.stream()
        .map(e -> new ExecutionInput(e.symbol(), e.side(), e.quantity(), e.executedAt())).toList());
    // option contracts count in shares of SPY (100 per contract), valued at the model price of each close
    Map<String, OptionMarket.Contract> contracts = new HashMap<>();
    if ("USD".equalsIgnoreCase(ctx.row.baseCurrency())) {
      for (OptionsRepository.TradeRow t : optionsRepo.trades(ctx.row.id())) {
        contracts.put(t.contract().code(), t.contract());
        fills.add(new ExecutionInput(t.contract().code(), t.quantity() > 0 ? "BUY" : "SELL",
            Math.abs(t.quantity()) * OptionMarket.MULTIPLIER, t.executedAt()));
      }
    }
    // turbos count one by one, valued at the issuer's bid of each close (0 once knocked out)
    Map<String, com.pif.api.turbos.TurboMarket.Product> products = new HashMap<>();
    if ("EUR".equalsIgnoreCase(ctx.row.baseCurrency())) {
      for (com.pif.api.turbos.TurbosRepository.TradeRow t : turbosRepo.trades(ctx.row.id())) {
        products.put(t.product().code(), t.product());
        fills.add(new ExecutionInput(t.product().code(), t.quantity() > 0 ? "BUY" : "SELL",
            Math.abs(t.quantity()), t.executedAt()));
      }
    }
    return Analytics.reconstructDailyEquity(ctx.row.createdAt(), ctx.now, ctx.row.initialCapital(),
        cashEntries.stream().map(e -> new CashEntryInput(e.type(), e.amount(), e.balanceAfter(), e.occurredAt()))
            .toList(),
        fills,
        (symbol, at) -> {
          OptionMarket.Contract c = contracts.get(symbol);
          if (c != null) return options.quote(c, at).map(OptionMarket.OptionQuote::mid).orElse(0.0);
          com.pif.api.turbos.TurboMarket.Product t = products.get(symbol);
          if (t != null) return turbos.quote(t, at).map(com.pif.api.turbos.TurboMarket.TurboQuote::bid).orElse(0.0);
          MarketQuote q = quoteAt(ctx, symbol, at);
          return q == null ? 0.0 : q.mid();
        });
  }

  private static OrderRequest toRequest(TradingDtos.OrderTerms dto) {
    if (!"LIMIT".equals(dto.type()) && dto.limitPrice() != null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", Messages.get("portfolio.limit_price_only"));
    }
    if (!"STOP".equals(dto.type()) && !"TAKE_PROFIT".equals(dto.type()) && dto.stopPrice() != null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", Messages.get("portfolio.stop_price_only"));
    }
    boolean triggerOrder = "STOP".equals(dto.type()) || "TAKE_PROFIT".equals(dto.type());
    return new OrderRequest(dto.symbol(), OrderSide.valueOf(dto.side()), OrderType.valueOf(dto.type()),
        dto.quantity(),
        "LIMIT".equals(dto.type()) && dto.limitPrice() != null ? Money.toAmount(dto.limitPrice()) : null,
        triggerOrder && dto.stopPrice() != null ? Money.toAmount(dto.stopPrice()) : null);
  }

  /** sha256 of the compact JSON array [symbol, side, type, quantity, limitPrice, stopPrice]. */
  static String requestHash(OrderRequest r) {
    String json = "[\"" + r.symbol() + "\",\"" + r.side().name() + "\",\"" + r.type().name() + "\","
        + NumberText.toText(r.quantity()) + "," + jsonNumber(r.limitPrice()) + "," + jsonNumber(r.stopPrice())
        + "]";
    try {
      return HexFormat.of().formatHex(
          MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String jsonNumber(Double value) {
    return value == null ? "null" : NumberText.toText(value);
  }

  private NewOrder orderData(Ctx ctx, WorkingOrder order, OrderMeta meta, int sequence, String rejectionCode) {
    return new NewOrder(UUID.fromString(order.id), ctx.row.id(), sequence, meta.instrumentId(), meta.clientOrderId(),
        meta.requestHash(), order.side.name(), order.type.name(), (int) order.quantity, toLong(order.limitPrice),
        toLong(order.stopPrice), order.triggered, order.status, (int) order.filledQuantity,
        toLong(Engine.averagePrice(order)), rejectionCode, order.statusReason, (long) meta.quote().mid(),
        (long) meta.quote().bid(), (long) meta.quote().ask(), meta.quote().asOf(),
        provenanceOf(instrument(ctx, order.symbol)).providerId(), order.expiresAt, order.submittedAt, order.closedAt);
  }

  private void insertDividend(UUID portfolioId, int sequence, DividendPayment p) {
    if (p.coupon()) {
      repo.insertCashEntry(portfolioId, sequence, "DIVIDEND", (long) p.amount(), null,
          "Coupon " + p.symbol() + " : " + NumberText.toText(p.quantity()) + " x "
              + NumberText.toFixed(dt(p.perShare()), 3) + " DT = " + NumberText.toFixed(dt(p.gross()), 3)
              + " DT brut, retenue à la source " + Math.round(TradingRules.COUPON_WITHHOLDING_RATE * 100) + " % : "
              + NumberText.toFixed(dt(p.withholding()), 3) + " DT (échéance du "
              + p.session().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ")", p.at());
      return;
    }
    repo.insertCashEntry(portfolioId, sequence, "DIVIDEND", (long) p.amount(), null,
        "Dividende " + p.symbol() + " : " + NumberText.toText(p.quantity()) + " x "
            + NumberText.toFixed(dt(p.perShare()), 3) + " DT = " + NumberText.toFixed(dt(p.gross()), 3)
            + " DT brut, retenue à la source " + Math.round(TradingRules.DIVIDEND_WITHHOLDING_RATE * 100) + " % : "
            + NumberText.toFixed(dt(p.withholding()), 3) + " DT (détachement du "
            + p.session().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ")", p.at());
  }

  private static Long toLong(Double value) {
    return value == null ? null : (long) (double) value;
  }

  private double depthUsed(Ctx ctx, UUID instrumentId, OrderSide side, MarketQuote quote) {
    return repo.depthUsed(ctx.row.id(), instrumentId, side.name(), quote.asOf(), quote.asOf().plus(QUOTE_PERIOD));
  }

  private InstrumentRow instrument(Ctx ctx, String symbol) {
    InstrumentRow instrument = ctx.bySymbol.get(symbol);
    if (instrument == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", Messages.get("portfolio.instrument_not_found"));
    }
    return instrument;
  }

  private MarketQuote quote(Ctx ctx, String symbol) {
    MarketQuote quote = ctx.quotes.get(symbol);
    if (quote == null) {
      InstrumentRow instrument = instrument(ctx, symbol);
      MarketQuote q = null;
      if (liveQuoted(instrument)) {
        q = live.quote(instrument.providerSymbol()).orElseThrow(() -> new ApiException(
            HttpStatus.SERVICE_UNAVAILABLE, "LIVE_UNAVAILABLE",
            "Cours réel indisponible pour " + symbol + " (flux américain injoignable)."));
      } else if (onGameClock(instrument)) {
        q = feed.quote(instrument.providerSymbol(), ctx.now, footprints(ctx, symbol));
      } else if (!instrument.fictional() && warehouse != null && warehouse.tablesPresent()) {
        // A room replaying a real date, or a series that is not replayed (bonds, rights): the stored session close,
        // quoted with the share's measured spread on the tick grid.
        java.time.LocalDate roomAsOf = com.pif.api.rooms.RoomQuoteContext.asOf();
        var resolved = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
        String src = resolved.orElse(instrument.providerSymbol());
        var bar = roomAsOf != null
            ? warehouse.barOnOrBefore(src, roomAsOf)
            : warehouse.latestBar(src);
        if (bar.isPresent()) {
          var b = bar.get();
          q = feed.replay().quoteAround(src, b.sessionDate().atTime(15, 0).toInstant(java.time.ZoneOffset.UTC),
              b.close(), b.sessionDate());
        }
      }
      if (q == null && feed.bond(instrument.providerSymbol())) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_PRICE", "Ce BTA n'est pas coté à la séance "
            + "rejouée : pas encore émis, échu, ou sans courbe officielle ce jour-là.");
      }
      if (q == null) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "NO_PRICE", Messages.get("portfolio.no_price"));
      }
      quote = q.withSymbol(symbol);
      ctx.quotes.put(symbol, quote);
    }
    return quote;
  }

  /**
   * True when the instrument's price moves on the game clock: fictional instruments always, BVMT shares on the
   * desk and in rooms replaying BVMT sessions (at the room's instant). In an older room dated without a room clock,
   * real shares take that date's close instead.
   */
  private boolean onGameClock(InstrumentRow instrument) {
    if (!feed.supports(instrument.providerSymbol())) return false;
    return instrument.fictional() || com.pif.api.rooms.RoomQuoteContext.asOf() == null
        || com.pif.api.rooms.RoomQuoteContext.now() != null;
  }

  /** The quote at a past instant (equity curves, post-trade snapshots), on the same source as {@link #quote}. */
  private MarketQuote quoteAt(Ctx ctx, String symbol, Instant at) {
    InstrumentRow instrument = instrument(ctx, symbol);
    if (!liveQuoted(instrument) && onGameClock(instrument)) {
      return feed.quote(instrument.providerSymbol(), at, footprints(ctx, symbol));
    }
    try {
      return quote(ctx, symbol);
    } catch (ApiException e) {
      return null;
    }
  }

  private List<BvmtReplay.Footprint> footprints(Ctx ctx, String symbol) {
    if (ctx.footprints == null) {
      ctx.footprints = new HashMap<>();
      for (TradingRepository.FootprintRow f : repo.footprints(ctx.row.id())) {
        ctx.footprints.computeIfAbsent(f.symbol(), k -> new ArrayList<>())
            .add(new BvmtReplay.Footprint(f.executedAt(), f.impact(), f.reservedUntil()));
      }
    }
    List<BvmtReplay.Footprint> own = ctx.footprints.getOrDefault(symbol, List.of());
    // In a room, its shocks displace every portfolio's view of the share.
    InstrumentRow instrument = ctx.bySymbol.get(symbol);
    List<BvmtReplay.Footprint> room = instrument == null ? List.of()
        : com.pif.api.rooms.RoomQuoteContext.shocks(instrument.providerSymbol());
    if (room.isEmpty()) return own;
    List<BvmtReplay.Footprint> all = new ArrayList<>(room);
    all.addAll(own);
    return all;
  }

  private Provenance provenanceOf(InstrumentRow instrument) {
    if (feed.supports(instrument.providerSymbol())) return feed.provenance(instrument.providerSymbol());
    return instrument.fictional() ? provider.provenance() : Provenance.WAREHOUSE_HISTORICAL;
  }

  /**
   * Desk and order-book tradability. Indices and consultation-only series (e.g. the USD archive, while portfolios
   * are TND without FX conversion) carry metadata {@code tradable: false}.
   */
  public static boolean isTradable(InstrumentRow instrument) {
    if (instrument.fictional()) return true;
    String json = instrument.metadataJson();
    // jsonb::text renders "tradable": false (with a space): match either form.
    if (json != null && NOT_TRADABLE.matcher(json).find()) return false;
    return !"Indice".equalsIgnoreCase(instrument.sector());
  }

  /** Options trade on New York, turbos on Paris: closed with their market, with the operator's reason. */
  private void assertMarketOpen(String market, Instant at) {
    sessions.closure(market, at).ifPresent(c -> {
      throw new ApiException(HttpStatus.CONFLICT, Engine.MARKET_CLOSED, Messages.format(
          "trading.market_closed", Accounts.marketLabel(market), c.reason()));
    });
  }

  private void assertTradable(InstrumentRow instrument) {
    switch (catalog.role(instrument)) {
      case DUPLICATE -> throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
          "Cette action se négocie sous le symbole " + catalog.preferredSymbol(instrument) + ".");
      case ARCHIVE -> throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
          "Série tunisienne archivée (pas de séance rejouée) : consultable, non négociable.");
      case LISTED -> { }
    }
    // The personal desk trades the real BVMT replay; the teaching instruments belong to missions and rooms.
    if (instrument.fictional() && !com.pif.api.rooms.RoomQuoteContext.inRoom()) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
          "Instrument fictif : réservé aux missions et aux salles de jeu, pas au bureau de trading.");
    }
    if (!isTradable(instrument)) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
          "Cet instrument est consultable (historique) mais non négociable en paper trading.");
    }
  }

  /**
   * A BTA is bought from a primary dealer quoting the official curve: market orders only, on the personal desk (the
   * rooms replay shares; a bond's coupons and repayment follow the real calendar of the desk's replay).
   */
  private void assertBondOrder(InstrumentRow instrument, OrderRequest request) {
    if (!feed.bond(instrument.providerSymbol())) return;
    if (com.pif.api.rooms.RoomQuoteContext.inRoom()) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
          "Les BTA se négocient au bureau de trading, pas dans les salles de jeu.");
    }
    if (request.type() != OrderType.MARKET) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "BOND_MARKET_ORDERS_ONLY",
          "Sur les BTA, ordres au marché seulement : le spécialiste en valeurs du Trésor achète au cours de la courbe "
              + "moins la demi-fourchette et vend au cours plus la demi-fourchette.");
    }
  }

  /** A dinar account trades the BVMT, a euro account Euronext Paris; a PEA holds EU/EEA shares only. */
  private void assertAccountHolds(Ctx ctx, InstrumentRow instrument) {
    String refusal = Accounts.refusal(ctx.row, instrument);
    if (refusal != null) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_IN_ACCOUNT", refusal);
    }
  }

  /**
   * Commission of the asset class; on a Paris purchase the transaction tax, on a New York sale the SEC fee, at the
   * rates in force at the replayed session.
   */
  private Function<String, InstrumentTerms> termsOf(Ctx ctx) {
    return termsAt(ctx, ctx.now);
  }

  /**
   * Terms in force at {@code at}: a replayed market the operator has closed at that instant gives the status
   * {@code MARKET_CLOSED}, so a new order is refused and a resting order waits for the reopening. The « Direct » room
   * trades New York's real prices and is never closed by this platform.
   */
  private Function<String, InstrumentTerms> termsAt(Ctx ctx, Instant at) {
    return symbol -> {
      InstrumentRow i = instrument(ctx, symbol);
      FeeSchedule f = TradingRules.FEE_SCHEDULES.get(i.assetClass());
      String market = Accounts.marketOf(i);
      if (!market.equals("TN")) {
        // the session the order trades in: the replayed one, or in a « Direct » room today's in New York
        java.time.LocalDate session = liveQuoted(i)
            ? ctx.now.atZone(java.time.ZoneId.of("America/New_York")).toLocalDate()
            : feed.session(i.providerSymbol(), ctx.now).map(s -> s.date()).orElse(null);
        f = new FeeSchedule(f.feeBps(), f.minFee(), Accounts.buyTaxBps(i, session), Accounts.sellTaxBps(i, session));
      }
      String status = "ACTIVE".equals(i.status()) && !liveQuoted(i) && sessions.isClosed(market, at)
          ? Engine.MARKET_CLOSED : i.status();
      return new InstrumentTerms(symbol, i.assetClass(), i.sector(), status, i.lotSize(), f);
    };
  }
}
