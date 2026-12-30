package com.pif.api.options;

import com.pif.api.options.OptionMarket.Contract;
import com.pif.api.options.OptionPricer.Right;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The option positions of one portfolio and the rules that keep every short position covered (docs/CALIBRATION.md,
 * « Options sur SPY »):
 * <ul>
 *   <li>a short put is cash-secured: strike × 100 per contract stays reserved in the account (Cboe's definition of a
 *       cash-secured put), so the settlement can always be paid;</li>
 *   <li>a short call is covered: 100 SPY shares per contract stay locked in the account;</li>
 *   <li>no naked short position, no spread margin: the account never owes more than it holds.</li>
 * </ul>
 * Amounts are in thousandths of a dollar. A position's cost is the premium of its open contracts, signed as cash
 * leaving the account (paid &gt; 0 when long, received &lt; 0 when short).
 */
public final class OptionBook {

  public static final class Position {
    final Contract contract;
    int quantity;
    double cost;
    Instant openedAt;

    Position(Contract contract, int quantity, double cost, Instant openedAt) {
      this.contract = contract;
      this.quantity = quantity;
      this.cost = cost;
      this.openedAt = openedAt;
    }

    public Contract contract() {
      return contract;
    }

    public int quantity() {
      return quantity;
    }

    public double cost() {
      return cost;
    }

    public Instant openedAt() {
      return openedAt;
    }
  }

  /** The effect of a trade on the book: P&amp;L realised on the contracts it closed. */
  public record Applied(Position position, double realizedPnl) {}

  private final Map<String, Position> positions = new LinkedHashMap<>();
  private final List<Position> changed = new ArrayList<>();

  public void load(Contract c, int quantity, double cost, Instant openedAt) {
    positions.put(key(c), new Position(c, quantity, cost, openedAt));
  }

  private static String key(Contract c) {
    return c.expiryDay() + ":" + c.right().code() + ":" + c.strike();
  }

  public List<Position> open() {
    return positions.values().stream().filter(p -> p.quantity != 0).toList();
  }

  public int quantity(Contract c) {
    Position p = positions.get(key(c));
    return p == null ? 0 : p.quantity;
  }

  /** Positions touched since the last call, to be written. */
  public List<Position> drainChanged() {
    List<Position> out = List.copyOf(changed);
    changed.clear();
    return out;
  }

  /** Cash reserved by the short puts: strike × 100 per contract. */
  public double collateral() {
    double sum = 0;
    for (Position p : positions.values()) {
      if (p.quantity < 0 && p.contract.right() == Right.PUT) {
        sum += (double) p.contract.strike() * OptionMarket.MULTIPLIER * -p.quantity;
      }
    }
    return sum;
  }

  /** SPY shares locked by the short calls: 100 per contract. */
  public int lockedShares() {
    int sum = 0;
    for (Position p : positions.values()) {
      if (p.quantity < 0 && p.contract.right() == Right.CALL) sum += OptionMarket.MULTIPLIER * -p.quantity;
    }
    return sum;
  }

  /**
   * Books a trade of {@code quantity} contracts (+ bought, − sold) whose premium {@code cash} leaves the account
   * (&gt; 0 paid, &lt; 0 received). Contracts that close part of the position realise, pro rata (average cost),
   * −(cost released + cash of the closing part); the rest opens or extends the position.
   */
  public Applied apply(Contract c, int quantity, double cash, Instant at) {
    if (quantity == 0) throw new IllegalArgumentException("quantity must not be zero");
    Position p = positions.computeIfAbsent(key(c), k -> new Position(c, 0, 0, at));
    double realized = 0;
    if (p.quantity == 0 || Integer.signum(p.quantity) == Integer.signum(quantity)) {
      if (p.quantity == 0) p.openedAt = at;
      p.quantity += quantity;
      p.cost += cash;
    } else {
      int closing = Math.min(Math.abs(quantity), Math.abs(p.quantity));
      double released = p.cost * closing / Math.abs(p.quantity);
      double closingCash = cash * closing / Math.abs(quantity);
      realized = -(released + closingCash);
      p.cost -= released;
      p.quantity += Integer.signum(quantity) * closing;
      int opening = Math.abs(quantity) - closing;
      if (opening > 0) {
        p.quantity = Integer.signum(quantity) * opening;
        p.cost = cash - closingCash;
        p.openedAt = at;
      }
      if (p.quantity == 0) p.cost = 0;
    }
    changed.add(p);
    return new Applied(p, Math.round(realized));
  }

  /** Market value of the open positions at the model prices {@code mid} (per share): long counts, short owes. */
  public double value(java.util.function.ToDoubleFunction<Contract> mid) {
    double sum = 0;
    for (Position p : open()) sum += mid.applyAsDouble(p.contract) * OptionMarket.MULTIPLIER * p.quantity;
    return sum;
  }
}
