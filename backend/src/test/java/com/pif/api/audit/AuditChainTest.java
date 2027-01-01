package com.pif.api.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuditChainTest {

  private static final AuditChain CHAIN = new AuditChain("k".repeat(32).getBytes(StandardCharsets.UTF_8));
  private static final Instant T = Instant.parse("2026-12-24T10:00:00Z");

  /** {@code legacy} unchained rows, then {@code n} chained ones, written as the service writes them. */
  private static List<AuditChain.Row> journal(int legacy, int n) {
    List<AuditChain.Row> rows = new ArrayList<>();
    for (int i = 1; i <= legacy; i++) {
      rows.add(new AuditChain.Row(i, UUID.randomUUID(), null, null, "LOGIN", "SUCCESS", null, "null",
          T.plusSeconds(i), null, null));
    }
    String previous = CHAIN.genesis();
    for (int i = legacy + 1; i <= legacy + n; i++) {
      var draft = new AuditChain.Row(i, UUID.randomUUID(), UUID.randomUUID(), null, "ADMIN_ROLE_CHANGE", "SUCCESS",
          "c" + i, "{\"to\": \"AUDITOR\", \"from\": \"INVESTOR\"}", T.plusSeconds(i), previous, null);
      String link = CHAIN.link(previous, draft);
      rows.add(withLink(draft, previous, link));
      previous = link;
    }
    return rows;
  }

  private static AuditChain.Row withLink(AuditChain.Row r, String prev, String link) {
    return new AuditChain.Row(r.seq(), r.id(), r.actorUserId(), r.subjectUserId(), r.eventType(), r.outcome(),
        r.correlationId(), r.context(), r.createdAt(), prev, link);
  }

  @Test
  void anUntouchedJournalVerifiesAndNamesItsHead() {
    var v = CHAIN.verify(journal(2, 5));
    assertThat(v.intact()).isTrue();
    assertThat(v.beforeChain()).isEqualTo(2);
    assertThat(v.linked()).isEqualTo(5);
    assertThat(v.headSeq()).isEqualTo(7);
    assertThat(v.headTag()).hasSize(AuditChain.TAG_LENGTH);
  }

  @Test
  void aRewrittenRowIsDetected() {
    var rows = journal(0, 5);
    var r = rows.get(2);
    rows.set(2, new AuditChain.Row(r.seq(), r.id(), r.actorUserId(), r.subjectUserId(), r.eventType(), "FAILURE",
        r.correlationId(), r.context(), r.createdAt(), r.prevLink(), r.link()));
    var v = CHAIN.verify(rows);
    assertThat(v.intact()).isFalse();
    assertThat(v.broken()).singleElement().satisfies(b -> assertThat(b.seq()).isEqualTo(3));
  }

  @Test
  void aRowRemovedFromTheMiddleOrMovedIsDetected() {
    var removed = journal(0, 5);
    removed.remove(2);
    assertThat(CHAIN.verify(removed).broken()).extracting(AuditChain.Break::seq).containsExactly(4L);

    var moved = journal(0, 5);
    var third = moved.remove(2);
    moved.add(third);
    assertThat(CHAIN.verify(moved).intact()).isFalse();
  }

  @Test
  void theRetentionPurgeOfTheOldestRowsIsNotABreak() {
    var rows = journal(0, 6);
    var kept = new ArrayList<>(rows.subList(3, 6));
    assertThat(CHAIN.verify(kept).intact()).isTrue();
  }

  @Test
  void anUnchainedRowAfterTheChainStartedIsABreak() {
    var rows = journal(1, 3);
    rows.add(new AuditChain.Row(5, UUID.randomUUID(), null, null, "LOGIN", "SUCCESS", null, "null",
        T.plusSeconds(5), null, null));
    assertThat(CHAIN.verify(rows).broken()).extracting(AuditChain.Break::seq).containsExactly(5L);
  }

  @Test
  void anotherKeyCannotRebuildTheChain() {
    var rows = journal(0, 3);
    var forger = new AuditChain("x".repeat(32).getBytes(StandardCharsets.UTF_8));
    assertThat(forger.verify(rows).intact()).isFalse();
  }
}
