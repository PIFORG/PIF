package com.pif.api.bank;

import com.pif.api.data.Db;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL of the bank's own schema. Every table is qualified {@code bank.}: the courtier's search path never reaches it. */
@Repository
public class BankRepository {

  public record AccountRow(UUID id, UUID portfolioId, UUID holderId, String currency, Instant openedAt) {}

  public record EntryRow(UUID accountId, int seq, UUID adviceId, String kind, long amount, long balanceAfter,
      String label, Instant valueAt, Instant recordedAt, String signature, String chain) {}

  /** One bank line with what its seal covers: the account's references and the advice's fields. */
  public record SealedEntry(UUID adviceId, UUID portfolioId, UUID holderId, String currency, String kind, long amount,
      String label, Instant valueAt, String signature) {}

  /** One line of the end-of-day check: what the bank holds against what the courtier's ledger says. */
  public record ReconciliationRow(UUID portfolioId, String currency, Long bankBalance, Long brokerCash,
      Long brokerLedger, long bankEntries, long brokerEntries) {}

  private static final String ENTRY_COLUMNS =
      "account_id, seq, advice_id, kind, amount_millimes, balance_after_millimes, label, value_at, recorded_at, "
          + "signature, chain";

  private final JdbcClient jdbc;

  public BankRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Opens the account at the first advice (a no-op when it exists), then locks it until the transaction ends. */
  public AccountRow openAndLock(UUID portfolioId, UUID holderId, String currency) {
    jdbc.sql("INSERT INTO bank.accounts (portfolio_id, holder_id, currency) VALUES (?, ?, ?) "
            + "ON CONFLICT (portfolio_id) DO NOTHING")
        .params(portfolioId, holderId, currency).update();
    return jdbc.sql("SELECT id, portfolio_id, holder_id, currency, opened_at FROM bank.accounts "
            + "WHERE portfolio_id = ? FOR UPDATE")
        .param(portfolioId).query(BankRepository::account).single();
  }

  public Optional<AccountRow> account(UUID portfolioId) {
    return jdbc.sql("SELECT id, portfolio_id, holder_id, currency, opened_at FROM bank.accounts WHERE portfolio_id = ?")
        .param(portfolioId).query(BankRepository::account).optional();
  }

  public Optional<EntryRow> entryByAdvice(UUID adviceId) {
    return jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM bank.entries WHERE advice_id = ?")
        .param(adviceId).query(BankRepository::entry).optional();
  }

  public Optional<EntryRow> lastEntry(UUID accountId) {
    return jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM bank.entries WHERE account_id = ? ORDER BY seq DESC LIMIT 1")
        .param(accountId).query(BankRepository::entry).optional();
  }

  public void insertEntry(UUID accountId, int seq, UUID adviceId, String kind, long amount, long balanceAfter,
      String label, Instant valueAt, String signature, String chain) {
    jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, kind, amount_millimes, balance_after_millimes, "
            + "label, value_at, signature, chain) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(accountId, seq, adviceId, kind, amount, balanceAfter, label, Db.ts(valueAt), signature, chain)
        .update();
  }

  public List<EntryRow> entriesOldestFirst(UUID accountId) {
    return jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM bank.entries WHERE account_id = ? ORDER BY seq")
        .param(accountId).query(BankRepository::entry).list();
  }

  /** Every line of every account, account by account and in order: what the reconciliation walks. */
  public List<EntryRow> allEntriesInOrder() {
    return jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM bank.entries ORDER BY account_id, seq")
        .query(BankRepository::entry).list();
  }

  /** Which compte-titres each bank account belongs to. */
  public java.util.Map<UUID, UUID> portfolioByAccount() {
    java.util.Map<UUID, UUID> m = new java.util.HashMap<>();
    jdbc.sql("SELECT id, portfolio_id FROM bank.accounts")
        .query(rs -> { m.put(Db.uuid(rs, "id"), Db.uuid(rs, "portfolio_id")); });
    return m;
  }

