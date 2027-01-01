package com.pif.api.audit;

import com.pif.api.config.PifProperties;
import com.pif.api.data.Db;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The security journal as one keyed hash chain, the construction of the bank's statement ({@code bank.LedgerChain}):
 * each row carries the link of the row before it and its own link, HMAC-SHA256 of that previous link and of every
 * column (Schneier and Kelsey, ACM TISSEC 1999; Crosby and Wallach, USENIX Security 2009). The key stays out of the
 * database (CNIL recommandation 2021-122 § 12: journals protected against modification).
 *
 * <p>What the verification can and cannot tell:
 * <ul>
 *   <li>a row rewritten, removed from the middle or moved: detected (its link, or the next row's previous link, no
 *       longer matches);</li>
 *   <li>the oldest rows purged after one year: expected; verification starts at the oldest row kept and checks that
 *       row's own link against the previous link it carries;</li>
 *   <li>the newest rows removed: not visible from the chain alone; the nightly check therefore writes the head (number
 *       and short tag of the last link) to the job journal, against which a shorter chain shows.</li>
 * </ul>
 */
@org.springframework.stereotype.Component
public final class AuditChain {

  private static final String VERSION = "v1";
  /** Characters of a link shown on screen: enough to compare two heads, not to forge one. */
  public static final int TAG_LENGTH = 12;

  /** One stored row, as read back; {@code context} is PostgreSQL's own text of the jsonb value. */
  public record Row(long seq, UUID id, UUID actorUserId, UUID subjectUserId, String eventType, String outcome,
      String correlationId, String context, Instant createdAt, String prevLink, String link) {}

  public record Break(long seq, String reason) {}

  public record Verification(int rows, int beforeChain, int linked, List<Break> broken, Long headSeq, String headTag) {
    public boolean intact() {
      return broken.isEmpty();
    }

    public Map<String, Object> json() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("intact", intact());
      m.put("rows", rows);
      m.put("beforeChain", beforeChain);
      m.put("linked", linked);
      m.put("broken", broken.stream().map(b -> Map.of("seq", b.seq(), "reason", b.reason())).toList());
      m.put("headSeq", headSeq);
      m.put("headTag", headTag);
      return m;
    }
  }

  private final SecretKeySpec key;

  @org.springframework.beans.factory.annotation.Autowired
  public AuditChain(PifProperties props) {
    this(props.auditChainKey());
  }

  public AuditChain(byte[] key) {
    if (key == null || key.length < 32) throw new IllegalStateException("audit chain key must be at least 32 bytes");
    this.key = new SecretKeySpec(key.clone(), "HmacSHA256");
  }

  /** The previous link of the very first chained row. */
  public String genesis() {
    return mac("pif-audit-" + VERSION + "\ngenesis");
  }

  /** The link of {@code r} after {@code previous}: every column, in a fixed order, separated by line feeds. */
  public String link(String previous, Row r) {
    return mac(String.join("\n", "pif-audit-" + VERSION, previous, Long.toString(r.seq()), r.id().toString(),
        text(r.actorUserId()), text(r.subjectUserId()), r.eventType(), r.outcome(), r.correlationId() == null ? ""
            : r.correlationId(), r.context() == null ? "" : r.context(), Db.iso(r.createdAt())));
  }

  /** Pure over the rows, oldest first. */
  public Verification verify(List<Row> oldestFirst) {
    List<Break> broken = new ArrayList<>();
    int before = 0;
    int linked = 0;
    String expectedPrevious = null; // unknown before the first chained row kept (older ones may have been purged)
    boolean chainStarted = false;
    for (Row r : oldestFirst) {
      if (r.link() == null) {
        if (chainStarted) broken.add(new Break(r.seq(), "ligne sans maillon après le début du chaînage"));
        else before++;
        continue;
      }
      // the first chained row starts from the origin when nothing chained can have been purged before it: rows from
      // before the chain are still there, or it is the very first row written
      if (!chainStarted && (before > 0 || r.seq() == 1) && !same(r.prevLink(), genesis())) {
        broken.add(new Break(r.seq(), "premier maillon qui ne part pas de l'origine"));
      }
      chainStarted = true;
      if (expectedPrevious != null && !same(r.prevLink(), expectedPrevious)) {
        broken.add(new Break(r.seq(), "maillon précédent différent : une ligne a été retirée ou déplacée avant"));
      }
      if (!same(r.link(), link(r.prevLink(), r))) {
        broken.add(new Break(r.seq(), "contenu modifié depuis son écriture"));
      }
      expectedPrevious = r.link();
      linked++;
    }
    Row head = oldestFirst.isEmpty() ? null : oldestFirst.get(oldestFirst.size() - 1);
    return new Verification(oldestFirst.size(), before, linked, broken, head == null ? null : head.seq(),
        head == null || head.link() == null ? null : tag(head.link()));
  }

  public static String tag(String link) {
    String body = link.startsWith(VERSION + ":") ? link.substring(VERSION.length() + 1) : link;
    return body.substring(0, Math.min(TAG_LENGTH, body.length()));
  }

  private static boolean same(String a, String b) {
    return a != null && b != null && java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),
        b.getBytes(StandardCharsets.US_ASCII));
  }

  private static String text(UUID id) {
    return id == null ? "" : id.toString();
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
