package com.pif.api.trading;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CouponWithholdingTest {

  @Test
  void aResidentIndividualReceivesTheCouponNetOfTwentyPercent() {
    // Code de l'IRPP et de l'IS, art. 52-I-c: 20 % on capital income. BTA 7 % juillet 2028, coupon du 10/07/2023:
    // 10 titres × 70,000 DT = 700,000 DT brut, 140,000 DT retenus, 560,000 DT crédités.
    assertThat(TradingRules.COUPON_WITHHOLDING_RATE).isEqualTo(0.20);
    double gross = 10 * 70_000;
    assertThat(TradingRules.couponWithholding(gross)).isEqualTo(140_000);
    // a first coupon of 36 days: 7,644 DT a bond → 1,529 DT withheld (1,5288 rounded to the millime)
    assertThat(TradingRules.couponWithholding(7_644)).isEqualTo(1_529);
  }

  @Test
  void bondsPayTheBoursesCeilingOnOtherSecurities() {
    // 0,05 % for the buyer and the seller of « autres titres » admitted to the listing
    assertThat(TradingRules.FEE_SCHEDULES.get("BOND").feeBps()).isEqualTo(5.0);
  }
}
