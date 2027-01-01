package com.pif.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.bank.Reconciliation;
import com.pif.api.data.AuthRepository;
import com.pif.api.orderbook.OrderBookService;
import com.pif.api.rooms.MarketRoomsService;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.PortfoliosService;
import com.pif.api.trading.TradingDtos;
import com.pif.api.web.ApiException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.PGConnection;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Load test of concurrent access to the database: the real application (every service, every lock, the bank) is
 * started on a throwaway database {@code pif_load_test}, many players act at the same instant, and the invariants are
 * checked at the end: no money spent twice, no position sold twice, no order executed twice, quantities conserved in
 * the order book between players, room capacity respected, bank and courtier equal to the thousandth.
 *
 * <p>The terrain (schema {@code market}) is copied from {@code pif} through a READ ONLY connection: {@code pif} is
 * never written. The game clock is fixed at chosen instants of a replayed week so that the markets are open.
 *
 * <p>Run it on purpose (about two minutes): {@code ./mvnw -o test -Dtest=ConcurrencyLoadTest -Dpif.loadtest=true}.
 */
@EnabledIfSystemProperty(named = "pif.loadtest", matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ConcurrencyLoadTest {

  private static final String TEST_DB = "pif_load_test";
  private static final String SOURCE_DB = "pif";
  /** Conflicts a real client answers by reloading the portfolio and the quote, then sending again. */
  private static final Set<String> RELOAD = Set.of("PORTFOLIO_CHANGED", "QUOTE_CHANGED");
  /** Market tables, parents first. */
  private static final List<String> MARKET_TABLES = List.of("market_data_sources", "market_import_batches",
      "market_instruments_ext", "instruments", "market_price_bars", "market_macro_observations",
      "market_news_items_real", "market_dividends", "market_crisis_episodes");

  private static String server;
  private static String dbUser;
  private static String dbPassword;
  private static ConfigurableApplicationContext app;
  private static final MovableClock CLOCK = new MovableClock(Instant.parse("2026-12-16T06:00:00Z"));
  private static PortfoliosService portfolios;
  private static OrderBookService orderBook;
  private static MarketRoomsService rooms;
  private static AuthRepository auth;
  private static JdbcClient jdbc;
  private static final Map<String, String> REPORT = Collections.synchronizedMap(new LinkedHashMap<>());

  // ------------------------------------------------------------------ set-up

  @BeforeAll
  static void start() throws Exception {
    Path env = Path.of(".env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    String url = Files.readAllLines(env).stream().filter(l -> l.startsWith("DATABASE_URL=")).findFirst()
        .map(l -> l.substring("DATABASE_URL=".length()).trim()).orElse(null);
    Assumptions.assumeTrue(url != null, "DATABASE_URL absent : test ignoré");
    URI uri = URI.create(url);
    String[] credentials = uri.getUserInfo().split(":", 2);
    dbUser = java.net.URLDecoder.decode(credentials[0], StandardCharsets.UTF_8);
    dbPassword = java.net.URLDecoder.decode(credentials[1], StandardCharsets.UTF_8);
    server = "jdbc:postgresql://" + uri.getHost() + ":" + uri.getPort() + "/";
    try (Connection c = DriverManager.getConnection(server + "postgres", dbUser, dbPassword);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
      s.execute("CREATE DATABASE " + TEST_DB);
    } catch (java.sql.SQLException e) {
      Assumptions.abort("PostgreSQL injoignable : test ignoré");
    }
    String testUrl = server + TEST_DB + "?currentSchema=platform,market";
    var ds = new org.springframework.jdbc.datasource.DriverManagerDataSource(testUrl, dbUser, dbPassword);
    Flyway.configure().dataSource(ds).schemas("platform", "market").defaultSchema("platform")
        .locations("classpath:db/migration").load().migrate();
    long t0 = System.nanoTime();
    copyTerrain(testUrl);
    REPORT.put("Copie du terrain", Duration.ofNanos(System.nanoTime() - t0).toSeconds() + " s");

    app = new SpringApplicationBuilder(PifApiApplication.class)
        .web(WebApplicationType.NONE)
        .initializers(ctx -> ((GenericApplicationContext) ctx).registerBean("loadTestClock", Clock.class,
            () -> CLOCK, bd -> bd.setPrimary(true)))
        .run("--spring.datasource.url=" + testUrl, "--spring.datasource.username=" + dbUser,
            "--spring.datasource.password=" + dbPassword, "--spring.datasource.hikari.maximum-pool-size=40",
            "--ALPACA_API_KEY_ID=", "--ALPACA_API_SECRET_KEY=", "--logging.level.root=WARN");
    jdbc = JdbcClient.create(app.getBean(javax.sql.DataSource.class));
    // the one guard that matters: every write below goes to the throwaway database
    assertEquals(TEST_DB, jdbc.sql("SELECT current_database()").query(String.class).single());
    portfolios = app.getBean(PortfoliosService.class);
    orderBook = app.getBean(OrderBookService.class);
    rooms = app.getBean(MarketRoomsService.class);
    auth = app.getBean(AuthRepository.class);
  }

  /** COPY of every market table, from pif (READ ONLY session) into the throwaway database. */
  private static void copyTerrain(String testUrl) throws Exception {
    try (Connection source = DriverManager.getConnection(server + SOURCE_DB + "?currentSchema=market", dbUser,
        dbPassword); Connection target = DriverManager.getConnection(testUrl, dbUser, dbPassword)) {
      source.setReadOnly(true);
      try (Statement s = source.createStatement()) {
        s.execute("SET SESSION CHARACTERISTICS AS TRANSACTION READ ONLY");
      }
      try (Statement s = target.createStatement()) {
        s.execute("SET session_replication_role = replica");
      }
      PGConnection from = source.unwrap(PGConnection.class);
      PGConnection to = target.unwrap(PGConnection.class);
      for (String table : MARKET_TABLES) {
        List<String> columns = new ArrayList<>();
        try (var rs = target.getMetaData().getColumns(null, "market", table, null)) {
          while (rs.next()) columns.add('"' + rs.getString("COLUMN_NAME") + '"');
        }
        List<String> present = new ArrayList<>();
        try (var rs = source.getMetaData().getColumns(null, "market", table, null)) {
          while (rs.next()) present.add('"' + rs.getString("COLUMN_NAME") + '"');
        }
        columns.retainAll(present);
        String list = String.join(", ", columns);
        PipedInputStream in = new PipedInputStream(1 << 20);
        PipedOutputStream out = new PipedOutputStream(in);
        ExecutorService pump = Executors.newSingleThreadExecutor();
        Future<Long> reading = pump.submit(() -> {
          try (out) {
            return from.getCopyAPI().copyOut("COPY (SELECT " + list + " FROM market." + table + ") TO STDOUT", out);
          }
        });
        to.getCopyAPI().copyIn("COPY market." + table + " (" + list + ") FROM STDIN", in);
        reading.get();
        pump.shutdown();
      }
    }
  }

  @AfterAll
  static void stop() throws Exception {
    REPORT.put("Durée cumulée des rafales", BURST_MS.get() + " ms");
    REPORT.forEach((k, v) -> System.out.println("[charge] " + k + " : " + v));
    if (app != null) app.close();
    if (server == null) return;
    try (Connection c = DriverManager.getConnection(server + "postgres", dbUser, dbPassword);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
    }
  }

  // ------------------------------------------------------------------ helpers

  /** A fixed game clock that the test moves forward to the instants it needs. */
  static final class MovableClock extends Clock {
    private volatile Instant now;

    MovableClock(Instant now) {
      this.now = now;
    }

    void set(Instant at) {
      if (at.isBefore(now)) throw new IllegalStateException("l'horloge du jeu ne recule pas");
      now = at;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private static final AtomicInteger PLAYERS = new AtomicInteger();
  private static final java.util.concurrent.atomic.AtomicLong BURST_MS = new java.util.concurrent.atomic.AtomicLong();

  private static AuthUser player() {
    UUID id = UUID.randomUUID();
    int n = PLAYERS.incrementAndGet();
    auth.insertDemoUserIfAbsent(id, "joueur" + n + "@charge.test", "Joueur", String.valueOf(n), "non-utilisé",
        CLOCK.instant());
    return new AuthUser(auth.findUserById(id).orElseThrow(), null);
  }

  private static UUID account(AuthUser u, String currency, double capital) {
    Map<String, Object> p = portfolios.create(u, new TradingDtos.CreatePortfolio("Compte " + currency + " "
        + UUID.randomUUID().toString().substring(0, 6), capital, 100, currency, "CTO"));
    return UUID.fromString((String) p.get("id"));
  }

  private static int version(AuthUser u, UUID p) {
    return ((Number) portfolios.get(u, p).get("version")).intValue();
  }

  private static double num(Object o) {
    return ((Number) o).doubleValue();
  }

  /** Sends like a client: on a stale view, reload and send again. */
  private static <T> T resend(Supplier<T> call) {
    for (int attempt = 0; attempt < 400; attempt++) {
      try {
        return call.get();
      } catch (ApiException e) {
        if (!RELOAD.contains(e.errorCode())) throw e;
      }
    }
    throw new AssertionError("trop de conflits successifs");
  }

  private static Map<String, Object> order(AuthUser u, UUID p, String symbol, String side, double quantity,
      Double limit, String clientId) {
    return resend(() -> {
      int v = version(u, p);
      String asOf = (String) portfolios.quote(u, p, symbol).get("asOf");
      return portfolios.submit(u, p, new TradingDtos.SubmitOrder(
          new TradingDtos.OrderTerms(symbol, side, limit == null ? "MARKET" : "LIMIT", quantity, limit, null),
          clientId == null ? "charge-" + UUID.randomUUID() : clientId, v, asOf));
    });
  }

  /** Runs {@code n} tasks released at the same instant; returns their results, errors included. */
  private static <T> List<Object> together(int n, IntFunction<T> task) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(n);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<Object>> futures = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      final int k = i;
      futures.add(pool.submit(() -> {
        go.await();
        try {
          return (Object) task.apply(k);
        } catch (RuntimeException e) {
          return e;
        }
      }));
    }
    long t0 = System.nanoTime();
    go.countDown();
    List<Object> out = new ArrayList<>();
    for (Future<Object> f : futures) out.add(f.get(5, TimeUnit.MINUTES));
    pool.shutdown();
    BURST_MS.addAndGet((System.nanoTime() - t0) / 1_000_000);
    return out;
  }

  private static List<String> unexpected(List<Object> results, Set<String> accepted) {
    List<String> bad = new ArrayList<>();
    for (Object r : results) {
      if (r instanceof ApiException e) {
        if (!accepted.contains(e.errorCode())) bad.add(e.errorCode() + " " + e.getMessage());
      } else if (r instanceof Throwable t) {
        bad.add(t.toString());
      }
    }
    return bad;
  }

  /** First instant, from the clock forward by 15 min, at which {@code symbol} trades continuously. */
  private static Instant openFor(AuthUser u, UUID p, String symbol) {
    Instant t = CLOCK.instant();
    for (int i = 0; i < 4 * 24 * 5; i++, t = t.plus(Duration.ofMinutes(15))) {
      CLOCK.set(t);
      Map<String, Object> q = portfolios.quote(u, p, symbol);
      if ("CONTINUOUS".equals(q.get("phase")) && q.get("depth") instanceof Number d && d.doubleValue() > 0) return t;
    }
    throw new AssertionError("pas de séance ouverte trouvée pour " + symbol);
  }

  /** Cash and positions of every portfolio of the database: no negative cash, no negative quantity. */
  private static void noNegativeAnywhere() {
    assertEquals(0L, jdbc.sql("SELECT count(*) FROM trading_portfolios WHERE cash_millimes < 0").query(Long.class)
        .single(), "trésorerie négative");
    assertEquals(0L, jdbc.sql("SELECT count(*) FROM portfolio_positions WHERE quantity < 0").query(Long.class)
        .single(), "position négative");
    var reconciliation = app.getBean(Reconciliation.class).run();
    assertTrue(Boolean.TRUE.equals(reconciliation.get("balanced")), "banque ≠ courtier : " + reconciliation);
  }

  // ------------------------------------------------------------------ scenarios

  private static AuthUser tunisPlayer;
  private static UUID tunisAccount;

  @Test
  @Order(1)
  void thirtySimultaneousBuysNeverSpendTheSameMoneyTwice() throws Exception {
    tunisPlayer = player();
    tunisAccount = account(tunisPlayer, "TND", 10_000);
    openFor(tunisPlayer, tunisAccount, "SFBT");
    double ask = num(portfolios.quote(tunisPlayer, tunisAccount, "SFBT").get("ask"));
    // each order is worth about 1 000 DT: the account can pay for nine of them, fees included, not thirty
    double quantity = Math.floor(1_000 / ask);
    List<Object> results = together(30, k -> order(tunisPlayer, tunisAccount, "SFBT", "BUY", quantity, ask * 1.02,
        null));
    assertEquals(List.of(), unexpected(results, Set.of("INSUFFICIENT_CASH", "BANK_REFUSED")));
    long accepted = results.stream().filter(r -> r instanceof Map<?, ?> m
        && !"REJECTED".equals(((Map<?, ?>) m.get("order")).get("status"))).count();
    Map<String, Object> after = portfolios.get(tunisPlayer, tunisAccount);
    assertTrue(num(after.get("cash")) >= 0 && num(after.get("availableCash")) >= -0.0005, after.toString());
    assertTrue(accepted <= 10 && accepted >= 8, "ordres acceptés : " + accepted);
    REPORT.put("30 achats simultanés, un compte de 10 000 DT", accepted + " acceptés, trésorerie "
        + after.get("cash") + " DT, disponible " + after.get("availableCash") + " DT");
    noNegativeAnywhere();
  }

  @Test
  @Order(2)
  void thirtySimultaneousSalesNeverSellTheSameShareTwice() throws Exception {
    Map<String, Object> book = portfolios.get(tunisPlayer, tunisAccount);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> positions = (List<Map<String, Object>>) book.get("positions");
    double held = positions.stream().filter(p -> "SFBT".equals(p.get("symbol"))).mapToDouble(p -> num(p.get(
        "quantity"))).sum();
    assertTrue(held > 0, "aucune action SFBT achetée");
    double each = Math.max(1, Math.floor(held / 10));
    List<Object> results = together(30, k -> order(tunisPlayer, tunisAccount, "SFBT", "SELL", each, null, null));
    assertEquals(List.of(), unexpected(results, Set.of("INSUFFICIENT_POSITION", "NO_SHORT_SELLING",
        "INSUFFICIENT_QUANTITY")));
    double sold = jdbc.sql("SELECT coalesce(sum(e.quantity), 0) FROM trading_executions e "
        + "JOIN trading_orders o ON o.id = e.order_id WHERE o.portfolio_id = ? AND o.side = 'SELL'")
        .param(tunisAccount).query(Double.class).single();
    double reserved = jdbc.sql("SELECT coalesce(sum(quantity - filled_quantity), 0) FROM trading_orders "
        + "WHERE portfolio_id = ? AND side = 'SELL' AND status IN ('OPEN', 'PARTIALLY_FILLED')").param(tunisAccount)
        .query(Double.class).single();
    assertTrue(sold + reserved <= held, "vendu " + sold + " + en attente " + reserved + " > détenu " + held);
    REPORT.put("30 ventes simultanées de " + (long) each + " titres sur " + (long) held, "vendus " + (long) sold
        + ", en attente " + (long) reserved);
    noNegativeAnywhere();
  }

  @Test
  @Order(3)
  void theSameOrderSentTwentyTimesAtOnceIsExecutedOnce() throws Exception {
    String clientId = "double-clic-" + UUID.randomUUID();
    int v = version(tunisPlayer, tunisAccount);
    String asOf = (String) portfolios.quote(tunisPlayer, tunisAccount, "SAH").get("asOf");
    var dto = new TradingDtos.SubmitOrder(new TradingDtos.OrderTerms("SAH", "BUY", "MARKET", 5, null, null),
        clientId, v, asOf);
    List<Object> results = together(20, k -> portfolios.submit(tunisPlayer, tunisAccount, dto));
    assertEquals(List.of(), unexpected(results, Set.of()));
    long orders = jdbc.sql("SELECT count(*) FROM trading_orders WHERE portfolio_id = ? AND client_order_id = ?")
        .params(tunisAccount, clientId).query(Long.class).single();
    long replays = results.stream().filter(r -> r instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("replayed")))
        .count();
    assertEquals(1, orders);
    assertEquals(19, replays);
    REPORT.put("Le même ordre envoyé 20 fois en même temps", orders + " ordre, " + replays + " réponses rejouées");
    noNegativeAnywhere();
  }

  private static final List<AuthUser> CROWD = new ArrayList<>();
  private static final List<UUID> CROWD_ACCOUNTS = new ArrayList<>();

  @Test
  @Order(4)
  void fortyPlayersBuyTheSameShareAtTheSameInstant() throws Exception {
    for (int i = 0; i < 40; i++) {
      AuthUser u = player();
      CROWD.add(u);
      CROWD_ACCOUNTS.add(account(u, "TND", 20_000));
    }
    double ask = num(portfolios.quote(CROWD.get(0), CROWD_ACCOUNTS.get(0), "SFBT").get("ask"));
    long t0 = System.nanoTime();
    List<Object> results = together(40, k -> order(CROWD.get(k), CROWD_ACCOUNTS.get(k), "SFBT", "BUY", 100,
        ask * 1.02, null));
    long ms = (System.nanoTime() - t0) / 1_000_000;
    assertEquals(List.of(), unexpected(results, Set.of()));
    long filled = results.stream().filter(r -> r instanceof Map<?, ?> m
        && num(((Map<?, ?>) m.get("order")).get("filledQuantity")) > 0).count();
    assertEquals(40, filled, "chaque joueur achète sur son propre carnet du rejeu");
    REPORT.put("40 joueurs achètent SFBT au même instant", filled + " exécutés en " + ms + " ms");
    noNegativeAnywhere();
  }

  @Test
  @Order(5)
  void theOrderBookBetweenPlayersConservesQuantities() throws Exception {
    // sellers: the 20 first players of the crowd (they hold 100 SFBT); buyers: the 20 others
    double price = num(portfolios.quote(CROWD.get(0), CROWD_ACCOUNTS.get(0), "SFBT").get("last"));
    List<Object> results = together(40, k -> orderBook.submit(CROWD.get(k), "SFBT", Map.of(
        "portfolioId", CROWD_ACCOUNTS.get(k).toString(), "side", k < 20 ? "SELL" : "BUY", "type", "LIMIT",
        "limitPrice", price, "quantity", 30)));
    assertEquals(List.of(), unexpected(results, Set.of()));
    long bought = jdbc.sql("SELECT coalesce(sum(quantity), 0) FROM order_book_trades WHERE symbol = 'SFBT'")
        .query(Long.class).single();
    long overfilled = jdbc.sql("SELECT count(*) FROM order_book_orders WHERE filled_quantity > quantity")
        .query(Long.class).single();
    long sellSide = jdbc.sql("SELECT coalesce(sum(filled_quantity), 0) FROM order_book_orders "
        + "WHERE symbol = 'SFBT' AND side = 'SELL'").query(Long.class).single();
    long buySide = jdbc.sql("SELECT coalesce(sum(filled_quantity), 0) FROM order_book_orders "
        + "WHERE symbol = 'SFBT' AND side = 'BUY'").query(Long.class).single();
    assertEquals(0, overfilled);
    assertEquals(sellSide, buySide);
    assertEquals(bought, buySide);
    assertEquals(600, bought, "20 ventes de 30 croisent 20 achats de 30");
    REPORT.put("Carnet entre joueurs, 20 vendeurs et 20 acheteurs en même temps", bought + " titres échangés, "
        + "vendus = achetés, aucun ordre dépassé");
    noNegativeAnywhere();
  }

  @Test
  @Order(6)
  void reservedCashOnTheDeskCannotBeSpentInThePlayerBook() throws Exception {
    AuthUser u = player();
    UUID p = account(u, "TND", 5_000);
    Map<String, Object> q = portfolios.quote(u, p, "SFBT");
    // a resting desk order below the market, inside the thresholds, reserves almost all the cash
    double low = Math.ceil((num(q.get("thresholdLow")) + num(q.get("bid"))) / 2 * 100) / 100;
    Map<String, Object> resting = order(u, p, "SFBT", "BUY", Math.floor(4_800 / low), low, null);
    double free = num(portfolios.get(u, p).get("availableCash"));
    assertTrue(free < 300, "disponible " + free + " ; ordre " + resting.get("order"));
    double price = num(portfolios.quote(u, p, "SFBT").get("last"));
    Object r = together(1, k -> orderBook.submit(u, "SFBT", Map.of("portfolioId", p.toString(), "side", "BUY",
        "type", "LIMIT", "limitPrice", price, "quantity", (int) Math.floor(4_000 / price)))).get(0);
    assertTrue(r instanceof ApiException, "le carnet entre joueurs a accepté de l'argent déjà réservé : " + r);
    REPORT.put("Argent réservé au bureau puis réutilisé dans le carnet entre joueurs", "refusé ("
        + ((ApiException) r).errorCode() + ")");
    noNegativeAnywhere();
  }

  @Test
  @Order(7)
  void aRoomNeverTakesMorePlayersThanItsCapacity() throws Exception {
    AuthUser host = player();
    Map<String, Object> room = rooms.create(host, Map.of("title", "Salle de charge",
        "rules", Map.of("maxParticipants", 5, "minLearningPointsForCredit", 0, "baseCreditLimitPct", 10,
            "maxCreditOutstandingPct", 50)));
    UUID roomId = UUID.fromString(String.valueOf(room.get("id")));
    List<AuthUser> guests = new ArrayList<>();
    for (int i = 0; i < 20; i++) guests.add(player());
    List<Object> results = together(20, k -> rooms.join(guests.get(k), Map.of("roomId", roomId.toString())));
    assertEquals(List.of(), unexpected(results, Set.of("ROOM_FULL")));
    long members = jdbc.sql("SELECT count(*) FROM market_room_members WHERE room_id = ? AND left_at IS NULL")
        .param(roomId).query(Long.class).single();
    assertEquals(5, members, "membres de la salle");
    REPORT.put("20 joueurs entrent en même temps dans une salle de 5 places", members + " membres");

    // one member asks for credit twenty times at once: the room's ceiling (10 % of the capital) holds
    AuthUser borrower = guests.get(results.indexOf(results.stream().filter(r -> r instanceof Map).findFirst()
        .orElseThrow()));
    UUID roomPortfolio = jdbc.sql("SELECT portfolio_id FROM market_room_members WHERE room_id = ? AND user_id = ?")
        .params(roomId, borrower.id()).query(UUID.class).single();
    long capital = jdbc.sql("SELECT initial_capital_millimes FROM trading_portfolios WHERE id = ?")
        .param(roomPortfolio).query(Long.class).single();
    double ask = capital * 0.10 / 4 / 1000;
    List<Object> credits = together(20, k -> rooms.requestCredit(borrower, roomId, Map.of("amount", ask,
        "idempotencyKey", "credit-" + k + "-" + UUID.randomUUID())));
    assertEquals(List.of(), unexpected(credits, Set.of("CREDIT_DENIED", "PORTFOLIO_CHANGED")));
    long granted = credits.stream().filter(r -> r instanceof Map).count();
    long debt = jdbc.sql("SELECT credit_debt_millimes FROM market_room_members WHERE room_id = ? AND user_id = ?")
        .params(roomId, borrower.id()).query(Long.class).single();
    long deposited = jdbc.sql("SELECT coalesce(sum(amount_millimes), 0) FROM portfolio_cash_entries "
        + "WHERE portfolio_id = ? AND type = 'DEPOSIT' AND sequence > 1").param(roomPortfolio).query(Long.class)
        .single();
    assertTrue(debt <= Math.round(capital * 0.10) + 1, "dette " + debt + " au-delà du plafond");
    assertEquals(debt, deposited, "dette inscrite ≠ argent versé");
    assertEquals(granted * Math.round(ask * 1000), debt);
    REPORT.put("20 demandes de crédit simultanées, plafond de 4 tranches", granted + " accordées, dette = argent "
        + "versé");
    noNegativeAnywhere();
  }

  /** The committee's portfolio: proposed by one, voted by two, executed once, reachable from the room only. */
  @Test
  @Order(9)
  @SuppressWarnings("unchecked")
  void aCommitteeTradesItsSharedPortfolio() throws Exception {
    AuthUser host = player();
    AuthUser member = player();
    Map<String, Object> room = rooms.create(host, Map.of("title", "Comité d'essai", "roomKind", "ARENA",
        "teamEnabled", true, "votesRequired", 2));
    UUID roomId = UUID.fromString(String.valueOf(room.get("id")));
    org.junit.jupiter.api.Assertions.assertFalse(String.valueOf(room.get("rules")).contains("sessionSalt"), "la graine du tirage est visible");
    rooms.join(member, Map.of("roomId", roomId.toString()));
    rooms.start(host, roomId);
    UUID team = jdbc.sql("SELECT portfolio_id FROM market_room_members WHERE room_id = ? AND user_id = ?")
        .params(roomId, member.id()).query(UUID.class).single();
    ApiException desk = org.junit.jupiter.api.Assertions.assertThrows(ApiException.class,
        () -> portfolios.get(host, team));
    assertEquals("PORTFOLIO_NOT_FOUND", desk.errorCode(), "le portefeuille de la salle ne s'ouvre pas du bureau");

    Map<String, Object> proposed = rooms.proposeDecision(member, roomId, Map.of("symbol", "BIAT", "side", "BUY",
        "quantity", 5, "rationale", "Première banque de la cote, position modeste."));
    UUID decisionId = UUID.fromString(String.valueOf(((Map<String, Object>) proposed.get("decision")).get("id")));
    rooms.voteDecision(host, roomId, decisionId, Map.of("vote", "FOR"));
    rooms.voteDecision(member, roomId, decisionId, Map.of("vote", "FOR"));
    // the market opens a few minutes after the room starts: until then the order waits, the decision stays approved
    Map<String, Object> done = null;
    for (int i = 0; done == null && i < 30; i++) {
      try {
        done = rooms.executeDecision(member, roomId, decisionId);
      } catch (ApiException e) {
        assertEquals("ORDER_REFUSED", e.errorCode(), e.getMessage());
        CLOCK.set(CLOCK.instant().plusSeconds(30));
      }
    }
    assertTrue(done != null, "la décision approuvée n'a jamais pu être exécutée");
    assertEquals("EXECUTED", ((Map<String, Object>) done.get("decision")).get("status"));
    assertEquals("DECISION_NOT_EXECUTABLE", org.junit.jupiter.api.Assertions.assertThrows(ApiException.class,
        () -> rooms.executeDecision(host, roomId, decisionId)).errorCode());
    List<Map<String, Object>> orders = (List<Map<String, Object>>) rooms.orders(member, roomId).get("orders");
    assertEquals(1, orders.size(), "un seul ordre pour une décision");
    assertEquals("BIAT", orders.get(0).get("symbol"));
    REPORT.put("Comité : proposition, deux votes, exécution par le membre", "1 ordre, statut "
        + orders.get(0).get("status"));
    noNegativeAnywhere();
  }

  @Test
  @Order(8)
  void optionsAndTurbosUnderConcurrency() throws Exception {
    AuthUser eu = player();
    UUID euros = account(eu, "EUR", 5_000);
    AuthUser us = player();
    UUID dollars = account(us, "USD", 5_000);
    // Paris before New York on the same day: the clock only moves forward
    openFor(eu, euros, "TTE");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> products = (List<Map<String, Object>>) portfolios.turboRange(eu, euros, "CALL")
        .get("products");
    Map<String, Object> turbo = products.stream().filter(q -> Boolean.TRUE.equals(q.get("tradable"))).findFirst()
        .orElseThrow();
    List<Object> turboResults = together(25, k -> resend(() -> {
      @SuppressWarnings("unchecked")
      List<Map<String, Object>> now = (List<Map<String, Object>>) portfolios.turboRange(eu, euros, "CALL")
          .get("products");
      Map<String, Object> q = now.stream().filter(x -> turbo.get("product").equals(x.get("product"))).findFirst()
          .orElseThrow();
      return portfolios.turboTrade(eu, euros, new TradingDtos.TurboTrade((String) q.get("product"), "BUY",
          (int) Math.floor(400 / num(q.get("ask"))), "turbo-" + UUID.randomUUID(), version(eu, euros),
          (String) q.get("asOf")));
    }));
    assertEquals(List.of(), unexpected(turboResults, Set.of("INSUFFICIENT_CASH", "BANK_REFUSED")));
    long turbosBought = turboResults.stream().filter(r -> r instanceof Map).count();
    assertTrue(turbosBought <= 13, "turbos achetés : " + turbosBought);

    openFor(us, dollars, "SPY");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> expiries = (List<Map<String, Object>>) portfolios.optionChain(us, dollars)
        .get("expiries");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> rows = (List<Map<String, Object>>) expiries.get(0).get("rows");
    @SuppressWarnings("unchecked")
    Map<String, Object> call = (Map<String, Object>) rows.get(rows.size() / 2).get("call");
    List<Object> optionResults = together(25, k -> resend(() -> portfolios.optionTrade(us, dollars,
        new TradingDtos.OptionTrade((String) call.get("contract"), "BUY", 1, "option-" + UUID.randomUUID(),
            version(us, dollars), (String) call.get("asOf")))));
    assertEquals(List.of(), unexpected(optionResults, Set.of("INSUFFICIENT_CASH", "BANK_REFUSED")));
    long contracts = optionResults.stream().filter(r -> r instanceof Map).count();
    double premium = num(call.get("ask")) * 100;
    assertTrue(contracts * premium <= 5_000 + 1, contracts + " contrats à " + premium + " $");
    REPORT.put("25 achats simultanés de turbos (5 000 €, ~400 € chacun)", turbosBought + " acceptés");
    REPORT.put("25 achats simultanés d'un call SPY (5 000 $, " + Math.round(premium) + " $ chacun)", contracts
        + " acceptés");
    noNegativeAnywhere();
  }

  @Test
  @Order(9)
  void everythingStillBalancesAtTheEnd() {
    long accounts = jdbc.sql("SELECT count(*) FROM bank.accounts").query(Long.class).single();
    long entries = jdbc.sql("SELECT count(*) FROM bank.entries").query(Long.class).single();
    long orders = jdbc.sql("SELECT count(*) FROM trading_orders").query(Long.class).single();
    noNegativeAnywhere();
    REPORT.put("Bilan", accounts + " comptes en banque, " + entries + " avis, " + orders
        + " ordres ; banque = courtier au millième");
  }

}
