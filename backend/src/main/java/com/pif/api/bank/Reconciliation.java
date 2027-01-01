package com.pif.api.bank;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * End-of-day check between the courtier and the bank: for every compte-titres, the bank's balance must equal the
 * courtier's cash and the sum of its ledger, and every movement the courtier recorded must be in the bank's statement
 * with the same amount. Real firms do it every business day (EU: « rapprochements réguliers », directive déléguée
 * 2017/593 art. 2 ; Tunisie : registres arrêtés chaque jour, décret 99-2478 art. 70). A gap is reported, never fixed
 * by editing a line: the correction would be a new, opposite movement.
 * <p>It also checks the seal of every bank line ({@link AdviceSignature}): a line written without the key — straight
 * into the database — is reported. Lines booked before the seals existed (migration V17) are counted apart.
 * <p>Last, it walks the chain of every account ({@link LedgerChain}): a line removed, moved or rewritten breaks the
 * links after it. The result ends with a fingerprint of the heads of all chains; written to the log each night, it
 * lets a later check see whether lines were cut off the end.
 */
@Service
public class Reconciliation {

  private static final Logger log = LoggerFactory.getLogger(Reconciliation.class);

  private final BankRepository repo;
  private final AdviceSignature signatures;
  private final LedgerChain chain;

  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.ops.JobJournal journal;

  /** How a reconciliation reads in the job journal: balanced, or the counts of what does not match. */
  public static com.pif.api.ops.JobJournal.Outcome outcome(Map<String, Object> result) {
    int accounts = ((Number) result.get("accounts")).intValue();
    int gaps = ((List<?>) result.get("gaps")).size();
    long unmatched = ((Number) result.get("unmatchedAdvices")).longValue();
    int seals = ((List<?>) ((Map<?, ?>) result.get("seals")).get("invalid")).size();
    int chains = ((List<?>) ((Map<?, ?>) result.get("chain")).get("broken")).size();
    long problems = gaps + unmatched + seals + chains;
    String message = problems == 0 ? accounts + " comptes, aucun écart"
        : "écarts " + gaps + ", avis non appariés " + unmatched + ", sceaux invalides " + seals
            + ", chaînes rompues " + chains;
    return new com.pif.api.ops.JobJournal.Outcome(problems == 0 ? "SUCCESS" : "PARTIAL", (long) accounts,
        null, problems, message);
  }

  /** Run on demand by an administrator: same check, recorded as a manual run in the job journal. */
  public Map<String, Object> runBy(java.util.UUID actorId) {
    Map<String, Object>[] holder = new Map[1];
    if (journal == null) return run();
    journal.run("BANK_RECONCILIATION", "MANUAL", actorId, () -> {
      holder[0] = run();
      return outcome(holder[0]);
    });
    if (holder[0] == null) throw new IllegalStateException("reconciliation failed: see the job journal");
    return holder[0];
  }

  public Reconciliation(BankRepository repo, AdviceSignature signatures, LedgerChain chain) {
    this.repo = repo;
    this.signatures = signatures;
    this.chain = chain;
  }

  public Map<String, Object> run() {
    List<Map<String, Object>> gaps = new ArrayList<>();
    int accounts = 0;
    for (BankRepository.ReconciliationRow r : repo.reconciliation()) {
      accounts++;
      String problem = problem(r);
      if (problem == null) continue;
      Map<String, Object> gap = new LinkedHashMap<>();
      gap.put("portfolioId", r.portfolioId().toString());
      gap.put("currency", r.currency());
      gap.put("problem", problem);
      gap.put("bankBalance", r.bankBalance());
      gap.put("brokerCash", r.brokerCash());
      gap.put("brokerLedger", r.brokerLedger());
      gap.put("bankEntries", r.bankEntries());
      gap.put("brokerEntries", r.brokerEntries());
      gaps.add(gap);
    }
    long unmatched = repo.unmatchedAdvices();
    int sealed = 0;
    int beforeSeals = 0;
    List<Map<String, Object>> broken = new ArrayList<>();
    for (BankRepository.SealedEntry e : repo.sealedEntries()) {
      if (e.signature() == null) {
        beforeSeals++;
        continue;
      }
      if (signatures.verify(e.adviceId(), e.portfolioId(), e.holderId(), e.currency(), e.kind(), e.amount(),
          e.label(), e.valueAt(), e.signature())) {
        sealed++;
      } else {
        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("adviceId", e.adviceId().toString());
        bad.put("portfolioId", e.portfolioId().toString());
        broken.add(bad);
      }
    }
    Map<String, Object> seals = new LinkedHashMap<>();
    seals.put("valid", sealed);
    seals.put("beforeSeals", beforeSeals);
    seals.put("invalid", broken);
    Map<String, Object> links = chain();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("accounts", accounts);
    m.put("unmatchedAdvices", unmatched);
    m.put("gaps", gaps);
    m.put("seals", seals);
    m.put("chain", links);
    m.put("balanced", gaps.isEmpty() && unmatched == 0 && broken.isEmpty()
        && ((List<?>) links.get("broken")).isEmpty());
    return m;
  }

