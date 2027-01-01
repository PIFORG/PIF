package com.pif.api.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.pif.api.admin.AdminBootstrap.Decision;
import com.pif.api.data.UserRow;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AdminBootstrapTest {

  static UserRow account(String role, String status, boolean verified, Instant deletedAt) {
    Instant t = Instant.parse("2026-12-24T10:00:00Z");
    return new UserRow(UUID.randomUUID(), "ops@example.test", "Op", "Erator", "x", role, "BEGINNER", verified,
        verified ? t : null, status, 0, null, false, null, null, null, 1, deletedAt, t, t, null, null);
  }

  @Test
  void promotesAnActiveVerifiedAccountWhenThePlatformHasNoAdministrator() {
    assertEquals(Decision.PROMOTE,
        AdminBootstrap.decide("ops@example.test", Optional.of(account("INVESTOR", "ACTIVE", true, null)), 0));
  }

  @Test
  void neverCreatesASecondAdministratorFromConfiguration() {
    // once an admin exists, admins are named on screen with re-authentication, not by editing the configuration
    assertEquals(Decision.ADMIN_EXISTS,
        AdminBootstrap.decide("ops@example.test", Optional.of(account("INVESTOR", "ACTIVE", true, null)), 1));
  }

  @Test
  void refusesAnAccountThatHasNotProvedItsAddressOrIsNotActive() {
    assertEquals(Decision.NOT_ELIGIBLE,
        AdminBootstrap.decide("ops@example.test", Optional.of(account("INVESTOR", "ACTIVE", false, null)), 0));
    assertEquals(Decision.NOT_ELIGIBLE,
        AdminBootstrap.decide("ops@example.test", Optional.of(account("INVESTOR", "SUSPENDED", true, null)), 0));
    assertEquals(Decision.NOT_ELIGIBLE, AdminBootstrap.decide("ops@example.test",
        Optional.of(account("INVESTOR", "ACTIVE", true, Instant.parse("2026-12-01T00:00:00Z"))), 0));
  }

  @Test
  void doesNothingWithoutConfigurationOrForAnUnknownOrAlreadyAdminAccount() {
    assertEquals(Decision.NOT_CONFIGURED, AdminBootstrap.decide("", Optional.empty(), 0));
    assertEquals(Decision.NOT_CONFIGURED, AdminBootstrap.decide(null, Optional.empty(), 0));
    assertEquals(Decision.UNKNOWN_ACCOUNT, AdminBootstrap.decide("nobody@example.test", Optional.empty(), 0));
    assertEquals(Decision.ALREADY_ADMIN,
        AdminBootstrap.decide("ops@example.test", Optional.of(account("ADMIN", "ACTIVE", true, null)), 0));
  }
}
