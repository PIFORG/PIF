package com.pif.api.trading;

import com.pif.api.finance.Money;
import com.pif.api.finance.PreTrade.FeeSchedule;
import java.util.List;
import java.util.Map;

/** Simulated broker terms and limits. Not a real tariff. */
public final class TradingRules {

  private TradingRules() {}

  /** Commission per asset class: max(minimum, notional × bps). */
  public static final Map<String, FeeSchedule> FEE_SCHEDULES = Map.of(
      "EQUITY", new FeeSchedule(25, Money.toAmount(0.5)),
      "FUND", new FeeSchedule(10, Money.toAmount(0.5)),
      // BTA: the Bourse's ceiling on « autres titres » admitted to the listing, 0.05 % for the buyer and for the
      // seller (tunis-stockexchange.com, « Commission et tarification investisseurs »).
      "BOND", new FeeSchedule(5, Money.toAmount(0.5)),
      "COMMODITY", new FeeSchedule(30, Money.toAmount(1.0)),
      "FX", new FeeSchedule(5, Money.toAmount(0.25)));

  public static final int MAX_PORTFOLIOS_PER_USER = 5;
  /**
   * Withholding tax on dividends, from the market profile (BVMT: 10 %, final for a resident individual). Dividends
   * come from the BVMT replay only. The portfolio is credited with the net dividend.
   */
  public static final double DIVIDEND_WITHHOLDING_RATE = com.pif.api.market.BvmtReplay.PROFILE.dividendWithholding();

  /** Withholding tax on a gross dividend, in whole millimes (rounded to the nearest). */
  public static double dividendWithholding(double grossMillimes) {
    return Math.round(grossMillimes * DIVIDEND_WITHHOLDING_RATE);
  }

  /**
   * Withholding tax on the interest of a BTA: 20 % of the gross coupon (Code de l'IRPP et de l'IS, art. 52-I-c,
   * « revenus de capitaux mobiliers »; décret 2007-1870, art. 1 and 2: withheld by the primary dealer when the
   * interest is paid). For a resident individual it is credited against the income tax (art. 52-II reserves the final
   * withholding to non-residents); the simulator keeps no income-tax return, so the coupon is credited net.
   */
  public static final double COUPON_WITHHOLDING_RATE = 0.20;

  /** Withholding tax on a gross BTA coupon, in whole millimes (rounded to the nearest). */
  public static double couponWithholding(double grossMillimes) {
    return Math.round(grossMillimes * COUPON_WITHHOLDING_RATE);
  }

  public static final double MIN_INITIAL_CAPITAL = Money.toAmount(1_000);
  public static final double MAX_INITIAL_CAPITAL = Money.toAmount(1_000_000);
  public static final double MAX_CASH_FLOW = Money.toAmount(1_000_000);
  public static final double MAX_NET_CONTRIBUTIONS = Money.toAmount(10_000_000);
  public static final int MAX_OPEN_ORDERS = 50;
  public static final int MAX_ORDER_QUANTITY = 1_000_000;
  /** Limit prices must lie within ±50 % of the mid when the order is placed. */
  public static final double LIMIT_BAND_PCT = 50;
  /** Resting orders are good-till-cancelled up to this many days, then expire. */
  public static final int ORDER_EXPIRY_DAYS = 30;
  public static final int DEFAULT_MAX_POSITION_WEIGHT_PCT = 50;
}
