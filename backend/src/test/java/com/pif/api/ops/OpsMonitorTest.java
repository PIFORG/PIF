package com.pif.api.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpsMonitorTest {

  private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");

  private static JobJournal.Run run(String job, String status, Duration ago, String message) {
    Instant end = NOW.minus(ago);
    return new JobJournal.Run(UUID.randomUUID(), job, "SCHEDULED", null, end.minusSeconds(1), end, status, null, null,
        null, message, null);
  }

  private static List<String> codes(List<OpsMonitor.Alert> alerts) {
    return alerts.stream().map(OpsMonitor.Alert::code).toList();
  }

  private static final JobJournal.Run RECONCILED = run("BANK_RECONCILIATION", "SUCCESS", Duration.ofHours(12), "ok");

  @Test
  void oneFailureIsNotAnAlertButTwoInARowAre() {
    var once = OpsMonitor.alerts(NOW, List.of(run("NEWS_IMPORT", "FAILURE", Duration.ofMinutes(1), "timeout"),
        run("NEWS_IMPORT", "SUCCESS", Duration.ofMinutes(16), null), RECONCILED), List.of(), List.of());
    assertThat(codes(once)).doesNotContain("JOB_FAILED_TWICE");

    var twice = OpsMonitor.alerts(NOW, List.of(run("NEWS_IMPORT", "FAILURE", Duration.ofMinutes(1), "timeout"),
        run("NEWS_IMPORT", "FAILURE", Duration.ofMinutes(16), "timeout"), RECONCILED), List.of(), List.of());
    assertThat(codes(twice)).containsExactly("JOB_FAILED_TWICE");
    assertThat(twice.get(0).level()).isEqualTo("CRITICAL");
  }

  @Test
  void aReconciliationGapIsCriticalAndAMissedNightIsAWarning() {
    var gap = OpsMonitor.alerts(NOW, List.of(run("BANK_RECONCILIATION", "PARTIAL", Duration.ofHours(1),
        "écarts 1")), List.of(), List.of());
    assertThat(codes(gap)).containsExactly("RECONCILIATION_GAP");

    var late = OpsMonitor.alerts(NOW, List.of(run("BANK_RECONCILIATION", "SUCCESS", Duration.ofHours(27), "ok")),
        List.of(), List.of());
    assertThat(codes(late)).containsExactly("RECONCILIATION_LATE");

    assertThat(codes(OpsMonitor.alerts(NOW, List.of(), List.of(), List.of()))).containsExactly("RECONCILIATION_LATE");
  }

  @Test
  void theDirectFeedIsStaleOnlyWhileNewYorkIsInSession() {
    Map<String, Object> direct = new LinkedHashMap<>();
    direct.put("market", "DIRECT");
    direct.put("label", "Salle Direct");
    direct.put("lastTrade", NOW.minus(Duration.ofMinutes(40)).toString());
    direct.put("phase", "closed");
    assertThat(codes(OpsMonitor.alerts(NOW, List.of(RECONCILED), List.of(), List.of(direct)))).isEmpty();
    direct.put("phase", "core");
    assertThat(codes(OpsMonitor.alerts(NOW, List.of(RECONCILED), List.of(), List.of(direct))))
        .containsExactly("DIRECT_STALE");
  }

  @Test
  void alertsComeMostSevereFirst() {
    Map<String, Object> closed = new LinkedHashMap<>();
    closed.put("market", "TN");
    closed.put("label", "Bourse de Tunis");
    closed.put("closedByOperator", true);
    Map<String, Object> failedImport = new LinkedHashMap<>();
    failedImport.put("source", "EURONEXT_EOD");
    failedImport.put("lastStatus", "FAILED");
    List<JobJournal.Run> runs = new ArrayList<>(List.of(run("BANK_RECONCILIATION", "PARTIAL", Duration.ofHours(1),
        "écarts 1")));
    var alerts = OpsMonitor.alerts(NOW, runs, List.of(failedImport), List.of(closed));
    assertThat(alerts).extracting(OpsMonitor.Alert::level).containsExactly("CRITICAL", "WARNING", "INFO");
  }

  @Test
  void aBrokenAuditChainIsCritical() {
    var broken = new com.pif.api.audit.AuditChain.Verification(10, 0, 10,
        List.of(new com.pif.api.audit.AuditChain.Break(4, "contenu modifié depuis son écriture")), 10L, "abc");
    var alerts = OpsMonitor.alerts(NOW, List.of(RECONCILED), List.of(), List.of(), java.util.Optional.of(broken));
    assertThat(codes(alerts)).containsExactly("AUDIT_CHAIN_BROKEN");
  }

  @Test
  void anAuditHeadThatWentBackwardsShowsRowsRemovedFromTheEnd() {
    var nightly = new JobJournal.Run(UUID.randomUUID(), "AUDIT_CHAIN_CHECK", "SCHEDULED", null, NOW.minusSeconds(3600),
        NOW.minusSeconds(3599), "SUCCESS", 12L, null, 0L, "ok", Map.of("headSeq", 12));
    var shorter = new com.pif.api.audit.AuditChain.Verification(9, 0, 9, List.of(), 9L, "abc");
    var alerts = OpsMonitor.alerts(NOW, List.of(nightly, RECONCILED), List.of(), List.of(),
        java.util.Optional.of(shorter));
    assertThat(codes(alerts)).containsExactly("AUDIT_HEAD_BACKWARDS");
  }

  @Test
  void aJobFailureIsRecordedWithoutPersonalDataAndNeverEscapes() {
    var e = new RuntimeException("wrapped", new IllegalStateException("x".repeat(400)));
    String message = JobJournal.describe(e);
    assertThat(message).startsWith("IllegalStateException: ").hasSizeLessThanOrEqualTo(301);
  }
}
