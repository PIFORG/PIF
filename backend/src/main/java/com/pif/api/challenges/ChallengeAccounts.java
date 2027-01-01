package com.pif.api.challenges;

import com.pif.api.security.AuthUser;
import java.util.UUID;

/** The trading account behind a player's challenge entry: opened by the server, valued by the server. */
public interface ChallengeAccounts {

  /** What the server reads at submission: market value, money put in, and the risk-adjusted standing. */
  record Result(double equity, double contributions, com.pif.api.trading.RiskAdjusted.Score risk) {}

  UUID open(AuthUser user, String name, double capital);

  Result result(AuthUser user, UUID accountId);
}
