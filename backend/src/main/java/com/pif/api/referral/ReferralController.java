package com.pif.api.referral;

import com.pif.api.security.AuthUser;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/referrals")
@Throttle(limit = 60, ttlSeconds = 60)
@Tag(name = "Referrals")
public class ReferralController {
  private final ReferralService referrals;

  public ReferralController(ReferralService referrals) {
    this.referrals = referrals;
  }

  @GetMapping("/me")
  @Operation(summary = "My referral code and referees", description = "Creates the code on first call; referees are "
      + "shown by first name and status only.")
  public Map<String, Object> mine(HttpServletRequest req) {
    return referrals.mine(AuthUser.from(req));
  }
}
