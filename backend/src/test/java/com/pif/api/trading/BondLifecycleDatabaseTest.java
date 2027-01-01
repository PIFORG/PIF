package com.pif.api.trading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.PifApiApplication;
import com.pif.api.data.AuthRepository;
import com.pif.api.market.BvmtReplay;
import com.pif.api.security.AuthUser;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.postgresql.PGConnection;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A BTA's life in the real engine: bought at the dealer's ask with the 0.05 % commission, its coupon credited net of
 * the 20 % withholding, and repaid at par at maturity with its last coupon. The application runs on a throwaway
 * database {@code pif_bond_test}; the terrain is copied from {@code pif} through a READ ONLY connection, so {@code pif}
 * is never written. The game clock is moved to the replayed dates of June and July 2023.
 *
 * <p>Run it on purpose (about a minute): {@code ./mvnw -o test -Dtest=BondLifecycleDatabaseTest -Dpif.dbtest=true}.
 */
@EnabledIfSystemProperty(named = "pif.dbtest", matches = "true")
class BondLifecycleDatabaseTest {

  private static final String TEST_DB = "pif_bond_test";
  private static final List<String> MARKET_TABLES = List.of("market_data_sources", "market_import_batches",
      "market_instruments_ext", "instruments", "market_price_bars", "market_macro_observations",
      "market_news_items_real", "market_dividends", "market_crisis_episodes");
  /** BTA 6 % juin 2023: échéance jeudi 15/06/2023. */
  private static final String JUNE_2023 = "TN0008000648";
  /** BTA 7 % juillet 2028: coupon du lundi 10/07/2023. */
  private static final String JULY_2028 = "TN0008000697";

  private static String server;
  private static String dbUser;
  private static String dbPassword;
  private static ConfigurableApplicationContext app;
  private static final MovableClock CLOCK = new MovableClock(Instant.parse("2026-12-26T12:00:00Z"));
  private static JdbcClient jdbc;

