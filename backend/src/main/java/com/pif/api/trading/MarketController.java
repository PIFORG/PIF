package com.pif.api.trading;

import com.pif.api.admin.AdminDtos;
import com.pif.api.backtest.BacktestDtos;
import com.pif.api.market.FundamentalsService;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiDocs;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Market routes: instruments, quotes and price history. */
@RestController
@RequestMapping("/market")
@Throttle(limit = 240, ttlSeconds = 60)
@Tag(name = "Markets")
public class MarketController {

  private final MarketService market;
  private final FundamentalsService fundamentals;

  public MarketController(MarketService market, FundamentalsService fundamentals) {
    this.market = market;
    this.fundamentals = fundamentals;
  }

  @GetMapping("/status")
  @Operation(summary = "Market status", description = "Price provider, data provenance (fictional, historical, delayed "
      + "or live), server time and the current quote period.")
  public Map<String, Object> status() {
    return market.status();
  }

  @GetMapping("/bonds")
  @Operation(summary = "Tunisian government bonds", description = "The BTA lines at the replayed session: clean price "
      + "on the official zero-coupon curve, accrued interest to J+2, dirty price, the dealer's bid and ask, yield, "
      + "duration, next coupon, and the rules of the model with their status.")
  public Map<String, Object> bonds() {
    return market.bonds();
  }

  @GetMapping("/instruments")
  @Operation(summary = "List instruments", description = "Instrument master with trading terms, the current quote and "
      + "the change since the previous daily close. Filter by text or asset class.")
  @ApiDocs.Query("InstrumentQueryDto")
  public Map<String, Object> instruments(HttpServletRequest req) {
    return market.listInstruments(TradingDtos.instruments(AdminDtos.query(req.getParameterMap())));
  }

  @GetMapping("/instruments/{symbol}")
  @Operation(summary = "Get an instrument")
  public Map<String, Object> instrument(@PathVariable("symbol") String symbol) {
    return market.getInstrument(symbol);
  }

  @GetMapping("/instruments/{symbol}/history")
  @Operation(summary = "Price history", description = "1D: 5-minute mids; 5D: 30-minute mids; 1M, 3M, 6M and ALL: "
      + "daily closes plus the current mid.")
  @ApiDocs.Query("HistoryQueryDto")
  public Map<String, Object> history(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return market.history(symbol, TradingDtos.history(AdminDtos.query(req.getParameterMap())));
  }

  @GetMapping("/instruments/{symbol}/replay")
  @Operation(summary = "Historical replay", description = "Every recorded daily bar (OHLC) of a real instrument, "
      + "oldest first, for an accelerated replay. dataKind is HISTORICAL_REPLAY: real sessions only, nothing "
      + "simulated. Fictional instruments return 422 REPLAY_UNAVAILABLE. Optional from/to (YYYY-MM-DD) and "
      + "speed (1, 10 or 60 sessions per second, default 60) echoed with the matching intervalMs.")
  public Map<String, Object> replay(@PathVariable("symbol") String symbol,
      @RequestParam(name = "from", required = false) String from,
      @RequestParam(name = "to", required = false) String to,
      @RequestParam(name = "speed", required = false) Integer speed) {
    int s = speed == null ? HistoricalReplay.DEFAULT_SPEED : speed;
    if (!HistoricalReplay.SPEEDS.contains(s)) {
      throw new com.pif.api.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          "speed doit valoir 1, 10 ou 60.");
    }
    return market.replay(symbol, isoDate("from", from), isoDate("to", to), s);
  }

  private static java.time.LocalDate isoDate(String field, String raw) {
    if (raw == null || raw.isBlank()) return null;
    try {
      return java.time.LocalDate.parse(raw.strip());
    } catch (java.time.format.DateTimeParseException e) {
      throw new com.pif.api.web.ApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
          field + " doit être une date YYYY-MM-DD.");
    }
  }

  @GetMapping("/instruments/{symbol}/indicators")
  @Operation(summary = "Technical indicators", description = "SMA, EMA, RSI, MACD and Bollinger overlays on the same "
      + "mid series as history. Warm-up values are null. Provenance is FICTIONAL.")
  public Map<String, Object> indicators(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    Map<String, String[]> query = req.getParameterMap();
    return market.indicators(symbol, BacktestDtos.historyRange(query), BacktestDtos.indicatorKinds(query));
  }

  @GetMapping("/instruments/{symbol}/fundamentals")
  @Operation(summary = "Analyse fondamentale pedagogique",
      description = "Etats financiers synthetiques et ratios pour un instrument fictif. Jamais des publications reelles.")
  public Map<String, Object> instrumentFundamentals(@PathVariable("symbol") String symbol) {
    return fundamentals.forSymbol(symbol);
  }

  @GetMapping("/fundamentals/compare")
  @Operation(summary = "Comparer des fondamentaux pedagogiques",
      description = "Jusqu'a cinq symboles fictifs. Donnees synthetiques clairement etiquetees.")
  public Map<String, Object> compareFundamentals(@RequestParam("symbols") String symbols) {
    return fundamentals.compare(symbols);
  }

  @GetMapping("/watchlist")
  @Operation(summary = "Your watchlist")
  public Map<String, Object> watchlist(HttpServletRequest req) {
    return market.watchlist(AuthUser.from(req));
  }

  @PutMapping("/watchlist/{symbol}")
  @Operation(summary = "Add to your watchlist")
  public Map<String, Object> watch(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return market.addToWatchlist(AuthUser.from(req), symbol);
  }

  @DeleteMapping("/watchlist/{symbol}")
  @Operation(summary = "Remove from your watchlist")
  public Map<String, Object> unwatch(HttpServletRequest req, @PathVariable("symbol") String symbol) {
    return market.removeFromWatchlist(AuthUser.from(req), symbol);
  }

  @GetMapping("/crises")
  @Operation(summary = "Historical crisis episodes",
      description = "Documented stress periods since 2008 for simulations. Not live news.")
  public Map<String, Object> crises() {
    return market.crisisEpisodes();
  }
}
