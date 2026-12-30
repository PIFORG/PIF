package com.pif.api.turbos;

import com.pif.api.data.Db;
import com.pif.api.turbos.TurboMarket.Product;
import com.pif.api.turbos.TurboMarket.Side;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Turbo positions, trades and loss notices of the euro portfolios (migration V12). */
@Repository
public class TurbosRepository {

  public record PositionRow(Product product, int quantity, long cost, int alerted, Instant openedAt) {}

  public record TradeRow(UUID id, int sequence, String kind, Product product, int quantity, long price, long amount,
      long fee, long realizedPnl, long index, long strike, Long gap, Double rate, String clientOrderId,
      Instant executedAt) {}

  public record AlertRow(UUID id, String product, int threshold, long initial, long value, long index,
      Instant crossedAt) {}

  private final JdbcClient jdbc;

  public TurbosRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static Product product(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new Product(Side.of(rs.getString("side").charAt(0)), rs.getLong("issue_day"),
        rs.getDate("issue_date").toLocalDate(), rs.getLong("initial_strike_millimes"));
  }

  public List<PositionRow> positions(UUID portfolioId) {
    return jdbc.sql("""
            SELECT side, issue_day, issue_date, initial_strike_millimes, quantity, cost_millimes, alerted_threshold,
              opened_at
            FROM platform.turbo_positions WHERE portfolio_id = :p ORDER BY opened_at, product""")
        .param("p", portfolioId)
        .query((rs, n) -> new PositionRow(product(rs), rs.getInt("quantity"), rs.getLong("cost_millimes"),
            rs.getInt("alerted_threshold"), Db.instant(rs, "opened_at")))
        .list();
  }

  public void savePosition(UUID portfolioId, TurboBook.Position x, Instant now) {
    Product p = x.product();
    if (x.quantity() == 0) {
      jdbc.sql("DELETE FROM platform.turbo_positions WHERE portfolio_id = :p AND product = :code")
          .param("p", portfolioId).param("code", p.code())
          .update();
      return;
    }
    jdbc.sql("""
            INSERT INTO platform.turbo_positions
              (portfolio_id, product, side, issue_day, issue_date, initial_strike_millimes, quantity, cost_millimes,
               alerted_threshold, opened_at, updated_at)
            VALUES (:p, :code, :side, :d, :date, :k, :q, :c, :a, :o, :u)
            ON CONFLICT (portfolio_id, product)
            DO UPDATE SET quantity = EXCLUDED.quantity, cost_millimes = EXCLUDED.cost_millimes,
              alerted_threshold = EXCLUDED.alerted_threshold, opened_at = EXCLUDED.opened_at,
              updated_at = EXCLUDED.updated_at""")
        .param("p", portfolioId).param("code", p.code()).param("side", String.valueOf(p.side().code()))
        .param("d", p.issueDay()).param("date", java.sql.Date.valueOf(p.issueDate()))
        .param("k", p.initialStrike()).param("q", x.quantity()).param("c", Math.round(x.cost()))
        .param("a", x.alerted()).param("o", Db.ts(x.openedAt())).param("u", Db.ts(now))
        .update();
  }

  public int nextSequence(UUID portfolioId) {
    return jdbc.sql("SELECT COALESCE(MAX(sequence), 0) + 1 FROM platform.turbo_trades WHERE portfolio_id = :p")
        .param("p", portfolioId).query(Integer.class).single();
  }

  public Optional<TradeRow> tradeByClientId(UUID portfolioId, String clientOrderId) {
    return trades("WHERE portfolio_id = :p AND client_order_id = :c ORDER BY sequence", portfolioId, clientOrderId)
        .stream().findFirst();
  }

  public List<TradeRow> trades(UUID portfolioId) {
    return trades("WHERE portfolio_id = :p ORDER BY sequence", portfolioId, null);
  }

  private List<TradeRow> trades(String where, UUID portfolioId, String clientOrderId) {
    var spec = jdbc.sql("""
            SELECT id, sequence, kind, side, issue_day, issue_date, initial_strike_millimes, quantity, price_millimes,
              amount_millimes, fee_millimes, realized_pnl_millimes, index_millimes, strike_millimes, gap_millimes,
              financing_rate, client_order_id, executed_at
            FROM platform.turbo_trades""" + " " + where)
        .param("p", portfolioId);
    if (clientOrderId != null) spec = spec.param("c", clientOrderId);
    return spec.query((rs, n) -> new TradeRow(Db.uuid(rs, "id"), rs.getInt("sequence"), rs.getString("kind"),
            product(rs), rs.getInt("quantity"), rs.getLong("price_millimes"), rs.getLong("amount_millimes"),
            rs.getLong("fee_millimes"), rs.getLong("realized_pnl_millimes"), rs.getLong("index_millimes"),
            rs.getLong("strike_millimes"), (Long) rs.getObject("gap_millimes", Long.class),
            (Double) rs.getObject("financing_rate", Double.class), rs.getString("client_order_id"),
            Db.instant(rs, "executed_at")))
        .list();
  }

  public void insertTrade(UUID portfolioId, TradeRow t) {
    Product p = t.product();
    jdbc.sql("""
            INSERT INTO platform.turbo_trades
              (id, portfolio_id, sequence, kind, product, side, issue_day, issue_date, initial_strike_millimes,
               quantity, price_millimes, amount_millimes, fee_millimes, realized_pnl_millimes, index_millimes,
               strike_millimes, gap_millimes, financing_rate, client_order_id, executed_at)
            VALUES (:id, :p, :seq, :kind, :code, :side, :d, :date, :k, :q, :price, :amount, :fee, :pnl, :index,
              :strike, :gap, :rate, :client, :at)""")
        .param("id", t.id()).param("p", portfolioId).param("seq", t.sequence()).param("kind", t.kind())
        .param("code", p.code()).param("side", String.valueOf(p.side().code())).param("d", p.issueDay())
        .param("date", java.sql.Date.valueOf(p.issueDate())).param("k", p.initialStrike())
        .param("q", t.quantity()).param("price", t.price()).param("amount", t.amount()).param("fee", t.fee())
        .param("pnl", t.realizedPnl()).param("index", t.index()).param("strike", t.strike()).param("gap", t.gap())
        .param("rate", t.rate()).param("client", t.clientOrderId()).param("at", Db.ts(t.executedAt()))
        .update();
  }

  public List<AlertRow> alerts(UUID portfolioId) {
    return jdbc.sql("""
            SELECT id, product, threshold, initial_millimes, value_millimes, index_millimes, crossed_at
            FROM platform.turbo_alerts WHERE portfolio_id = :p ORDER BY crossed_at, threshold""")
        .param("p", portfolioId)
        .query((rs, n) -> new AlertRow(Db.uuid(rs, "id"), rs.getString("product"), rs.getInt("threshold"),
            rs.getLong("initial_millimes"), rs.getLong("value_millimes"), rs.getLong("index_millimes"),
            Db.instant(rs, "crossed_at")))
        .list();
  }

  public void insertAlert(UUID portfolioId, AlertRow a) {
    jdbc.sql("""
            INSERT INTO platform.turbo_alerts
              (id, portfolio_id, product, threshold, initial_millimes, value_millimes, index_millimes, crossed_at)
            VALUES (:id, :p, :code, :t, :i, :v, :x, :at)""")
        .param("id", a.id()).param("p", portfolioId).param("code", a.product()).param("t", a.threshold())
        .param("i", a.initial()).param("v", a.value()).param("x", a.index()).param("at", Db.ts(a.crossedAt()))
        .update();
  }
}
