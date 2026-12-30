package com.pif.api.audit;

import com.pif.api.config.PifProperties;
import com.pif.api.crypto.TokenCrypto;
import com.pif.api.data.Db;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ClientIp;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The trace of every cash movement (cahier PIF § 4, traçabilité): who caused it, when, from which address and
 * session, on which compte-titres, for how much. Written in the same transaction as the movement: there is no
 * movement without its trace, and a movement that is rolled back leaves none.
 * <ul>
 *   <li><b>who</b>: the signed-in player whose request caused the movement ({@code actor_user_id}); the holder of the
 *   compte-titres is the subject. A movement no request caused (a dividend paid by the game clock, an order filled
 *   later by the engine) has the origin {@code SYSTEM} and no actor;</li>
 *   <li><b>from where</b>: the address as an HMAC digest with the server's pepper, the same digest the sessions keep.
 *   Two movements from the same address have the same digest; the address itself is never stored (RGPD art. 4 § 5,
 *   pseudonymisation). The session id leads to the device the player signed in with.</li>
 * </ul>
 * A refused money operation is traced too, after the rollback, by {@link #recordRefusal}: the bank's refusals, and
 * the courtier's own (cash or position short, PEA withdrawal) — repeated refusals are what a check for misuse looks at.
 */
@Component
public class MoneyTrail {

  public static final String EVENT = "CASH_MOVEMENT";
  public static final String REFUSED_EVENT = "CASH_MOVEMENT_REFUSED";
  /** Request attribute holding the movement being written, for the refusal trace. */
  static final String ATTEMPT = "pif.cashAttempt";
  /** Refusals of a money operation, by the bank or by the courtier's own checks. */
  public static final java.util.Set<String> REFUSALS = java.util.Set.of("BANK_REFUSED", "BANK_SIGNATURE_INVALID",
      "BANK_ADVICE_CONFLICT", "BANK_CURRENCY_MISMATCH", "INSUFFICIENT_CASH", "INSUFFICIENT_POSITION",
      "PEA_WITHDRAWAL");
  private static final java.util.regex.Pattern PORTFOLIO_IN_PATH =
      java.util.regex.Pattern.compile("/portfolios/([0-9a-fA-F-]{36})");

  private final PifProperties props;
  private final AuditService audit;

  public MoneyTrail(PifProperties props, AuditService audit) {
    this.props = props;
    this.audit = audit;
  }

  /** What the trace says about one movement. */
  public record Movement(UUID portfolioId, UUID holderId, String currency, String type, long amountMillimes,
      UUID adviceId, UUID executionId, Instant valueAt) {}

  /**
   * Writes the trace of a movement, in the caller's transaction. Unlike {@link AuditService#record}, a failure here is
   * not swallowed: the movement is rolled back with it.
   */
  public void record(Movement m) {
    Origin origin = origin();
    Map<String, Object> context = context(m, origin);
    if (origin.request() != null) origin.request().setAttribute(ATTEMPT, Map.of("movement", m, "context", context));
    audit.append(new AuditService.Event(EVENT, "SUCCESS", origin.actor(), m.holderId(), null, context));
  }

  /** Remembers the movement about to be written, so that a refusal can be traced after the rollback. */
  public void attempt(Movement m) {
    Origin origin = origin();
    if (origin.request() != null) origin.request().setAttribute(ATTEMPT, Map.of("movement", m,
        "context", context(m, origin)));
  }

  /**
   * Called once the transaction is rolled back, when the bank refused the movement: records the attempt with the
   * bank's answer. Its own small write, outside the rolled-back transaction.
   */
  @SuppressWarnings("unchecked")
  public void recordRefusal(HttpServletRequest req, String code) {
    if (code == null || !REFUSALS.contains(code)) return;
    Origin origin = origin();
    Map<String, Object> context;
    UUID subject;
    if (req.getAttribute(ATTEMPT) instanceof Map<?, ?> attempt) {
      // refused while being written: the movement is known in full
      Movement m = (Movement) attempt.get("movement");
      context = new LinkedHashMap<>((Map<String, Object>) attempt.get("context"));
      subject = m.holderId();
    } else {
      // refused before: the request says who, from where and on which compte-titres
      context = new LinkedHashMap<>();
      context.put("origin", origin.actor() != null ? "PLAYER" : "SYSTEM");
      java.util.regex.Matcher pm = PORTFOLIO_IN_PATH.matcher(req.getRequestURI());
      if (pm.find()) context.put("portfolioId", pm.group(1).toLowerCase(java.util.Locale.ROOT));
      if (origin.sessionId() != null) context.put("sessionId", origin.sessionId().toString());
      if (origin.ipDigest() != null) context.put("ipDigest", origin.ipDigest());
      context.put("route", origin.route());
      subject = origin.actor();
    }
    context.put("refusal", code);
    audit.record(new AuditService.Event(REFUSED_EVENT, "DENIED", origin.actor(), subject, null, context));
  }

  private record Origin(HttpServletRequest request, UUID actor, UUID sessionId, String ipDigest, String route) {}

  private Origin origin() {
    if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
      return new Origin(null, null, null, null, null);
    }
    HttpServletRequest req = attrs.getRequest();
    AuthUser user = req.getAttribute(AuthUser.ATTRIBUTE) instanceof AuthUser u ? u : null;
    String ip = TokenCrypto.digestIp(ClientIp.of(req, props), props.ipHashPepper());
    return new Origin(req, user == null ? null : user.id(), user == null ? null : user.sessionId(), ip,
        req.getMethod() + " " + req.getRequestURI());
  }

  private static Map<String, Object> context(Movement m, Origin o) {
    Map<String, Object> c = new LinkedHashMap<>();
    c.put("origin", o.actor() != null ? "PLAYER" : "SYSTEM");
    c.put("portfolioId", m.portfolioId().toString());
    c.put("type", m.type());
    c.put("amountMillimes", m.amountMillimes());
    c.put("currency", m.currency());
    c.put("adviceId", m.adviceId().toString());
    if (m.executionId() != null) c.put("executionId", m.executionId().toString());
    c.put("valueAt", Db.iso(m.valueAt()));
    if (o.sessionId() != null) c.put("sessionId", o.sessionId().toString());
    if (o.ipDigest() != null) c.put("ipDigest", o.ipDigest());
    if (o.route() != null) c.put("route", o.route());
    return c;
  }
}
