package com.pif.api.trading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.pif.api.market.MarketDataWarehouseRepository.Bar;
import com.pif.api.market.Provenance;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HistoricalReplayTest {

  private static Bar bar(String date, long close) {
    return new Bar(LocalDate.parse(date), close - 10, close + 20, close - 30, close, 1_000L, "OK", "CMF_BVMT_HIST");
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> points(Map<String, Object> payload) {
    return (List<Map<String, Object>>) payload.get("points");
  }

  @Test
  void ordersRealBarsOldestFirstAndKeepsOhlc() {
    Map<String, Object> p = HistoricalReplay.payload("OLV", "TND",
        List.of(bar("2024-01-03", 15_300), bar("2024-01-02", 15_200)), Provenance.WAREHOUSE_HISTORICAL);

    assertEquals(HistoricalReplay.DATA_KIND, p.get("dataKind"));
    assertEquals("2024-01-02", p.get("from"));
    assertEquals("2024-01-03", p.get("to"));
    assertEquals(2, p.get("count"));
    assertEquals("CMF_BVMT_HIST", p.get("source"));
    List<Map<String, Object>> pts = points(p);
    assertEquals("2024-01-02T15:00:00.000Z", pts.get(0).get("at"));
    assertEquals(15.2, ((Number) pts.get(0).get("close")).doubleValue(), 1e-9);
    assertEquals(15.19, ((Number) pts.get(0).get("open")).doubleValue(), 1e-9);
    assertEquals(15.22, ((Number) pts.get(0).get("high")).doubleValue(), 1e-9);
    assertEquals(15.17, ((Number) pts.get(0).get("low")).doubleValue(), 1e-9);
    assertEquals(pts.get(0).get("close"), pts.get(0).get("mid"));
  }

  @Test
  void neverInventsBars_sameDateKeepsOneSession() {
    Map<String, Object> p = HistoricalReplay.payload("OLV", "TND",
        List.of(bar("2024-01-02", 15_200), bar("2024-01-02", 15_250)), Provenance.WAREHOUSE_HISTORICAL);
    assertEquals(1, p.get("count"));
    assertEquals(15.25, ((Number) points(p).get(0).get("close")).doubleValue(), 1e-9);
  }

  @Test
  void capsToMostRecentSessions() {
    List<Bar> many = new ArrayList<>();
    LocalDate d = LocalDate.of(2000, 1, 1);
    for (int i = 0; i < HistoricalReplay.MAX_BARS + 3; i++) many.add(bar(d.plusDays(i).toString(), 1_000 + i));
    Map<String, Object> p = HistoricalReplay.payload("X", "TND", many, Provenance.WAREHOUSE_HISTORICAL);
    assertEquals(HistoricalReplay.MAX_BARS, p.get("count"));
    assertEquals(d.plusDays(3).toString(), p.get("from"));
  }

  @Test
  void emptySeriesHasNoBounds() {
    Map<String, Object> p = HistoricalReplay.payload("X", "TND", List.of(), Provenance.WAREHOUSE_HISTORICAL);
    assertEquals(0, p.get("count"));
    assertNull(p.get("from"));
  }
}
