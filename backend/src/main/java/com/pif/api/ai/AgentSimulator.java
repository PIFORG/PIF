package com.pif.api.ai;

import com.pif.api.finance.OrderSide;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.MarketQuote;
import com.pif.api.trading.Engine;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A portfolio that trades the replayed sessions on its own, with a player's prices and costs.
 *
 * <p>After the close of session t, a strategy picks the shares to hold; the orders execute at the opening auction of
 * session t+1, at the clearing price a player's order of that size gets ({@link Engine#fillPrice}: the auction price
 * moved by κ√Q), with the commission and the taxes of that session. Sales go first, then purchases with the cash.
 * The portfolio is valued at each close; a share's dividend is paid, net of withholding, to the holder on its
 * ex-date. Nothing after the close of t is read to decide.
 */
final class AgentSimulator {

  /** Shares quoted, priced and charged as a player sees them. */
  interface Exchange {
    /** The quote of the opening auction of {@code date}, or null when the share does not trade then. */
    MarketQuote open(String symbol, LocalDate date);

    /** The last price of {@code date}. */
    double close(String symbol, LocalDate date);

    /** The gross dividend per share detached on {@code date}, in price units. */
    double dividend(String symbol, LocalDate date);

    /** Commission and taxes of a trade on {@code date}. */
    FeeSchedule fees(String symbol, LocalDate date);

    /** Share of a dividend withheld at source. */
    double withholding();
  }

  /** What a strategy sees after the close of {@code index}: the shares it may hold, in the universe then. */
  interface Strategy {
    String id();

    String label();

    /** The shares to hold from the next session on; those already held and kept stay as they are. */
    Set<String> hold(int index, Set<String> held, Book book);

    /** How many equal parts the portfolio is cut into: a new line gets its value divided by that. */
    int lines(int index);
  }

  /** One order executed, with what it cost on top of its value and why. */
  record Trade(LocalDate date, String symbol, OrderSide side, long quantity, double price, double fees,
      double impact, String reason) {}

  /** A strategy's portfolio, session after session. */
  static final class Book {
    final Map<String, Long> positions = new LinkedHashMap<>();
    final List<Trade> trades = new ArrayList<>();
    final List<LocalDate> dates = new ArrayList<>();
    final List<Double> equity = new ArrayList<>();
    final Map<String, String> reasons = new LinkedHashMap<>();
    double cash;
    double fees;
    double impact;
    double dividends;

    Book(double cash) {
      this.cash = cash;
    }

    double lastEquity() {
      return equity.isEmpty() ? cash : equity.getLast();
    }
  }

  private final AiPanel panel;
  private final Exchange exchange;

  AgentSimulator(AiPanel panel, Exchange exchange) {
    this.panel = panel;
    this.exchange = exchange;
  }

  /**
   * Runs {@code strategy} from session index {@code from} (the first session traded: the decision is taken after the
   * close of {@code from − 1}) to {@code to} included, starting with {@code capital} in cash.
   */
  Book run(Strategy strategy, int from, int to, double capital) {
    Book book = new Book(capital);
    List<LocalDate> calendar = panel.calendar();
    for (int t = from; t <= to; t++) {
      LocalDate day = calendar.get(t);
      // dividends of the session go to the holders at its start
      for (var p : book.positions.entrySet()) {
        double d = exchange.dividend(p.getKey(), day);
        if (d > 0) {
          double net = d * p.getValue() * (1 - exchange.withholding());
          book.cash += net;
          book.dividends += net;
        }
      }
      Set<String> wanted = strategy.hold(t - 1, Set.copyOf(book.positions.keySet()), book);
      execute(book, wanted, day, t, Math.max(1, strategy.lines(t - 1)));
      double value = book.cash;
      for (var p : book.positions.entrySet()) value += p.getValue() * exchange.close(p.getKey(), day);
      book.dates.add(day);
      book.equity.add(value);
    }
    return book;
  }

