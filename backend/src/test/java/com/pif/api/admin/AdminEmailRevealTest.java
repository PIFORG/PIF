package com.pif.api.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pif.api.audit.AuditService;
import com.pif.api.auth.AuthService;
import com.pif.api.auth.AuthService.ClientMeta;
import com.pif.api.data.UserRow;
import com.pif.api.mail.MailService;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class AdminEmailRevealTest {

  private static UserRow row(UUID id, String email, String role) {
    return new UserRow(id, email, "Ada", "Lovelace", "hash", role, "BEGINNER", true, Instant.now(), "ACTIVE", 0, null,
        false, null, null, null, 0, null, Instant.now(), Instant.now(), null, null);
  }

  @Test
  void revealingAnEmailIsLoggedWithItsReasonAndNeverWithTheAddress() {
    UUID playerId = UUID.randomUUID();
    AdminRepository repo = mock(AdminRepository.class);
    when(repo.findLiveUser(playerId)).thenReturn(Optional.of(row(playerId, "player@example.org", "INVESTOR")));
    List<AuditService.Event> events = new ArrayList<>();
    AuditService audit = new AuditService(null, null) {
      @Override
      public void record(Event event) {
        events.add(event);
      }
    };
    AdminService service = new AdminService(repo, audit, mock(MailService.class), mock(AuthService.class), null,
        mock(PlatformTransactionManager.class));
    AuthUser admin = new AuthUser(row(UUID.randomUUID(), "admin@example.org", "ADMIN"), null);

    Map<String, Object> shown = service.revealEmail(admin, playerId, "Contacter le joueur", new ClientMeta(null, null,
        "corr-1"));

    assertThat(shown.get("email")).isEqualTo("player@example.org");
    assertThat(events).singleElement().satisfies(e -> {
      assertThat(e.eventType()).isEqualTo("PII_VIEW");
      assertThat(e.subjectUserId()).isEqualTo(playerId);
      assertThat(e.context()).containsEntry("reason", "Contacter le joueur").containsEntry("field", "email");
      assertThat(e.context().values()).doesNotContain("player@example.org");
    });
  }

  @Test
  void neitherTheGameMasterNorTheAuditorCanRevealAnEmail() {
    AdminService service = new AdminService(mock(AdminRepository.class), mock(AuditService.class),
        mock(MailService.class), mock(AuthService.class), null, mock(PlatformTransactionManager.class));
    for (String role : List.of("GAME_MASTER", "AUDITOR")) {
      AuthUser staff = new AuthUser(row(UUID.randomUUID(), "staff@example.org", role), null);
      assertThatThrownBy(() -> service.revealEmail(staff, UUID.randomUUID(), "Contacter le joueur",
          new ClientMeta(null, null, "c"))).isInstanceOf(ApiException.class);
    }
  }
}
