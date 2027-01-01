package com.pif.api.trading;

import com.pif.api.admin.AdminDtos;
import com.pif.api.security.AuthUser;
import com.pif.api.web.ApiDocs;
import com.pif.api.web.JsonBodyCache;
import com.pif.api.web.PathParams;
import com.pif.api.web.RouteAnnotations.Throttle;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/**
 * Portfolio routes. When both the body (or query) and a route UUID are invalid, the DTO validation
 * error is reported. Handlers therefore validate the DTO first, then the UUIDs (id before orderId).
 */
@RestController
@RequestMapping("/portfolios")
@Throttle(limit = 240, ttlSeconds = 60)
@Tag(name = "Portfolios")
public class PortfoliosController {

  private final PortfoliosService portfolios;
  private final ObjectMapper mapper;

  public PortfoliosController(PortfoliosService portfolios, ObjectMapper mapper) {
    this.portfolios = portfolios;
    this.mapper = mapper;
  }

  @GetMapping
  @Operation(summary = "List your portfolios", description = "Each portfolio with its server-computed valuation.")
  public Map<String, Object> list(HttpServletRequest req) {
    return portfolios.list(AuthUser.from(req));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create a portfolio",
      description = "Funds a new virtual portfolio with the initial capital. No real money is involved.")
  @ApiDocs.Body("CreatePortfolioDto")
  public Map<String, Object> create(HttpServletRequest req) {
    return portfolios.create(AuthUser.from(req), TradingDtos.createPortfolio(JsonBodyCache.get(req, mapper)));
  }

  @GetMapping("/{id}")
  @Operation(summary = "Get a portfolio",
      description = "Cash, reserved cash, positions marked at mid, P&L and the version to send with orders.")
  public Map<String, Object> get(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.get(AuthUser.from(req), PathParams.uuid(id));
  }

