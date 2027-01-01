package com.pif.api.finance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small helpers shared by the finance unit tests: ledger snapshots and typed views of parsed JSON. */
final class LedgerTestSupport {

  private LedgerTestSupport() {}

  /** Plain, comparable copy of a ledger's state (cash, P&L, fees and every position). */
  static Map<String, Object> snapshot(Ledger ledger) {
    List<Object> positions = new ArrayList<>();
    for (Map.Entry<String, Holding> e : NumericRules.entries(ledger.positions())) {
      Holding h = e.getValue();
      positions.add(List.of(e.getKey(), obj("symbol", h.symbol(), "quantity", h.quantity(), "costBasis", h.costBasis())));
    }
    return obj("cash", ledger.cash(), "realizedPnl", ledger.realizedPnl(), "feesPaid", ledger.feesPaid(),
        "spreadCostPaid", ledger.spreadCostPaid(), "positions", positions);
  }

  @SuppressWarnings("unchecked")
  static Map<String, Object> map(Object o) {
    return (Map<String, Object>) o;
  }

  @SuppressWarnings("unchecked")
  static List<Object> list(Object o) {
    return (List<Object>) o;
  }

  private static Map<String, Object> obj(Object... keyValues) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) out.put((String) keyValues[i], keyValues[i + 1]);
    return out;
  }
}
