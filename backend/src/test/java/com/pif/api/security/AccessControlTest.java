package com.pif.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.PifApiApplication;
import com.pif.api.crypto.PasswordHasher;
import com.pif.api.data.AuthRepository;
import com.pif.api.rooms.MarketRoomsService;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.PortfoliosService;
import com.pif.api.trading.TradingDtos;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

/**
 * Access control, end to end: the real application on a random port, real HTTP requests with real tokens, on a
 * throwaway database ({@code pif_access_test}, dropped at the end; {@code pif} is never touched).
 *
 * <p>Four people: Amira owns everything (accounts, a resting order, Finboursa, learning, actuarial work, a private room);
 * Bilel is another player who tries every route on Amira's resources; Chiraz has joined Amira's room but is not its
 * host; nobody is the anonymous visitor. Each attempt must be refused (401, 403 or 404, never a 2xx), and at the end
 * nothing of Amira's has changed. Positive controls show that the same routes do answer their owner, so a refusal is
 * the access rule and not a broken route.
 */
class AccessControlTest {

  private static final String TEST_DB = "pif_access_test";
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final Set<Integer> REFUSED = Set.of(403, 404);

  private static String server;
  private static String dbUser;
  private static String dbPassword;
  private static ConfigurableApplicationContext app;
  private static JdbcClient jdbc;
  private static String base;

  private static UUID amira;
  private static UUID chiraz;
  private static String amiraToken;
  private static String bilelToken;
  private static String adminToken;
  private static String chirazToken;
  private static UUID account;
  private static UUID bookOrder;
  private static UUID conversation;
  private static UUID decision;
  private static UUID alert;
  private static UUID learning;
  private static UUID scenario;
  private static UUID simulation;
  private static UUID reserving;
  private static UUID room;
  private static UUID amiraSession;

  /** Every attempt and its answer, printed at the end for the report. */
  private static final List<String> LOG = new ArrayList<>();

