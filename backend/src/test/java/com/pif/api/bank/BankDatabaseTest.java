package com.pif.api.bank;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.web.ApiException;
import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The bank against a real PostgreSQL: a throwaway database {@code pif_bank_test} is created, migrated with the
 * project's own Flyway scripts, and dropped at the end. The game database {@code pif} is never touched. Skipped
 * when no PostgreSQL is reachable with the credentials of {@code backend/.env}.
 */
class BankDatabaseTest {

  private static final String TEST_DB = "pif_bank_test";
  private static String server;
  private static String user;
  private static String password;
  private static HikariDataSource ds;
  private static Bank bank;
  private static AdviceSignature seals;
  private static LedgerChain ledger;
  private static JdbcClient jdbc;
  private static TransactionTemplate tx;
  private static com.pif.api.trading.TradingRepository trading;

  @BeforeAll
  static void createDatabase() throws Exception {
    Path env = Path.of(".env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    String url = Files.readAllLines(env).stream().filter(l -> l.startsWith("DATABASE_URL=")).findFirst()
        .map(l -> l.substring("DATABASE_URL=".length()).trim()).orElse(null);
    Assumptions.assumeTrue(url != null, "DATABASE_URL absent : test ignoré");
    URI uri = URI.create(url);
    String[] credentials = uri.getUserInfo().split(":", 2);
    user = java.net.URLDecoder.decode(credentials[0], java.nio.charset.StandardCharsets.UTF_8);
    password = java.net.URLDecoder.decode(credentials[1], java.nio.charset.StandardCharsets.UTF_8);
    server = "jdbc:postgresql://" + uri.getHost() + ":" + uri.getPort() + "/";
    try (Connection c = DriverManager.getConnection(server + "postgres", user, password);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
      s.execute("CREATE DATABASE " + TEST_DB);
    } catch (java.sql.SQLException e) {
      Assumptions.abort("PostgreSQL injoignable : test ignoré");
    }
    ds = new HikariDataSource();
    ds.setJdbcUrl(server + TEST_DB + "?currentSchema=platform,market");
    ds.setUsername(user);
    ds.setPassword(password);
    ds.setMaximumPoolSize(12);
    Flyway.configure().dataSource(ds).schemas("platform", "market").defaultSchema("platform")
        .locations("classpath:db/migration").load().migrate();
    jdbc = JdbcClient.create(ds);
    seals = new AdviceSignature("k".repeat(40).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    ledger = new LedgerChain("c".repeat(40).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    bank = new Bank(new BankRepository(jdbc), seals, ledger);
    tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
    trading = new com.pif.api.trading.TradingRepository(jdbc, bank, seals, null);
  }

  @AfterAll
  static void dropDatabase() throws Exception {
    if (ds == null) return;
    ds.close();
    try (Connection c = DriverManager.getConnection(server + "postgres", user, password);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
    }
  }

  private static Bank.Advice advice(UUID portfolio, long amount) {
    return new Bank.Advice(UUID.randomUUID(), portfolio, UUID.randomUUID(), "TND", amount >= 0 ? "DEPOSIT" : "BUY",
        amount, "test", Instant.parse("2026-12-23T10:00:00Z"));
  }

  private static BankRepository.EntryRow inform(Bank.Advice a) {
    return tx.execute(s -> bank.inform(a, seals.sign(a))); // sealed, as the courtier does
  }

  private static long balance(UUID portfolio) {
    return jdbc.sql("SELECT e.balance_after_millimes FROM bank.entries e JOIN bank.accounts a ON a.id = e.account_id "
        + "WHERE a.portfolio_id = ? ORDER BY e.seq DESC LIMIT 1").param(portfolio).query(Long.class).single();
  }

  private static long entries(UUID portfolio) {
    return jdbc.sql("SELECT count(*) FROM bank.entries e JOIN bank.accounts a ON a.id = e.account_id "
        + "WHERE a.portfolio_id = ?").param(portfolio).query(Long.class).single();
  }

  @Test
  void theSameAdviceTwiceIsBookedOnce() {
    UUID p = UUID.randomUUID();
    Bank.Advice deposit = advice(p, 100_000);
    BankRepository.EntryRow first = inform(deposit);
    BankRepository.EntryRow again = inform(deposit);
    assertEquals(first.seq(), again.seq());
    assertEquals(1, entries(p));
    assertEquals(100_000, balance(p));
  }

  @Test
  void theSameAdviceWithAnotherAmountIsRefused() {
    UUID p = UUID.randomUUID();
    Bank.Advice deposit = advice(p, 100_000);
    inform(deposit);
    Bank.Advice forged = new Bank.Advice(deposit.adviceId(), p, deposit.holderId(), "TND", "DEPOSIT", 900_000,
        "test", deposit.valueAt());
    ApiException e = assertThrows(ApiException.class, () -> inform(forged));
    assertEquals("BANK_ADVICE_CONFLICT", e.errorCode());
    assertEquals(100_000, balance(p));
  }

  @Test
  void anUncoveredDebitIsRefusedAndNothingIsWritten() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    ApiException e = assertThrows(ApiException.class, () -> inform(advice(p, -50_001)));
    assertEquals("BANK_REFUSED", e.errorCode());
    assertEquals(1, entries(p));
    assertEquals(50_000, balance(p));
  }

  @Test
  void consultingAnswersYesOrNo() {
    UUID p = UUID.randomUUID();
    assertFalse(bank.fundsAvailable(p, 1), "compte inconnu : rien à retirer");
    inform(advice(p, 50_000));
    assertTrue(bank.fundsAvailable(p, 50_000));
    assertFalse(bank.fundsAvailable(p, 50_001));
  }

  @Test
  void aMovementIsNeverModifiedNorDeleted() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    assertThrows(DataAccessException.class, () -> jdbc.sql(
        "UPDATE bank.entries SET amount_millimes = 999999 WHERE advice_id IN (SELECT e.advice_id FROM bank.entries e "
            + "JOIN bank.accounts a ON a.id = e.account_id WHERE a.portfolio_id = ?)").param(p).update());
    assertThrows(DataAccessException.class, () -> jdbc.sql(
        "DELETE FROM bank.entries WHERE account_id = (SELECT id FROM bank.accounts WHERE portfolio_id = ?)")
        .param(p).update());
    assertThrows(DataAccessException.class, () -> jdbc.sql("TRUNCATE bank.entries").update());
    assertEquals(50_000, balance(p));
  }

  @Test
  void aDirectInsertCannotForgeABalance() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    UUID account = jdbc.sql("SELECT id FROM bank.accounts WHERE portfolio_id = ?").param(p).query(UUID.class).single();
    // seq 2, +1 000 but claims a balance of 1 000 000: the database refuses it
    assertThrows(DataAccessException.class, () -> jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, "
            + "kind, amount_millimes, balance_after_millimes, label, value_at) VALUES (?, 2, ?, 'DEPOSIT', 1000, "
            + "1000000, 'faux', now())")
        .params(account, UUID.randomUUID()).update());
    // and an entry that skips a number is refused too
    assertThrows(DataAccessException.class, () -> jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, "
            + "kind, amount_millimes, balance_after_millimes, label, value_at) VALUES (?, 5, ?, 'DEPOSIT', 1000, "
            + "51000, 'faux', now())")
        .params(account, UUID.randomUUID()).update());
    assertEquals(1, entries(p));
  }

  /** 50 debits of 10 at the same moment on an account holding 100: exactly 10 pass, the balance ends at 0. */
  @Test
  void concurrentDebitsNeverSpendTheSameMoneyTwice() throws Exception {
    UUID p = UUID.randomUUID();
    Bank.Advice opening = advice(p, 100);
    inform(opening);
    int threads = 50;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    AtomicInteger accepted = new AtomicInteger();
    AtomicInteger refused = new AtomicInteger();
    List<Future<?>> done = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      done.add(pool.submit(() -> {
        start.await();
        try {
          inform(new Bank.Advice(UUID.randomUUID(), p, opening.holderId(), "TND", "WITHDRAWAL", -10, "retrait",
              Instant.parse("2026-12-23T10:00:00Z")));
          accepted.incrementAndGet();
        } catch (ApiException e) {
          if ("BANK_REFUSED".equals(e.errorCode())) refused.incrementAndGet();
          else throw e;
        }
        return null;
      }));
    }
    start.countDown();
    for (Future<?> f : done) f.get();
    pool.shutdown();
    assertEquals(10, accepted.get());
    assertEquals(40, refused.get());
    assertEquals(0, balance(p));
    assertEquals(11, entries(p));
  }

  /** A player and a compte-titres in the courtier's tables, the way the platform creates them. */
  private static UUID portfolio(long cash) {
    UUID userId = UUID.randomUUID();
    UUID portfolioId = UUID.randomUUID();
    jdbc.sql("INSERT INTO platform.users (id, email, first_name, last_name, password_hash, updated_at) "
        + "VALUES (?, ?, 'Test', 'Banque', 'x', now())").params(userId, userId + "@test.local").update();
    jdbc.sql("INSERT INTO platform.trading_portfolios (id, user_id, name, base_currency, initial_capital_millimes, "
        + "cash_millimes, net_contributions_millimes, matched_through, updated_at) "
        + "VALUES (?, ?, 'Test', 'TND', ?, ?, ?, now(), now())").params(portfolioId, userId, cash, cash, cash).update();
    return portfolioId;
  }

  /** A second account of the same holder, in another currency. */
  private static UUID secondAccount(UUID first, String currency) {
    UUID id = UUID.randomUUID();
    jdbc.sql("INSERT INTO platform.trading_portfolios (id, user_id, name, base_currency, initial_capital_millimes, "
        + "cash_millimes, net_contributions_millimes, matched_through, updated_at) SELECT ?, user_id, 'Test ' || ?, ?, 0, 0, "
        + "0, now(), now() FROM platform.trading_portfolios WHERE id = ?").params(id, currency, currency, first).update();
    return id;
  }

  /**
   * A conversion is two advices, one per account, and the exchange advice, in one transaction: the dinar account is
   * debited, the dollar account credited, each bank account agrees with its compte-titres.
   */
  @Test
  void aConversionDebitsOneAccountAndCreditsTheOther() {
    UUID tnd = portfolio(1_000_000);
    UUID usd = secondAccount(tnd, "USD");
    UUID holder = jdbc.sql("SELECT user_id FROM platform.trading_portfolios WHERE id = ?").param(tnd)
        .query(UUID.class).single();
    var q = ForeignExchange.quote("TND", "USD", 1_000_000,
        new ForeignExchange.Fixing(java.time.LocalDate.of(2026, 12, 22), 3.13363, 3.31362));
    Instant at = Instant.parse("2026-12-23T10:00:00Z");
    tx.executeWithoutResult(s -> {
      trading.insertCashEntry(tnd, 1, "DEPOSIT", 1_000_000, null, "Apport", Instant.parse("2026-12-23T09:00:00Z"));
      trading.insertCashEntry(tnd, 2, "FX_CONVERSION", -q.debited(), null, "Change TND → USD", at);
      trading.insertCashEntry(usd, 1, "FX_CONVERSION", q.credited(), null, "Change TND → USD", at);
      trading.insertFxConversion(new com.pif.api.trading.TradingRepository.FxConversionRow(UUID.randomUUID(), tnd, usd,
          "TND", "USD", q.debited(), q.commission(), q.credited(), q.mid(), q.rate(), q.fixingDate(), at), holder);
    });
    jdbc.sql("UPDATE platform.trading_portfolios SET cash_millimes = 0 WHERE id = ?").param(tnd).update();
    jdbc.sql("UPDATE platform.trading_portfolios SET cash_millimes = ? WHERE id = ?").params(q.credited(), usd).update();
    assertEquals(0, balance(tnd));
    assertEquals(318_404, balance(usd));
    assertEquals("USD", jdbc.sql("SELECT a.currency FROM bank.accounts a WHERE a.portfolio_id = ?").param(usd)
        .query(String.class).single());
    assertTrue(gapsOf(tnd).isEmpty(), "dinars : " + gapsOf(tnd));
    assertTrue(gapsOf(usd).isEmpty(), "dollars : " + gapsOf(usd));
    var seen = trading.fxConversions(usd, 10);
    assertEquals(1, seen.size());
    assertEquals(318_404, seen.get(0).credited());
    assertEquals(1 / 3.13438, seen.get(0).appliedRate(), 1e-9);
    // the exchange advice is append-only, as the statement is
    assertThrows(DataAccessException.class, () -> jdbc.sql(
        "UPDATE platform.fx_conversions SET credited_millimes = 999999 WHERE to_portfolio_id = ?").param(usd).update());
    assertThrows(DataAccessException.class, () -> jdbc.sql(
        "DELETE FROM platform.fx_conversions WHERE to_portfolio_id = ?").param(usd).update());
    assertEquals(318_404, trading.fxConversions(usd, 10).get(0).credited());
  }

  /** The bank refuses the debit: the credit on the other account is not written either. */
  @Test
  void aRefusedDebitWritesNeitherSide() {
    UUID tnd = portfolio(500);
    UUID usd = secondAccount(tnd, "USD");
    tx.executeWithoutResult(s ->
        trading.insertCashEntry(tnd, 1, "DEPOSIT", 500, null, "Apport", Instant.parse("2026-12-23T09:00:00Z")));
    Instant at = Instant.parse("2026-12-23T10:00:00Z");
    ApiException e = assertThrows(ApiException.class, () -> tx.executeWithoutResult(s -> {
      trading.insertCashEntry(usd, 1, "FX_CONVERSION", 159, null, "Change TND → USD", at);
      trading.insertCashEntry(tnd, 2, "FX_CONVERSION", -501, null, "Change TND → USD", at);
    }));
    assertEquals("BANK_REFUSED", e.errorCode());
    assertEquals(0L, jdbc.sql("SELECT count(*) FROM platform.portfolio_cash_entries WHERE portfolio_id = ?")
        .param(usd).query(Long.class).single());
    assertEquals(500, balance(tnd));
  }

  /** The exchange advice cannot claim a rate better than the mid, nor convert a currency into itself. */
  @Test
  void anIncoherentExchangeAdviceIsRefusedByTheDatabase() {
    UUID tnd = portfolio(0);
    UUID usd = secondAccount(tnd, "USD");
    UUID holder = jdbc.sql("SELECT user_id FROM platform.trading_portfolios WHERE id = ?").param(tnd)
        .query(UUID.class).single();
    Instant at = Instant.parse("2026-12-23T10:00:00Z");
    var day = java.time.LocalDate.of(2026, 12, 22);
    assertThrows(DataAccessException.class, () -> trading.insertFxConversion(
        new com.pif.api.trading.TradingRepository.FxConversionRow(UUID.randomUUID(), tnd, usd, "TND", "USD",
            1_000, 2, 400, 0.319, 0.4, day, at), holder));
    assertThrows(DataAccessException.class, () -> trading.insertFxConversion(
        new com.pif.api.trading.TradingRepository.FxConversionRow(UUID.randomUUID(), tnd, usd, "USD", "USD",
            1_000, 2, 998, 1, 1, day, at), holder));
    assertThrows(DataAccessException.class, () -> trading.insertFxConversion(
        new com.pif.api.trading.TradingRepository.FxConversionRow(UUID.randomUUID(), tnd, tnd, "TND", "USD",
            1_000, 2, 318, 0.319, 0.318, day, at), holder));
  }

  /** The courtier's ledger writer informs the bank: both sides agree, and the end-of-day check finds no gap. */
  @Test
  void theCourtierLedgerAndTheBankAgree() {
    UUID p = portfolio(80_000);
    tx.executeWithoutResult(s -> {
      trading.insertCashEntry(p, 1, "DEPOSIT", 100_000, null, "Apport", Instant.parse("2026-12-23T09:00:00Z"));
      trading.insertCashEntry(p, 2, "BUY", -20_000, null, "Achat", Instant.parse("2026-12-23T10:00:00Z"));
    });
    assertEquals(80_000, balance(p));
    Map<String, Object> gaps = gapsOf(p);
    assertTrue(gaps.isEmpty(), "aucun écart attendu : " + gaps);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> invalid = (List<Map<String, Object>>) ((Map<String, Object>) reconcile().get("seals"))
        .get("invalid");
    assertTrue(invalid.stream().noneMatch(b -> p.toString().equals(b.get("portfolioId"))),
        "les avis scellés par le courtier se revérifient au rapprochement");
  }

  /** The bank refuses: the courtier's movement is not written either (same transaction, all or nothing). */
  @Test
  void aBankRefusalRollsBackTheCourtierMovement() {
    UUID p = portfolio(10_000);
    tx.executeWithoutResult(s ->
        trading.insertCashEntry(p, 1, "DEPOSIT", 10_000, null, "Apport", Instant.parse("2026-12-23T09:00:00Z")));
    ApiException e = assertThrows(ApiException.class, () -> tx.executeWithoutResult(s ->
        trading.insertCashEntry(p, 2, "WITHDRAWAL", -10_001, null, "Retrait", Instant.parse("2026-12-23T10:00:00Z"))));
    assertEquals("BANK_REFUSED", e.errorCode());
    assertEquals(1L, jdbc.sql("SELECT count(*) FROM platform.portfolio_cash_entries WHERE portfolio_id = ?")
        .param(p).query(Long.class).single());
    assertEquals(10_000, balance(p));
  }

  /** A courtier balance that no longer matches the bank is reported, to the thousandth. */
  @Test
  void theReconciliationReportsAGap() {
    UUID p = portfolio(5_000);
    tx.executeWithoutResult(s ->
        trading.insertCashEntry(p, 1, "DEPOSIT", 5_000, null, "Apport", Instant.parse("2026-12-23T09:00:00Z")));
    jdbc.sql("UPDATE platform.trading_portfolios SET cash_millimes = 5_001 WHERE id = ?").param(p).update();
    assertEquals("AMOUNT_MISMATCH", gapsOf(p).get("problem"));
    // the courtier's own ledger is append-only too
    assertThrows(DataAccessException.class, () -> jdbc.sql(
        "UPDATE platform.portfolio_cash_entries SET amount_millimes = 1 WHERE portfolio_id = ?").param(p).update());
  }

  private static Map<String, Object> reconcile() {
    return new Reconciliation(new BankRepository(jdbc), seals, ledger).run();
  }

  /** An advice whose seal does not match — altered after sealing, or sealed with another key — is refused. */
  @Test
  void anAdviceWithAWrongSealIsRefusedAndNothingIsWritten() {
    UUID p = UUID.randomUUID();
    Bank.Advice deposit = advice(p, 100_000);
    String seal = seals.sign(deposit);
    Bank.Advice altered = new Bank.Advice(deposit.adviceId(), p, deposit.holderId(), "TND", "DEPOSIT", 900_000,
        "test", deposit.valueAt());
    AdviceSignature otherKey = new AdviceSignature("x".repeat(40).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    for (String wrong : new String[] {null, "", "v1:faux", otherKey.sign(deposit)}) {
      ApiException e = assertThrows(ApiException.class, () -> tx.execute(s -> bank.inform(deposit, wrong)));
      assertEquals("BANK_SIGNATURE_INVALID", e.errorCode());
    }
    ApiException e = assertThrows(ApiException.class, () -> tx.execute(s -> bank.inform(altered, seal)));
    assertEquals("BANK_SIGNATURE_INVALID", e.errorCode());
    assertEquals(0L, jdbc.sql("SELECT count(*) FROM bank.accounts WHERE portfolio_id = ?").param(p)
        .query(Long.class).single(), "rien n'est écrit, pas même le compte");
  }

  /**
   * Someone with write access to the database but not the key adds a line that follows the previous balance — the
   * database accepts it, the reconciliation does not. A line with no seal at all is refused by the database.
   */
  @Test
  @SuppressWarnings("unchecked")
  void aLineWrittenWithoutTheKeyIsCaught() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    UUID account = jdbc.sql("SELECT id FROM bank.accounts WHERE portfolio_id = ?").param(p).query(UUID.class).single();
    assertThrows(DataAccessException.class, () -> jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, "
            + "kind, amount_millimes, balance_after_millimes, label, value_at) VALUES (?, 2, ?, 'DEPOSIT', 1000, "
            + "51000, 'sans sceau', now())")
        .params(account, UUID.randomUUID()).update());
    UUID forged = UUID.randomUUID();
    jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, kind, amount_millimes, balance_after_millimes, "
            + "label, value_at, signature, chain) VALUES (?, 2, ?, 'DEPOSIT', 1000000, 1050000, 'faux', now(), "
            + "'v1:faux', 'v1:faux')")
        .params(account, forged).update();
    Map<String, Object> result = reconcile();
    Map<String, Object> seals = (Map<String, Object>) result.get("seals");
    List<Map<String, Object>> invalid = (List<Map<String, Object>>) seals.get("invalid");
    assertTrue(invalid.stream().anyMatch(b -> forged.toString().equals(b.get("adviceId"))), "ligne forgée signalée");
    assertEquals(false, result.get("balanced"));
  }

  /** Runs SQL as a database owner who switches the append-only triggers off, then on again. */
  private static void asRogueOwner(String... statements) {
    jdbc.sql("ALTER TABLE bank.entries DISABLE TRIGGER USER").update();
    try {
      for (String sql : statements) jdbc.sql(sql).update();
    } finally {
      jdbc.sql("ALTER TABLE bank.entries ENABLE TRIGGER USER").update();
    }
  }

  @SuppressWarnings("unchecked")
  private static List<Map<String, Object>> brokenChains() {
    return (List<Map<String, Object>>) ((Map<String, Object>) reconcile().get("chain")).get("broken");
  }

  private static Object firstBroken(UUID p) {
    return brokenChains().stream().filter(b -> p.toString().equals(b.get("portfolioId")))
        .map(b -> b.get("firstBrokenSeq")).findFirst().orElse(null);
  }

  /**
   * The owner of the database switches the guards off, removes the middle line, renumbers the last one and fixes its
   * balance. Every seal is still right (a seal covers the advice, not its place in the statement) and the balances
   * follow: only the chain shows it.
   */
  @Test
  void removingALineBreaksTheChain() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    inform(advice(p, -20_000));
    inform(advice(p, 5_000));
    assertNull(firstBroken(p), "chaîne intacte avant");
    UUID account = jdbc.sql("SELECT id FROM bank.accounts WHERE portfolio_id = ?").param(p).query(UUID.class).single();
    asRogueOwner(
        "DELETE FROM bank.entries WHERE account_id = '" + account + "' AND seq = 2",
        "UPDATE bank.entries SET seq = 2, balance_after_millimes = 55000 WHERE account_id = '" + account
            + "' AND seq = 3");
    assertEquals(55_000, balance(p));
    assertEquals(2, firstBroken(p));
  }

  /** Rewriting the amount and every balance after it, guards off: the chain breaks at the rewritten line. */
  @Test
  void rewritingALineBreaksTheChain() {
    UUID p = UUID.randomUUID();
    inform(advice(p, 50_000));
    inform(advice(p, 1_000));
    UUID account = jdbc.sql("SELECT id FROM bank.accounts WHERE portfolio_id = ?").param(p).query(UUID.class).single();
    asRogueOwner("UPDATE bank.entries SET balance_after_millimes = 950000, amount_millimes = 950000 "
        + "WHERE account_id = '" + account + "' AND seq = 1",
        "UPDATE bank.entries SET balance_after_millimes = 951000 WHERE account_id = '" + account + "' AND seq = 2");
    assertEquals(1, firstBroken(p));
  }

  /**
   * Lines written before the chain existed have no link of their own. The first chained line of the account is
   * computed by replaying them, so a later change to one of them breaks it.
   */
  @Test
  void theFirstLinkCoversTheLinesWrittenBeforeTheChain() {
    UUID p = UUID.randomUUID();
    UUID holder = UUID.randomUUID();
    UUID account = UUID.randomUUID();
    // a line as migration V13 left them: no seal, no link (the NOT VALID constraints are dropped for the setup)
    jdbc.sql("ALTER TABLE bank.entries DROP CONSTRAINT entries_signed, DROP CONSTRAINT entries_chained").update();
    try {
      jdbc.sql("INSERT INTO bank.accounts (id, portfolio_id, holder_id, currency) VALUES (?, ?, ?, 'TND')")
          .params(account, p, holder).update();
      jdbc.sql("INSERT INTO bank.entries (account_id, seq, advice_id, kind, amount_millimes, balance_after_millimes, "
          + "label, value_at) VALUES (?, 1, ?, 'DEPOSIT', 40000, 40000, 'ancien', now())")
          .params(account, UUID.randomUUID()).update();
    } finally {
      jdbc.sql("ALTER TABLE bank.entries ADD CONSTRAINT entries_signed CHECK (signature IS NOT NULL) NOT VALID, "
          + "ADD CONSTRAINT entries_chained CHECK (chain IS NOT NULL) NOT VALID").update();
    }
    inform(new Bank.Advice(UUID.randomUUID(), p, holder, "TND", "DEPOSIT", 1_000, "nouveau",
        Instant.parse("2026-12-23T10:00:00Z")));
    assertNull(firstBroken(p), "la ligne ancienne est rejouée dans le premier maillon");
    // a NOT VALID constraint still checks the rows an UPDATE touches: the rogue owner drops it as well
    asRogueOwner("ALTER TABLE bank.entries DROP CONSTRAINT entries_signed, DROP CONSTRAINT entries_chained",
        "UPDATE bank.entries SET amount_millimes = 400000, balance_after_millimes = 400000 "
            + "WHERE account_id = '" + account + "' AND seq = 1",
        "UPDATE bank.entries SET balance_after_millimes = 401000 WHERE account_id = '" + account + "' AND seq = 2",
        "ALTER TABLE bank.entries ADD CONSTRAINT entries_signed CHECK (signature IS NOT NULL) NOT VALID, "
            + "ADD CONSTRAINT entries_chained CHECK (chain IS NOT NULL) NOT VALID");
    assertEquals(2, firstBroken(p), "la ligne ancienne n'a pas de maillon : la rupture se voit au premier maillon");
  }

  /** The fingerprint of the statement changes with every new line: cutting lines off the end changes it back. */
  @Test
  @SuppressWarnings("unchecked")
  void theFingerprintFollowsTheStatement() {
    Object before = ((Map<String, Object>) reconcile().get("chain")).get("fingerprint");
    inform(advice(UUID.randomUUID(), 1_000));
    Object after = ((Map<String, Object>) reconcile().get("chain")).get("fingerprint");
    assertNotEquals(before, after);
    assertEquals(after, ((Map<String, Object>) reconcile().get("chain")).get("fingerprint"));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> gapsOf(UUID p) {
    List<Map<String, Object>> gaps = (List<Map<String, Object>>) reconcile()
        .get("gaps");
    return gaps.stream().filter(g -> p.toString().equals(g.get("portfolioId"))).findFirst().orElse(Map.of());
  }
}
