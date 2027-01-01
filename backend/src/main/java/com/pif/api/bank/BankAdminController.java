package com.pif.api.bank;

import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import com.pif.api.web.RouteAnnotations.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The courtier / bank reconciliation, for the administrator and the auditor. Role checked by the interceptor and here again. */
@RestController
@RequestMapping("/admin/bank")
@Roles({"ADMIN", "AUDITOR"})
@Tag(name = "Banque")
public class BankAdminController {

  private final Reconciliation reconciliation;

  public BankAdminController(Reconciliation reconciliation) {
    this.reconciliation = reconciliation;
  }

  @GetMapping("/reconciliation")
  @Operation(summary = "Courtier / bank reconciliation",
      description = "For every compte-titres: bank balance, courtier cash and ledger sum, entry counts; lists gaps.")
  public Map<String, Object> reconciliation(HttpServletRequest req) {
    AuthUser actor = AuthUser.from(req);
    if (!com.pif.api.security.StaffRole.can(actor.user().role(),
        com.pif.api.security.StaffRole.Permission.VIEW_OPERATIONS) || !"ACTIVE".equals(actor.user().status())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", com.pif.api.web.Messages.get("forbidden.admin_required"));
    }
    return reconciliation.runBy(actor.user().id());
  }
}