  @BeforeAll
  static void start() throws Exception {
    Path env = Path.of(".env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    String url = Files.readAllLines(env).stream().filter(l -> l.startsWith("DATABASE_URL=")).findFirst()
        .map(l -> l.substring("DATABASE_URL=".length()).trim()).orElse(null);
    Assumptions.assumeTrue(url != null, "DATABASE_URL absent : test ignoré");
    URI uri = URI.create(url);
    String[] credentials = uri.getUserInfo().split(":", 2);
    dbUser = URLDecoder.decode(credentials[0], StandardCharsets.UTF_8);
    dbPassword = URLDecoder.decode(credentials[1], StandardCharsets.UTF_8);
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

    app = new SpringApplicationBuilder(PifApiApplication.class)
        .run("--server.port=0", "--spring.datasource.url=" + testUrl, "--spring.datasource.username=" + dbUser,
            "--spring.datasource.password=" + dbPassword, "--ALPACA_API_KEY_ID=", "--ALPACA_API_SECRET_KEY=",
            "--AUTH_RATE_LIMIT_LIMIT=100000", "--logging.level.root=WARN");
    jdbc = JdbcClient.create(app.getBean(javax.sql.DataSource.class));
    assertEquals(TEST_DB, jdbc.sql("SELECT current_database()").query(String.class).single());
    base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port") + "/api";

    String password = "Acces-Test-" + UUID.randomUUID();
    String hash = app.getBean(PasswordHasher.class).hash(password);
    amira = person("amira@acces.test", "Amira", hash);
    person("bilel@acces.test", "Bilel", hash);
    chiraz = person("chiraz@acces.test", "Chiraz", hash);
    amiraToken = login("amira@acces.test", password);
    bilelToken = login("bilel@acces.test", password);
    chirazToken = login("chiraz@acces.test", password);
    UUID admin = person("admin@acces.test", "Admin", hash);
    jdbc.sql("UPDATE users SET role = 'ADMIN' WHERE id = ?").param(admin).update();
    adminToken = login("admin@acces.test", password);
    amiraSession = jdbc.sql("SELECT id FROM auth_sessions WHERE user_id = ?").param(amira).query(UUID.class).single();

    AuthUser a = user(amira);
    var portfolios = app.getBean(PortfoliosService.class);
    account = UUID.fromString((String) portfolios.create(a,
        new TradingDtos.CreatePortfolio("Compte d'Amira", 10_000, 100, "TND", "CTO")).get("id"));
    // the order book needs the instrument it quotes: one row of the real catalogue (SFBT, BVMT)
    jdbc.sql("INSERT INTO market.instruments (id, symbol, name, asset_class, sector, quote_currency, provider_id, "
        + "provider_symbol, updated_at) VALUES (gen_random_uuid(), 'SFBT', 'SFBT', 'EQUITY', 'Consommation', 'TND', "
        + "'CMF_BVMT_HIST', 'TN0001100254', now())").update();
    bookOrder = UUID.randomUUID();
    jdbc.sql("INSERT INTO order_book_orders (id, symbol, user_id, portfolio_id, side, type, quantity, "
        + "limit_price_millimes) VALUES (?, 'SFBT', ?, ?, 'BUY', 'LIMIT', 10, 12000)")
        .params(bookOrder, amira, account).update();
    conversation = UUID.randomUUID();
    jdbc.sql("INSERT INTO echo_conversations (id, user_id, title) VALUES (?, ?, 'Mon budget')")
        .params(conversation, amira).update();
    jdbc.sql("INSERT INTO echo_messages (conversation_id, user_id, role, content) VALUES (?, ?, 'USER', 'privé')")
        .params(conversation, amira).update();
    decision = UUID.randomUUID();
    jdbc.sql("INSERT INTO echo_decisions (id, user_id, intent) VALUES (?, ?, 'PEDAGOGIQUE')")
        .params(decision, amira).update();
    alert = UUID.randomUUID();
    jdbc.sql("INSERT INTO echo_alerts (id, user_id, fingerprint, code, severity, title, message) "
        + "VALUES (?, ?, 'f1', 'C1', 'INFO', 'Alerte', 'Message')").params(alert, amira).update();
    learning = UUID.randomUUID();
    jdbc.sql("INSERT INTO learning_sessions (id, user_id, mission_slug, mission_version, mentor_mode, updated_at) "
        + "VALUES (?, ?, 'premiere-mission', 1, 'GUIDED', now())").params(learning, amira).update();
    scenario = UUID.randomUUID();
    jdbc.sql("INSERT INTO actuarial_scenarios (id, user_id, name, kind, model_version, inputs, results, updated_at) "
        + "VALUES (?, ?, 'Tarif', 'PRICING', 'v1', '{}', '{}', now())").params(scenario, amira).update();
    simulation = UUID.randomUUID();
    jdbc.sql("INSERT INTO actuarial_simulation_runs (id, user_id, engine_version, seed, simulations, duration_ms, "
        + "inputs, results) VALUES (?, ?, 'v1', 1, 1000, 1, '{}', '{}')").params(simulation, amira).update();
    reserving = UUID.randomUUID();
    jdbc.sql("INSERT INTO actuarial_reserving_runs (id, user_id, label, model_version, first_origin, origin_count, "
        + "valuation_year, data_checksum, inputs, results) VALUES (?, ?, 'Provision', 'v1', 2020, 3, 2022, ?, '{}', "
        + "'{}')").params(reserving, amira, "0".repeat(64)).update();

    var rooms = app.getBean(MarketRoomsService.class);
    Map<String, Object> created = rooms.create(a, Map.of("title", "Salle privée d'Amira", "visibility", "PRIVATE"));
    room = UUID.fromString(String.valueOf(created.get("id")));
    rooms.join(user(chiraz), Map.of("code", String.valueOf(created.get("code"))));
  }

  @AfterAll
  static void stop() throws Exception {
    LOG.forEach(l -> System.out.println("[accès] " + l));
    if (app != null) app.close();
    if (server == null) return;
    try (Connection c = DriverManager.getConnection(server + "postgres", dbUser, dbPassword);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + TEST_DB + " WITH (FORCE)");
    }
  }

  // ------------------------------------------------------------------ helpers

  private static UUID person(String email, String first, String hash) {
    UUID id = UUID.randomUUID();
    app.getBean(AuthRepository.class).insertDemoUserIfAbsent(id, email, first, "Test", hash, Instant.now());
    return id;
  }

