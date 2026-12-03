package com.pif.api.rooms;

import java.time.LocalDate;
import java.util.Map;

/**
 * Thread-local simulation clock for room trading/valuation.
 * When set, warehouse quotes must be on or before this date (no look-ahead).
 */
public final class RoomQuoteContext {

  private static final ThreadLocal<LocalDate> AS_OF = new ThreadLocal<>();
  private static final ThreadLocal<Map<String, Double>> MARKS = new ThreadLocal<>();

  private RoomQuoteContext() {}

  public static void setAsOf(LocalDate date) {
    AS_OF.set(date);
  }

  public static LocalDate asOf() {
    return AS_OF.get();
  }

  public static void setMarks(Map<String, Double> marks) {
    MARKS.set(marks);
  }

  /** Arena book factor for a fictional symbol. 1 outside an Arena shock. */
  public static double mark(String symbol) {
    Map<String, Double> marks = MARKS.get();
    if (marks == null || symbol == null) return 1;
    Double v = marks.get(symbol);
    return v == null || v <= 0 ? 1 : v;
  }

  public static void clear() {
    AS_OF.remove();
    MARKS.remove();
  }
}
