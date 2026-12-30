package com.pif.api.backtest;

import java.util.Map;

/** Equal parts, put back to equal every {@code rebalanceEvery} sessions (21: about a month). */
public final class PeriodicRebalancingStrategy implements Strategy {

  public static final String ID = "PERIODIC_REBALANCE";
  static final int DEFAULT_EVERY = 21;

  @Override
  public String id() {
    return ID;
  }

  @Override
  public Target target(int session, Context ctx) {
    int every = ctx.param("rebalanceEvery", DEFAULT_EVERY);
    return (session - ctx.first()) % every == 0 ? Target.equal(ctx.symbols()) : Target.keep();
  }
}
