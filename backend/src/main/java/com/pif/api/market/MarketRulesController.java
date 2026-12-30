package com.pif.api.market;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The rules of Tunis, Paris and the American markets side by side (read only). */
@RestController
@RequestMapping("/market/rules")
@Tag(name = "Markets")
public class MarketRulesController {

  private final BvmtReplay tunis;
  private final EuronextReplay paris;
  private final UsReplay newYork;

  public MarketRulesController(BvmtReplay tunis, EuronextReplay paris, UsReplay newYork) {
    this.tunis = tunis;
    this.paris = paris;
    this.newYork = newYork;
  }

  @GetMapping
  @Operation(summary = "Compared market rules", description = "For each rule (session, tick, collars, halts, "
      + "settlement, taxes, brokerage, dividends, accounts): what the text says on each market, its source, and what "
      + "the game does with it.")
  public MarketRules.Panel rules() {
    return MarketRules.panel(tunis.calendar(), paris.calendar(), newYork.calendar());
  }
}