  private void execute(Book book, Set<String> wanted, LocalDate day, int t, int lines) {
    for (String symbol : List.copyOf(book.positions.keySet())) {
      if (wanted.contains(symbol)) continue;
      MarketQuote q = exchange.open(symbol, day);
      if (q == null || !q.book().open()) continue;
      long held = book.positions.get(symbol);
      // a player's order stops at the threshold in force: what is left is sold at a later session
      long quantity = Math.min(held, (long) Math.floor(Engine.liquidityLeft(q, OrderSide.SELL, null, 0)));
      if (quantity <= 0) continue;
      double price = Engine.fillPrice(q, OrderSide.SELL, 0, quantity);
      double value = price * quantity;
      double fee = exchange.fees(symbol, day).fee(OrderSide.SELL, value);
      book.cash += value - fee;
      book.fees += fee;
      double impact = Math.max(0, q.last() - price) * quantity;
      book.impact += impact;
      if (quantity == held) book.positions.remove(symbol);
      else book.positions.put(symbol, held - quantity);
      book.trades.add(new Trade(day, symbol, OrderSide.SELL, quantity, price, fee, impact,
          book.reasons.getOrDefault(symbol, "")));
    }
    List<String> buys = new ArrayList<>();
    for (String s : wanted) if (!book.positions.containsKey(s)) buys.add(s);
    if (buys.isEmpty()) return;
    // each new line gets an equal part of what the portfolio is worth
    double equity = book.cash;
    for (var p : book.positions.entrySet()) {
      MarketQuote q = exchange.open(p.getKey(), day);
      equity += p.getValue() * (q == null ? exchange.close(p.getKey(), panel.calendar().get(Math.max(0, t - 1)))
          : q.last());
    }
    double slot = equity / lines;
    for (String symbol : buys) {
      MarketQuote q = exchange.open(symbol, day);
      if (q == null || !q.book().open() || q.last() <= 0) continue;
      FeeSchedule fees = exchange.fees(symbol, day);
      double budget = Math.min(slot, book.cash);
      long quantity = (long) Math.floor(budget / (q.last() * (1 + (fees.feeBps() + fees.buyTaxBps()) / 10_000)));
      quantity = Math.min(quantity, (long) Math.floor(Engine.liquidityLeft(q, OrderSide.BUY, null, 0)));
      double price = 0;
      double fee = 0;
      // the auction price rises with the size: shrink the order until it fits the cash
      while (quantity > 0) {
        price = Engine.fillPrice(q, OrderSide.BUY, 0, quantity);
        fee = fees.fee(OrderSide.BUY, price * quantity);
        if (price * quantity + fee <= budget) break;
        quantity = (long) Math.floor(quantity * budget / (price * quantity + fee)) - (quantity == 1 ? 1 : 0);
      }
      if (quantity <= 0) continue;
      double value = price * quantity;
      book.cash -= value + fee;
      book.fees += fee;
      double impact = Math.max(0, price - q.last()) * quantity;
      book.impact += impact;
      book.positions.put(symbol, quantity);
      book.trades.add(new Trade(day, symbol, OrderSide.BUY, quantity, price, fee, impact,
          book.reasons.getOrDefault(symbol, "")));
    }
  }

  // ------------------------------------------------------------------ reference strategies

  /** The shares in the universe on session {@code index} (traded on at least 90 % of the last 63 sessions). */
  Set<String> universe(int index) {
    Set<String> out = new LinkedHashSet<>();
    for (AiPanel.Series s : panel.series()) if (AiDataset.featuresAt(s, index).isPresent()) out.add(s.symbol());
    return out;
  }

