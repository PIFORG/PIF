package com.pif.api.admin;

import com.pif.api.audit.AuditService;
import com.pif.api.data.AuthRepository;
import com.pif.api.data.Db;
import com.pif.api.data.UserRow;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * Designates the first administrator at start-up. The platform has no other way to create one: an admin can only be
 * named by another admin (with re-authentication), so the very first must come from the operator's configuration.
 *
 * <p>Rules, in order:
 * <ul>
 *   <li>{@code ADMIN_BOOTSTRAP_EMAIL} names an account that already exists: no password ever sits in configuration;</li>
 *   <li>the account is active, not deleted, and its email is verified (the person proved they own the address);</li>
 *   <li>it only acts while no other active administrator exists: once the platform has one, admins are named in the
 *       administration screen, and a later change to the configuration cannot create a second admin silently;</li>
 *   <li>the promotion bumps the account's security version, so sessions opened before it carry no admin right, and it
 *       is written to the audit log.</li>
 * </ul>
 * MFA is then demanded by the usual admin rules ({@code AUTH_ADMIN_MFA_REQUIRED}, always on in production).
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
  static final String ENV = "ADMIN_BOOTSTRAP_EMAIL";

  enum Decision { NOT_CONFIGURED, UNKNOWN_ACCOUNT, NOT_ELIGIBLE, ALREADY_ADMIN, ADMIN_EXISTS, PROMOTE }

  private final Environment env;
  private final AuthRepository users;
  private final AdminRepository admins;
  private final AuditService audit;

  public AdminBootstrap(Environment env, AuthRepository users, AdminRepository admins, AuditService audit) {
    this.env = env;
    this.users = users;
    this.admins = admins;
    this.audit = audit;
  }

  /** Pure rule, tested on its own. {@code otherActiveAdmins} excludes the designated account. */
  static Decision decide(String configuredEmail, Optional<UserRow> account, long otherActiveAdmins) {
    if (configuredEmail == null || configuredEmail.isBlank()) return Decision.NOT_CONFIGURED;
    if (account.isEmpty()) return Decision.UNKNOWN_ACCOUNT;
    UserRow u = account.get();
    if ("ADMIN".equals(u.role())) return Decision.ALREADY_ADMIN;
    if (u.deletedAt() != null || !"ACTIVE".equals(u.status()) || !u.emailVerified()) return Decision.NOT_ELIGIBLE;
    if (otherActiveAdmins > 0) return Decision.ADMIN_EXISTS;
    return Decision.PROMOTE;
  }

  @Override
  public void run(ApplicationArguments args) {
    String email = env.getProperty(ENV, "").trim();
    try {
      Optional<UserRow> account = email.isEmpty() ? Optional.empty() : users.findUserByEmail(email);
      long others = account.map(u -> admins.countOtherActiveAdmins(u.id())).orElse(0L);
      Decision d = decide(email, account, others);
      switch (d) {
        case NOT_CONFIGURED, ALREADY_ADMIN -> { }
        // the address is never written to the log, only the outcome
        case UNKNOWN_ACCOUNT -> log.warn("{} names no existing account: no administrator designated.", ENV);
        case NOT_ELIGIBLE -> log.warn("{} names an account that is not active with a verified email: ignored.", ENV);
        case ADMIN_EXISTS -> log.info("{} ignored: the platform already has an active administrator.", ENV);
        case PROMOTE -> {
          UserRow u = account.orElseThrow();
          admins.setRole(u.id(), "ADMIN", Db.now());
          Map<String, Object> context = new LinkedHashMap<>();
          context.put("from", u.role());
          context.put("to", "ADMIN");
          context.put("source", ENV);
          audit.record(new AuditService.Event("ADMIN_BOOTSTRAP", "SUCCESS", null, u.id(), null, context));
          log.info("First administrator designated from {} (audit event ADMIN_BOOTSTRAP).", ENV);
        }
      }
    } catch (DataAccessException e) {
      log.warn("Administrator bootstrap skipped: database unavailable.");
    }
  }
}
