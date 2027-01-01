package com.pif.api.backtest;

import com.pif.api.backtest.Strategy.Bar;
import com.pif.api.backtest.Strategy.Context;
import com.pif.api.backtest.Strategy.Line;
import com.pif.api.backtest.Strategy.Target;
import com.pif.api.finance.OrderSide;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Replays a strategy session by session, with the costs of the desk. All amounts are in thousandths of the currency.
 *
 * <ul>
 *   <li><b>No look-ahead.</b> The decision taken after the close of session t is executed at the closing auction of
 *       session t+1.</li>
 *   <li><b>Price of an order.</b> The desk's closing auction: an order of Q shares clears at close·(1 ± κ√Q), κ measured on
 *       the 21 sessions before (square-root law). An auction has one price, so there is no bid-ask spread.</li>
 *   <li><b>Size.</b> Whole lots, at most the mean volume V of a session (Conception); the rest waits for the next
 *       session. A session where the share did not trade executes nothing.</li>
 *   <li><b>Fees.</b> The desk's: commission with its minimum, French transaction tax on purchases, SEC fee on sales.</li>
 *   <li><b>Dividends.</b> Paid in cash to the shares held at the start of the ex-dividend session, as on the desk.</li>
 * </ul>
 */
public final class BacktestEngine {

  /** {@code gain}: for a sale, what it made against the average purchase cost, fees included; null for a purchase. */
  public record Trade(LocalDate date, String symbol, OrderSide side, long quantity, double price, double fee,
      double impactCost, Double gain) {}

  public record EquityPoint(LocalDate date, double equity, double drawdown) {}

  public record Result(List<EquityPoint> curve, List<Trade> trades, double fees, double impactCost, double dividends) {
    public double finalEquity() {
      return curve.get(curve.size() - 1).equity();
    }
  }

  private final List<String> symbols;
  private final Map<String, Integer> lots;
  private final Map<String, Long> held = new LinkedHashMap<>();
  /** Purchase cost, fees included, of the shares held. */
  private final Map<String, Double> costs = new LinkedHashMap<>();
  private final List<Trade> trades = new ArrayList<>();
  private double cash;
  private double fees;
  private double impactCost;

  private BacktestEngine(List<String> symbols, Map<String, Integer> lots, double cash) {
    this.symbols = symbols;
    this.lots = lots;
    this.cash = cash;
    for (String s : symbols) {
      held.put(s, 0L);
      costs.put(s, 0.0);
    }
  }

  /** Runs {@code strategy} from session {@code first} of {@code bars}; the sessions before it are only history. */
  public static Result run(Strategy strategy, List<String> symbols, List<Bar> bars, int first,
      Map<String, Integer> params, Map<String, Integer> lots, double initialCash) {
    if (symbols.isEmpty()) throw new IllegalArgumentException("At least one symbol is required");
    if (first < 0 || bars.size() - first < 2) throw new IllegalArgumentException("Need two sessions: decide, then trade");
    if (!(initialCash > 0)) throw new IllegalArgumentException("initialCash must be > 0");
    return new BacktestEngine(List.copyOf(symbols), lots, initialCash)
        .replay(strategy, new Context(List.copyOf(symbols), bars, params, first), initialCash);
  }

  private Result replay(Strategy strategy, Context ctx, double initialCash) {
    List<EquityPoint> curve = new ArrayList<>();
    double dividends = 0;
    double peak = initialCash;
    Map<String, Double> wanted = Map.of();
    /* shares whose last decision is not fully executed yet */
    Set<String> waiting = new LinkedHashSet<>();
    for (int i = ctx.first(); i < ctx.bars().size(); i++) {
      Bar bar = ctx.bars().get(i);
      for (String s : symbols) {
        double paid = held.get(s) * bar.lines().get(s).session().dividend();
        cash += paid;
        dividends += paid;
      }
      if (!waiting.isEmpty()) execute(wanted, waiting, bar);
      double equity = equity(bar);
      peak = Math.max(peak, equity);
      curve.add(new EquityPoint(bar.date(), equity, (peak - equity) / peak));
      Target target = strategy.target(i, ctx);
      if (!target.hold()) {
        wanted = target.weights();
        waiting.addAll(symbols);
      }
    }
    return new Result(curve, trades, fees, impactCost, dividends);
  }