  @PostMapping("/{id}/cash-flows")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Deposit or withdraw virtual cash",
      description = "External cash flow. Recorded in the cash ledger and excluded from performance.")
  @ApiDocs.Body("CashFlowDto")
  public Map<String, Object> cashFlow(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.CashFlow dto = TradingDtos.cashFlow(JsonBodyCache.get(req, mapper));
    return portfolios.cashFlow(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/bank")
  @Operation(summary = "Bank statement", description = "The cash account the bank holds for this compte-titres: balance "
      + "and the advices it received, newest first. The bank is consulted and informed, never written by the courtier.")
  @ApiDocs.Query("LimitQueryDto")
  public Map<String, Object> bank(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.LimitQuery query = TradingDtos.limit(AdminDtos.query(req.getParameterMap()));
    return portfolios.bankStatement(AuthUser.from(req), PathParams.uuid(id), query);
  }

  @GetMapping("/{id}/fx")
  @Operation(summary = "Exchange desk", description = "The bank's rates of the game day (BCT average interbank rates "
      + "of the replayed day, bid and ask), the rules behind them, and the conversions of this account.")
  public Map<String, Object> exchangeDesk(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.exchangeDesk(AuthUser.from(req), PathParams.uuid(id));
  }

  @GetMapping("/{id}/fx/quote")
  @Operation(summary = "Quote a currency conversion", description = "What converting an amount of this account's "
      + "currency into your other account would credit: rate applied, commission, cost of the spread. Nothing is booked.")
  public Map<String, Object> exchangeQuote(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.ExchangeQuery query = TradingDtos.exchangeQuery(AdminDtos.query(req.getParameterMap()));
    return portfolios.exchangeQuote(AuthUser.from(req), PathParams.uuid(id), query);
  }

  @PostMapping("/{id}/fx")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Convert currency between your accounts", description = "The bank debits this account and "
      + "credits your other account, in another currency, at the quoted fixing. Refused if the fixing changed.")
  @ApiDocs.Body("ExchangeDto")
  public Map<String, Object> exchange(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.Exchange dto = TradingDtos.exchange(JsonBodyCache.get(req, mapper));
    return portfolios.exchange(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/cash-entries")
  @Operation(summary = "Cash ledger", description = "Deposits, withdrawals and trade settlements, newest first, with "
      + "the balance after each entry.")
  @ApiDocs.Query("LimitQueryDto")
  public Map<String, Object> cashEntries(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.LimitQuery query = TradingDtos.limit(AdminDtos.query(req.getParameterMap()));
    return portfolios.cashEntries(AuthUser.from(req), PathParams.uuid(id), query);
  }

  @PostMapping("/{id}/orders/preview")
  @Tag(name = "Trading")
  @Operation(summary = "Preview an order", description = "Runs the same checks and cost estimate as submitting, on the "
      + "current quote. Nothing is recorded. Returns the version and quote time to submit with.")
  @ApiDocs.Body("PreviewOrderDto")
  public Map<String, Object> preview(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.OrderTerms dto = TradingDtos.previewOrder(JsonBodyCache.get(req, mapper));
    return portfolios.preview(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @PostMapping("/{id}/orders")
  @ResponseStatus(HttpStatus.CREATED)
  @Tag(name = "Trading")
  @Operation(summary = "Submit an order", description = "Idempotent by clientOrderId. Refused with 409 when the "
      + "portfolio version or the quote changed since the preview. Orders that fail pre-trade checks are recorded as "
      + "REJECTED with a reason.")
  @ApiDocs.Body("SubmitOrderDto")
  public Map<String, Object> submit(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.SubmitOrder dto = TradingDtos.submitOrder(JsonBodyCache.get(req, mapper));
    return portfolios.submit(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/options/chain")
  @Tag(name = "Options")
  @Operation(summary = "SPY option chain", description = "European, cash-settled SPY options of the replayed session: "
      + "three monthly expiries, strikes every 5 $ within ±10 %, the market maker's bid/ask, Greeks and the model's "
      + "inputs (σ = 0.838 × Cboe curve, r = 3-month T-bill, q = 12-month dividends). Dollar accounts on the desk.")
  public Map<String, Object> optionChain(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.optionChain(AuthUser.from(req), PathParams.uuid(id));
  }

  @GetMapping("/{id}/options")
  @Tag(name = "Options")
  @Operation(summary = "Option positions and trades", description = "Open contracts and every trade or settlement.")
  public Map<String, Object> optionTrades(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.optionTrades(AuthUser.from(req), PathParams.uuid(id));
  }

  @PostMapping("/{id}/options/trades")
  @ResponseStatus(HttpStatus.CREATED)
  @Tag(name = "Options")
  @Operation(summary = "Trade SPY options", description = "Buys at the ask or sells at the bid of the quote of "
      + "quoteAsOf. A short put is cash-secured, a short call covered by 100 SPY shares. Idempotent by clientOrderId.")
  @ApiDocs.Body("OptionTradeDto")
  public Map<String, Object> optionTrade(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.OptionTrade dto = TradingDtos.optionTrade(JsonBodyCache.get(req, mapper));
    return portfolios.optionTrade(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/turbos/range")
  @Tag(name = "Turbos")
  @Operation(summary = "The day's turbo issue", description = "Turbos infinis BEST on the CAC 40 issued at the open "
      + "of the replayed Paris session: strikes every 5 points, 1 % to 50 % from the open, the issuer's bid/ask "
      + "((S − K)/100 + gap premium, spread 0.01 €). side=CALL (default) or PUT. Euro securities accounts on the desk.")
  public Map<String, Object> turboRange(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.turboRange(AuthUser.from(req), PathParams.uuid(id), req.getParameter("side"));
  }

  @GetMapping("/{id}/turbos")
  @Tag(name = "Turbos")
  @Operation(summary = "Turbo positions, trades and alerts", description = "Open turbos, every trade or knock-out, "
      + "and the notices of a 10 % fall of a position's value (article 62 § 2 of Regulation (EU) 2017/565).")
  public Map<String, Object> turboBook(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.turboBook(AuthUser.from(req), PathParams.uuid(id));
  }

  @PostMapping("/{id}/turbos/trades")
  @ResponseStatus(HttpStatus.CREATED)
  @Tag(name = "Turbos")
  @Operation(summary = "Trade turbos", description = "Buys at the ask (the day's issue only) or sells at the bid of "
      + "the quote of quoteAsOf. Long only, brokerage as for shares, no transaction tax. Idempotent by clientOrderId.")
  @ApiDocs.Body("TurboTradeDto")
  public Map<String, Object> turboTrade(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.TurboTrade dto = TradingDtos.turboTrade(JsonBodyCache.get(req, mapper));
    return portfolios.turboTrade(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/orders")
  @Tag(name = "Trading")
  @Operation(summary = "List orders", description = "Newest first. Filter open (working) or closed orders.")
  @ApiDocs.Query("OrderListQueryDto")
  public Map<String, Object> orders(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.OrderListQuery query = TradingDtos.orders(AdminDtos.query(req.getParameterMap()));
    return portfolios.orders(AuthUser.from(req), PathParams.uuid(id), query);
  }

  @GetMapping("/{id}/orders/{orderId}")
  @Tag(name = "Trading")
  @Operation(summary = "Get an order", description = "Order status and its executions.")
  public Map<String, Object> order(HttpServletRequest req, @PathVariable("id") String id,
      @PathVariable("orderId") String orderId) {
    UUID portfolioId = PathParams.uuid(id);
    return portfolios.order(AuthUser.from(req), portfolioId, PathParams.uuid(orderId));
  }

  @PostMapping("/{id}/orders/{orderId}/cancel")
  @Tag(name = "Trading")
  @Operation(summary = "Cancel an open order")
  public Map<String, Object> cancel(HttpServletRequest req, @PathVariable("id") String id,
      @PathVariable("orderId") String orderId) {
    UUID portfolioId = PathParams.uuid(id);
    return portfolios.cancel(AuthUser.from(req), portfolioId, PathParams.uuid(orderId), orderId);
  }

  @GetMapping("/{id}/quotes/{symbol}")
  @Tag(name = "Trading")
  @Operation(summary = "Quote seen by a portfolio", description = "The current quote with this portfolio's own trades "
      + "applied: prices moved by its footprint, and the trading phase (a share reserved after one of its orders hit "
      + "the dynamic threshold). The same quote as the order preview.")
  public Map<String, Object> quote(HttpServletRequest req, @PathVariable("id") String id,
      @PathVariable("symbol") String symbol) {
    return portfolios.quote(AuthUser.from(req), PathParams.uuid(id), symbol);
  }

  @GetMapping("/{id}/executions")
  @Tag(name = "Trading")
  @Operation(summary = "Trade history", description = "Executions, newest first, with price, fee, spread cost, "
      + "realised P&L and the quote used.")
  @ApiDocs.Query("LimitQueryDto")
  public Map<String, Object> executions(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.LimitQuery query = TradingDtos.limit(AdminDtos.query(req.getParameterMap()));
    return portfolios.executions(AuthUser.from(req), PathParams.uuid(id), query);
  }

  @GetMapping("/{id}/analytics")
  @Operation(summary = "Portfolio analytics", description = "Valuation, reconciliation, allocation, concentration, "
      + "time- and money-weighted returns, VaR and expected shortfall, realised volatility, drawdown and stress tests, "
      + "methodology metadata, risk contributions and diversification. Metrics without enough data are null with a reason.")
  public Map<String, Object> analytics(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.analytics(AuthUser.from(req), PathParams.uuid(id), id);
  }

  @PostMapping("/{id}/risk/pretrade")
  @Operation(summary = "Pre-trade risk impact", description = "Compares current vs proposed exposure, concentration, "
      + "cash and weights for a hypothetical fill. Does not place an order. Uses the same acceptance checks as "
      + "order preview; historical VaR is not recomputed.")
  @ApiDocs.Body("PreviewOrderDto")
  public Map<String, Object> preTradeRisk(HttpServletRequest req, @PathVariable("id") String id) {
    TradingDtos.OrderTerms dto = TradingDtos.previewOrder(JsonBodyCache.get(req, mapper));
    return portfolios.preTradeRisk(AuthUser.from(req), PathParams.uuid(id), dto);
  }

  @GetMapping("/{id}/history")
  @Operation(summary = "Equity history", description = "End-of-day equity since creation and the current valuation.")
  public Map<String, Object> history(HttpServletRequest req, @PathVariable("id") String id) {
    return portfolios.history(AuthUser.from(req), PathParams.uuid(id));
  }
}
