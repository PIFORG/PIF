package com.pif.api.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LedgerChainTest {

  private static final LedgerChain CHAIN = new LedgerChain("c".repeat(32).getBytes(StandardCharsets.UTF_8));
  private static final UUID ACCOUNT = UUID.randomUUID();

  private static BankRepository.EntryRow line(int seq, long amount, long balance) {
    return new BankRepository.EntryRow(ACCOUNT, seq, UUID.nameUUIDFromBytes(("a" + seq).getBytes()), "DEPOSIT",
        amount, balance, "ligne " + seq, Instant.parse("2026-12-23T10:00:00Z"), null, "v1:sceau" + seq, null);
  }

  @Test
  void eachLinkDependsOnTheOneBefore() {
    String g = CHAIN.genesis(ACCOUNT);
    String l1 = CHAIN.link(g, line(1, 100, 100));
    assertEquals(l1, CHAIN.link(g, line(1, 100, 100)), "déterministe");
    assertNotEquals(l1, CHAIN.link(CHAIN.genesis(UUID.randomUUID()), line(1, 100, 100)), "autre compte");
    String l2 = CHAIN.link(l1, line(2, 50, 150));
    assertNotEquals(l2, CHAIN.link(g, line(2, 50, 150)), "le maillon dépend du précédent");
  }

  @Test
  void changingAnyColumnChangesTheLink() {
    String g = CHAIN.genesis(ACCOUNT);
    String l = CHAIN.link(g, line(1, 100, 100));
    BankRepository.EntryRow e = line(1, 100, 100);
    for (BankRepository.EntryRow changed : List.of(
        new BankRepository.EntryRow(e.accountId(), 2, e.adviceId(), e.kind(), 100, 100, e.label(), e.valueAt(), null,
            e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), e.kind(), 101, 101, e.label(), e.valueAt(), null,
            e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), e.kind(), 100, 101, e.label(), e.valueAt(), null,
            e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), "BUY", 100, 100, e.label(), e.valueAt(), null,
            e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), e.kind(), 100, 100, "autre", e.valueAt(), null,
            e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), e.kind(), 100, 100, e.label(),
            e.valueAt().plusMillis(1), null, e.signature(), null),
        new BankRepository.EntryRow(e.accountId(), 1, e.adviceId(), e.kind(), 100, 100, e.label(), e.valueAt(), null,
            "v1:autre", null))) {
      assertNotEquals(l, CHAIN.link(g, changed), changed.toString());
    }
  }

  @Test
  void replayGivesTheLastLink() {
    String l1 = CHAIN.link(CHAIN.genesis(ACCOUNT), line(1, 100, 100));
    String l2 = CHAIN.link(l1, line(2, 50, 150));
    assertEquals(l2, CHAIN.replay(ACCOUNT, List.of(line(1, 100, 100), line(2, 50, 150))));
    assertNotEquals(l2, CHAIN.replay(ACCOUNT, List.of(line(2, 50, 150))), "une ligne retirée change la fin");
  }

  @Test
  void anotherKeyGivesOtherLinksAndAShortKeyIsRefused() {
    LedgerChain other = new LedgerChain("z".repeat(32).getBytes(StandardCharsets.UTF_8));
    assertNotEquals(CHAIN.genesis(ACCOUNT), other.genesis(ACCOUNT));
    assertThrows(IllegalStateException.class,
        () -> new LedgerChain("c".repeat(31).getBytes(StandardCharsets.UTF_8)));
  }
}
