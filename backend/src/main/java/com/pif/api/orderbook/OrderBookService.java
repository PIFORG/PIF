package com.pif.api.orderbook;

import com.pif.api.data.Db;
import com.pif.api.finance.Holding;
import com.pif.api.finance.Ledger;
import com.pif.api.finance.Money;
import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.orderbook.MatchingEngine.BookOrder;
import com.pif.api.orderbook.MatchingEngine.Result;
import com.pif.api.orderbook.MatchingEngine.Trade;
import com.pif.api.orderbook.OrderBookRepository.Level;
import com.pif.api.orderbook.OrderBookRepository.TradeLine;
import com.pif.api.rooms.RoomEventHub;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRepository.PortfolioRow;
import com.pif.api.trading.TradingRules;
import com.pif.api.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Peer-to-peer order book (CLOB, BVMT priority: price, origin, time), next to the quote-driven desk.
 *
 * <p>Concurrency: each submission or cancellation runs in ONE database transaction that first takes a
 * transaction-scoped advisory lock on the symbol ({@code pg_advisory_xact_lock}). All matching on a symbol is thus
 * serialised: two players can never consume the same resting quantity. The resting orders are additionally read
 * {@code FOR UPDATE}, and every settled portfolio is row-locked ({@code trading_portfolios ... FOR UPDATE}, the same
 * lock the quote-driven engine takes), so cash and positions cannot change underneath a match. Orders, trades,
 * cash entries, positions and balances are written in that same transaction: a failure rolls everything back.
 * Two symbols settling the same two portfolios in opposite order may deadlock; PostgreSQL aborts one transaction
 * and it is retried (up to 3 attempts).
 */
@Service
public class OrderBookService {

  private static final int MAX_ATTEMPTS = 3;
  private static final int TRADES_LIMIT = 50;

  private final OrderBookRepository repo;
  private final TradingRepository trading;
  private final RoomEventHub hub;
  private final com.pif.api.trading.InstrumentCatalog catalog;
  private final TransactionTemplate tx;
  private final Clock clock;
  /** Closures of a whole market by the operator: the player book closes with it. */
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.market.MarketSessionControl sessions;
  private final com.pif.api.trading.PortfoliosService desk;

  public OrderBookService(OrderBookRepository repo, TradingRepository trading, RoomEventHub hub,
      PlatformTransactionManager txManager, Clock clock, com.pif.api.trading.InstrumentCatalog catalog,
      com.pif.api.trading.PortfoliosService desk) {
    this.desk = desk;
    this.repo = repo;
    this.catalog = catalog;
    this.trading = trading;
    this.hub = hub;
    this.tx = new TransactionTemplate(txManager);
    this.clock = clock;
  }

  /** SSE channel of a symbol on the shared event hub. */
  static UUID channel(String symbol) {
    return UUID.nameUUIDFromBytes(("order-book:" + symbol).getBytes(StandardCharsets.UTF_8));
  }

  // ------------------------------------------------------------------ commands

