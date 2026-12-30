package com.pif.api.market;

import com.pif.api.data.Db;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Closing and reopening a whole replayed market by the platform operator.
 *
 * <p>Imposed by the real rules it mirrors: the Bourse fixes the trading session (BVMT règlement général art. 87) and
 * must suspend the market on a technical, information or price risk (loi 94-117 art. 68-4°); Euronext may close a
 * market in an emergency (Rule Book I, 1502A). Design: the decision is an append-only event with its reason and its
 * author, the state at an instant is the last event before it, and only the three replayed markets can be closed — the
 * « Direct » room trades on New York's real prices, which no operator of this platform can stop.
 *
 * <p>While a market is closed, no order on it is accepted and resting orders do not fill; cancellations remain
 * possible, as during a real suspension.
 */
@Service
public class MarketSessionControl {

  private static final Logger log = LoggerFactory.getLogger(MarketSessionControl.class);
  public static final List<String> MARKETS = List.of("TN", "FR", "US");

  public record Event(UUID id, String market, String action, String reason, UUID actorId, Instant at) {}

  private final JdbcClient jdbc;
  private volatile List<Event> events;

  public MarketSessionControl(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Pure rule: the closure in force at {@code at}, i.e. the last event before it when that event is a CLOSE. */
  public static Optional<Event> closureAt(List<Event> events, String market, Instant at) {
    Event last = null;
    for (Event e : events) {
      if (!e.market().equals(market) || e.at().isAfter(at)) continue;
      if (last == null || !e.at().isBefore(last.at())) last = e;
    }
    return last != null && "CLOSE".equals(last.action()) ? Optional.of(last) : Optional.empty();
  }

  /** The closure of {@code market} in force at {@code at}, if any. */
  public Optional<Event> closure(String market, Instant at) {
    return closureAt(events(), market, at);
  }

  public boolean isClosed(String market, Instant at) {
    return closure(market, at).isPresent();
  }

  /** Records a decision. The caller has checked the actor's rights and re-authentication. */
  public synchronized Event record(String market, String action, String reason, UUID actorId, Instant now) {
    if (!MARKETS.contains(market)) throw new IllegalArgumentException("unknown market " + market);
    boolean closed = isClosed(market, now);
    if ("CLOSE".equals(action) && closed) throw new IllegalStateException("ALREADY_CLOSED");
    if ("OPEN".equals(action) && !closed) throw new IllegalStateException("ALREADY_OPEN");
    Event e = new Event(Db.newId(), market, action, reason.strip(), actorId, now);
    jdbc.sql("INSERT INTO market_session_events (id, market, action, reason, actor_id, occurred_at) "
            + "VALUES (?, ?, ?, ?, ?, ?)")
        .params(e.id(), e.market(), e.action(), e.reason(), e.actorId(), Db.ts(e.at()))
        .update();
    events = null;
    return e;
  }

  /** State of each market now, for the administration and for the players' notice. */
  public List<Map<String, Object>> status(Instant now) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (String market : MARKETS) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("market", market);
      Optional<Event> c = closure(market, now);
      m.put("open", c.isEmpty());
      c.ifPresent(e -> {
        m.put("closedAt", Db.iso(e.at()));
        m.put("reason", e.reason());
      });
      out.add(m);
    }
    return out;
  }

  /** The decisions, newest first (administration history). */
  public List<Event> history(int limit) {
    return events().stream().sorted(Comparator.comparing(Event::at).reversed()).limit(limit).toList();
  }

  private List<Event> events() {
    List<Event> cached = events;
    if (cached != null) return cached;
    try {
      cached = jdbc.sql("SELECT id, market, action, reason, actor_id, occurred_at FROM market_session_events "
              + "ORDER BY occurred_at")
          .query((rs, n) -> new Event(rs.getObject("id", UUID.class), rs.getString("market"), rs.getString("action"),
              rs.getString("reason"), rs.getObject("actor_id", UUID.class),
              rs.getTimestamp("occurred_at").toInstant()))
          .list();
    } catch (DataAccessException e) {
      // no table yet (migration pending): every market is open, never an invented closure
      log.debug("market_session_events unavailable: {}", e.getMessage());
      return List.of();
    }
    events = cached;
    return cached;
  }
}
