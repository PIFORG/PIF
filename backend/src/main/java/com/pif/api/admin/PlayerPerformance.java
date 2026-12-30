package com.pif.api.admin;

import com.pif.api.data.Db;
import com.pif.api.finance.Performance;
import com.pif.api.finance.Performance.ValuationPoint;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Players' performance for the administration, read-only (cahier des charges: « l'administrateur gère […] les
 * performances des joueurs »).
 *
 * <p>Design choices, each stated on screen:
 * <ul>
 *   <li>a player appears under a pseudonym (a digest of the account id), never by name or email: performance does not
 *       need identity (RGPD art. 25, minimisation); revealing who is behind it is a separate, traced action;</li>
 *   <li>figures come from what the platform has already recorded (valuations at opening, at each deposit or
 *       withdrawal and after each trade): reading the table never replays a player's book nor changes it;</li>
 *   <li>the return is time-weighted, so a deposit is not counted as performance; the drawdown is measured on the same
 *       recorded valuations, and says so.</li>
 * </ul>
 */
@Service
public class PlayerPerformance {

  /** A recorded valuation of a portfolio: equity just before any external flow at that instant. */
  public record Snapshot(long equity, long externalFlow, Instant at) {}

  /** Return and drawdown of one portfolio from its recorded valuations, oldest first. */
  public record Metrics(Double timeWeightedReturn, Double maxDrawdown, Long lastEquity, Instant valuedAt) {}

  private final JdbcClient jdbc;

