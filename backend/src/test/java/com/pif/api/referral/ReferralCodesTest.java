package com.pif.api.referral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.auth.AuthDtos;
import com.pif.api.web.ApiException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ReferralCodesTest {

  @Test
  void generatedCodesAreValidAndVaried() {
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < 1_000; i++) {
      String code = ReferralCodes.generate();
      assertThat(ReferralCodes.isValid(code)).isTrue();
      assertThat(code).doesNotContain("I", "O", "0", "1");
      seen.add(code);
    }
    assertThat(seen).hasSize(1_000);
  }

  @Test
  void normalizationAcceptsWhatPeopleType() {
    assertThat(ReferralCodes.normalize(" ab3d-ef7h ")).isEqualTo("AB3DEF7H");
    assertThat(ReferralCodes.isValid("AB3DEF7H")).isTrue();
    assertThat(ReferralCodes.isValid("AB3DEF71")).isFalse();
    assertThat(ReferralCodes.isValid("AB3DEF7")).isFalse();
  }

  private static Map<String, Object> registration(Object code) {
    Map<String, Object> body = new HashMap<>();
    body.put("firstName", "Amel");
    body.put("lastName", "Ben Salah");
    body.put("email", "amel@example.test");
    body.put("password", "Correct-horse-42!");
    if (code != null) body.put("referralCode", code);
    return body;
  }

  @Test
  void registrationCarriesAnOptionalNormalizedCode() {
    assertThat(AuthDtos.register(registration(null)).referralCode()).isNull();
    assertThat(AuthDtos.register(registration("  ")).referralCode()).isNull();
    assertThat(AuthDtos.register(registration("ab3d-ef7h")).referralCode()).isEqualTo("AB3DEF7H");
    assertThatThrownBy(() -> AuthDtos.register(registration("BONJOUR1"))).isInstanceOf(ApiException.class);
  }

  @Test
  void rewardRulesAreBounded() {
    assertThat(ReferralService.REWARD_POINTS * ReferralService.MAX_REWARDED).isEqualTo(200);
  }
}
