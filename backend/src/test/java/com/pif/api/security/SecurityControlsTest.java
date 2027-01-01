package com.pif.api.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.pif.api.PifApiApplication;
import com.pif.api.config.PifProperties;
import com.pif.api.crypto.PasswordHasher;
import com.pif.api.crypto.PasswordPolicy;
import com.pif.api.data.AuthRepository;
import com.pif.api.privacy.ThrowawayDatabase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.ObjectMapper;

/**
 * The proofs of the security sheet ({@code docs/FICHE_SECURITE.md}) that were missing: sign-in, tokens, cross-site
 * requests, headers, rate limits, injection and error messages, tried in real HTTP requests against the whole
 * application on a throwaway database. Each test comes from its own address ({@code X-Forwarded-For}, with
 * TRUST_PROXY on) so that one test's attempts never count against another's limits.
 */
class SecurityControlsTest {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final HttpClient HTTP = HttpClient.newHttpClient();
  private static final String ALLOWED_ORIGIN = "http://localhost:4200";

  private static ThrowawayDatabase db;
  private static ConfigurableApplicationContext app;
  private static JdbcClient jdbc;
  private static String base;
  private static String password;
  private static UUID nadia;

  @BeforeAll
  static void start() throws Exception {
    db = new ThrowawayDatabase("pif_test_securite");
    app = new SpringApplicationBuilder(PifApiApplication.class)
        .run("--server.port=0", "--spring.datasource.url=" + db.url(), "--spring.datasource.username=" + db.user(),
            "--spring.datasource.password=" + db.password(), "--ALPACA_API_KEY_ID=", "--ALPACA_API_SECRET_KEY=",
            "--TRUST_PROXY=true", "--logging.level.root=WARN");
    jdbc = JdbcClient.create(app.getBean(javax.sql.DataSource.class));
    base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port") + "/api";
    password = "Secu-Test-" + UUID.randomUUID();
    String hash = app.getBean(PasswordHasher.class).hash(password);
    nadia = person("nadia@securite.test", hash);
    person("omar@securite.test", hash);
  }

  @AfterAll
  static void stop() throws Exception {
    if (app != null) app.close();
    if (db != null) db.close();
  }

  private static UUID person(String email, String hash) {
    UUID id = UUID.randomUUID();
    app.getBean(AuthRepository.class).insertDemoUserIfAbsent(id, email, "Test", "Securite", hash, Instant.now());
    return id;
  }

  record Answer(int status, String body, HttpResponse<String> raw) {
    @SuppressWarnings("unchecked")
    Map<String, Object> json() {
      try {
        return JSON.readValue(body, Map.class);
      } catch (Exception e) {
        return Map.of();
      }
    }

    String code() {
      return String.valueOf(json().get("errorCode"));
    }

    String header(String name) {
      return raw.headers().firstValue(name).orElse(null);
    }
  }