  private static AuthUser user(UUID id) {
    return new AuthUser(app.getBean(AuthRepository.class).findUserById(id).orElseThrow(), null);
  }

  private static String login(String email, String password) throws Exception {
    Answer a = call(null, "POST", "/auth/login", Map.of("email", email, "password", password));
    assertEquals(200, a.status, "connexion de " + email + " : " + a.body);
    return String.valueOf(a.json().get("accessToken"));
  }

  record Answer(int status, String body) {
    @SuppressWarnings("unchecked")
    Map<String, Object> json() {
      try {
        return JSON.readValue(body, Map.class);
      } catch (Exception e) {
        return Map.of();
      }
    }

    String code() {
      Object c = json().get("errorCode");
      return c == null ? "" : c.toString();
    }
  }

  private static Answer call(String token, String method, String path, Object body) throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", "application/json");
    if (token != null) b.header("Authorization", "Bearer " + token);
    String payload = body == null ? (method.equals("GET") ? null : "{}") : JSON.writeValueAsString(body);
    b.method(method, payload == null ? HttpRequest.BodyPublishers.noBody()
        : HttpRequest.BodyPublishers.ofString(payload));
    HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    return new Answer(r.statusCode(), r.body());
  }

  /** One attempt that must be refused with one of the given statuses. */
  private static void refused(List<String> failures, String who, String token, String method, String path,
      Object body, Set<Integer> expected) throws Exception {
    Answer a = call(token, method, path, body);
    LOG.add(who + " " + method + " " + path + " -> " + a.status + " " + a.code());
    if (!expected.contains(a.status)) failures.add(who + " " + method + " " + path + " -> " + a.status + " " + a.body);
  }

  private static void ok(String token, String method, String path) throws Exception {
    Answer a = call(token, method, path, null);
    LOG.add("propriétaire " + method + " " + path + " -> " + a.status);
    assertEquals(200, a.status, method + " " + path + " doit répondre à son propriétaire : " + a.body);
  }

  // ------------------------------------------------------------------ tests

  @Test
  void theOwnerIsAnswered() throws Exception {
    ok(amiraToken, "GET", "/portfolios/" + account);
    ok(amiraToken, "GET", "/portfolios/" + account + "/bank");
    ok(amiraToken, "GET", "/portfolios/" + account + "/cash-entries");
    ok(amiraToken, "GET", "/echo/conversations/" + conversation);
    ok(amiraToken, "GET", "/echo/decisions/" + decision);
    ok(amiraToken, "GET", "/rooms/" + room);
    ok(chirazToken, "GET", "/rooms/" + room + "/state");
  }

  @Test
  void anotherPlayerCanNeitherReadNorChangeWhatIsNotHis() throws Exception {
    List<String> failures = new ArrayList<>();
    String b = bilelToken;
    String p = "/portfolios/" + account;
    // well-formed bodies, so that what refuses them is the owner check and not the validation
    Map<String, Object> preview = Map.of("symbol", "SFBT", "side", "BUY", "type", "MARKET", "quantity", 1);
    Map<String, Object> order = new LinkedHashMap<>(preview);
    order.put("clientOrderId", "bilel-" + UUID.randomUUID().toString().substring(0, 8));
    order.put("expectedVersion", 0);
    order.put("quoteAsOf", Instant.now().toString());
    String key = "bilel-" + UUID.randomUUID().toString().substring(0, 8);
    for (String path : List.of(p, p + "/analytics", p + "/bank", p + "/cash-entries", p + "/executions",
        p + "/history", p + "/options", p + "/options/chain", p + "/orders", p + "/orders/" + UUID.randomUUID(),
        p + "/quotes/SFBT", p + "/turbos", p + "/turbos/range")) {
      refused(failures, "Bilel", b, "GET", path, null, REFUSED);
    }
    refused(failures, "Bilel", b, "POST", p + "/orders", order, REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/orders/preview", preview, REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/orders/" + UUID.randomUUID() + "/cancel", null, REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/cash-flows", Map.of("type", "WITHDRAWAL", "amount", 1000,
        "expectedVersion", 0), REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/risk/pretrade", preview, REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/options/trades", Map.of("contract", "SPY270115C00730000",
        "side", "BUY", "quantity", 1, "clientOrderId", key, "expectedVersion", 0, "quoteAsOf",
        Instant.now().toString()), REFUSED);
    refused(failures, "Bilel", b, "POST", p + "/turbos/trades", Map.of("product", "TCAC-C-7000-100", "side", "BUY",
        "quantity", 1, "clientOrderId", key, "expectedVersion", 0, "quoteAsOf", Instant.now().toString()), REFUSED);

    refused(failures, "Bilel", b, "POST", "/orderbook/SFBT/orders", Map.of("portfolioId", account.toString(),
        "side", "SELL", "type", "LIMIT", "quantity", 1, "limitPrice", 12), REFUSED);
    refused(failures, "Bilel", b, "DELETE", "/orderbook/SFBT/orders/" + bookOrder, null, REFUSED);

    String conv = "/echo/conversations/" + conversation;
    String dec = "/echo/decisions/" + decision;
    refused(failures, "Bilel", b, "GET", conv, null, REFUSED);
    refused(failures, "Bilel", b, "DELETE", conv, null, REFUSED);
    refused(failures, "Bilel", b, "GET", dec, null, REFUSED);
    refused(failures, "Bilel", b, "PATCH", dec, Map.of("note", "modifié"), REFUSED);
    refused(failures, "Bilel", b, "POST", dec + "/review", Map.of("outcome", "GOOD"), REFUSED);
    refused(failures, "Bilel", b, "DELETE", dec, null, REFUSED);
    refused(failures, "Bilel", b, "POST", "/echo/alerts/" + alert + "/read", null, REFUSED);
    refused(failures, "Bilel", b, "POST", "/echo/alerts/" + alert + "/dismiss", null, REFUSED);

    String l = "/learning/sessions/" + learning;
    for (String path : List.of(l, l + "/assessment", l + "/timeline", l + "/compare/" + learning)) {
      refused(failures, "Bilel", b, "GET", path, null, REFUSED);
    }
    Map<String, Object> advance = Map.of("type", "ADVANCE");
    refused(failures, "Bilel", b, "POST", l + "/abandon", Map.of(), REFUSED);
    refused(failures, "Bilel", b, "POST", l + "/mentor", Map.of(), REFUSED);
    refused(failures, "Bilel", b, "POST", l + "/commands", Map.of("idempotencyKey", key, "expectedSeq", 0,
        "command", advance), REFUSED);
    refused(failures, "Bilel", b, "POST", l + "/branches", Map.of("fromSeq", 1, "strategy", "HOLD"), REFUSED);
    refused(failures, "Bilel", b, "POST", l + "/orders/preview", Map.of("order", Map.of("type", "PLACE_ORDER",
        "symbol", "SFBT", "side", "BUY", "orderType", "MARKET", "quantity", 1, "rationale", "DIVERSIFY")), REFUSED);

    for (String path : List.of("/actuarial/scenarios/" + scenario, "/actuarial/simulations/" + simulation,
        "/actuarial/reserving/runs/" + reserving)) {
      refused(failures, "Bilel", b, "GET", path, null, REFUSED);
      refused(failures, "Bilel", b, "DELETE", path, null, REFUSED);
    }

    refused(failures, "Bilel", b, "DELETE", "/auth/sessions/" + amiraSession, null, REFUSED);

    assertTrue(failures.isEmpty(), "accès non refusés :\n" + String.join("\n", failures));
    Answer list = call(b, "GET", "/portfolios", null);
    assertFalse(list.body.contains(account.toString()), "la liste de Bilel ne montre pas le compte d'Amira");
  }

  @Test
  void aPrivateRoomIsClosedToOutsidersAndRunByItsHostOnly() throws Exception {
    List<String> failures = new ArrayList<>();
    String r = "/rooms/" + room;
    for (String path : List.of(r, r + "/state", r + "/market", r + "/portfolio", r + "/messages", r + "/credit",
        r + "/review", r + "/decisions", r + "/forecast", r + "/archive", r + "/orders")) {
      refused(failures, "Bilel (hors salle)", bilelToken, "GET", path, null, REFUSED);
    }
    refused(failures, "Bilel (hors salle)", bilelToken, "POST", "/rooms/join", Map.of("roomId", room.toString()),
        REFUSED);
    refused(failures, "Bilel (hors salle)", bilelToken, "POST", r + "/messages", Map.of("body", "bonjour"), REFUSED);
    refused(failures, "Bilel (hors salle)", bilelToken, "POST", r + "/orders", Map.of("symbol", "SFBT", "side",
        "BUY", "quantity", 1), REFUSED);
    refused(failures, "Bilel (hors salle)", bilelToken, "POST", r + "/credit/request", Map.of("amount", 1000),
        REFUSED);
    refused(failures, "Bilel (hors salle)", bilelToken, "POST", r + "/orders/" + UUID.randomUUID() + "/cancel",
        Map.of(), REFUSED);
    // points become capital: only a mission passed on the platform gives some, whatever the client claims
    for (String kind : List.of("TUTORIAL", "CHALLENGE", "RISK_PRACTICE", "QUIZ")) {
      refused(failures, "Chiraz (membre)", chirazToken, "POST", r + "/rewards/claim",
          Map.of("sourceKind", kind, "sourceRef", "inventé-" + kind), Set.of(400));
    }
    refused(failures, "Chiraz (membre)", chirazToken, "POST", r + "/rewards/claim",
        Map.of("sourceKind", "MISSION", "sourceRef", "mission-non-faite"), Set.of(403, 409));
    List<String> hostOnly = List.of("/start", "/pause", "/end", "/clock/advance", "/clock/next-shock",
        "/clock/trough", "/crash", "/massive-order", "/agent/tick", "/facilitator", "/function-role");
    for (String action : hostOnly) {
      refused(failures, "Bilel (hors salle)", bilelToken, "POST", r + action, Map.of("userId", chiraz.toString()),
          REFUSED);
      refused(failures, "Chiraz (membre)", chirazToken, "POST", r + action, Map.of("userId", chiraz.toString()),
          Set.of(403));
    }
    assertTrue(failures.isEmpty(), "accès non refusés :\n" + String.join("\n", failures));
    assertEquals("LOBBY", jdbc.sql("SELECT status::text FROM market_rooms WHERE id = ?").param(room)
        .query(String.class).single(), "la salle n'a pas bougé");
  }

  @Test
  void administrationIsForAdministratorsAndEverythingNeedsAToken() throws Exception {
    List<String> failures = new ArrayList<>();
    for (String path : List.of("/admin/overview", "/admin/users", "/admin/users/" + amira, "/admin/audit-events",
        "/admin/bank/reconciliation", "/admin/platform/supervision", "/admin/platform/markets",
        "/admin/platform/news", "/admin/platform/challenges")) {
      refused(failures, "Bilel (joueur)", bilelToken, "GET", path, null, Set.of(403));
    }
    refused(failures, "Bilel (joueur)", bilelToken, "PATCH", "/admin/users/" + amira + "/role",
        Map.of("role", "INVESTOR", "reason", "essai"), Set.of(403));
    refused(failures, "Bilel (joueur)", bilelToken, "PATCH", "/admin/users/" + amira + "/status",
        Map.of("status", "SUSPENDED", "reason", "essai"), Set.of(403));
    for (String path : List.of("/portfolios", "/portfolios/" + account, "/users/me/preferences", "/rooms",
        "/echo/conversations", "/admin/users", "/auth/sessions")) {
      refused(failures, "anonyme", null, "GET", path, null, Set.of(401));
    }
    refused(failures, "jeton falsifié", amiraToken.substring(0, amiraToken.length() - 3) + "abc", "GET",
        "/portfolios/" + account, null, Set.of(401));
    assertTrue(failures.isEmpty(), "accès non refusés :\n" + String.join("\n", failures));
  }

  @Test
  @SuppressWarnings("unchecked")
  void aChallengeScoreIsReadByTheServerNotTypedByThePlayer() throws Exception {
    List<Map<String, Object>> list = (List<Map<String, Object>>) call(bilelToken, "GET", "/challenges", null).json()
        .get("challenges");
    String id = String.valueOf(list.get(0).get("id"));
    Answer early = call(bilelToken, "POST", "/challenges/" + id + "/submit", Map.of("finalEquity", 2_000_000));
    assertEquals(409, early.status, "soumettre sans avoir rejoint : " + early.body);

    Answer joined = call(bilelToken, "POST", "/challenges/" + id + "/join", null);
    assertEquals(200, joined.status, joined.body);
    String accountId = String.valueOf(((Map<String, Object>) joined.json().get("me")).get("accountId"));
    assertEquals(200, call(bilelToken, "GET", "/portfolios/" + accountId, null).status, "le compte du défi est à lui");

    // the number in the body is ignored: the server reads the account's session returns (none yet) and refuses to
    // rank it; nothing enters the ranking. Submitting once only is proved in ChallengeServiceTest.
    Answer sent = call(bilelToken, "POST", "/challenges/" + id + "/submit", Map.of("finalEquity", 2_000_000));
    assertEquals(409, sent.status, sent.body);
    assertTrue(sent.body.contains("NOT_ENOUGH_SESSIONS"), sent.body);
    List<Map<String, Object>> ranking = (List<Map<String, Object>>) call(bilelToken, "GET", "/challenges/" + id, null)
        .json().get("ranking");
    assertTrue(ranking.isEmpty(), "aucun score saisi par le joueur : " + ranking);
    LOG.add("Bilel soumet finalEquity = 2 000 000 -> refusé : le serveur mesure 0 séance sur le compte du défi");
  }

  /**
   * Cahier PIF § 4, traçabilité: every money operation leaves a trace — who, when, from which address (as a digest)
   * and session, on which compte-titres — and a refused one too. Only the administrator reads the journal.
   */
  @Test
  @SuppressWarnings("unchecked")
  void everyMoneyOperationIsTracedAndOnlyTheAdministratorReadsIt() throws Exception {
    UUID bilel = jdbc.sql("SELECT id FROM users WHERE email = 'bilel@acces.test'").query(UUID.class).single();
    UUID bilelSession = jdbc.sql("SELECT id FROM auth_sessions WHERE user_id = ?").param(bilel).query(UUID.class)
        .single();
    Answer opened = call(bilelToken, "POST", "/portfolios", Map.of("name", "Compte tracé", "initialCapital", 5_000,
        "currency", "TND", "accountType", "CTO"));
    assertEquals(201, opened.status, opened.body);
    String portfolio = String.valueOf(opened.json().get("id"));
    Answer deposit = call(bilelToken, "POST", "/portfolios/" + portfolio + "/cash-flows",
        Map.of("type", "DEPOSIT", "amount", 1_000, "expectedVersion", opened.json().get("version")));
    assertTrue(deposit.status == 200 || deposit.status == 201, deposit.body);
    Answer tooMuch = call(bilelToken, "POST", "/portfolios/" + portfolio + "/cash-flows",
        Map.of("type", "WITHDRAWAL", "amount", 999_000, "expectedVersion", deposit.json().get("version")));
    assertEquals("INSUFFICIENT_CASH", tooMuch.code(), tooMuch.body);

    // one trace per movement, written with it: same number as the courtier's ledger lines
    List<Map<String, Object>> traces = jdbc.sql("SELECT actor_user_id, subject_user_id, outcome::text AS outcome, "
            + "context::text AS context FROM audit_events WHERE event_type = 'CASH_MOVEMENT' "
            + "AND context ->> 'portfolioId' = ? ORDER BY created_at").param(portfolio)
        .query((rs, n) -> {
          Map<String, Object> m = new java.util.HashMap<>();
          m.put("actor", rs.getObject("actor_user_id"));
          m.put("subject", rs.getObject("subject_user_id"));
          m.put("context", JSON.readValue(rs.getString("context"), Map.class));
          return m;
        }).list();
    long ledger = jdbc.sql("SELECT count(*) FROM portfolio_cash_entries WHERE portfolio_id = ?::uuid")
        .param(portfolio).query(Long.class).single();
    assertEquals(2, ledger, "capital initial + versement");
    assertEquals(ledger, traces.size(), "un mouvement, une trace");
    for (Map<String, Object> t : traces) {
      Map<String, Object> c = (Map<String, Object>) t.get("context");
      assertEquals(bilel, t.get("actor"), "qui");
      assertEquals(bilel, t.get("subject"));
      assertEquals("PLAYER", c.get("origin"));
      assertEquals(bilelSession.toString(), c.get("sessionId"), "quelle session");
      assertTrue(String.valueOf(c.get("ipDigest")).matches("[0-9a-f]{64}"), "adresse en empreinte : " + c);
      assertTrue(!String.valueOf(c).contains("127.0.0.1") && !String.valueOf(c).contains("0:0:0:0"),
          "l'adresse elle-même n'est jamais écrite");
      assertTrue(String.valueOf(c.get("route")).startsWith("POST /api/portfolios"), "quelle requête");
      assertTrue(c.get("adviceId") != null && c.get("valueAt") != null);
    }
    assertEquals("DEPOSIT", ((Map<String, Object>) traces.get(1).get("context")).get("type"));
    assertEquals(1_000_000, ((Number) ((Map<String, Object>) traces.get(1).get("context")).get("amountMillimes"))
        .longValue());
    // every trace points at a bank advice that exists
    for (Map<String, Object> t : traces) {
      String advice = String.valueOf(((Map<String, Object>) t.get("context")).get("adviceId"));
      assertEquals(1L, jdbc.sql("SELECT count(*) FROM bank.entries WHERE advice_id = ?::uuid").param(advice)
          .query(Long.class).single());
    }
    // the refused withdrawal left no movement but a trace
    Map<String, Object> refusal = jdbc.sql("SELECT outcome::text AS o, actor_user_id, context::text AS c "
            + "FROM audit_events WHERE event_type = 'CASH_MOVEMENT_REFUSED' AND context ->> 'portfolioId' = ?")
        .param(portfolio).query((rs, n) -> Map.<String, Object>of("outcome", rs.getString("o"),
            "actor", rs.getObject("actor_user_id"), "context", rs.getString("c"))).single();
    assertEquals("DENIED", refusal.get("outcome"));
    assertEquals(bilel, refusal.get("actor"));
    assertTrue(String.valueOf(refusal.get("context")).contains("INSUFFICIENT_CASH"));

    // the administrator reads it; a player does not
    String path = "/admin/audit-events?eventType=CASH_MOVEMENT&subjectUserId=" + bilel;
    assertEquals(403, call(bilelToken, "GET", path, null).status);
    Answer read = call(adminToken, "GET", path, null);
    assertEquals(200, read.status, read.body);
    assertTrue(read.body.contains(portfolio) && read.body.contains("\"addressTag\""), read.body);
    assertTrue(!read.body.contains("ipDigest"), "l'empreinte complète reste en base");
  }

  @Test
  void nothingOfTheOwnersHasChanged() throws Exception {
    anotherPlayerCanNeitherReadNorChangeWhatIsNotHis();
    Map<String, Object> state = new LinkedHashMap<>();
    state.put("ordre", jdbc.sql("SELECT status FROM order_book_orders WHERE id = ?").param(bookOrder)
        .query(String.class).single());
    state.put("session", jdbc.sql("SELECT revoked_at IS NULL FROM auth_sessions WHERE id = ?").param(amiraSession)
        .query(Boolean.class).single());
    state.put("conversation", jdbc.sql("SELECT count(*) FROM echo_conversations WHERE id = ?").param(conversation)
        .query(Long.class).single());
    state.put("decision", jdbc.sql("SELECT status FROM echo_decisions WHERE id = ?").param(decision)
        .query(String.class).single());
    state.put("alerte", jdbc.sql("SELECT read_at IS NULL AND status = 'ACTIVE' FROM echo_alerts WHERE id = ?")
        .param(alert).query(Boolean.class).single());
    state.put("argent", jdbc.sql("SELECT cash_millimes FROM trading_portfolios WHERE id = ?").param(account)
        .query(Long.class).single());
    state.put("actuariat", jdbc.sql("SELECT (SELECT count(*) FROM actuarial_scenarios) + (SELECT count(*) FROM "
        + "actuarial_simulation_runs) + (SELECT count(*) FROM actuarial_reserving_runs)").query(Long.class).single());
    assertEquals(Map.of("ordre", "OPEN", "session", true, "conversation", 1L, "decision", "OPEN", "alerte", true,
        "argent", 10_000_000L, "actuariat", 3L), state);
  }
}
