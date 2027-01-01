package com.pif.api.backtest;

/** Equal parts bought once, then nothing: the reference every other strategy is compared with. */
public final class BuyAndHoldStrategy implements Strategy {

  public static final String ID = "BUY_AND_HOLD";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public Target target(int session, Context ctx) {
    return session == ctx.first() ? Target.equal(ctx.symbols()) : Target.keep();
  }
}
