package com.pif.api.bank;

import com.pif.api.config.PifProperties;
import com.pif.api.data.Db;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The seal on each cash advice: HMAC-SHA256 (RFC 2104, FIPS 198-1) over every field of the advice, with a key the
 * courtier and the bank share and that never enters the database. The same scheme as SWIFT's « Local Authentication »
 * between a back-office and its SWIFT interface.
 * <ul>
 *   <li>the bank books an advice only if its seal is right: an advice altered on the way, or not issued by the
 *   courtier, is refused;</li>
 *   <li>the seal is kept with the bank's entry, so the reconciliation can check every line again: a line written
 *   straight into the database, without the key, is caught.</li>
 * </ul>
 * The key must be at least 32 bytes, the output length of SHA-256 (RFC 2104 § 3: shorter keys are « strongly
 * discouraged »).
 */
@Component
public class AdviceSignature {

  private static final String VERSION = "v1";

  private final SecretKeySpec key;

  @Autowired
  public AdviceSignature(PifProperties props) {
    this(props.bankAdviceKey().getBytes(StandardCharsets.UTF_8));
  }

  public AdviceSignature(byte[] key) {
    if (key == null || key.length < 32) {
      throw new IllegalStateException("BANK_ADVICE_HMAC_KEY must be at least 32 bytes (RFC 2104 § 3)");
    }
    this.key = new SecretKeySpec(key.clone(), "HmacSHA256");
  }

  /** The date as the bank keeps it: to the millisecond, the precision of {@code bank.entries.value_at}. */
  static Instant valueDate(Instant valueAt) {
    return valueAt.truncatedTo(ChronoUnit.MILLIS);
  }

  public String sign(Bank.Advice a) {
    return sign(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), a.kind(), a.amount(), a.label(),
        a.valueAt());
  }

  public boolean verify(Bank.Advice a, String signature) {
    return verify(a.adviceId(), a.portfolioId(), a.holderId(), a.currency(), a.kind(), a.amount(), a.label(),
        a.valueAt(), signature);
  }

  boolean verify(UUID adviceId, UUID portfolioId, UUID holderId, String currency, String kind, long amount,
      String label, Instant valueAt, String signature) {
    if (signature == null) return false;
    byte[] expected = sign(adviceId, portfolioId, holderId, currency, kind, amount, label, valueAt)
        .getBytes(StandardCharsets.US_ASCII);
    return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII)); // constant time
  }

  String sign(UUID adviceId, UUID portfolioId, UUID holderId, String currency, String kind, long amount,
      String label, Instant valueAt) {
    // one field per line, in a fixed order; the label, the only free text, comes last
    String message = String.join("\n", "pif-bank-advice-" + VERSION, adviceId.toString(), portfolioId.toString(),
        holderId.toString(), currency, kind, Long.toString(amount), Db.iso(valueDate(valueAt)),
        label == null ? "" : label);
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(key);
      byte[] tag = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
      return VERSION + ":" + Base64.getUrlEncoder().withoutPadding().encodeToString(tag);
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC-SHA256 unavailable", e);
    }
  }
}
