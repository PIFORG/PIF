package com.pif.api.bank;

import com.pif.api.web.ApiException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The player's bank, as the specification describes it: « le système de la banque est simplement consulté et informé
 * des transactions sur le portefeuille ». The courtier never writes to the bank's tables; it can only:
 * <ul>
 *   <li><b>consult</b> — {@link #fundsAvailable}: may this amount leave the account? The answer is yes or no, never
 *   the balance (the courtier knows only what it needs);</li>
 *   <li><b>inform</b> — {@link #inform}: one advice per cash movement, sealed by the courtier
 *   ({@link AdviceSignature}). The bank books it after its own checks; an advice received twice counts once, an advice
 *   whose seal is wrong is refused.</li>
 * </ul>
 * Each compte-titres has its own cash account (in France the cash of a PEA is a separate account, art. L221-30 CMF).
 * The bank computes every balance itself, and the database refuses an entry that does not follow the previous one.
 */
@Service
public class Bank {

  /** What the courtier sends for each cash movement. Amounts in thousandths of the currency, signed. */
  public record Advice(UUID adviceId, UUID portfolioId, UUID holderId, String currency, String kind, long amount,
      String label, Instant valueAt) {}

  private final BankRepository repo;
  private final AdviceSignature signatures;
  private final LedgerChain chain;

  public Bank(BankRepository repo, AdviceSignature signatures, LedgerChain chain) {
    this.repo = repo;
    this.signatures = signatures;
    this.chain = chain;
  }

  /** Consult: can {@code amount} leave this account? An unknown account has nothing. */
  public boolean fundsAvailable(UUID portfolioId, long amount) {
    if (amount <= 0) return true;
    return repo.account(portfolioId)
        .flatMap(a -> repo.lastEntry(a.id()))
        .map(e -> e.balanceAfter() >= amount)
        .orElse(false);
  }

  /**
   * Inform: books one advice. Runs in the caller's transaction, so the courtier's movement and the bank's entry are
   * written together or not at all. The account row is locked first: two advices on one account are booked one
   * after the other, never on the same old balance.
   */
  public BankRepository.EntryRow inform(Advice advice, String signature) {
    if (!signatures.verify(advice, signature)) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "BANK_SIGNATURE_INVALID",
          "La banque refuse cet avis : son sceau ne correspond pas (avis modifié ou non émis par le courtier).");
    }
    Instant valueAt = AdviceSignature.valueDate(advice.valueAt());
    BankRepository.AccountRow account = repo.openAndLock(advice.portfolioId(), advice.holderId(), advice.currency());
    BankRepository.EntryRow seen = repo.entryByAdvice(advice.adviceId()).orElse(null);
    if (seen != null) {
      if (!seen.accountId().equals(account.id()) || seen.amount() != advice.amount()
          || (seen.signature() != null && !seen.signature().equals(signature))) {
        throw new ApiException(HttpStatus.CONFLICT, "BANK_ADVICE_CONFLICT",
            "La banque a déjà reçu cet avis avec un autre contenu : il est refusé.");
      }
      return seen; // the same advice twice: booked once
    }
    if (!account.currency().equals(advice.currency())) {
      throw new ApiException(HttpStatus.CONFLICT, "BANK_CURRENCY_MISMATCH",
          "Le compte bancaire est en " + account.currency() + ", l'avis en " + advice.currency() + ".");
    }
    BankRepository.EntryRow last = repo.lastEntry(account.id()).orElse(null);
    long before = last == null ? 0 : last.balanceAfter();
    long after = before + advice.amount();
    if (after < 0) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "BANK_REFUSED",
          "La banque refuse l'opération : provision insuffisante sur le compte espèces.");
    }
    int seq = last == null ? 1 : last.seq() + 1;
    // the link before this line: the last one stored, or, for an account whose lines predate the chain, replayed
    String previous = last == null ? chain.genesis(account.id())
        : last.chain() != null ? last.chain()
        : chain.replay(account.id(), repo.entriesOldestFirst(account.id()));
    BankRepository.EntryRow row = new BankRepository.EntryRow(account.id(), seq, advice.adviceId(), advice.kind(),
        advice.amount(), after, advice.label(), valueAt, Instant.now(), signature, null);
    String link = chain.link(previous, row);
    repo.insertEntry(account.id(), seq, advice.adviceId(), advice.kind(), advice.amount(), after, advice.label(),
        valueAt, signature, link);
    return new BankRepository.EntryRow(account.id(), seq, advice.adviceId(), advice.kind(), advice.amount(), after,
        advice.label(), valueAt, row.recordedAt(), signature, link);
  }

  /** The statement the player reads: balance and the latest advices, newest first. */
  public Map<String, Object> statement(UUID portfolioId, int limit, java.util.function.LongFunction<Object> money) {
    Map<String, Object> m = new LinkedHashMap<>();
    BankRepository.AccountRow account = repo.account(portfolioId).orElse(null);
    if (account == null) {
      m.put("opened", false);
      m.put("balance", money.apply(0));
      m.put("entries", List.of());
      return m;
    }
    List<BankRepository.EntryRow> entries = repo.entriesNewestFirst(account.id(), limit);
    m.put("opened", true);
    m.put("currency", account.currency());
    m.put("openedAt", com.pif.api.data.Db.iso(account.openedAt()));
    m.put("balance", money.apply(entries.isEmpty() ? 0 : entries.getFirst().balanceAfter()));
    m.put("entries", entries.stream().map(e -> {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("seq", e.seq());
      row.put("adviceId", e.adviceId().toString());
      row.put("kind", e.kind());
      row.put("amount", money.apply(e.amount()));
      row.put("balanceAfter", money.apply(e.balanceAfter()));
      row.put("label", e.label());
      row.put("valueAt", com.pif.api.data.Db.iso(e.valueAt()));
      row.put("recordedAt", com.pif.api.data.Db.iso(e.recordedAt()));
      return row;
    }).toList());
    return m;
  }
}
