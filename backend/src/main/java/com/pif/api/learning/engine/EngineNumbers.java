package com.pif.api.learning.engine;

import com.pif.api.finance.NumericRules;
import com.pif.api.web.NumberText;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Number rules the engine's texts and sorts depend on (shortest text, half-up rounding). */
public final class EngineNumbers {

  private EngineNumbers() {}

  /** {@code String(x)}. */
  public static String str(double x) {
    return NumberText.toText(x);
  }

  /** {@code Math.round(x)}. */
  public static double round(double x) {
    return NumericRules.round(x);
  }

  public static boolean isInteger(double x) {
    return NumericRules.isInteger(x);
  }

  /** {@code x.toFixed(digits)}, including the sign of negative values that round to zero ("-0.00"). */
  public static String toFixed(double x, int digits) {
    if (!Double.isFinite(x) || Math.abs(x) >= 1e21) return NumberText.toText(x);
    String sign = x < 0 ? "-" : "";
    return sign + new BigDecimal(Math.abs(x)).setScale(digits, RoundingMode.HALF_UP).toPlainString();
  }

  /** The result of a {@code (a, b) => a - b} comparator: NaN and ±0 differences compare equal. */
  public static int compare(double a, double b) {
    double d = a - b;
    return d < 0 ? -1 : d > 0 ? 1 : 0;
  }
}