  public List<EntryRow> entriesNewestFirst(UUID accountId, int limit) {
    return jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM bank.entries WHERE account_id = ? ORDER BY seq DESC LIMIT ?")
        .params(accountId, limit).query(BankRepository::entry).list();
  }

  /**
   * Every compte-titres with money against its bank account, on both sides: the courtier's cash, the sum of its
   * ledger, and the number of movements each side recorded.
   */
  public List<ReconciliationRow> reconciliation() {
    return jdbc.sql("""
        SELECT coalesce(p.id, a.portfolio_id) AS portfolio_id,
               coalesce(a.currency, p.base_currency) AS currency,
               b.balance AS bank_balance, p.cash_millimes AS broker_cash, c.total AS broker_ledger,
               coalesce(b.n, 0) AS bank_entries, coalesce(c.n, 0) AS broker_entries
        FROM bank.accounts a
        FULL OUTER JOIN (SELECT p.* FROM platform.trading_portfolios p
                         WHERE EXISTS (SELECT 1 FROM platform.portfolio_cash_entries e WHERE e.portfolio_id = p.id)) p
          ON p.id = a.portfolio_id
        LEFT JOIN LATERAL (SELECT count(*) AS n,
                                  (SELECT balance_after_millimes FROM bank.entries
                                   WHERE account_id = a.id ORDER BY seq DESC LIMIT 1) AS balance
                           FROM bank.entries WHERE account_id = a.id) b ON true
        LEFT JOIN LATERAL (SELECT count(*) AS n, sum(amount_millimes) AS total
                           FROM platform.portfolio_cash_entries WHERE portfolio_id = p.id) c ON true
        ORDER BY 1
        """)
        .query((rs, n) -> new ReconciliationRow(Db.uuid(rs, "portfolio_id"), rs.getString("currency"),
            (Long) rs.getObject("bank_balance"), (Long) rs.getObject("broker_cash"),
            rs.getObject("broker_ledger") == null ? null : ((Number) rs.getObject("broker_ledger")).longValue(),
            rs.getLong("bank_entries"), rs.getLong("broker_entries")))
        .list();
  }

  /** Every bank line, with what its seal covers, for the reconciliation to check again. */
  public List<SealedEntry> sealedEntries() {
    return jdbc.sql("SELECT e.advice_id, a.portfolio_id, a.holder_id, a.currency, e.kind, e.amount_millimes, e.label, "
            + "e.value_at, e.signature FROM bank.entries e JOIN bank.accounts a ON a.id = e.account_id")
        .query((rs, n) -> new SealedEntry(Db.uuid(rs, "advice_id"), Db.uuid(rs, "portfolio_id"),
            Db.uuid(rs, "holder_id"), rs.getString("currency"), rs.getString("kind"), rs.getLong("amount_millimes"),
            rs.getString("label"), Db.instant(rs, "value_at"), rs.getString("signature")))
        .list();
  }

  /** Advices the courtier recorded that the bank never received, or the other way round. */
  public long unmatchedAdvices() {
    return jdbc.sql("""
        SELECT count(*) FROM platform.portfolio_cash_entries c
        FULL OUTER JOIN bank.entries e ON e.advice_id = c.id
        WHERE c.id IS NULL OR e.advice_id IS NULL OR c.amount_millimes <> e.amount_millimes
        """).query(Long.class).single();
  }

  private static AccountRow account(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new AccountRow(Db.uuid(rs, "id"), Db.uuid(rs, "portfolio_id"), Db.uuid(rs, "holder_id"),
        rs.getString("currency"), Db.instant(rs, "opened_at"));
  }

  private static EntryRow entry(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    return new EntryRow(Db.uuid(rs, "account_id"), rs.getInt("seq"), Db.uuid(rs, "advice_id"), rs.getString("kind"),
        rs.getLong("amount_millimes"), rs.getLong("balance_after_millimes"), rs.getString("label"),
        Db.instant(rs, "value_at"), Db.instant(rs, "recorded_at"), rs.getString("signature"), rs.getString("chain"));
  }
}
