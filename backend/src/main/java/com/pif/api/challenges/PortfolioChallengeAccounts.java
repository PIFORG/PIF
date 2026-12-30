package com.pif.api.challenges;

import com.pif.api.security.AuthUser;
import com.pif.api.trading.PortfoliosService;
import com.pif.api.trading.TradingDtos;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A challenge account is an ordinary securities account in dinars, valued like any other by the desk. */
@Component
class PortfolioChallengeAccounts implements ChallengeAccounts {

  private final PortfoliosService portfolios;

  PortfolioChallengeAccounts(PortfoliosService portfolios) {
    this.portfolios = portfolios;
  }

  @Override
  public UUID open(AuthUser user, String name, double capital) {
    Map<String, Object> p = portfolios.create(user, new TradingDtos.CreatePortfolio(name, capital, null, "TND", "CTO"));
    return UUID.fromString(String.valueOf(p.get("id")));
  }

  @Override
  public Result result(AuthUser user, UUID accountId) {
    PortfoliosService.ChallengeReading r = portfolios.challengeReading(user, accountId);
    return new Result(r.equity(), r.contributions(), r.risk());
  }
}
