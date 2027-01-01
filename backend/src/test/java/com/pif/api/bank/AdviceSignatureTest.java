package com.pif.api.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdviceSignatureTest {

  private static final AdviceSignature SEAL = new AdviceSignature("k".repeat(32).getBytes(StandardCharsets.UTF_8));
  private static final Bank.Advice ADVICE = new Bank.Advice(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
      "TND", "DEPOSIT", 100_000, "Apport", Instant.parse("2026-12-23T10:00:00.123Z"));

  @Test
  void theSameAdviceAlwaysGetsTheSameSeal() {
    String seal = SEAL.sign(ADVICE);
    assertTrue(seal.startsWith("v1:"));
    assertEquals(46, seal.length(), "v1: + 32 octets en base64url");
    assertEquals(seal, SEAL.sign(ADVICE));
    assertTrue(SEAL.verify(ADVICE, seal));
  }

  @Test
  void changingAnyFieldBreaksTheSeal() {
    String seal = SEAL.sign(ADVICE);
    UUID other = UUID.randomUUID();
    Bank.Advice a = ADVICE;
    for (Bank.Advice changed : List.of(
        new Bank.Advice(other, a.portfolioId(), a.holderId(), a.currency(), a.kind(), a.amount(), a.label(), a.valueAt()),
        new Bank.Advice(a.adviceId(), other, a.holderId(), a.currency(), a.kind(), a.amount(), a.label(), a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), other, a.currency(), a.kind(), a.amount(), a.label(), a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), a.holderId(), "EUR", a.kind(), a.amount(), a.label(), a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), "DIVIDEND", a.amount(), a.label(),
            a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), a.kind(), 100_001, a.label(),
            a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), a.kind(), a.amount(), "Apport.",
            a.valueAt()),
        new Bank.Advice(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), a.kind(), a.amount(), a.label(),
            a.valueAt().plusMillis(1)))) {
      assertFalse(SEAL.verify(changed, seal), changed.toString());
    }
  }

  @Test
  void anotherKeyGivesAnotherSeal() {
    AdviceSignature other = new AdviceSignature("z".repeat(32).getBytes(StandardCharsets.UTF_8));
    assertNotEquals(SEAL.sign(ADVICE), other.sign(ADVICE));
    assertFalse(SEAL.verify(ADVICE, other.sign(ADVICE)));
    assertFalse(SEAL.verify(ADVICE, null));
  }

  @Test
  void theSealCoversTheDateAsTheBankKeepsIt() {
    // the bank keeps the value date to the millisecond: a sub-millisecond difference is the same date
    Bank.Advice finer = new Bank.Advice(ADVICE.adviceId(), ADVICE.portfolioId(), ADVICE.holderId(), "TND", "DEPOSIT",
        100_000, "Apport", ADVICE.valueAt().plusNanos(400_000));
    assertEquals(SEAL.sign(ADVICE), SEAL.sign(finer));
  }

  @Test
  void aShortKeyIsRefused() {
    assertThrows(IllegalStateException.class,
        () -> new AdviceSignature("k".repeat(31).getBytes(StandardCharsets.UTF_8)));
  }
}