  private double equity(Bar bar) {
    double value = cash;
    for (String s : symbols) value += held.get(s) * bar.lines().get(s).session().close();
    return value;
  }

  /** Sales first, to free the cash, then purchases. */
  private void execute(Map<String, Double> wanted, Set<String> waiting, Bar bar) {
    double equity = equity(bar);
    boolean salesLeft = false;
    for (String s : List.copyOf(waiting)) {
      Line line = bar.lines().get(s);
      double price = line.session().close();
      double excess = held.get(s) * price - equity * wanted.getOrDefault(s, 0.0);
      if (excess <= 0) continue;
      long desired = wanted.getOrDefault(s, 0.0) == 0 ? held.get(s) : wholeLots(s, excess / price);
      long quantity = Math.min(desired, tradable(s, line));
      if (quantity > 0) sell(bar, s, line, quantity);
      if (quantity == desired) waiting.remove(s);
      else salesLeft = true;
    }
    for (String s : List.copyOf(waiting)) {
      Line line = bar.lines().get(s);
      double missing = equity * wanted.getOrDefault(s, 0.0) - held.get(s) * line.session().close();
      if (missing < 0) continue; // a sale still waiting
      long most = tradable(s, line);
      long affordable = affordable(s, line, Math.min(missing, cash));
      long quantity = Math.min(most, affordable);
      if (quantity > 0) buy(bar, s, line, quantity);
      boolean waitsForCash = salesLeft && cash < missing;
      if (affordable <= most && !waitsForCash) waiting.remove(s);
    }
  }

  private long wholeLots(String symbol, double quantity) {
    int lot = lots.getOrDefault(symbol, 1);
    return (long) Math.floor(quantity / lot + 1e-9) * lot;
  }

  private long tradable(String symbol, Line line) {
    return line.session().traded() ? wholeLots(symbol, line.session().volume()) : 0;
  }

  private static double fill(Line line, OrderSide side, long quantity) {
    double move = line.session().kappa() * Math.sqrt(quantity);
    return line.session().close() * (side == OrderSide.BUY ? 1 + move : Math.max(0, 1 - move));
  }

  /** The most whole lots {@code budget} pays, impact and fees included (the cost grows with the quantity). */
  private long affordable(String symbol, Line line, double budget) {
    int lot = lots.getOrDefault(symbol, 1);
    long low = 0;
    long high = (long) Math.floor(budget / line.session().close() / lot + 1e-9);
    while (low < high) {
      long middle = (low + high + 1) / 2;
      double notional = middle * lot * fill(line, OrderSide.BUY, middle * lot);
      if (notional + line.fees().fee(OrderSide.BUY, notional) <= budget + 1e-6) low = middle;
      else high = middle - 1;
    }
    return low * lot;
  }

  private void buy(Bar bar, String symbol, Line line, long quantity) {
    double price = fill(line, OrderSide.BUY, quantity);
    double fee = line.fees().fee(OrderSide.BUY, price * quantity);
    cash -= price * quantity + fee;
    held.merge(symbol, quantity, Long::sum);
    costs.merge(symbol, price * quantity + fee, Double::sum);
    record(bar, symbol, OrderSide.BUY, quantity, price, fee, line, null);
  }

  private void sell(Bar bar, String symbol, Line line, long quantity) {
    double price = fill(line, OrderSide.SELL, quantity);
    double fee = line.fees().fee(OrderSide.SELL, price * quantity);
    double cost = costs.get(symbol) * quantity / held.get(symbol);
    cash += price * quantity - fee;
    held.merge(symbol, -quantity, Long::sum);
    costs.merge(symbol, -cost, Double::sum);
    record(bar, symbol, OrderSide.SELL, quantity, price, fee, line, price * quantity - fee - cost);
  }

  private void record(Bar bar, String symbol, OrderSide side, long quantity, double price, double fee, Line line,
      Double gain) {
    double impact = Math.abs(price - line.session().close()) * quantity;
    fees += fee;
    impactCost += impact;
    trades.add(new Trade(bar.date(), symbol, side, quantity, price, fee, impact, gain));
  }
}
