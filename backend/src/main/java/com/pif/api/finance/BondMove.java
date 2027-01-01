package com.pif.api.finance;

/** The price move of a bond when its yield moves, to the second order. */
public final class BondMove {

  private BondMove() {}

  /** −D·Δy + ½·C·Δy²: a fraction of the price, with D the modified duration and C the convexity. */
  public static double ofYield(double modifiedDuration, double convexity, double change) {
    return -modifiedDuration * change + 0.5 * convexity * change * change;
  }
}
