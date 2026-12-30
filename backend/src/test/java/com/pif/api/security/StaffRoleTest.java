package com.pif.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.security.StaffRole.Permission;
import org.junit.jupiter.api.Test;

class StaffRoleTest {

  @Test
  void whoeverChecksIsNotWhoeverActs() {
    // AC-5: the auditor reads the journals and acts on nothing; the game master acts and reads no journal
    for (Permission p : new Permission[] {Permission.RUN_GAME, Permission.MANAGE_ACCOUNTS,
        Permission.MANAGE_REFERENCE_DATA, Permission.MANAGE_MODELS}) {
      assertThat(StaffRole.can("AUDITOR", p)).as(p.name()).isFalse();
    }
    assertThat(StaffRole.can("AUDITOR", Permission.VIEW_AUDIT)).isTrue();
    assertThat(StaffRole.can("GAME_MASTER", Permission.VIEW_AUDIT)).isFalse();
    assertThat(StaffRole.can("GAME_MASTER", Permission.VIEW_OPERATIONS)).isFalse();
  }

  @Test
  void theGameMasterNeverManagesAccounts() {
    assertThat(StaffRole.can("GAME_MASTER", Permission.MANAGE_ACCOUNTS)).isFalse();
    assertThat(StaffRole.can("GAME_MASTER", Permission.RUN_GAME)).isTrue();
    assertThat(StaffRole.can("GAME_MASTER", Permission.VIEW_PLAYERS)).isTrue();
  }

  @Test
  void aPlayerIsNotStaffAndHoldsNothing() {
    assertThat(StaffRole.isStaff("INVESTOR")).isFalse();
    assertThat(StaffRole.permissions("INVESTOR")).isEmpty();
    assertThat(StaffRole.can(null, Permission.VIEW_GAME)).isFalse();
    assertThat(StaffRole.permissions("ADMIN")).hasSize(Permission.values().length);
  }
}
