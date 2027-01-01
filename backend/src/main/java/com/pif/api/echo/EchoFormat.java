package com.pif.api.echo;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** French number formatting for spoken and written answers (no rounding of the underlying evidence values). */
final class EchoFormat {

  private EchoFormat() {}

  private static DecimalFormat df(String pattern) {
    DecimalFormatSymbols s = DecimalFormatSymbols.getInstance(Locale.FRANCE);
    s.setGroupingSeparator(' ');
    s.setDecimalSeparator(',');
    return new DecimalFormat(pattern, s);
  }

  static String money(Double v, String currency) {
    if (v == null || !Double.isFinite(v)) return "n.d.";
    return df("#,##0.00").format(v) + " " + unit(currency);
  }

  /** The unit a person reads: DT for a dinar account, € for a euro account, $ for a dollar account. */
  static String unit(String currency) {
    if (currency == null) return "DT";
    return switch (currency) {
      case "TND" -> "DT";
      case "EUR" -> "€";
      case "USD" -> "$";
      default -> currency;
    };
  }

  /** {@code ratio} = 0.123 → "12,3 %". */
  static String pct(Double ratio) {
    if (ratio == null || !Double.isFinite(ratio)) return "n.d.";
    return df("0.0").format(ratio * 100) + " %";
  }

  static String signedPct(Double ratio) {
    if (ratio == null || !Double.isFinite(ratio)) return "n.d.";
    return (ratio > 0 ? "+" : "") + pct(ratio);
  }

  /** Percentage points between two ratios. */
  static String pp(Double delta) {
    if (delta == null || !Double.isFinite(delta)) return "n.d.";
    return (delta > 0 ? "+" : "") + df("0.0").format(delta * 100) + " pt";
  }

  static String num(Double v, int decimals) {
    if (v == null || !Double.isFinite(v)) return "n.d.";
    return df(decimals == 0 ? "#,##0" : "#,##0." + "0".repeat(decimals)).format(v);
  }

  /** Day of an ISO date or instant, written the French way (22/12/2026). */
  static String day(String iso) {
    if (iso == null) return "n.d.";
    if (!iso.matches("\\d{4}-\\d{2}-\\d{2}.*")) return iso;
    return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
  }
}
