package com.pif.api.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.crypto.PasswordHasher;
import com.pif.api.data.AuthRepository;
import com.pif.api.data.Db;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

@Tag("database")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class MarketRoomsDatabaseTest {

  private static final String DOMAIN = "@spring-rooms-db-test.test";
  private static final Instant START = Instant.parse("2026-11-20T10:00:00.500Z");

  static final class SteppingClock extends Clock {
    private final AtomicLong millis = new AtomicLong();

    void set(Instant at) {
      millis.set(at.toEpochMilli());
    }

    @Override
    public Instant instant() {
      return Instant.ofEpochMilli(millis.getAndIncrement());
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }

  @TestConfiguration
  static class PinnedClock {
    @Bean
    @Primary
    SteppingClock steppingClock() {
      return new SteppingClock();
    }
  }

  @Autowired JdbcClient jdbc;
  @Autowired AuthRepository users;
  @Autowired PasswordHasher hasher;
  @Autowired MarketRoomsService rooms;
  @Autowired MarketRoomsRepository repo;
  @Autowired SteppingClock clock;

  @BeforeEach
  void pinClock() {
    clock.set(START);
    org.junit.jupiter.api.Assumptions.assumeTrue(repo.tablesPresent(), "market_rooms migration required");
  }

  @AfterEach
  void cleanup() {
    jdbc.sql("""
        DELETE FROM market_rooms WHERE host_user_id IN (SELECT id FROM users WHERE email LIKE ?)
        """).param("%" + DOMAIN).update();
    jdbc.sql("""
        DELETE FROM market_room_members WHERE user_id IN (SELECT id FROM users WHERE email LIKE ?)
        """).param("%" + DOMAIN).update();
    jdbc.sql("DELETE FROM trading_portfolios WHERE user_id IN (SELECT id FROM users WHERE email LIKE ?)")
        .param("%" + DOMAIN).update();
    jdbc.sql("DELETE FROM users WHERE email LIKE ?").param("%" + DOMAIN).update();
  }

  @Test
  void hostAndGuestShareRoomAndEconomyIsIsolated() {
    AuthUser host = newInvestor("host");
    AuthUser guest = newInvestor("guest");

    Map<String, Object> created = rooms.create(host, Map.of(
        "title", "Salle test collab",
        "mode", "LEARNING",
        "visibility", "PRIVATE",
        "rules", Map.of(
            "initialCapital", 100000,
            "minLearningPointsForCredit", 0,
            "baseCreditLimitPct", 20)));
    String roomId = String.valueOf(created.get("id"));
    String code = String.valueOf(created.get("code"));
    assertThat(created.get("status")).isEqualTo("LOBBY");

    Map<String, Object> joined = rooms.join(guest, Map.of("code", code));
    assertThat(joined.get("participantCount")).isEqualTo(2);

    rooms.start(host, UUID.fromString(roomId));
    assertThat(rooms.detail(guest, UUID.fromString(roomId)).get("status")).isEqualTo("ACTIVE");

    rooms.awardLearning(guest, UUID.fromString(roomId), Map.of(
        "sourceKind", "TUTORIAL",
        "sourceRef", "onboarding-rooms"));
    @SuppressWarnings("unchecked")
    Map<String, Object> you = (Map<String, Object>) rooms.detail(guest, UUID.fromString(roomId)).get("you");
    assertThat(((Number) you.get("learningPoints")).intValue()).isGreaterThanOrEqualTo(15);

    rooms.requestCredit(guest, UUID.fromString(roomId), Map.of(
        "amount", 2000,
        "idempotencyKey", "credit-guest-1"));
    @SuppressWarnings("unchecked")
    Map<String, Object> you2 = (Map<String, Object>) rooms.detail(guest, UUID.fromString(roomId)).get("you");
    assertThat(((Number) you2.get("creditDebt")).doubleValue()).isEqualTo(2000.0);

    Map<String, Object> replay = rooms.requestCredit(guest, UUID.fromString(roomId), Map.of(
        "amount", 2000,
        "idempotencyKey", "credit-guest-1"));
    assertThat(replay.get("idempotentReplay")).isEqualTo(true);

    @SuppressWarnings("unchecked")
    Map<String, Object> boardHost = (Map<String, Object>) ((java.util.List<?>) rooms.detail(host, UUID.fromString(roomId)).get("leaderboard")).get(0);
    assertThat(boardHost).containsKeys("netWorth", "tradingReturnPct", "valuationComplete");
    assertThat(rooms.detail(host, UUID.fromString(roomId)).get("scoreExplanation")).isNotNull();

    Map<String, Object> pf = rooms.portfolio(guest, UUID.fromString(roomId));
    assertThat(pf).containsKeys("netWorth", "markToMarket", "tradingReturnPct", "twrCalculable");
    @SuppressWarnings("unchecked")
    Map<String, Object> mtm = (Map<String, Object>) pf.get("markToMarket");
    assertThat(mtm.get("formula")).asString().contains("TWR");
    assertThat(mtm.get("twrCalculable")).isEqualTo(true);
    assertThat(mtm.get("timeWeightedReturnPct")).isInstanceOf(Number.class);

    rooms.end(host, UUID.fromString(roomId));
    assertThatThrownBy(() -> rooms.join(newInvestor("late"), Map.of("code", code)))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void soloPracticePmfConvertTwAndIdempotence() {
    AuthUser host = newInvestor("solo");
    Map<String, Object> created = rooms.create(host, Map.of(
        "title", "Solo practice PMF",
        "mode", "PRACTICE",
        "visibility", "PRIVATE",
        "rules", Map.of("initialCapital", 100000, "minLearningPointsForCredit", 0)));
    UUID roomId = UUID.fromString(String.valueOf(created.get("id")));
    rooms.start(host, roomId);

    rooms.awardLearning(host, roomId, Map.of("sourceKind", "TUTORIAL", "sourceRef", "solo-onboard"));
    @SuppressWarnings("unchecked")
    Map<String, Object> you = (Map<String, Object>) rooms.detail(host, roomId).get("you");
    int convertible = ((Number) you.get("convertiblePoints")).intValue();
    assertThat(convertible).isGreaterThanOrEqualTo(15);
    int mastery = ((Number) you.get("learningPoints")).intValue();

    int spend = Math.min(10, convertible);
    rooms.convertPoints(host, roomId, Map.of("points", spend, "idempotencyKey", "solo-conv-1"));
    @SuppressWarnings("unchecked")
    Map<String, Object> after = (Map<String, Object>) rooms.detail(host, roomId).get("you");
    assertThat(((Number) after.get("learningPoints")).intValue()).isEqualTo(mastery);
    assertThat(((Number) after.get("convertiblePoints")).intValue()).isEqualTo(convertible - spend);
    assertThat(((Number) after.get("convertedCapital")).doubleValue()).isGreaterThan(0);

    Map<String, Object> replay = rooms.convertPoints(host, roomId, Map.of(
        "points", spend, "idempotencyKey", "solo-conv-1"));
    assertThat(replay.get("idempotentReplay")).isEqualTo(true);

    Map<String, Object> pf = rooms.portfolio(host, roomId);
    assertThat(pf.get("twrCalculable")).isEqualTo(true);
    assertThat(pf.get("timeWeightedReturnPct")).isInstanceOf(Number.class);

    rooms.end(host, roomId);
    @SuppressWarnings("unchecked")
    java.util.List<Map<String, Object>> board =
        (java.util.List<Map<String, Object>>) rooms.detail(host, roomId).get("leaderboard");
    assertThat(board.get(0)).containsKeys("ipg", "twrCalculable", "financialReturnPct");
  }

  @Test
  void competitionRejectsTutorialFundingAndCapsConversion() {
    AuthUser host = newInvestor("comp-host");
    Map<String, Object> created = rooms.create(host, Map.of(
        "title", "Competition fairness",
        "mode", "COMPETITION",
        "visibility", "PRIVATE",
        "rules", Map.of("initialCapital", 100000)));
    UUID roomId = UUID.fromString(String.valueOf(created.get("id")));
    assertThat(((Number) ((Map<?, ?>) created.get("rules")).get("maxConversionCapital")).doubleValue())
        .isEqualTo(5_000.0);
    rooms.start(host, roomId);
    assertThatThrownBy(() -> rooms.awardLearning(host, roomId, Map.of(
        "sourceKind", "TUTORIAL", "sourceRef", "comp-tutorial")))
        .isInstanceOf(ApiException.class)
        .satisfies(ex -> assertThat(((ApiException) ex).errorCode())
            .isEqualTo("COMPETITION_COMMON_QUIZ_ONLY"));
  }

  @Test
  void classroomPauseResumeFacilitatorAndTeamCommittee() {
    AuthUser host = newInvestor("class-host");
    AuthUser guest = newInvestor("class-guest");
    Map<String, Object> created = rooms.create(host, Map.of(
        "title", "Classroom committee",
        "mode", "CLASSROOM",
        "visibility", "PRIVATE",
        "teamEnabled", true,
        "votesRequired", 2,
        "rules", Map.of("initialCapital", 100000, "maxParticipants", 8, "teamEnabled", true)));
    UUID roomId = UUID.fromString(String.valueOf(created.get("id")));
    String code = String.valueOf(created.get("code"));
    assertThat(created.get("status")).isEqualTo("LOBBY");

    rooms.join(guest, Map.of("code", code));
    rooms.assignFacilitator(host, roomId, Map.of("userId", guest.id().toString()));
    rooms.start(host, roomId);
    assertThat(rooms.detail(host, roomId).get("status")).isEqualTo("ACTIVE");
    rooms.pause(guest, roomId); // facilitator
    assertThat(rooms.detail(host, roomId).get("status")).isEqualTo("PAUSED");
    rooms.start(guest, roomId); // resume
    assertThat(rooms.detail(host, roomId).get("status")).isEqualTo("ACTIVE");

    rooms.assignFunctionRole(host, roomId, Map.of(
        "userId", guest.id().toString(), "functionRole", "ANALYST"));
    Map<String, Object> proposed = rooms.proposeDecision(host, roomId, Map.of(
        "symbol", "SIMEQ1",
        "side", "BUY",
        "type", "MARKET",
        "quantity", 1,
        "rationale", "Exposition pédagogique minimale pour valider le comité."));
    assertThat(proposed).containsKeys("decision", "room");
    @SuppressWarnings("unchecked")
    Map<String, Object> decision = (Map<String, Object>) proposed.get("decision");
    UUID decisionId = UUID.fromString(String.valueOf(decision.get("id")));
    rooms.voteDecision(guest, roomId, decisionId, Map.of("vote", "FOR"));
    rooms.end(host, roomId);
  }

  private AuthUser newInvestor(String label) {
    UUID id = UUID.randomUUID();
    Instant now = Db.now();
    jdbc.sql("INSERT INTO users (id, email, first_name, last_name, password_hash, email_verified, email_verified_at, "
            + "status, role, created_at, updated_at) VALUES (?, ?, 'Room', ?, ?, true, ?, 'ACTIVE', "
            + "'INVESTOR'::\"UserRole\", ?, ?)")
        .params(id, label + "-" + id.toString().substring(0, 8) + DOMAIN, label, hasher.hash("Db-Test-Pass-1!"),
            Db.ts(now), Db.ts(now), Db.ts(now))
        .update();
    return new AuthUser(users.findUserById(id).orElseThrow(), UUID.randomUUID());
  }
}