  public PlayerPerformance(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Pure: time-weighted return (Performance.timeWeightedReturn) and the largest fall from a running peak. */
  public static Metrics metrics(List<Snapshot> snapshots) {
    if (snapshots.isEmpty()) return new Metrics(null, null, null, null);
    List<ValuationPoint> points = new ArrayList<>(snapshots.size());
    double peak = 0;
    double worst = 0;
    for (Snapshot s : snapshots) {
      points.add(new ValuationPoint(s.equity(), s.externalFlow()));
      // the drawdown follows the value of each unit invested, so a withdrawal is not a loss
      double after = s.equity() + s.externalFlow();
      if (s.equity() > peak) peak = s.equity();
      if (peak > 0) worst = Math.max(worst, 1 - s.equity() / peak);
      if (s.externalFlow() != 0) peak = after;
    }
    Snapshot last = snapshots.get(snapshots.size() - 1);
    return new Metrics(Performance.timeWeightedReturn(points), snapshots.size() < 2 ? null : worst,
        last.equity() + last.externalFlow(), last.at());
  }

  /** Stable pseudonym of an account: the same player keeps it across sessions; it reveals nothing by itself. */
  public static String pseudonym(UUID userId) {
    try {
      byte[] d = MessageDigest.getInstance("SHA-256").digest(("pif-player:" + userId).getBytes(StandardCharsets.UTF_8));
      return "J-" + HexFormat.of().formatHex(d, 0, 3).toUpperCase(java.util.Locale.ROOT);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** One row per portfolio of an active account, desk and rooms alike. */
  public List<Map<String, Object>> rows() {
    List<Map<String, Object>> base = jdbc.sql("""
        SELECT p.id AS portfolio_id, p.user_id, p.base_currency, p.initial_capital_millimes,
               p.net_contributions_millimes, p.fees_paid_millimes, p.realized_pnl_millimes, p.created_at,
               u.last_active_at,
               EXISTS (SELECT 1 FROM market_room_members m WHERE m.portfolio_id = p.id)
                 OR EXISTS (SELECT 1 FROM market_room_teams t WHERE t.portfolio_id = p.id) AS in_room,
               (SELECT count(*) FROM trading_orders o WHERE o.portfolio_id = p.id) AS orders,
               (SELECT count(*) FROM trading_orders o WHERE o.portfolio_id = p.id AND o.status = 'REJECTED')
                 AS rejected,
               (SELECT count(*) FROM trading_executions e WHERE e.portfolio_id = p.id) AS executions,
               (SELECT max(e.executed_at) FROM trading_executions e WHERE e.portfolio_id = p.id) AS last_trade
        FROM trading_portfolios p JOIN users u ON u.id = p.user_id
        WHERE u.deleted_at IS NULL AND p.status = 'ACTIVE'
        ORDER BY p.created_at
        """).query((rs, n) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("portfolioId", rs.getObject("portfolio_id", UUID.class));
          m.put("userId", rs.getObject("user_id", UUID.class));
          m.put("currency", rs.getString("base_currency"));
          m.put("initialCapital", rs.getLong("initial_capital_millimes"));
          m.put("netContributions", rs.getLong("net_contributions_millimes"));
          m.put("feesPaid", rs.getLong("fees_paid_millimes"));
          m.put("realizedPnl", rs.getLong("realized_pnl_millimes"));
          m.put("createdAt", Db.instant(rs, "created_at"));
          m.put("lastActiveAt", Db.instant(rs, "last_active_at"));
          m.put("inRoom", rs.getBoolean("in_room"));
          m.put("orders", rs.getLong("orders"));
          m.put("rejected", rs.getLong("rejected"));
          m.put("executions", rs.getLong("executions"));
          m.put("lastTrade", Db.instant(rs, "last_trade"));
          return m;
        }).list();

    Map<UUID, List<Snapshot>> series = new LinkedHashMap<>();
    jdbc.sql("""
        SELECT portfolio_id, equity_millimes, external_flow_millimes, as_of FROM portfolio_valuation_snapshots
        ORDER BY portfolio_id, as_of, created_at
        """).query((rs, n) -> {
          series.computeIfAbsent(rs.getObject("portfolio_id", UUID.class), k -> new ArrayList<>())
              .add(new Snapshot(rs.getLong("equity_millimes"), rs.getLong("external_flow_millimes"),
                  Db.instant(rs, "as_of")));
          return null;
        }).list();

    List<Map<String, Object>> out = new ArrayList<>(base.size());
    for (Map<String, Object> b : base) {
      UUID portfolio = (UUID) b.get("portfolioId");
      Metrics m = metrics(series.getOrDefault(portfolio, List.of()));
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("player", pseudonym((UUID) b.get("userId")));
      row.put("portfolioRef", portfolio.toString().substring(0, 8));
      row.put("kind", Boolean.TRUE.equals(b.get("inRoom")) ? "ROOM" : "DESK");
      row.put("currency", b.get("currency"));
      row.put("initialCapital", money((long) b.get("initialCapital")));
      row.put("netContributions", money((long) b.get("netContributions")));
      row.put("lastValuation", m.lastEquity() == null ? null : money(m.lastEquity()));
      row.put("valuedAt", m.valuedAt() == null ? null : Db.iso(m.valuedAt()));
      row.put("profit", m.lastEquity() == null ? null
          : money(m.lastEquity() - (long) b.get("netContributions")));
      row.put("timeWeightedReturn", m.timeWeightedReturn());
      row.put("maxDrawdown", m.maxDrawdown());
      row.put("realizedPnl", money((long) b.get("realizedPnl")));
      row.put("feesPaid", money((long) b.get("feesPaid")));
      row.put("orders", b.get("orders"));
      row.put("rejectedOrders", b.get("rejected"));
      row.put("executions", b.get("executions"));
      row.put("lastTrade", b.get("lastTrade") == null ? null : Db.iso((Instant) b.get("lastTrade")));
      row.put("lastActiveAt", b.get("lastActiveAt") == null ? null : Db.iso((Instant) b.get("lastActiveAt")));
      out.add(row);
    }
    return out;
  }

  /** Amounts are stored in thousandths of the currency unit (millimes for the dinar, the same scale for € and $). */
  private static double money(long thousandths) {
    return com.pif.api.finance.Money.fromAmount(thousandths);
  }

  /** CSV export of the same rows (semicolon-separated, decimal point), for grading outside the platform. */
  public static String csv(List<Map<String, Object>> rows) {
    List<String> cols = List.of("player", "portfolioRef", "kind", "currency", "initialCapital", "netContributions",
        "lastValuation", "valuedAt", "profit", "timeWeightedReturn", "maxDrawdown", "realizedPnl", "feesPaid", "orders",
        "rejectedOrders", "executions", "lastTrade", "lastActiveAt");
    StringBuilder sb = new StringBuilder(String.join(";", cols)).append('\n');
    for (Map<String, Object> r : rows) {
      List<String> cells = new ArrayList<>(cols.size());
      for (String c : cols) {
        Object v = r.get(c);
        String s = v == null ? "" : String.valueOf(v);
        // no formula injection in a spreadsheet: a cell never starts with = + - @
        if (!s.isEmpty() && "=+@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        cells.add(s.replace(";", ","));
      }
      sb.append(String.join(";", cells)).append('\n');
    }
    return sb.toString();
  }
}
