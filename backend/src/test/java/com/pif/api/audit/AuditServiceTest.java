package com.pif.api.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditServiceTest {

  @Test
  @SuppressWarnings("unchecked")
  void secretsNeverReachTheJournalEvenNested() {
    Map<String, Object> context = Map.of(
        "reason", "changement",
        "password", "Bourse-2026!",
        "refreshToken", "abc",
        "nested", Map.of("mfaSecret", "JBSWY3DP", "passwordHash", "$argon2id$x", "status", "ACTIVE"),
        "list", List.of(Map.of("recoveryCode", "1234-5678", "role", "USER")));
    Map<String, Object> clean = (Map<String, Object>) AuditService.sanitize(context);
    assertEquals(Map.of("reason", "changement", "nested", Map.of("status", "ACTIVE"),
        "list", List.of(Map.of("role", "USER"))), clean);
  }
}