  /** Walks every account's chain from its first line; reports the first broken line of each account. */
  private Map<String, Object> chain() {
    Map<java.util.UUID, java.util.UUID> portfolios = repo.portfolioByAccount();
    java.util.TreeMap<String, String> heads = new java.util.TreeMap<>();
    List<Map<String, Object>> brokenChains = new ArrayList<>();
    int linked = 0;
    java.util.UUID current = null;
    String running = null;
    int expectedSeq = 0;
    boolean broken = false;
    for (BankRepository.EntryRow e : repo.allEntriesInOrder()) {
      if (!e.accountId().equals(current)) {
        if (current != null) heads.put(current.toString(), running);
        current = e.accountId();
        running = chain.genesis(current);
        expectedSeq = 1;
        broken = false;
      }
      running = chain.link(running, e);
      if (broken) {
        expectedSeq++;
        continue;
      }
      boolean wrong = e.seq() != expectedSeq || (e.chain() != null && !LedgerChain.same(e.chain(), running));
      if (wrong) {
        broken = true;
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("portfolioId", String.valueOf(portfolios.get(e.accountId())));
        b.put("firstBrokenSeq", e.seq());
        brokenChains.add(b);
      } else if (e.chain() != null) {
        linked++;
      }
      expectedSeq++;
    }
    if (current != null) heads.put(current.toString(), running);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("linked", linked);
    m.put("broken", brokenChains);
    m.put("fingerprint", fingerprint(heads));
    return m;
  }

  /** SHA-256 of every account's last link, in a fixed order: one value that sums up the whole statement. */
  static String fingerprint(java.util.SortedMap<String, String> heads) {
    try {
      java.security.MessageDigest sha = java.security.MessageDigest.getInstance("SHA-256");
      heads.forEach((account, head) -> sha.update((account + "=" + head + "\n")
          .getBytes(java.nio.charset.StandardCharsets.UTF_8)));
      return java.util.HexFormat.of().formatHex(sha.digest());
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static String problem(BankRepository.ReconciliationRow r) {
    if (r.bankBalance() == null && r.brokerCash() != null) return "MISSING_IN_BANK";
    if (r.brokerCash() == null) return "MISSING_IN_BROKER";
    if (r.bankEntries() != r.brokerEntries()) return "ENTRY_COUNT_MISMATCH";
    if (!r.bankBalance().equals(r.brokerCash()) || !r.bankBalance().equals(r.brokerLedger())) {
      return "AMOUNT_MISMATCH";
    }
    return null;
  }

  /** Every night at 23:30 (server time): the result goes to the log; the administrator can also run it on demand. */
  @Scheduled(cron = "${BANK_RECONCILIATION_CRON:0 30 23 * * *}")
  public void nightly() {
    Map<String, Object>[] holder = new Map[1];
    if (journal != null) {
      journal.run("BANK_RECONCILIATION", "SCHEDULED", null, () -> {
        holder[0] = run();
        return outcome(holder[0]);
      });
      if (holder[0] == null) return;
    }
    Map<String, Object> result = holder[0] != null ? holder[0] : run();
    Object fingerprint = ((Map<?, ?>) result.get("chain")).get("fingerprint");
    if (Boolean.TRUE.equals(result.get("balanced"))) {
      log.info("Rapprochement banque / courtier : {} comptes, aucun écart ; empreinte du relevé {}",
          result.get("accounts"), fingerprint);
    } else {
      log.warn("Rapprochement banque / courtier : écarts {} ; avis non appariés {} ; sceaux {} ; chaîne {}",
          result.get("gaps"), result.get("unmatchedAdvices"), result.get("seals"), result.get("chain"));
    }
  }
}
