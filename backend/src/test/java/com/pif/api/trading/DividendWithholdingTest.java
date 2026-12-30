package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DividendWithholdingTest {

  @Test
  void aResidentIndividualReceivesTheDividendNetOfTenPercent() {
    assertThat(TradingRules.DIVIDEND_WITHHOLDING_RATE).isEqualTo(0.10);
    // BNA, détachement du 23/05/2022 : 100 titres × 0,800 DT = 80,000 DT brut, 8,000 DT retenus, 72,000 DT crédités.
    double gross = 100 * 800;
    assertThat(TradingRules.dividendWithholding(gross)).isEqualTo(8_000);
    assertThat(gross - TradingRules.dividendWithholding(gross)).isEqualTo(72_000);
  }

  @Test
  void theWithholdingIsRoundedToTheMillime() {
    // ADWYA : 7 titres × 0,080 DT = 0,560 DT brut → 0,056 DT retenus ; 3 titres × 0,215 DT = 0,645 → 0,065 (0,0645 arrondi).
    assertThat(TradingRules.dividendWithholding(560)).isEqualTo(56);
    assertThat(TradingRules.dividendWithholding(645)).isEqualTo(65);
  }
}
