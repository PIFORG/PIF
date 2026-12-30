package com.pif.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.admin.PlayerPerformance.Snapshot;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerPerformanceTest {

  private static final Instant T = Instant.parse("2026-12-01T10:00:00Z");

  private static Snapshot at(int day, long equity, long flow) {
    return new Snapshot(equity, flow, T.plusSeconds(86_400L * day));
  }

  @Test
  void aDepositIsNotCountedAsPerformance() {
    // opens at 100 000; +10 % to 110 000; deposits 50 000; ends at 160 000 (flat after the deposit)
    var m = PlayerPerformance.metrics(List.of(at(0, 0, 100_000_000), at(1, 110_000_000, 50_000_000),
        at(2, 160_000_000, 0)));
    // TWR = (110 / 100) × (160 / 160) − 1 = +10 %, not (160 − 150) / 150
    assertThat(m.timeWeightedReturn()).isCloseTo(0.10, within(1e-12));
    assertThat(m.lastEquity()).isEqualTo(160_000_000L);
    assertThat(m.valuedAt()).isEqualTo(T.plusSeconds(2 * 86_400L));
  }

  @Test
  void theDrawdownIsTheLargestFallFromAPeakAndAWithdrawalIsNotALoss() {
    // 100 → 120 (peak) → 90 (−25 %) → 100; withdraws 50 → 50 → 55
    var m = PlayerPerformance.metrics(List.of(at(0, 0, 100_000), at(1, 120_000, 0), at(2, 90_000, 0),
        at(3, 100_000, -50_000), at(4, 55_000, 0)));
    assertThat(m.maxDrawdown()).isCloseTo(0.25, within(1e-12));
  }

  @Test
  void noFigureIsInventedWithoutEnoughValuations() {
    assertThat(PlayerPerformance.metrics(List.of()).timeWeightedReturn()).isNull();
    var single = PlayerPerformance.metrics(List.of(at(0, 0, 100_000)));
    assertThat(single.timeWeightedReturn()).isNull();
    assertThat(single.maxDrawdown()).isNull();
  }

  @Test
  void aPlayerKeepsTheSamePseudonymWhichRevealsNoIdentity() {
    UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
    assertThat(PlayerPerformance.pseudonym(id)).isEqualTo(PlayerPerformance.pseudonym(id)).matches("J-[0-9A-F]{6}");
    assertThat(PlayerPerformance.pseudonym(id)).isNotEqualTo(PlayerPerformance.pseudonym(UUID.randomUUID()));
  }

  @Test
  void theCsvCannotCarryASpreadsheetFormula() {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("player", "=HYPERLINK(\"x\")");
    row.put("kind", "DESK;ROOM");
    String csv = PlayerPerformance.csv(List.of(row));
    assertThat(csv.lines().toList().get(1)).startsWith("'=HYPERLINK").contains("DESK,ROOM");
  }
}
