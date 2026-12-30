package com.pif.api.backtest;

import java.util.Map;

/**
 * Holds the share while its short moving average is above the long one, cash otherwise. The default pair, 1 and 50
 * sessions (the close against its 50-session average), is the first of the rules tested by Brock, Lakonishok and LeBaron
 * (1992, Journal of Finance 47). It decides only when the order of the two averages changes.
 */
public final class MovingAverageCrossoverStrategy implements Strategy {

  public static final String ID = "MA_CROSSOVER";
  static final int DEFAULT_SHORT = 1;
  static final int DEFAULT_LONG = 50;

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int warmUp(Map<String, Integer> params) {
    return params.getOrDefault("longPeriod", DEFAULT_LONG);
  }

  @Override
  public Target target(int session, Context ctx) {
    boolean in = above(session, ctx);
    boolean wasIn = session > ctx.first() && above(session - 1, ctx);
    if (in == wasIn) return Target.keep();
    return in ? Target.equal(ctx.symbols()) : Target.cash();
  }

  private static boolean above(int session, Context ctx) {
    String symbol = ctx.symbols().get(0);
    return ctx.average(symbol, session, ctx.param("shortPeriod", DEFAULT_SHORT))
        > ctx.average(symbol, session, ctx.param("longPeriod", DEFAULT_LONG));
  }
}
