package com.pif.api.trading;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import com.pif.api.finance.OrderSide;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * The French transaction tax of one portfolio, on its daily net purchase position (BOI-TCA-FIN-10-30 § 137): for a
 * share and a day, the number of shares bought minus the number sold, when positive, times the average purchase price
 * of the day rounded up to the cent, times the rate. The day is the game day (one replayed session).
 *
 * <p>Each trade is charged the change it causes in the day's tax: a purchase adds to it, a sale the same day takes it
 * back (a negative charge, refunded). What a day's trades have been charged in total is therefore, at every moment,
 * the tax the law asks on the day's trades so far, and at the end of the session the tax due.
 */
public final class TransactionTax {

  private static final long DAY_MS = BUCKET_MS * BUCKETS_PER_DAY;

  /** A share's trades of one day: units bought, units sold, value bought (thousandths). */
  private static final class Day {
    double bought;
    double sold;
    double boughtValue;
  }

  private final Map<String, Day> days = new HashMap<>();

  /** The game day of an instant. */
  public static long dayOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), DAY_MS);
  }

  /**
   * The tax of a day's trades of one share: rate × max(0, bought − sold) × average purchase price rounded up to the
   * cent (prices in thousandths: 10 per cent), in whole thousandths.
   */
  public static double due(double bought, double sold, double boughtValue, double bps) {
    if (bps <= 0 || bought <= 0 || bought <= sold) return 0;
    double average = Math.ceil(boughtValue / bought / 10.0 - 1e-9) * 10;
    return Math.round((bought - sold) * average * bps / 10_000);
  }

  /** Records a trade already made (rebuilding the day from the execution journal), without charging it. */
  public void record(String symbol, Instant at, OrderSide side, double quantity, double notional) {
    apply(day(symbol, dayOf(at)), side, quantity, notional);
  }

  /** The change of the day's tax this trade would cause, without recording it (positive: owed; negative: refund). */
  public double preview(String symbol, Instant at, OrderSide side, double quantity, double notional, double bps) {
    Day d = days.get(key(symbol, dayOf(at)));
    double bought = d == null ? 0 : d.bought;
    double sold = d == null ? 0 : d.sold;
    double value = d == null ? 0 : d.boughtValue;
    double before = due(bought, sold, value, bps);
    if (side == OrderSide.BUY) {
      bought += quantity;
      value += notional;
    } else {
      sold += quantity;
    }
    return due(bought, sold, value, bps) - before;
  }

  /** Charges a trade: records it and returns the change of the day's tax it causes. */
  public double charge(String symbol, Instant at, OrderSide side, double quantity, double notional, double bps) {
    double change = preview(symbol, at, side, quantity, notional, bps);
    record(symbol, at, side, quantity, notional);
    return change;
  }

  private Day day(String symbol, long day) {
    return days.computeIfAbsent(key(symbol, day), k -> new Day());
  }

  private static void apply(Day d, OrderSide side, double quantity, double notional) {
    if (side == OrderSide.BUY) {
      d.bought += quantity;
      d.boughtValue += notional;
    } else {
      d.sold += quantity;
    }
  }

  private static String key(String symbol, long day) {
    return symbol + "@" + day;
  }
}
