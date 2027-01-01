package com.pif.api.challenges;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pif.api.data.UserRow;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.RiskAdjusted;
import com.pif.api.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChallengeServiceTest {

  /** The desk, reduced to what a challenge needs: accounts whose value and session returns the test sets. */
  static final class Desk implements ChallengeAccounts {
    final Map<UUID, double[]> books = new java.util.HashMap<>();
    final Map<UUID, double[]> returns = new java.util.HashMap<>();

    @Override
    public UUID open(AuthUser user, String name, double capital) {
      UUID id = UUID.randomUUID();
      books.put(id, new double[] {capital, capital});
      returns.put(id, new double[0]);
      return id;
    }

    @Override
    public Result result(AuthUser user, UUID accountId) {
      double[] b = books.get(accountId);
      return new Result(b[0], b[1], RiskAdjusted.of(returns.get(accountId), Map.of("BIAT", b[0])));
    }
  }

  @SuppressWarnings("unchecked")
  private static UUID accountOf(Map<String, Object> detail) {
    return UUID.fromString((String) ((Map<String, Object>) detail.get("me")).get("accountId"));
  }

  @SuppressWarnings("unchecked")
  private static String firstChallenge(ChallengeService service) {
    List<Map<String, Object>> list = (List<Map<String, Object>>) service.list().get("challenges");
    return (String) list.get(0).get("id");
  }

  @Test
  void theRankingIsTheSharpeRatioReadFromTheAccountNotTheRawReturn() {
    Desk desk = new Desk();
    ChallengeService service = new ChallengeService(desk);
    String id = firstChallenge(service);
    AuthUser steady = user("INVESTOR");
    AuthUser allIn = user("INVESTOR");
    UUID a = accountOf(service.join(steady, id));
    UUID b = accountOf(service.join(allIn, id));
    // a diversified player: +2.0 % over 6 sessions with small moves
    desk.returns.put(a, new double[] {0.004, 0.002, 0.005, 0.003, 0.002, 0.004});
    desk.books.get(a)[0] = 102_000;
    // an all-in bet on one share: +6.9 % but large swings
    desk.returns.put(b, new double[] {0.08, -0.06, 0.07, -0.05, 0.06, -0.02});
    desk.books.get(b)[0] = 106_900;
    service.submit(steady, id);
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> ranking = (List<Map<String, Object>>) service.submit(allIn, id).get("ranking");
    assertThat(ranking).hasSize(2);
    @SuppressWarnings("unchecked")
    Map<String, Object> first = (Map<String, Object>) ranking.get(0).get("metrics");
    @SuppressWarnings("unchecked")
    Map<String, Object> second = (Map<String, Object>) ranking.get(1).get("metrics");
    // the steady player is first although his return is lower
    assertThat((Double) first.get("returnPct")).isLessThan((Double) second.get("returnPct"));
    assertThat((Double) ranking.get(0).get("sharpe")).isGreaterThan((Double) ranking.get(1).get("sharpe"));
    assertThat((Double) first.get("volatilityPct")).isLessThan((Double) second.get("volatilityPct"));
  }

  @Test
  void submittingIsRefusedBeforeFiveSessionsAndTheResultIsFrozenOnce() {
    Desk desk = new Desk();
    ChallengeService service = new ChallengeService(desk);
    AuthUser investor = user("INVESTOR");
    String id = firstChallenge(service);
    UUID account = accountOf(service.join(investor, id));
    service.join(investor, id); // joining twice opens one account only
    assertThat(desk.books).hasSize(1);
    desk.returns.put(account, new double[] {0.01, 0.0, 0.02});
    assertThatThrownBy(() -> service.submit(investor, id)).isInstanceOf(ApiException.class)
        .hasMessageContaining("5 séances");
    desk.returns.put(account, new double[] {0.01, 0.0, 0.02, -0.01, 0.01});
    service.submit(investor, id);
    assertThatThrownBy(() -> service.submit(investor, id)).isInstanceOf(ApiException.class)
        .hasMessageContaining("déjà");
  }

  @Test
  @SuppressWarnings("unchecked")
  void aPlayerSeesTheirProgressBeforeSubmittingAndTheirRowAfter() {
    Desk desk = new Desk();
    ChallengeService service = new ChallengeService(desk);
    AuthUser one = user("INVESTOR");
    AuthUser other = user("INVESTOR");
    String id = firstChallenge(service);
    UUID account = accountOf(service.join(one, id));
    desk.returns.put(account, new double[] {0.01, 0.0, 0.02, -0.01, 0.01});
    desk.books.get(account)[0] = 103_000;
    Map<String, Object> me = (Map<String, Object>) service.detail(one, id).get("me");
    assertThat((Double) ((Map<String, Object>) me.get("progress")).get("equity")).isEqualTo(103_000);
    Map<String, Object> sent = service.submit(one, id);
    assertThat((Map<String, Object>) sent.get("me")).doesNotContainKey("progress");
    assertThat(((List<Map<String, Object>>) sent.get("ranking")).get(0)).containsEntry("me", true);
    assertThat(((List<Map<String, Object>>) service.detail(other, id).get("ranking")).get(0)).doesNotContainKey("me");
  }

  @Test
  void submittingWithoutJoiningIsRefused() {
    ChallengeService service = new ChallengeService(new Desk());
    assertThatThrownBy(() -> service.submit(user("INVESTOR"), firstChallenge(service)))
        .isInstanceOf(ApiException.class);
  }

  @Test
  void nonAdminCannotCreate() {
    ChallengeService service = new ChallengeService();
    assertThatThrownBy(() -> service.create(user("INVESTOR"), "Mon defi", "desc", 100_000.0))
        .isInstanceOf(ApiException.class);
  }

  private static AuthUser user(String role) {
    UUID id = UUID.randomUUID();
    UserRow row = new UserRow(id, "a@b.test", "Ada", "Lovelace", "hash", role, "BEGINNER", true, Instant.now(),
        "ACTIVE", 0, null, false, null, null, null, 0, null, Instant.now(), Instant.now(), null, null);
    return new AuthUser(row, null);
  }
}