package com.pif.api.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReconciliationTest {

  private static BankRepository.ReconciliationRow row(Long bank, Long cash, Long ledger, long bankN, long brokerN) {
    return new BankRepository.ReconciliationRow(UUID.randomUUID(), "TND", bank, cash, ledger, bankN, brokerN);
  }

  @Test
  void agreeingSidesHaveNoGap() {
    assertNull(Reconciliation.problem(row(1_000L, 1_000L, 1_000L, 3, 3)));
  }

  @Test
  void eachKindOfGapIsNamed() {
    assertEquals("MISSING_IN_BANK", Reconciliation.problem(row(null, 1_000L, 1_000L, 0, 1)));
    assertEquals("MISSING_IN_BROKER", Reconciliation.problem(row(1_000L, null, null, 1, 0)));
    assertEquals("ENTRY_COUNT_MISMATCH", Reconciliation.problem(row(1_000L, 1_000L, 1_000L, 2, 3)));
    // one thousandth of difference is a gap
    assertEquals("AMOUNT_MISMATCH", Reconciliation.problem(row(1_001L, 1_000L, 1_000L, 3, 3)));
    assertEquals("AMOUNT_MISMATCH", Reconciliation.problem(row(1_000L, 1_000L, 999L, 3, 3)));
  }
}
