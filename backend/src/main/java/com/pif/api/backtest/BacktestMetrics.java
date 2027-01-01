package com.pif.api.backtest;

import com.pif.api.backtest.BacktestEngine.EquityPoint;
import com.pif.api.backtest.BacktestEngine.Result;
import com.pif.api.backtest.BacktestEngine.Trade;
import com.pif.api.finance.Risk;
import com.pif.api.trading.RiskAdjusted;
import java.util.List;
import java.util.Map;

/**
 * Statistics of a finished backtest, measured like everything else on the platform ({@link RiskAdjusted}): per session,
 * annualised over 252 sessions, risk-free rate 0 because cash earns nothing in the game.
 *
 * <p>The return is annualised, (1 + R)^(252/n) − 1, from a full year of sessions only: the GIPS standards forbid
 * annualising a performance of less than a year.
 */
public final class BacktestMetrics {

  private BacktestMetrics() {}

  /** Returns, volatility and drawdown are fractions (0.05 = 5 %). */
  public record Metrics(int sessions, double totalReturn, Double annualizedReturn, Double volatility, Double sharpe,
      Double sharpeStandardError, double maxDrawdown, int sales, int winningSales) {}

  public static Metrics compute(Result result, double initialCash) {
    double[] equity = result.curve().stream().mapToDouble(EquityPoint::equity).toArray();
    int sessions = equity.length - 1;
    double total = result.finalEquity() / initialCash - 1;
    RiskAdjusted.Score score = RiskAdjusted.of(Risk.simpleReturns(equity), Map.of());
    boolean enough = score.ranked();
    double worst = result.curve().stream().mapToDouble(EquityPoint::drawdown).max().orElse(0);
    List<Trade> sales = result.trades().stream().filter(t -> t.gain() != null).toList();
    return new Metrics(sessions, total,
        sessions < RiskAdjusted.SESSIONS_PER_YEAR ? null
            : Math.pow(1 + total, RiskAdjusted.SESSIONS_PER_YEAR / sessions) - 1,
        enough ? score.volatilityPct() / 100 : null, enough ? score.sharpe() : null,
        enough ? score.sharpeStandardError() : null, worst, sales.size(),
        (int) sales.stream().filter(t -> t.gain() > 0).count());
  }
}