  private static Answer send(String from, String method, String path, String body, String... headers)
      throws Exception {
    HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).header("X-Forwarded-For", from);
    if (body != null) b.header("Content-Type", "application/json");
    for (int i = 0; i < headers.length; i += 2) b.header(headers[i], headers[i + 1]);
    b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
    HttpResponse<String> r = HTTP.send(b.build(), HttpResponse.BodyHandlers.ofString());
    return new Answer(r.statusCode(), r.body(), r);
  }

  private static Answer login(String from, String email, String pw) throws Exception {
    return send(from, "POST", "/auth/login", JSON.writeValueAsString(Map.of("email", email, "password", pw)));
  }

  // ------------------------------------------------------------------ A07 Authentication Failures

  @Test
  void passwordsAreStoredWithArgon2idAndWeakOnesAreRefused() {
    String stored = jdbc.sql("SELECT password_hash FROM users WHERE id = ?").param(nadia).query(String.class).single();
    assertTrue(stored.startsWith("$argon2id$v=19$m=19456,t=2,p=1$"), "Argon2id, paramètres OWASP");
    assertFalse(stored.contains(password));
    assertFalse(PasswordPolicy.errors("court1!").isEmpty(), "moins de 8 caractères");
    assertFalse(PasswordPolicy.errors("motdepassesanschiffre").isEmpty(), "ni chiffre ni symbole");
    assertTrue(PasswordPolicy.errors("Bourse-2026!").isEmpty());
  }

  @Test
  void anUnknownAccountAndAWrongPasswordGetTheSameAnswer() throws Exception {
    Answer unknown = login("10.0.1.1", "personne@securite.test", password);
    Answer wrong = login("10.0.1.1", "nadia@securite.test", "Mauvais-mot-de-passe-1");
    assertEquals(401, unknown.status);
    assertEquals(401, wrong.status);
    assertEquals(unknown.code(), wrong.code());
    assertEquals(unknown.json().get("message"), wrong.json().get("message"), "on ne révèle pas si le compte existe");
  }

  @Test
  void eightFailuresLockTheAccountEvenAgainstTheRightPassword() throws Exception {
    for (int i = 0; i < 8; i++) assertEquals(401, login("10.0.2.1", "omar@securite.test", "Faux-" + i + "!").status);
    assertEquals(401, login("10.0.2.1", "omar@securite.test", password).status, "verrouillé : même le bon mot de passe");
    assertNotNull(jdbc.sql("SELECT locked_until FROM users WHERE email = 'omar@securite.test'")
        .query(java.sql.Timestamp.class).single());
    assertEquals(1L, jdbc.sql("SELECT count(*) FROM audit_events WHERE event_type = 'ACCOUNT_LOCKED'")
        .query(Long.class).single(), "le verrouillage est au journal");
  }

  @Test
  void signInIsRateLimitedPerAddress() throws Exception {
    for (int i = 0; i < 10; i++) {
      assertEquals(401, login("10.0.3.1", "inconnu" + i + "@securite.test", "Faux-mot-1!").status);
    }
    Answer eleventh = login("10.0.3.1", "inconnu@securite.test", "Faux-mot-1!");
    assertEquals(429, eleventh.status);
    assertEquals("RATE_LIMITED", eleventh.code());
    assertNotNull(eleventh.header("Retry-After"));
    assertEquals(401, login("10.0.3.2", "inconnu@securite.test", "Faux-mot-1!").status, "une autre adresse passe");
  }

  // ------------------------------------------------------------------ A04 Cryptographic Failures / A07 tokens

  private static String part(String json) {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
  }

  private static String sign(JWTClaimsSet claims, byte[] secret) throws Exception {
    SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
    jwt.sign(new MACSigner(secret));
    return jwt.serialize();
  }

  private static int me(String from, String token) throws Exception {
    return send(from, "GET", "/auth/me", null, "Authorization", "Bearer " + token).status;
  }

  @Test
  void aForgedExpiredOrRevokedTokenIsRefused() throws Exception {
    Answer signedIn = login("10.0.4.1", "nadia@securite.test", password);
    assertEquals(200, signedIn.status, signedIn.body);
    String token = String.valueOf(signedIn.json().get("accessToken"));
    assertEquals(200, me("10.0.4.1", token));

    String[] parts = token.split("\\.");
    JWTClaimsSet claims = SignedJWT.parse(token).getJWTClaimsSet();
    byte[] secret = app.getBean(PifProperties.class).jwtAccessSecret();

    // the same claims re-signed with the server's secret pass: the forgeries below fail for their flaw alone
    assertEquals(200, me("10.0.4.1", sign(claims, secret)));
    // another player's id in the payload, original signature
    String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
        .replace(nadia.toString(), UUID.randomUUID().toString());
    assertEquals(401, me("10.0.4.1", parts[0] + "." + part(payload) + "." + parts[2]));
    // « alg: none », no signature
    assertEquals(401, me("10.0.4.1", part("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." + parts[1] + "."));
    // signed with a key that is not the server's
    assertEquals(401, me("10.0.4.1", sign(claims, "x".repeat(40).getBytes(StandardCharsets.UTF_8))));
    // expired a minute ago, signed with the right key
    JWTClaimsSet expired = new JWTClaimsSet.Builder(claims)
        .issueTime(Date.from(Instant.now().minusSeconds(1000))).expirationTime(Date.from(Instant.now().minusSeconds(60)))
        .build();
    assertEquals(401, me("10.0.4.1", sign(expired, secret)));
    // signed out: the session is revoked, the still-unexpired token stops working at once
    assertEquals(200, send("10.0.4.1", "POST", "/auth/logout", "{}", "Authorization", "Bearer " + token).status);
    assertEquals(401, me("10.0.4.1", token));
  }

  // ------------------------------------------------------------------ A01 Broken Access Control (cross-site)

  @Test
  void aCrossSiteRequestCannotUseTheRefreshCookie() throws Exception {
    Answer signedIn = login("10.0.5.1", "nadia@securite.test", password);
    String setCookie = signedIn.header("Set-Cookie");
    assertNotNull(setCookie);
    assertTrue(setCookie.contains("HttpOnly") && setCookie.contains("SameSite=Lax"), setCookie);
    String cookie = setCookie.split(";", 2)[0];
    Answer evil = send("10.0.5.1", "POST", "/auth/refresh", null, "Cookie", cookie, "Origin", "https://pirate.example");
    assertEquals(403, evil.status);
    assertEquals("CSRF_REJECTED", evil.code());
    Answer own = send("10.0.5.1", "POST", "/auth/refresh", null, "Cookie", cookie, "Origin", ALLOWED_ORIGIN);
    assertEquals(200, own.status, own.body);
  }

  // ------------------------------------------------------------------ A02 Security Misconfiguration

  @Test
  void everyAnswerCarriesTheSecurityHeadersAndCorsTrustsOnlyTheFrontEnd() throws Exception {
    Answer health = send("10.0.6.1", "GET", "/health", null, "Origin", "https://pirate.example");
    assertEquals("nosniff", health.header("X-Content-Type-Options"));
    assertEquals("SAMEORIGIN", health.header("X-Frame-Options"));
    assertEquals("no-referrer", health.header("Referrer-Policy"));
    assertTrue(health.header("Content-Security-Policy").contains("default-src 'self'"));
    assertTrue(health.header("Strict-Transport-Security").startsWith("max-age=31536000"));
    assertNull(health.header("Access-Control-Allow-Origin"), "origine étrangère : pas d'autorisation CORS");
    Answer front = send("10.0.6.1", "GET", "/health", null, "Origin", ALLOWED_ORIGIN);
    assertEquals(ALLOWED_ORIGIN, front.header("Access-Control-Allow-Origin"));
  }

  // ------------------------------------------------------------------ A05 Injection / A10 Exceptional Conditions

  @Test
  void injectionAttemptsAreInertAndErrorsRevealNothingInternal() throws Exception {
    long users = jdbc.sql("SELECT count(*) FROM users").query(Long.class).single();
    for (String attempt : new String[] {"' OR '1'='1' --", "nadia@securite.test'; DROP TABLE users; --",
        "\" OR \"\"=\""}) {
      Answer a = login("10.0.7.1", attempt, "' OR '1'='1");
      assertTrue(a.status == 400 || a.status == 401, attempt + " -> " + a.status);
      assertFalse(a.body.contains("accessToken"));
    }
    assertEquals(users, jdbc.sql("SELECT count(*) FROM users").query(Long.class).single(), "base intacte");

    // a field the route does not expect is refused, not silently copied (« mass assignment »)
    Answer extra = send("10.0.7.3", "POST", "/auth/register", JSON.writeValueAsString(Map.of("email",
        "intrus@securite.test", "password", "Bourse-2026!", "passwordConfirmation", "Bourse-2026!", "firstName",
        "Intrus", "lastName", "Test", "role", "ADMIN")));
    assertEquals(400, extra.status, extra.body);
    assertTrue(extra.body.contains("role"), "le refus nomme le champ en trop : " + extra.body);
    assertEquals(0L, jdbc.sql("SELECT count(*) FROM users WHERE email = 'intrus@securite.test'").query(Long.class)
        .single());

    for (Answer a : new Answer[] {
        send("10.0.7.2", "POST", "/auth/login", "{ce n'est pas du JSON"),
        send("10.0.7.2", "GET", "/portfolios/pas-un-uuid", null),
        send("10.0.7.2", "GET", "/n-existe-pas", null)}) {
      assertTrue(a.status >= 400 && a.status < 500, a.status + " " + a.body);
      for (String leak : new String[] {"Exception", "at com.", "org.postgresql", "SQL", "java."}) {
        assertFalse(a.body.contains(leak), "la réponse ne dit rien de l'intérieur : " + a.body);
      }
      assertNotNull(a.json().get("correlationId") != null ? a.json().get("correlationId") : a.header("x-correlation-id"),
          "un identifiant de corrélation relie l'erreur au journal du serveur");
    }
  }
}