  public Map<String, Object> submit(AuthUser user, String rawSymbol, Map<String, Object> body) {
    String symbol = symbol(rawSymbol);
    NewOrder req = parse(body);
    Map<String, Object> out = inTransaction(() -> {
      repo.lockSymbol(symbol);
      if (!trading.lockPortfolio(req.portfolioId(), user.id())) {
        throw new ApiException(HttpStatus.NOT_FOUND, "PORTFOLIO_NOT_FOUND", "Portefeuille introuvable.");
      }
      InstrumentRow instrument = instrument(symbol);
      if (!catalog.tradable(instrument)) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INSTRUMENT_NOT_TRADABLE",
            "Cet instrument est consultable (historique) mais non négociable.");
      }
      Instant now = now();
      Settlement accounts = new Settlement(symbol, instrument.id(), req.portfolioId());
      BookOrder incoming = new BookOrder(Db.newId(), symbol, user.id(), req.portfolioId(), req.side(), req.type(),
          req.limitPrice(), req.quantity(), 0, MatchingEngine.OPEN, now);
      OrderSide other = req.side() == OrderSide.BUY ? OrderSide.SELL : OrderSide.BUY;
      List<BookOrder> opposite = repo.restingForUpdate(symbol, other);
      Map<String, FeeSchedule> feeCache = new HashMap<>();
      feeCache.put(symbol, fees(instrument));
      try {
        // what the desk already holds back on this portfolio is not available here (one reservation rule)
        OrderBookRules.validate(incoming, withoutDeskReservations(accounts.ledger(req.portfolioId()),
                desk.deskReservation(user, req.portfolioId()), symbol),
            repo.restingOfPortfolio(req.portfolioId()), opposite,
            s -> feeCache.computeIfAbsent(s, k -> fees(instrument(k))));
        Result result = MatchingEngine.submit(symbol, incoming, opposite, accounts, feeCache.get(symbol));
        repo.insertOrder(incoming);
        for (BookOrder r : result.touchedResting()) repo.updateOrder(r, now);
        for (Trade t : result.trades()) repo.insertTrade(Db.newId(), symbol, t, now);
        accounts.persist(result.trades(), now);
        return submitView(result);
      } catch (OrderBookException e) {
        throw toApi(e);
      }
    });
    publish(symbol);
    return out;
  }

  public Map<String, Object> cancel(AuthUser user, String rawSymbol, UUID orderId) {
    String symbol = symbol(rawSymbol);
    Map<String, Object> out = inTransaction(() -> {
      repo.lockSymbol(symbol);
      BookOrder o = repo.ownOrderForUpdate(orderId, user.id())
          .filter(x -> x.symbol.equals(symbol))
          .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Ordre introuvable."));
      if (!o.resting()) {
        throw new ApiException(HttpStatus.CONFLICT, "NOT_CANCELLABLE", "Cet ordre n'est plus dans le carnet.");
      }
      o.status = MatchingEngine.CANCELLED;
      o.reason = "Reliquat annulé par l'utilisateur.";
      repo.updateOrder(o, now());
      return Map.of("order", orderView(o));
    });
    publish(symbol);
    return out;
  }

  // ------------------------------------------------------------------ queries

  public Map<String, Object> book(AuthUser user, String rawSymbol) {
    String symbol = symbol(rawSymbol);
    instrument(symbol);
    Map<String, Object> m = publicBook(symbol);
    m.put("myOrders", repo.ownOrders(user.id(), symbol, 50).stream().map(OrderBookService::orderView).toList());
    m.put("trades", tradeViews(repo.trades(symbol, user.id(), TRADES_LIMIT)));
    return m;
  }

  public Map<String, Object> trades(AuthUser user, String rawSymbol, Integer limit) {
    String symbol = symbol(rawSymbol);
    instrument(symbol);
    int n = limit == null ? TRADES_LIMIT : Math.max(1, Math.min(200, limit));
    return Map.of("symbol", symbol, "trades", tradeViews(repo.trades(symbol, user.id(), n)));
  }

  public SseEmitter subscribe(AuthUser user, String rawSymbol) {
    String symbol = symbol(rawSymbol);
    instrument(symbol);
    return hub.subscribe(channel(symbol));
  }

  // ------------------------------------------------------------------ internals

  private record NewOrder(UUID portfolioId, OrderSide side, OrderType type, long quantity, Long limitPrice) {}

  static NewOrder parse(Map<String, Object> body) {
    List<String> errors = new ArrayList<>();
    UUID portfolioId = null;
    try {
      portfolioId = UUID.fromString(String.valueOf(body.get("portfolioId")));
    } catch (IllegalArgumentException e) {
      errors.add("portfolioId doit être un identifiant de portefeuille.");
    }
    OrderSide side = null;
    try {
      side = OrderSide.valueOf(String.valueOf(body.get("side")).toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      errors.add("side doit valoir BUY ou SELL.");
    }
    OrderType type = null;
    String rawType = String.valueOf(body.getOrDefault("type", "LIMIT")).toUpperCase(Locale.ROOT);
    if (rawType.equals("MARKET") || rawType.equals("LIMIT")) type = OrderType.valueOf(rawType);
    else errors.add("type doit valoir MARKET ou LIMIT.");
    long quantity = 0;
    if (body.get("quantity") instanceof Number q && q.doubleValue() == Math.rint(q.doubleValue())
        && q.doubleValue() >= 1 && q.doubleValue() <= OrderBookRules.MAX_QUANTITY) {
      quantity = q.longValue();
    } else {
      errors.add("quantity doit être un entier entre 1 et " + OrderBookRules.MAX_QUANTITY + ".");
    }
    Long limit = null;
    Object rawLimit = body.get("limitPrice");
    if (type == OrderType.LIMIT) {
      if (rawLimit instanceof Number p && p.doubleValue() > 0 && Double.isFinite(p.doubleValue())) {
        double millimes = p.doubleValue() * 1000;
        if (Math.abs(millimes - Math.rint(millimes)) > 1e-6) {
          errors.add("limitPrice : au plus 3 décimales (millimes).");
        } else {
          limit = Math.round(millimes);
        }
      } else {
        errors.add("limitPrice (en DT) est obligatoire pour un ordre LIMIT.");
      }
    } else if (type == OrderType.MARKET && rawLimit != null) {
      errors.add("Un ordre MARKET ne prend pas de limitPrice.");
    }
    if (!errors.isEmpty()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Échec de la validation", errors);
    }
    return new NewOrder(portfolioId, side, type, quantity, limit);
  }

  private static String symbol(String raw) {
    String s = raw == null ? "" : raw.strip().toUpperCase(Locale.ROOT);
    if (s.isEmpty() || s.length() > 40) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Symbole invalide.");
    }
    return s;
  }

  private InstrumentRow instrument(String symbol) {
    if (!repo.tablesPresent()) {
      throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ORDER_BOOK_UNAVAILABLE",
          "Le carnet d'ordres n'est pas encore migré sur cette base.");
    }
    InstrumentRow i = trading.instrumentBySymbol(symbol)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", "Instrument inconnu."));
    if (!"ACTIVE".equals(i.status())) {
      throw new ApiException(HttpStatus.CONFLICT, "INSTRUMENT_HALTED", "Cet instrument est suspendu.");
    }
    if (sessions != null) {
      String market = com.pif.api.trading.Accounts.marketOf(i);
      sessions.closure(market, clock.instant()).ifPresent(c -> {
        throw new ApiException(HttpStatus.CONFLICT, "MARKET_CLOSED", com.pif.api.web.Messages.format(
            "trading.market_closed", com.pif.api.trading.Accounts.marketLabel(market), c.reason()));
      });
    }
    return i;
  }

  /**
   * The ledger the player book checks an order against: cash and shares minus what the desk holds back (working
   * orders, option collateral, shares covering sold calls). Only for the check: settlement uses the real ledger.
   */
  static com.pif.api.finance.Ledger withoutDeskReservations(com.pif.api.finance.Ledger real,
      com.pif.api.trading.PortfoliosService.DeskReservation desk, String symbol) {
    Map<String, com.pif.api.finance.Holding> positions = new LinkedHashMap<>(real.positions());
    com.pif.api.finance.Holding h = positions.get(symbol);
    double held = desk.shares().getOrDefault(symbol, 0.0);
    if (h != null && held > 0) {
      positions.put(symbol, new com.pif.api.finance.Holding(symbol, Math.max(0, h.quantity() - held), h.costBasis()));
    }
    return new com.pif.api.finance.Ledger(real.cash() - desk.cash(), positions, real.realizedPnl(), real.feesPaid(),
        real.spreadCostPaid());
  }

  private static FeeSchedule fees(InstrumentRow i) {
    return OrderBookRules.fees(i.assetClass());
  }

  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  private <T> T inTransaction(Supplier<T> work) {
    for (int attempt = 1; ; attempt++) {
      try {
        return tx.execute(status -> work.get());
      } catch (PessimisticLockingFailureException e) {
        if (attempt >= MAX_ATTEMPTS) {
          throw new ApiException(HttpStatus.CONFLICT, "ORDER_BOOK_BUSY",
              "Le carnet est très sollicité : réessayez dans un instant.");
        }
      }
    }
  }

  private static ApiException toApi(OrderBookException e) {
    HttpStatus status = switch (e.code()) {
      case VALIDATION_ERROR -> HttpStatus.BAD_REQUEST;
      case NOT_FOUND -> HttpStatus.NOT_FOUND;
      case SELF_TRADE, NOT_CANCELLABLE -> HttpStatus.CONFLICT;
      case INSUFFICIENT_CASH, INSUFFICIENT_POSITION, NO_LIQUIDITY -> HttpStatus.UNPROCESSABLE_CONTENT;
    };
    return new ApiException(status, e.code().name(), e.getMessage());
  }

  private void publish(String symbol) {
    try {
      Map<String, Object> m = publicBook(symbol);
      m.put("trades", tradeViews(repo.trades(symbol, new UUID(0, 0), 20)));
      hub.publish(channel(symbol), "BOOK_UPDATE", m);
    } catch (RuntimeException ignored) {
      // Live push is best effort: clients also refresh on their own.
    }
  }

  /** Aggregated levels, no participant identity. */
  private Map<String, Object> publicBook(String symbol) {
    List<Map<String, Object>> bids = new ArrayList<>();
    List<Map<String, Object>> asks = new ArrayList<>();
    long bidDepth = 0;
    long askDepth = 0;
    for (Level l : repo.levels(symbol)) {
      boolean bid = "BUY".equals(l.side());
      long depth = (bid ? (bidDepth += l.quantity()) : (askDepth += l.quantity()));
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("price", dt(l.price()));
      row.put("quantity", l.quantity());
      row.put("orders", l.orders());
      row.put("depth", depth);
      (bid ? bids : asks).add(row);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", symbol);
    m.put("mechanism", "CLOB_PRICE_ORIGIN_TIME");
    m.put("bids", bids);
    m.put("asks", asks);
    Object bestBid = bids.isEmpty() ? null : bids.get(0).get("price");
    Object bestAsk = asks.isEmpty() ? null : asks.get(0).get("price");
    m.put("bestBid", bestBid);
    m.put("bestAsk", bestAsk);
    m.put("spread", bestBid instanceof Double b && bestAsk instanceof Double a ? round3(a - b) : null);
    m.put("asOf", Db.iso(now()));
    return m;
  }

  private static Map<String, Object> submitView(Result r) {
    BookOrder o = r.incoming();
    long executed = o.filled;
    long resting = o.resting() ? o.remaining() : 0;
    long cancelled = o.resting() ? 0 : o.remaining();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("order", orderView(o));
    m.put("executedQuantity", executed);
    m.put("restingQuantity", resting);
    m.put("cancelledQuantity", cancelled);
    m.put("trades", r.trades().stream().map(t -> {
      Map<String, Object> tv = new LinkedHashMap<>();
      tv.put("price", dt(t.price()));
      tv.put("quantity", t.quantity());
      tv.put("fee", dt(o.side == OrderSide.BUY ? t.buyFee() : t.sellFee()));
      return (Object) tv;
    }).toList());
    StringBuilder msg = new StringBuilder();
    msg.append(executed).append(" exécuté(s)");
    if (resting > 0) msg.append(", ").append(resting).append(" en attente dans le carnet");
    if (cancelled > 0) msg.append(", ").append(cancelled).append(" annulé(s)");
    m.put("message", msg.append('.').toString());
    return m;
  }

  static Map<String, Object> orderView(BookOrder o) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", o.id.toString());
    m.put("symbol", o.symbol);
    m.put("side", o.side.name());
    m.put("type", o.type.name());
    m.put("limitPrice", o.limitPrice == null ? null : dt(o.limitPrice));
    m.put("quantity", o.quantity);
    m.put("filledQuantity", o.filled);
    m.put("remainingQuantity", o.resting() ? o.remaining() : 0);
    m.put("status", o.status);
    m.put("reason", o.reason);
    m.put("createdAt", Db.iso(o.createdAt));
    return m;
  }

  private static List<Map<String, Object>> tradeViews(List<TradeLine> lines) {
    List<Map<String, Object>> out = new ArrayList<>(lines.size());
    for (TradeLine t : lines) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", t.id().toString());
      m.put("price", dt(t.price()));
      m.put("quantity", t.quantity());
      m.put("executedAt", Db.iso(t.executedAt()));
      m.put("mine", t.mine());
      out.add(m);
    }
    return out;
  }

  private static double dt(long millimes) {
    return Money.fromAmount(millimes);
  }

  private static double round3(double v) {
    return Math.round(v * 1000) / 1000.0;
  }

  /**
   * Ledgers of every portfolio touched by one match, row-locked and loaded on first use, then persisted: balances,
   * the traded position and one cash entry per fill, in the caller's transaction.
   */
  private final class Settlement implements MatchingEngine.Accounts {
    private final String symbol;
    private final UUID instrumentId;
    private final UUID ownPortfolio;
    private final Map<UUID, Ledger> ledgers = new LinkedHashMap<>();
    private final Map<UUID, PortfolioRow> rows = new HashMap<>();

    Settlement(String symbol, UUID instrumentId, UUID ownPortfolio) {
      this.symbol = symbol;
      this.instrumentId = instrumentId;
      this.ownPortfolio = ownPortfolio;
    }

    @Override
    public Ledger ledger(UUID portfolioId) {
      return ledgers.computeIfAbsent(portfolioId, id -> {
        if (!id.equals(ownPortfolio) && !repo.lockPortfolio(id)) {
          throw new ApiException(HttpStatus.CONFLICT, "PORTFOLIO_GONE", "Portefeuille de contrepartie introuvable.");
        }
        PortfolioRow row = trading.portfolio(id);
        rows.put(id, row);
        Map<String, Holding> positions = new LinkedHashMap<>();
        trading.positions(id).stream().filter(p -> p.instrumentId().equals(instrumentId)).findFirst()
            .ifPresent(p -> positions.put(symbol, new Holding(symbol, p.quantity(), p.costBasis())));
        return new Ledger(row.cash(), positions, row.realizedPnl(), row.feesPaid(), row.spreadCost());
      });
    }

    void persist(List<Trade> trades, Instant now) {
      if (trades.isEmpty()) return;
      Map<UUID, Integer> nextCash = new HashMap<>();
      for (Trade t : trades) {
        long value = t.price() * t.quantity();
        String what = t.quantity() + " " + symbol + " à " + String.format(Locale.FRANCE, "%.3f", dt(t.price())) + " DT";
        entry(nextCash, t.buyPortfolioId(), "BUY", -(value + t.buyFee()), "Carnet d'ordres : achat " + what, now);
        entry(nextCash, t.sellPortfolioId(), "SELL", value - t.sellFee(), "Carnet d'ordres : vente " + what, now);
      }
      for (Map.Entry<UUID, Ledger> e : ledgers.entrySet()) {
        UUID id = e.getKey();
        if (!nextCash.containsKey(id)) continue; // loaded but not traded (e.g. a cancelled stale order)
        Ledger l = e.getValue();
        Holding h = l.positions().get(symbol);
        if (h == null || h.quantity() == 0) trading.deletePosition(id, instrumentId);
        else trading.upsertPosition(id, instrumentId, (int) h.quantity(), (long) h.costBasis(), now);
        trading.updateAfterTrading(id, (long) l.cash(), (long) l.realizedPnl(), (long) l.feesPaid(),
            (long) l.spreadCostPaid(), rows.get(id).matchedThrough(), true);
      }
    }

    private void entry(Map<UUID, Integer> nextCash, UUID portfolio, String type, long amount, String description,
        Instant at) {
      int seq = nextCash.computeIfAbsent(portfolio, id -> trading.nextSequences(id).cash());
      trading.insertCashEntry(portfolio, seq, type, amount, null, description, at);
      nextCash.put(portfolio, seq + 1);
    }
  }
}