  /** Buys every share of the universe at the first session, in equal parts, and keeps them. */
  Strategy buyAndHold() {
    return new Strategy() {
      private Set<String> chosen;

      public String id() {
        return "buy-and-hold";
      }

      public String label() {
        return "Acheter et conserver (univers à parts égales)";
      }

      public int lines(int index) {
        return chosen == null ? universe(index).size() : chosen.size();
      }

      public Set<String> hold(int index, Set<String> held, Book book) {
        if (chosen == null) {
          chosen = universe(index);
          for (String s : chosen) book.reasons.put(s, "Achat initial, conservé jusqu'à la fin.");
        }
        return chosen;
      }
    };
  }

  /** The length of the moving average: 50 sessions (Brock, Lakonishok &amp; LeBaron 1992, rule 1-50). */
  static final int MOVING_AVERAGE = 50;

  /** Holds a share of the universe while its close is above its 50-session average, in equal parts. */
  Strategy movingAverage() {
    return new Strategy() {
      public String id() {
        return "moving-average";
      }

      public String label() {
        return "Moyenne mobile 50 séances (cours au-dessus : investi)";
      }

      /** One part per share of the universe: a share below its average leaves its part in cash. */
      public int lines(int index) {
        return universe(index).size();
      }

      public Set<String> hold(int index, Set<String> held, Book book) {
        Set<String> out = new LinkedHashSet<>();
        Set<String> universe = universe(index);
        for (AiPanel.Series s : panel.series()) {
          if (index < MOVING_AVERAGE) continue;
          if (!universe.contains(s.symbol()) && !held.contains(s.symbol())) continue;
          double sum = 0;
          for (int k = 0; k < MOVING_AVERAGE; k++) sum += Math.exp(s.logClose()[index - k] - s.logClose()[index]);
          boolean above = sum < MOVING_AVERAGE;
          if (above) {
            out.add(s.symbol());
            book.reasons.put(s.symbol(), "Cours au-dessus de sa moyenne de 50 séances.");
          } else if (held.contains(s.symbol())) {
            book.reasons.put(s.symbol(), "Cours repassé sous sa moyenne de 50 séances.");
          }
        }
        return out;
      }
    };
  }

  /** Performance of a book: what a jury compares, on daily values. */
  static Map<String, Object> performance(Book book, double capital) {
    Map<String, Object> m = new LinkedHashMap<>();
    int n = book.equity.size();
    double last = n == 0 ? capital : book.equity.getLast();
    double mean = 0;
    double sq = 0;
    double peak = capital;
    double drawdown = 0;
    double previous = capital;
    for (double e : book.equity) {
      double r = e / previous - 1;
      mean += r;
      sq += r * r;
      previous = e;
      peak = Math.max(peak, e);
      drawdown = Math.min(drawdown, e / peak - 1);
    }
    double sd = 0;
    if (n > 1) {
      mean /= n;
      sd = Math.sqrt(Math.max(0, (sq - n * mean * mean) / (n - 1)));
    }
    double traded = 0;
    for (Trade t : book.trades) traded += t.price() * t.quantity();
    m.put("sessions", n);
    m.put("finalEquity", Math.round(last));
    m.put("totalReturn", round4(last / capital - 1));
    m.put("volatility", round4(sd * Math.sqrt(TRADING_DAYS)));
    m.put("sharpe", sd <= 0 ? null : round2(mean / sd * Math.sqrt(TRADING_DAYS)));
    m.put("maxDrawdown", round4(drawdown));
    m.put("trades", book.trades.size());
    m.put("turnover", round2(traded / capital));
    m.put("fees", Math.round(book.fees));
    m.put("impact", Math.round(book.impact));
    m.put("dividends", Math.round(book.dividends));
    return m;
  }

  /** Sessions in a year, for annualising (Conception: the usual convention). */
  static final int TRADING_DAYS = 252;

  static int indexOf(List<LocalDate> calendar, LocalDate date) {
    int p = java.util.Collections.binarySearch(calendar, date);
    return p >= 0 ? p : -p - 1;
  }

  private static double round4(double v) {
    return Math.round(v * 10_000.0) / 10_000.0;
  }

  private static double round2(double v) {
    return Math.round(v * 100.0) / 100.0;
  }
}
