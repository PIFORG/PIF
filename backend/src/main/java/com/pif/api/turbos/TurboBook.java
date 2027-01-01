package com.pif.api.turbos;

import com.pif.api.turbos.TurboMarket.Product;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The turbo positions of one portfolio: bought from the issuer, sold back to it or knocked out. Long only (a turbo is
 * a security issued by a bank: the investor cannot sell one he does not hold). Amounts in thousandths of a euro; a
 * position's cost is what its open turbos cost, at their average price.
 */
public final class TurboBook {

  public static final class Position {
    final Product product;
    int quantity;
    double cost;
    Instant openedAt;
    /** The last 10 % threshold of loss already notified (article 62 § 2 of Delegated Regulation (EU) 2017/565). */
    int alerted;

    Position(Product product, int quantity, double cost, Instant openedAt, int alerted) {
      this.product = product;
      this.quantity = quantity;
      this.cost = cost;
      this.openedAt = openedAt;
      this.alerted = alerted;
    }

    public Product product() {
      return product;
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

    public int alerted() {
      return alerted;
    }

    /** The initial value of one turbo: its average purchase price. */
    public double averagePrice() {
      return quantity == 0 ? 0 : cost / quantity;
    }
  }

  /** The effect of a trade: P&amp;L realised on the turbos it closed. */
  public record Applied(Position position, double realizedPnl) {}

  private final Map<String, Position> positions = new LinkedHashMap<>();

  public void load(Product p, int quantity, double cost, Instant openedAt, int alerted) {
    positions.put(p.code(), new Position(p, quantity, cost, openedAt, alerted));
  }

  public List<Position> open() {
    return positions.values().stream().filter(p -> p.quantity > 0).toList();
  }

  public int quantity(Product p) {
    Position x = positions.get(p.code());
    return x == null ? 0 : x.quantity;
  }

  /** The 10 % thresholds of loss a value per turbo has reached: ⌊(1 − value / initial) × 10⌋, from 0 to 10. */
  public static int threshold(double value, double initial) {
    if (!(initial > 0)) return 0;
    double loss = 1 - value / initial;
    return (int) Math.max(0, Math.min(10, Math.floor(loss * 10 + 1e-9)));
  }

  /**
   * A purchase of {@code quantity} turbos for {@code amount} (their price, fees apart): the initial value becomes the
   * new average price, and the thresholds already reached at {@code value} count as notified.
   */
  public Applied buy(Product p, int quantity, double amount, double value, Instant at) {
    if (quantity <= 0) throw new IllegalArgumentException("quantity must be positive");
    Position x = positions.computeIfAbsent(p.code(), k -> new Position(p, 0, 0, at, 0));
    if (x.quantity == 0) {
      x.openedAt = at;
      x.cost = 0;
    }
    x.quantity += quantity;
    x.cost += amount;
    x.alerted = threshold(value, x.averagePrice());
    return new Applied(x, 0);
  }

  /** A sale (or a knock-out, at 0) of {@code quantity} turbos for {@code amount}: realises amount − average cost. */
  public Applied sell(Product p, int quantity, double amount) {
    Position x = positions.get(p.code());
    if (x == null || quantity <= 0 || quantity > x.quantity) {
      throw new IllegalArgumentException("cannot sell more turbos than held");
    }
    double released = x.cost * quantity / x.quantity;
    x.cost -= released;
    x.quantity -= quantity;
    if (x.quantity == 0) {
      x.cost = 0;
      x.alerted = 0;
    }
    return new Applied(x, Math.round(amount - released));
  }

  /** Records that the thresholds up to {@code threshold} were notified. */
  public void markAlerted(Product p, int threshold) {
    Position x = positions.get(p.code());
    if (x != null && threshold > x.alerted) x.alerted = threshold;
  }

  /** Market value of the open positions at {@code bid} per turbo. */
  public double value(java.util.function.ToDoubleFunction<Product> bid) {
    double sum = 0;
    for (Position x : open()) sum += bid.applyAsDouble(x.product) * x.quantity;
    return sum;
  }
}
