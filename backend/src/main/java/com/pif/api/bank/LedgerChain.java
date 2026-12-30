package com.pif.api.bank;

import com.pif.api.config.PifProperties;
import com.pif.api.data.Db;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The bank's statement as a chain, one chain per account: each line carries a link, HMAC-SHA256 of the previous link
 * and of every column of the line (number, advice, amount, balance, label, date, seal). Removing, reordering or
 * rewriting a line breaks every link after it. This is the keyed hash chain of tamper-evident logs (Schneier and Kelsey,
 * « Secure audit logs to support computer forensics », ACM TISSEC 1999; Crosby and Wallach, USENIX Security 2009).
 * <p>The key belongs to the bank alone and stays out of the database: whoever can write to the database cannot
 * rebuild the links after a change. Lines written before the chain existed (migration V18) have no link of their own;
 * the first link of the account is computed by replaying them, so they are covered too.
 */
@Component
public class LedgerChain {

  private static final String VERSION = "v1";

  private final SecretKeySpec key;

  @Autowired
  public LedgerChain(PifProperties props) {
    this(props.bankLedgerKey().getBytes(StandardCharsets.UTF_8));
  }

  public LedgerChain(byte[] key) {
    if (key == null || key.length < 32) {
      throw new IllegalStateException("BANK_LEDGER_KEY must be at least 32 bytes (RFC 2104 § 3)");
    }
    this.key = new SecretKeySpec(key.clone(), "HmacSHA256");
  }

  /** The value before the first line of an account: different for every account. */
  public String genesis(UUID accountId) {
    return mac("pif-bank-ledger-" + VERSION + "\ngenesis\n" + accountId);
  }

  /** The link of one line, from the link before it. */
  public String link(String previous, BankRepository.EntryRow e) {
    String message = String.join("\n", "pif-bank-ledger-" + VERSION, previous, e.accountId().toString(),
        Integer.toString(e.seq()), e.adviceId().toString(), e.kind(), Long.toString(e.amount()),
        Long.toString(e.balanceAfter()), Db.iso(e.valueAt()), e.signature() == null ? "" : e.signature(),
        e.label() == null ? "" : e.label());
    return mac(message);
  }

  /** The link after the last of {@code oldestFirst}, replayed from the start of the account. */
  public String replay(UUID accountId, List<BankRepository.EntryRow> oldestFirst) {
    String running = genesis(accountId);
    for (BankRepository.EntryRow e : oldestFirst) running = link(running, e);
    return running;
  }

  public static boolean same(String a, String b) {
    return a != null && b != null
        && MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
  }

  private String mac(String message) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(key);
      return VERSION + ":" + Base64.getUrlEncoder().withoutPadding()
          .encodeToString(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("HMAC-SHA256 unavailable", e);
    }
  }
}
