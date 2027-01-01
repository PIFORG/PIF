package com.pif.api.backtest;

import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.SessionClose;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rule-based target allocation, asked after the close of each session: it may only read the closes up to that session.
 */
public interface Strategy {

  String id();

  /** Sessions a strategy needs before its first decision. */
  default int warmUp(Map<String, Integer> params) {
    return 1;
  }

  /** Decision after the close of {@code session}. */
  Target target(int session, Context ctx);

  /**
   * {@code hold}: no new decision. Otherwise {@code weights} are the fractions of the account wanted in each share (sum
   * at most 1); the rest stays in cash.
   */
  record Target(boolean hold, Map<String, Double> weights) {
    public static Target keep() {
      return new Target(true, Map.of());
    }

    public static Target weights(Map<String, Double> weights) {
      return new Target(false, Map.copyOf(weights));
    }

    public static Target cash() {
      return weights(Map.of());
    }

    public static Target equal(List<String> symbols) {
      Map<String, Double> weights = new LinkedHashMap<>();
      for (String symbol : symbols) weights.put(symbol, 1.0 / symbols.size());
      return weights(weights);
    }
  }

  /** What a strategy sees. {@code first}: the session of its first decision; the sessions before it are history. */
  record Context(List<String> symbols, List<Bar> bars, Map<String, Integer> params, int first) {
    /** Mean close of the {@code period} sessions ending at {@code session}. */
    public double average(String symbol, int session, int period) {
      double sum = 0;
      for (int i = session - period + 1; i <= session; i++) sum += bars.get(i).lines().get(symbol).session().close();
      return sum / period;
    }

    public int param(String key, int defaultValue) {
      return params.getOrDefault(key, defaultValue);
    }
  }

  /** One share on one session: its close, its liquidity, and what an order on it costs that day. */
  record Line(SessionClose session, FeeSchedule fees) {}

  /** One session of the market, with a line for every share of the test. */
  record Bar(LocalDate date, Map<String, Line> lines) {}
}