  @BeforeAll
  static void start() throws Exception {
    Path env = Path.of(".env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    String url = Files.readAllLines(env).stream().filter(l -> l.startsWith("DATABASE_URL=")).findFirst()
        .map(l -> l.substring("DATABASE_URL=".length()).trim().replace("\"", "")).orElse(null);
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
    copyTerrain(testUrl);
    app = new SpringApplicationBuilder(PifApiApplication.class)
        .web(WebApplicationType.NONE)
        .initializers(ctx -> ((GenericApplicationContext) ctx).registerBean("bondTestClock", Clock.class,
            () -> CLOCK, bd -> bd.setPrimary(true)))
        .run("--spring.datasource.url=" + testUrl, "--spring.datasource.username=" + dbUser,
            "--spring.datasource.password=" + dbPassword, "--ALPACA_API_KEY_ID=", "--ALPACA_API_SECRET_KEY=",
            "--logging.level.root=WARN");
    jdbc = JdbcClient.create(app.getBean(javax.sql.DataSource.class));
    // every write below goes to the throwaway database
    assertEquals(TEST_DB, jdbc.sql("SELECT current_database()").query(String.class).single());
  }

  private static void copyTerrain(String testUrl) throws Exception {
    try (Connection source = DriverManager.getConnection(server + "pif?currentSchema=market", dbUser, dbPassword);
        Connection target = DriverManager.getConnection(testUrl, dbUser, dbPassword)) {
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
    if (app != null) app.close();
    if (server == null) return;
    try (Connection c = DriverManager.getConnection(server + "postgres", dbUser, dbPassword);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
    }
  }

  static final class MovableClock extends Clock {
    private volatile Instant now;

    MovableClock(Instant now) {
      this.now = now;
    }

    void set(Instant at) {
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

  /** Noon of the game day replaying {@code date}. */
  private static Instant noonOf(LocalDate date) {
    return app.getBean(BvmtReplay.class).sessionStart(date).orElseThrow().plus(Duration.ofHours(12));
  }

  private static double num(Object o) {
    return ((Number) o).doubleValue();
  }

  private static Map<String, Object> buy(PortfoliosService portfolios, AuthUser u, UUID p, String symbol, int n) {
    int v = ((Number) portfolios.get(u, p).get("version")).intValue();
    String asOf = (String) portfolios.quote(u, p, symbol).get("asOf");
    return portfolios.submit(u, p, new TradingDtos.SubmitOrder(
        new TradingDtos.OrderTerms(symbol, "BUY", "MARKET", n, null, null), "bta-" + UUID.randomUUID(), v, asOf));
  }

  @Test
  void aBtaIsBoughtAtTheAskPaysItsCouponNetAndIsRepaidAtPar() {
    PortfoliosService portfolios = app.getBean(PortfoliosService.class);
    AuthRepository auth = app.getBean(AuthRepository.class);
    UUID userId = UUID.randomUUID();
    auth.insertDemoUserIfAbsent(userId, "obligataire@bta.test", "Porteur", "BTA", "non-utilisé", CLOCK.instant());
    AuthUser u = new AuthUser(auth.findUserById(userId).orElseThrow(), null);
    UUID p = UUID.fromString((String) portfolios.create(u,
        new TradingDtos.CreatePortfolio("BTA", 100_000, 100, "TND", "CTO")).get("id"));

    CLOCK.set(noonOf(LocalDate.of(2023, 6, 1)));
    // a limit order is refused: the dealer quotes, the player takes
    ApiException limit = org.junit.jupiter.api.Assertions.assertThrows(ApiException.class, () -> portfolios.preview(u,
        p, new TradingDtos.OrderTerms(JUNE_2023, "BUY", "LIMIT", 10, 1000.0, null)));
    assertEquals("BOND_MARKET_ORDERS_ONLY", limit.errorCode());

    Map<String, Object> q = portfolios.quote(u, p, JUNE_2023);
    double ask = num(q.get("ask"));
    double mid = num(q.get("mid"));
    assertEquals(0.475, ask - mid, 1e-9, "demi-fourchette mesurée : 0,0475 % de 1 000 DT");
    double cash0 = num(portfolios.get(u, p).get("cash"));
    buy(portfolios, u, p, JUNE_2023, 10);
    double cost = 10 * ask;
    double fee = Math.max(0.5, Math.round(cost * 1000 * 0.0005) / 1000.0); // au millime
    double cash1 = num(portfolios.get(u, p).get("cash"));
    assertEquals(cash0 - cost - fee, cash1, 1e-6, "10 titres au cours vendeur + commission de 0,05 %");
    buy(portfolios, u, p, JULY_2028, 10);
    double cash2 = num(portfolios.get(u, p).get("cash"));

    // past the maturity of 15/06/2023 and the coupon of 10/07/2023
    CLOCK.set(noonOf(LocalDate.of(2023, 7, 20)));
    Map<String, Object> after = portfolios.get(u, p);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> positions = (List<Map<String, Object>>) after.get("positions");
    assertTrue(positions.stream().noneMatch(x -> JUNE_2023.equals(x.get("symbol"))), "ligne échue remboursée");
    assertTrue(positions.stream().anyMatch(x -> JULY_2028.equals(x.get("symbol"))));
    // June 2023: 10 × 60 DT gross − 20 % + 10 × 1 000 DT; July 2028: 10 × 70 DT gross − 20 %
    double expected = cash2 + 10 * 60 * 0.8 + 10 * 1000 + 10 * 70 * 0.8;
    assertEquals(expected, num(after.get("cash")), 1e-6);

    List<String> entries = jdbc.sql("SELECT description FROM platform.portfolio_cash_entries WHERE portfolio_id = ? "
        + "ORDER BY sequence").param(p).query(String.class).list();
    assertTrue(entries.stream().anyMatch(d -> d.startsWith("Coupon " + JUNE_2023 + " : 10 x 60.000 DT")
        && d.contains("retenue à la source 20 % : 120.000 DT") && d.contains("15/06/2023")), entries.toString());
    assertTrue(entries.stream().anyMatch(d -> d.startsWith("Coupon " + JULY_2028 + " : 10 x 70.000 DT")
        && d.contains("140.000 DT") && d.contains("10/07/2023")), entries.toString());
    Long repaid = jdbc.sql("SELECT count(*) FROM platform.trading_orders o JOIN market.instruments i "
        + "ON i.id = o.instrument_id WHERE o.portfolio_id = ? AND i.symbol = ? AND o.side = 'SELL' "
        + "AND o.status = 'FILLED' AND o.average_price_millimes = 1000000").param(p).param(JUNE_2023)
        .query(Long.class).single();
    assertEquals(1L, repaid, "remboursement au pair : vente de la ligne à 1 000 DT");

    // reading again books nothing twice
    assertEquals(num(after.get("cash")), num(portfolios.get(u, p).get("cash")), 1e-9);
  }
}
