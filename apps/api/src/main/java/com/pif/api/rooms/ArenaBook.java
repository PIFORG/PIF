package com.pif.api.rooms;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Room-scoped multipliers on the shared fictional book.
 * A shock in one Arena does not move CTB for the rest of the platform.
 */
public final class ArenaBook {

  private ArenaBook() {}

  public static Map<String, Double> multipliers(Map<String, Object> arenaState) {
    Map<String, Double> out = new LinkedHashMap<>();
    if (arenaState == null) return out;
    Object raw = arenaState.get("book");
    if (!(raw instanceof Map<?, ?> book)) return out;
    for (Map.Entry<?, ?> e : book.entrySet()) {
      if (!(e.getValue() instanceof Number n)) continue;
      double v = n.doubleValue();
      if (v > 0) out.put(String.valueOf(e.getKey()), v);
    }
    return out;
  }

  public static double factor(Map<String, Object> arenaState, String symbol) {
    if (symbol == null) return 1;
    Double v = multipliers(arenaState).get(symbol);
    return v == null || v <= 0 ? 1 : v;
  }

  public static long nextPulseAt(Map<String, Object> arenaState) {
    if (arenaState == null) return 0;
    Object v = arenaState.get("nextPulseAt");
    return v instanceof Number n ? n.longValue() : 0;
  }

  /** Applies the perturbation moves and returns the state to persist. Also stamps the new book on the event. */
  public static Map<String, Object> advance(
      Map<String, Object> arenaState, Map<String, Object> perturbation, Long nextPulseAt) {
    Map<String, Object> state = arenaState == null ? new LinkedHashMap<>() : new LinkedHashMap<>(arenaState);
    Map<String, Double> book = multipliers(state);
    Object raw = perturbation.get("moves");
    if (raw instanceof List<?> moves) {
      for (Object item : moves) {
        if (!(item instanceof Map<?, ?> move)) continue;
        String symbol = String.valueOf(move.get("symbol"));
        if (symbol.isBlank() || "null".equals(symbol)) continue;
        double pct = move.get("shockPct") instanceof Number n ? n.doubleValue() : 0;
        if (pct == 0) continue;
        double next = book.getOrDefault(symbol, 1.0) * (1 + pct / 100.0);
        next = Math.max(0.25, Math.min(4.0, next));
        book.put(symbol, Math.round(next * 10_000.0) / 10_000.0);
      }
    }
    Map<String, Object> bookJson = new LinkedHashMap<>();
    book.forEach(bookJson::put);
    state.put("book", bookJson);
    if (nextPulseAt != null) state.put("nextPulseAt", nextPulseAt);
    perturbation.put("book", bookJson);
    return state;
  }
}
