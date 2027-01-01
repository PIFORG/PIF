package com.pif.api.options;

import com.pif.api.data.Db;
import com.pif.api.options.OptionMarket.Contract;
import com.pif.api.options.OptionPricer.Right;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Option positions and trades of the dollar portfolios (migration V11). */
@Repository
public class OptionsRepository {

  /** An open position: signed contracts and the premium of the open contracts (paid > 0, received < 0). */
  public record PositionRow(Contract contract, int quantity, long cost, Instant openedAt) {}

  public record TradeRow(UUID id, int sequence, String kind, Contract contract, int quantity, long price, long premium,
      long fee, long secFee, long realizedPnl, long spot, Long modelPrice, Double sigma, Double rate,
      Double dividendYield, Double days, String clientOrderId, Instant executedAt) {}

  private final JdbcClient jdbc;

  public OptionsRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static Contract contract(java.sql.ResultSet rs) throws java.sql.SQLException {
    return new Contract(rs.getLong("expiry_day"), rs.getDate("expiry_date").toLocalDate(),
        Right.of(rs.getString("option_right").charAt(0)), rs.getLong("strike_millimes"));
  }

  public List<PositionRow> positions(UUID portfolioId) {
    return jdbc.sql("""
            SELECT expiry_day, expiry_date, option_right, strike_millimes, quantity, cost_millimes, opened_at
            FROM platform.option_positions WHERE portfolio_id = :p
            ORDER BY expiry_day, strike_millimes, option_right""")
        .param("p", portfolioId)
        .query((rs, n) -> new PositionRow(contract(rs), rs.getInt("quantity"), rs.getLong("cost_millimes"),
            Db.instant(rs, "opened_at")))
        .list();
  }

  public void savePosition(UUID portfolioId, Contract c, int quantity, long cost, Instant openedAt, Instant now) {
    if (quantity == 0) {
      jdbc.sql("""
              DELETE FROM platform.option_positions WHERE portfolio_id = :p AND expiry_day = :d
              AND option_right = :r AND strike_millimes = :k""")
          .param("p", portfolioId).param("d", c.expiryDay()).param("r", String.valueOf(c.right().code()))
          .param("k", c.strike())
          .update();
      return;
    }
    jdbc.sql("""
            INSERT INTO platform.option_positions
              (portfolio_id, expiry_day, expiry_date, option_right, strike_millimes, quantity, cost_millimes,
               opened_at, updated_at)
            VALUES (:p, :d, :date, :r, :k, :q, :c, :o, :u)
            ON CONFLICT (portfolio_id, expiry_day, option_right, strike_millimes)
            DO UPDATE SET quantity = EXCLUDED.quantity, cost_millimes = EXCLUDED.cost_millimes,
              opened_at = EXCLUDED.opened_at, updated_at = EXCLUDED.updated_at""")
        .param("p", portfolioId).param("d", c.expiryDay()).param("date", java.sql.Date.valueOf(c.expiryDate()))
        .param("r", String.valueOf(c.right().code())).param("k", c.strike()).param("q", quantity).param("c", cost)
        .param("o", Db.ts(openedAt)).param("u", Db.ts(now))
        .update();
  }

  public int nextSequence(UUID portfolioId) {
    return jdbc.sql("SELECT COALESCE(MAX(sequence), 0) + 1 FROM platform.option_trades WHERE portfolio_id = :p")
        .param("p", portfolioId).query(Integer.class).single();
  }

  public java.util.Optional<TradeRow> tradeByClientId(UUID portfolioId, String clientOrderId) {
    return trades("WHERE portfolio_id = :p AND client_order_id = :c ORDER BY sequence", portfolioId, clientOrderId)
        .stream().findFirst();
  }

  public List<TradeRow> trades(UUID portfolioId) {
    return trades("WHERE portfolio_id = :p ORDER BY sequence", portfolioId, null);
  }

  private List<TradeRow> trades(String where, UUID portfolioId, String clientOrderId) {
    var spec = jdbc.sql("""
            SELECT id, sequence, kind, expiry_day, expiry_date, option_right, strike_millimes, quantity,
              price_millimes, premium_millimes, fee_millimes, sec_fee_millimes, realized_pnl_millimes, spot_millimes,
              model_price_millimes, sigma, rate, dividend_yield, days, client_order_id, executed_at
            FROM platform.option_trades""" + " " + where)
        .param("p", portfolioId);
    if (clientOrderId != null) spec = spec.param("c", clientOrderId);
    return spec.query((rs, n) -> new TradeRow(Db.uuid(rs, "id"), rs.getInt("sequence"),
            rs.getString("kind"), contract(rs), rs.getInt("quantity"), rs.getLong("price_millimes"),
            rs.getLong("premium_millimes"), rs.getLong("fee_millimes"), rs.getLong("sec_fee_millimes"),
            rs.getLong("realized_pnl_millimes"), rs.getLong("spot_millimes"),
            (Long) rs.getObject("model_price_millimes", Long.class), (Double) rs.getObject("sigma", Double.class),
            (Double) rs.getObject("rate", Double.class), (Double) rs.getObject("dividend_yield", Double.class),
            (Double) rs.getObject("days", Double.class), rs.getString("client_order_id"),
            Db.instant(rs, "executed_at")))
        .list();
  }

  public void insertTrade(UUID portfolioId, TradeRow t) {
    jdbc.sql("""
            INSERT INTO platform.option_trades
              (id, portfolio_id, sequence, kind, contract, expiry_day, expiry_date, option_right, strike_millimes,
               quantity, price_millimes, premium_millimes, fee_millimes, sec_fee_millimes, realized_pnl_millimes,
               spot_millimes, model_price_millimes, sigma, rate, dividend_yield, days, client_order_id, executed_at)
            VALUES (:id, :p, :seq, :kind, :code, :d, :date, :r, :k, :q, :price, :premium, :fee, :sec, :pnl, :spot,
              :model, :sigma, :rate, :div, :days, :client, :at)""")
        .param("id", t.id()).param("p", portfolioId).param("seq", t.sequence()).param("kind", t.kind())
        .param("code", t.contract().code()).param("d", t.contract().expiryDay())
        .param("date", java.sql.Date.valueOf(t.contract().expiryDate()))
        .param("r", String.valueOf(t.contract().right().code())).param("k", t.contract().strike())
        .param("q", t.quantity()).param("price", t.price()).param("premium", t.premium()).param("fee", t.fee())
        .param("sec", t.secFee()).param("pnl", t.realizedPnl()).param("spot", t.spot())
        .param("model", t.modelPrice()).param("sigma", t.sigma()).param("rate", t.rate())
        .param("div", t.dividendYield()).param("days", t.days()).param("client", t.clientOrderId())
        .param("at", Db.ts(t.executedAt()))
        .update();
  }
}
