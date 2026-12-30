package com.pif.api.orderbook;

import com.pif.api.finance.OrderSide;
import com.pif.api.finance.OrderType;
import com.pif.api.orderbook.MatchingEngine.BookOrder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for order_book_orders / order_book_trades. Every per-user read filters on user_id in SQL. */
@Repository
public class OrderBookRepository {

  private static final String COLUMNS = "id, symbol, user_id, portfolio_id, side, type, limit_price_millimes, "
      + "quantity, filled_quantity, status, status_reason, created_at";

  private final JdbcClient jdbc;

  public OrderBookRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public boolean tablesPresent() {
    Integer n = jdbc.sql("SELECT COUNT(*)::int FROM information_schema.tables WHERE table_schema = ANY (current_schemas(false)) "
            + "AND table_name IN ('order_book_orders', 'order_book_trades')")
        .query(Integer.class).single();
    return n != null && n == 2;
  }

  /**
   * Serialises every book mutation of one symbol until the transaction ends (transaction-scoped advisory lock).
   * Two participants trading the same symbol therefore match one after the other, never on a stale book.
   */
  public void lockSymbol(String symbol) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))").param("order-book:" + symbol)
        .query((rs, n) -> 1).list();
  }

  /** Row lock on any portfolio (counterparty settlement); same lock as the quote-driven engine takes. */
  public boolean lockPortfolio(UUID portfolioId) {
    return !jdbc.sql("SELECT id FROM trading_portfolios WHERE id = ? FOR UPDATE").param(portfolioId)
        .query((rs, n) -> 1).list().isEmpty();
  }

  /** Resting orders of one side of a symbol, row-locked (the symbol lock is already held). */
  public List<BookOrder> restingForUpdate(String symbol, OrderSide side) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM order_book_orders WHERE symbol = ? AND side = ? "
            + "AND status IN ('OPEN', 'PARTIAL') ORDER BY created_at, id FOR UPDATE")
        .params(symbol, side.name()).query(OrderBookRepository::order).list();
  }

  /** A portfolio's resting orders on every symbol (they reserve cash and shares). */
  public List<BookOrder> restingOfPortfolio(UUID portfolioId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM order_book_orders WHERE portfolio_id = ? "
            + "AND status IN ('OPEN', 'PARTIAL')")
        .param(portfolioId).query(OrderBookRepository::order).list();
  }

  public Optional<BookOrder> ownOrderForUpdate(UUID id, UUID userId) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM order_book_orders WHERE id = ? AND user_id = ? FOR UPDATE")
        .params(id, userId).query(OrderBookRepository::order).optional();
  }

  public List<BookOrder> ownOrders(UUID userId, String symbol, int limit) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM order_book_orders WHERE user_id = ? AND symbol = ? "
            + "ORDER BY created_at DESC LIMIT ?")
        .params(userId, symbol, limit).query(OrderBookRepository::order).list();
  }

  public void insertOrder(BookOrder o) {
    jdbc.sql("INSERT INTO order_book_orders (id, symbol, user_id, portfolio_id, side, type, limit_price_millimes, "
            + "quantity, filled_quantity, status, status_reason, created_at, updated_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(o.id, o.symbol, o.userId, o.portfolioId, o.side.name(), o.type.name(), o.limitPrice, (int) o.quantity,
            (int) o.filled, o.status, o.reason, Timestamp.from(o.createdAt), Timestamp.from(o.createdAt))
        .update();
  }

  public void updateOrder(BookOrder o, Instant now) {
    jdbc.sql("UPDATE order_book_orders SET filled_quantity = ?, status = ?, status_reason = ?, updated_at = ? "
            + "WHERE id = ?")
        .params((int) o.filled, o.status, o.reason, Timestamp.from(now), o.id)
        .update();
  }

  public void insertTrade(UUID id, String symbol, MatchingEngine.Trade t, Instant at) {
    jdbc.sql("INSERT INTO order_book_trades (id, symbol, buy_order_id, sell_order_id, price_millimes, quantity, "
            + "executed_at) VALUES (?, ?, ?, ?, ?, ?, ?)")
        .params(id, symbol, t.buyOrderId(), t.sellOrderId(), t.price(), (int) t.quantity(), Timestamp.from(at))
        .update();
  }

  /** One aggregated price level of the book. */
  public record Level(String side, long price, long quantity, int orders) {}

  /** Resting quantity per price level; bids highest first, asks lowest first. */
  public List<Level> levels(String symbol) {
    return jdbc.sql("""
        SELECT side, limit_price_millimes AS price, SUM(quantity - filled_quantity)::bigint AS qty,
               COUNT(*)::int AS n
        FROM order_book_orders
        WHERE symbol = ? AND status IN ('OPEN', 'PARTIAL') AND limit_price_millimes IS NOT NULL
        GROUP BY side, limit_price_millimes
        ORDER BY side, CASE WHEN side = 'BUY' THEN -limit_price_millimes ELSE limit_price_millimes END
        """)
        .param(symbol)
        .query((rs, n) -> new Level(rs.getString("side"), rs.getLong("price"), rs.getLong("qty"), rs.getInt("n")))
        .list();
  }

  /** A public trade line; {@code mine} is BUY/SELL when the caller was a party, else null. */
  public record TradeLine(UUID id, long price, long quantity, Instant executedAt, String mine) {}

  public List<TradeLine> trades(String symbol, UUID userId, int limit) {
    return jdbc.sql("""
        SELECT t.id, t.price_millimes, t.quantity, t.executed_at,
               CASE WHEN b.user_id = ? THEN 'BUY' WHEN s.user_id = ? THEN 'SELL' END AS mine
        FROM order_book_trades t
        JOIN order_book_orders b ON b.id = t.buy_order_id
        JOIN order_book_orders s ON s.id = t.sell_order_id
        WHERE t.symbol = ?
        ORDER BY t.executed_at DESC, t.id
        LIMIT ?
        """)
        .params(userId, userId, symbol, limit)
        .query((rs, n) -> new TradeLine(UUID.fromString(rs.getString("id")), rs.getLong("price_millimes"),
            rs.getLong("quantity"), rs.getTimestamp("executed_at").toInstant(), rs.getString("mine")))
        .list();
  }

  private static BookOrder order(ResultSet rs, int n) throws SQLException {
    long limit = rs.getLong("limit_price_millimes");
    Long limitPrice = rs.wasNull() ? null : limit;
    BookOrder o = new BookOrder(UUID.fromString(rs.getString("id")), rs.getString("symbol"),
        UUID.fromString(rs.getString("user_id")), UUID.fromString(rs.getString("portfolio_id")),
        OrderSide.valueOf(rs.getString("side")), OrderType.valueOf(rs.getString("type")), limitPrice,
        rs.getInt("quantity"), rs.getInt("filled_quantity"), rs.getString("status"),
        rs.getTimestamp("created_at").toInstant());
    o.reason = rs.getString("status_reason");
    return o;
  }
}
