package com.pif.api.ai;

import java.time.LocalDate;
import java.util.List;

/**
 * The real sessions one market's models learn from: per share, its closes on the market's calendar.
 *
 * <p>{@code logClose} is adjusted so that a session's change is a market return: splits and free shares are taken
 * out, and a cash dividend is added back on its ex-date (total return), where the base has it. {@code traded} is
 * false on a session where the share did not trade (its close is the previous one carried). {@code corporate} marks
 * a session whose change is not a market return (corporate action): no sample is ever built on it.
 */
record AiPanel(AiMarket market, List<LocalDate> calendar, List<Series> series) {

  record Series(String symbol, String ticker, String name, double[] logClose, double[] volume, boolean[] traded,
      boolean[] corporate) {}

  static AiPanel empty(AiMarket market) {
    return new AiPanel(market, List.of(), List.of());
  }
}
