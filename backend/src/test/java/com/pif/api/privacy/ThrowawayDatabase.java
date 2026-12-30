package com.pif.api.privacy;

import com.zaxxer.hikari.HikariDataSource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * A throwaway PostgreSQL database, created on the server named by {@code backend/.env}, migrated with the project's
 * own Flyway scripts, dropped by {@link #close()}. The tests skip themselves when there is no server; {@code pif} is
 * never touched.
 */
public final class ThrowawayDatabase implements AutoCloseable {

  private final String name;
  private final String server;
  private final String user;
  private final String password;
  private final HikariDataSource ds;
  public final JdbcClient jdbc;

  public ThrowawayDatabase(String name) throws Exception {
    this.name = name;
    Path env = Path.of(".env");
    Assumptions.assumeTrue(Files.exists(env), "pas de backend/.env : test ignoré");
    String url = Files.readAllLines(env).stream().filter(l -> l.startsWith("DATABASE_URL=")).findFirst()
        .map(l -> l.substring("DATABASE_URL=".length()).trim()).orElse(null);
    Assumptions.assumeTrue(url != null, "DATABASE_URL absent : test ignoré");
    URI uri = URI.create(url);
    String[] credentials = uri.getUserInfo().split(":", 2);
    user = URLDecoder.decode(credentials[0], StandardCharsets.UTF_8);
    password = URLDecoder.decode(credentials[1], StandardCharsets.UTF_8);
    server = "jdbc:postgresql://" + uri.getHost() + ":" + uri.getPort() + "/";
    try (Connection c = DriverManager.getConnection(server + "postgres", user, password);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + name + " WITH (FORCE)");
      s.execute("CREATE DATABASE " + name);
    } catch (SQLException e) {
      Assumptions.abort("PostgreSQL injoignable : test ignoré");
    }
    ds = new HikariDataSource();
    ds.setJdbcUrl(server + name + "?currentSchema=platform,market");
    ds.setUsername(user);
    ds.setPassword(password);
    Flyway.configure().dataSource(ds).schemas("platform", "market").defaultSchema("platform")
        .locations("classpath:db/migration").load().migrate();
    jdbc = JdbcClient.create(ds);
  }

  /** JDBC address, user and password, for an application started on this database. */
  public String url() {
    return server + name + "?currentSchema=platform,market";
  }

  public String user() {
    return user;
  }

  public String password() {
    return password;
  }

  @Override
  public void close() throws Exception {
    ds.close();
    try (Connection c = DriverManager.getConnection(server + "postgres", user, password);
        Statement s = c.createStatement()) {
      s.execute("DROP DATABASE IF EXISTS " + name + " WITH (FORCE)");
    }
  }
}
