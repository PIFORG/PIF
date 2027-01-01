package com.pif.api.trading;

import static com.pif.api.web.ApiDocs.describe;
import static com.pif.api.web.ApiDocs.object;
import static com.pif.api.web.ApiDocs.optionalQuery;
import static com.pif.api.web.ApiDocs.pattern;
import static com.pif.api.web.ApiDocs.prop;
import static com.pif.api.web.ApiDocs.text;
import static com.pif.api.web.Validation.isIn;
import static com.pif.api.web.Validation.isString;
import static com.pif.api.web.Validation.matches;
import static com.pif.api.web.Validation.maxLength;
import static com.pif.api.web.Validation.minLength;
import static com.pif.api.web.Validation.mustBeInteger;
import static com.pif.api.web.Validation.mustBeIsoDate;
import static com.pif.api.web.Validation.mustBeNumber;
import static com.pif.api.web.Validation.mustBeString;
import static com.pif.api.web.Validation.mustMatch;
import static com.pif.api.web.Validation.notGreaterThan;
import static com.pif.api.web.Validation.notLessThan;
import static com.pif.api.web.Validation.oneOf;
import static com.pif.api.web.Validation.shorterThan;
import static com.pif.api.web.Validation.longerThan;

import com.pif.api.admin.AdminDtos;
import com.pif.api.web.ApiDocs;
import com.pif.api.web.NumberText;
import com.pif.api.web.Messages;
import com.pif.api.web.Validation;
import com.pif.api.web.Validation.Checker;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Trading request DTOs: unknown properties are rejected, values are converted to the declared type
 * (number or string), then validated with the default messages, the rule closest to the property
 * first. Own properties of a subclass are validated before inherited ones.
 */
public final class TradingDtos {

  static final List<String> ORDER_SIDES = List.of("BUY", "SELL");
  static final List<String> ORDER_TYPES = List.of("MARKET", "LIMIT", "STOP", "TAKE_PROFIT");
  static final List<String> ASSET_CLASSES = List.of("EQUITY", "FUND", "BOND", "COMMODITY", "FX");
  static final List<String> HISTORY_RANGES = List.of("1D", "5D", "1M", "3M", "6M", "ALL");
  static final List<String> ORDER_STATUS_FILTERS = List.of("open", "closed", "all");
  static final List<String> CASH_FLOW_TYPES = List.of("DEPOSIT", "WITHDRAWAL");

  private static final Pattern NAME = Pattern.compile("^[\\p{L}\\p{N} .,'&()-]+\\z");
  private static final String NAME_MESSAGE = Messages.get("validation.portfolio_name_chars");
  private static final Pattern SYMBOL = Pattern.compile("^[A-Z][A-Z0-9]{1,15}\\z");
  private static final Pattern CLIENT_ORDER_ID = Pattern.compile("^[A-Za-z0-9_-]{8,80}\\z");

  private TradingDtos() {}

  /**
   * {@code fictional}: the seven teaching instruments (CTB, MDX…) are left out unless asked for. The desk and the
   * markets page trade the real BVMT replay only; rooms and backtests ask for them with {@code fictional=include}.
   */
  public record InstrumentQuery(String q, String assetClass, String market, boolean fictional) {}

  public record HistoryQuery(String range) {}

  public record OrderListQuery(String status, Integer limit) {}

  public record LimitQuery(Integer limit) {}

  /** {@code currency}: TND (BVMT), EUR (Euronext Paris) or USD (New York); {@code accountType}: CTO, or PEA (euros). */
  public record CreatePortfolio(String name, double initialCapital, Integer maxPositionWeightPct, String currency,
      String accountType) {
    public CreatePortfolio(String name, double initialCapital, Integer maxPositionWeightPct) {
      this(name, initialCapital, maxPositionWeightPct, "TND", "CTO");
    }
  }

  /** {@code limitPrice}/{@code stopPrice} are null when the property was absent (validation refuses null). */
  public record OrderTerms(String symbol, String side, String type, double quantity, Double limitPrice,
      Double stopPrice) {}

  public record SubmitOrder(OrderTerms terms, String clientOrderId, int expectedVersion, String quoteAsOf) {}

  public record CashFlow(String type, double amount, int expectedVersion) {}

  /**
   * A currency conversion from this account into {@code toPortfolioId}, another account of the same holder in another
   * currency: {@code amount} of this account's currency is debited. {@code fixingDate}: the BCT fixing of the quote the
   * player accepted (the conversion is refused if the day's fixing has changed since).
   */
  public record Exchange(String toPortfolioId, double amount, String fixingDate, int expectedVersion) {}

  /** The bank's quote for a conversion, before it is asked. */
  public record ExchangeQuery(String toPortfolioId, double amount) {}

  /** A trade of SPY option contracts with the market maker, at the quote of {@code quoteAsOf}. */
  public record OptionTrade(String contract, String side, int quantity, String clientOrderId, int expectedVersion,
      String quoteAsOf) {}

  public record TurboTrade(String product, String side, int quantity, String clientOrderId, int expectedVersion,
      String quoteAsOf) {}

  // ---------- OpenAPI ----------

  public static Map<String, Schema<?>> openApiSchemas() {
    Map<String, Schema<?>> s = new LinkedHashMap<>();
    StringSchema name = text(1, 60);
    name.setPattern("^[\\p{L}\\p{N} .,'&()-]+$");
    s.put("CreatePortfolioDto", object(List.of("name", "initialCapital"), prop("name", name),
        prop("initialCapital", describe(number("1000", "1000000"),
            "Virtual starting cash in the portfolio's currency, 1 000 to 1 000 000 (a PEA: at most 150 000 €), "
                + "at most 3 decimals.")),
        prop("currency", describe(ApiDocs.oneOf(Accounts.CURRENCIES),
            "TND trades the BVMT, EUR trades Euronext Paris, USD the American markets. Defaults to TND.")),
        prop("accountType", describe(ApiDocs.oneOf(Accounts.TYPES),
            "CTO (compte-titres) or PEA (plan d'épargne en actions, euros only). Defaults to CTO.")),
        prop("maxPositionWeightPct", describe(number("10", "100"),
            "Largest share of equity one holding may reach after a buy, in percent. Defaults to 50."))));
    s.put("PreviewOrderDto", orderSchema(false));
    s.put("SubmitOrderDto", orderSchema(true));
    s.put("OptionTradeDto", object(List.of("contract", "side", "quantity", "clientOrderId", "expectedVersion",
        "quoteAsOf"),
        prop("contract", describe(text(18, 18), "OCC code of a listed SPY contract, e.g. SPY190517C00290000.")),
        prop("side", ApiDocs.oneOf(ORDER_SIDES)),
        prop("quantity", describe(number("1", "100"), "Contracts of 100 shares.")),
        prop("clientOrderId", describe(text(8, 80), "Idempotency key.")),
        prop("expectedVersion", describe(number("0", null), "Portfolio version from your last read.")),
        prop("quoteAsOf", describe(text(20, 40), "asOf of the option quote the trade was decided on."))));
    s.put("TurboTradeDto", object(List.of("product", "side", "quantity", "clientOrderId", "expectedVersion",
        "quoteAsOf"),
        prop("product", describe(text(10, 24), "Code of a CAC 40 turbo, e.g. TCAC-C-812-8240 (side, issue day, "
            + "initial strike in points).")),
        prop("side", ApiDocs.oneOf(ORDER_SIDES)),
        prop("quantity", describe(number("1", "1000000"), "Turbos (parity 100: one turbo per hundredth of a point).")),
        prop("clientOrderId", describe(text(8, 80), "Idempotency key.")),
        prop("expectedVersion", describe(number("0", null), "Portfolio version from your last read.")),
        prop("quoteAsOf", describe(text(20, 40), "asOf of the turbo quote the trade was decided on."))));
    s.put("ExchangeDto", object(List.of("toPortfolioId", "amount", "fixingDate", "expectedVersion"),
        prop("toPortfolioId", describe(pattern(UUID_PATTERN), "Your other account, in another currency, to credit.")),
        prop("amount", describe(number("0.001", "1000000"),
            "Amount debited from this account, in its currency, at most 3 decimals.")),
        prop("fixingDate", describe(pattern("^\\d{4}-\\d{2}-\\d{2}$"),
            "BCT fixing date of the quote you accepted (refused if the day's fixing has changed).")),
        prop("expectedVersion", describe(number("0", null), "Version of this portfolio from your last read."))));
    s.put("CashFlowDto", object(List.of("type", "amount", "expectedVersion"),
        prop("type", ApiDocs.oneOf(CASH_FLOW_TYPES)),
        prop("amount", describe(number("0.001", "1000000"),
            "Virtual DT, more than 0 and at most 1 000 000, at most 3 decimals.")),
        prop("expectedVersion", describe(number("0", null),
            "Portfolio version from your last read. Prevents applying the same flow twice."))));
    return s;
  }

  private static Schema<?> orderSchema(boolean submit) {
    var symbol = prop("symbol", pattern("^[A-Z][A-Z0-9]{1,15}$"));
    var side = prop("side", ApiDocs.oneOf(ORDER_SIDES));
    var type = prop("type", describe(ApiDocs.oneOf(ORDER_TYPES),
        "STOP and TAKE_PROFIT are protective sells (trigger price in stopPrice)."));
    var quantity = prop("quantity", number("1", "1000000"));
    var limitPrice = prop("limitPrice", describe(number("0.001", "1000000"),
        "DT, at most 3 decimals. Required for LIMIT orders, not allowed otherwise."));
    var stopPrice = prop("stopPrice", describe(number("0.001", "1000000"),
        "DT, at most 3 decimals. Required for STOP and TAKE_PROFIT orders, not allowed otherwise."));
    if (!submit) {
      return object(List.of("symbol", "side", "type", "quantity"), symbol, side, type, quantity, limitPrice, stopPrice);
    }
    return object(List.of("symbol", "side", "type", "quantity", "clientOrderId", "expectedVersion", "quoteAsOf"),
        symbol, side, type, quantity, limitPrice, stopPrice,
        prop("clientOrderId", describe(pattern("^[A-Za-z0-9_-]{8,80}$"),
            "Client-generated key. Resending the same key and terms returns the original order.")),
        prop("expectedVersion", describe(number("0", null), "Portfolio version from your last read or preview. A "
            + "different current version means the portfolio changed (409).")),
        prop("quoteAsOf", describe(text(), "The `quote.asOf` your preview used. If the price has moved to a new quote "
            + "since, the order is refused (409) so you can review it.")));
  }

  public static Map<String, List<Parameter>> openApiQueries() {
    Parameter limit = optionalQuery("limit", withDefault(number("1", "200"), 100));
    return Map.of(
        "InstrumentQueryDto", List.of(optionalQuery("q", text(null, 40)),
            optionalQuery("assetClass", ApiDocs.oneOf(ASSET_CLASSES)),
            optionalQuery("market", ApiDocs.oneOf(List.of("TN", "US", "ALL"))),
            optionalQuery("fictional", withDefault(ApiDocs.oneOf(List.of("exclude", "include")), "exclude"))),
        "HistoryQueryDto", List.of(optionalQuery("range", withDefault(ApiDocs.oneOf(HISTORY_RANGES), "1M"))),
        "OrderListQueryDto", List.of(optionalQuery("status", withDefault(ApiDocs.oneOf(ORDER_STATUS_FILTERS), "all")),
            limit),
        "LimitQueryDto", List.of(limit));
  }

  private static NumberSchema number(String minimum, String maximum) {
    NumberSchema s = new NumberSchema();
    if (minimum != null) s.setMinimum(new BigDecimal(minimum));
    if (maximum != null) s.setMaximum(new BigDecimal(maximum));
    return s;
  }

  @SuppressWarnings("unchecked")
  private static <T> Schema<T> withDefault(Schema<T> schema, Object value) {
    schema.setDefault(value instanceof Integer i ? (T) BigDecimal.valueOf(i) : (T) value);
    return schema;
  }

  // ---------- queries ----------

  public static InstrumentQuery instruments(Map<String, Object> query) {
    Checker c = new Checker(query, Set.of("q", "assetClass", "market", "fictional"));
    Object q = c.raw("q");
    if (q instanceof String s) q = Validation.trimWhitespace(s);
    if (q != null) {
      if (!maxLength(q, 40)) c.add(shorterThan("q", 40));
      if (!isString(q)) c.add(mustBeString("q"));
    }
    Object assetClass = c.raw("assetClass");
    if (assetClass != null && !isIn(assetClass, ASSET_CLASSES)) c.add(oneOf("assetClass", ASSET_CLASSES));
    Object market = c.raw("market");
    if (market instanceof String ms) market = Validation.trimWhitespace(ms);
    if (market != null) {
      if (!isString(market)) c.add(mustBeString("market"));
      else if (!isIn(market, List.of("TN", "FR", "US", "ALL"))) {
        c.add(oneOf("market", List.of("TN", "FR", "US", "ALL")));
      }
    }
    Object fictional = c.raw("fictional");
    if (fictional != null && !isIn(fictional, List.of("exclude", "include"))) {
      c.add(oneOf("fictional", List.of("exclude", "include")));
    }
    c.requireValid();
    String marketVal = market == null || "ALL".equals(market) ? null : (String) market;
    return new InstrumentQuery((String) q, (String) assetClass, marketVal, "include".equals(fictional));
  }

  public static HistoryQuery history(Map<String, Object> query) {
    Checker c = new Checker(query, Set.of("range"));
    Object range = c.raw("range");
    if (range != null && !isIn(range, HISTORY_RANGES)) c.add(oneOf("range", HISTORY_RANGES));
    c.requireValid();
    return new HistoryQuery((String) range);
  }

  public static OrderListQuery orders(Map<String, Object> query) {
    Checker c = new Checker(query, Set.of("status", "limit"));
    Object status = c.raw("status");
    if (status != null && !isIn(status, ORDER_STATUS_FILTERS)) c.add(oneOf("status", ORDER_STATUS_FILTERS));
    Integer limit = limitField(c);
    c.requireValid();
    return new OrderListQuery((String) status, limit);
  }

  public static LimitQuery limit(Map<String, Object> query) {
    Checker c = new Checker(query, Set.of("limit"));
    Integer limit = limitField(c);
    c.requireValid();
    return new LimitQuery(limit);
  }

  /** @IsOptional() @Transform(Number) @IsInt() @Min(1) @Max(200). */
  private static Integer limitField(Checker c) {
    Object raw = c.raw("limit");
    if (raw == null) return null;
    Object value = toNumber(raw);
    if (!max(value, 200)) c.add(notGreaterThan("limit", 200));
    if (!min(value, 1)) c.add(notLessThan("limit", 1));
    if (!isInt(value)) c.add(mustBeInteger("limit"));
    return value instanceof Double d && isInt(d) && d >= 1 && d <= 200 ? d.intValue() : null;
  }

  // ---------- bodies ----------

  public static CreatePortfolio createPortfolio(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("name", "initialCapital", "maxPositionWeightPct", "currency",
        "accountType"));
    Object name = c.stringValue("name");
    if (name instanceof String s) name = Validation.trimWhitespace(s);
    if (!matches(name, NAME)) c.add(NAME_MESSAGE);
    if (!maxLength(name, 60)) c.add(shorterThan("name", 60));
    if (!minLength(name, 1)) c.add(longerThan("name", 1));
    if (!isString(name)) c.add(mustBeString("name"));
    Object capital = toNumber(c.raw("initialCapital"));
    numberRules(c, "initialCapital", capital, 1_000, 1_000_000);
    Object weight = toNumber(c.raw("maxPositionWeightPct"));
    if (weight != null) intRules(c, "maxPositionWeightPct", weight, 10, 100.0);
    Object currency = c.raw("currency") == null ? "TND" : c.raw("currency");
    if (!isIn(currency, Accounts.CURRENCIES)) c.add(oneOf("currency", Accounts.CURRENCIES));
    Object account = c.raw("accountType") == null ? "CTO" : c.raw("accountType");
    if (!isIn(account, Accounts.TYPES)) c.add(oneOf("accountType", Accounts.TYPES));
    c.requireValid();
    return new CreatePortfolio((String) name, (Double) capital,
        weight == null ? null : ((Double) weight).intValue(), (String) currency, (String) account);
  }

  public static OrderTerms previewOrder(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("symbol", "side", "type", "quantity", "limitPrice", "stopPrice"));
    OrderTerms terms = orderTerms(c, body);
    c.requireValid();
    return terms;
  }

  public static SubmitOrder submitOrder(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("symbol", "side", "type", "quantity", "limitPrice", "stopPrice",
        "clientOrderId", "expectedVersion", "quoteAsOf"));
    Object clientOrderId = c.stringValue("clientOrderId");
    if (!matches(clientOrderId, CLIENT_ORDER_ID)) c.add(mustMatch("clientOrderId", "^[A-Za-z0-9_-]{8,80}$"));
    if (!isString(clientOrderId)) c.add(mustBeString("clientOrderId"));
    Object version = toNumber(c.raw("expectedVersion"));
    intRules(c, "expectedVersion", version, 0, null);
    Object quoteAsOf = c.stringValue("quoteAsOf");
    if (!(quoteAsOf instanceof String s && AdminDtos.isIso8601Strict(s))) {
      c.add(mustBeIsoDate("quoteAsOf"));
    }
    OrderTerms terms = orderTerms(c, body);
    c.requireValid();
    return new SubmitOrder(terms, (String) clientOrderId, ((Double) version).intValue(), (String) quoteAsOf);
  }

  private static final Pattern OPTION_CODE = Pattern.compile("^SPY\\d{6}[CP]\\d{8}\\z");

  public static OptionTrade optionTrade(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("contract", "side", "quantity", "clientOrderId", "expectedVersion",
        "quoteAsOf"));
    Object contract = c.stringValue("contract");
    if (!matches(contract, OPTION_CODE)) c.add(mustMatch("contract", "^SPY\\d{6}[CP]\\d{8}$"));
    Object side = c.stringValue("side");
    if (!isIn(side, ORDER_SIDES)) c.add(oneOf("side", ORDER_SIDES));
    Object quantity = toNumber(c.raw("quantity"));
    intRules(c, "quantity", quantity, 1, 100.0);
    Object clientOrderId = c.stringValue("clientOrderId");
    if (!matches(clientOrderId, CLIENT_ORDER_ID)) c.add(mustMatch("clientOrderId", "^[A-Za-z0-9_-]{8,80}$"));
    Object version = toNumber(c.raw("expectedVersion"));
    intRules(c, "expectedVersion", version, 0, null);
    Object quoteAsOf = c.stringValue("quoteAsOf");
    if (!(quoteAsOf instanceof String s && AdminDtos.isIso8601Strict(s))) c.add(mustBeIsoDate("quoteAsOf"));
    c.requireValid();
    return new OptionTrade((String) contract, (String) side, ((Double) quantity).intValue(), (String) clientOrderId,
        ((Double) version).intValue(), (String) quoteAsOf);
  }

  private static final Pattern TURBO_CODE = Pattern.compile("^TCAC-[CP]-\\d{1,7}-\\d{1,6}\\z");

  public static TurboTrade turboTrade(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("product", "side", "quantity", "clientOrderId", "expectedVersion",
        "quoteAsOf"));
    Object product = c.stringValue("product");
    if (!matches(product, TURBO_CODE)) c.add(mustMatch("product", "^TCAC-[CP]-\\d{1,7}-\\d{1,6}$"));
    Object side = c.stringValue("side");
    if (!isIn(side, ORDER_SIDES)) c.add(oneOf("side", ORDER_SIDES));
    Object quantity = toNumber(c.raw("quantity"));
    intRules(c, "quantity", quantity, 1, 1_000_000.0);
    Object clientOrderId = c.stringValue("clientOrderId");
    if (!matches(clientOrderId, CLIENT_ORDER_ID)) c.add(mustMatch("clientOrderId", "^[A-Za-z0-9_-]{8,80}$"));
    Object version = toNumber(c.raw("expectedVersion"));
    intRules(c, "expectedVersion", version, 0, null);
    Object quoteAsOf = c.stringValue("quoteAsOf");
    if (!(quoteAsOf instanceof String s && AdminDtos.isIso8601Strict(s))) c.add(mustBeIsoDate("quoteAsOf"));
    c.requireValid();
    return new TurboTrade((String) product, (String) side, ((Double) quantity).intValue(), (String) clientOrderId,
        ((Double) version).intValue(), (String) quoteAsOf);
  }

  static final String UUID_PATTERN =
      "^[0-9A-Fa-f]{8}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}-[0-9A-Fa-f]{12}$";
  private static final Pattern UUID_RE = Pattern.compile(UUID_PATTERN.replace("$", "\\z"));
  private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}\\z");

  public static Exchange exchange(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("toPortfolioId", "amount", "fixingDate", "expectedVersion"));
    Object to = c.stringValue("toPortfolioId");
    if (!matches(to, UUID_RE)) c.add(mustMatch("toPortfolioId", UUID_PATTERN));
    Object amount = toNumber(c.raw("amount"));
    numberRules(c, "amount", amount, 0.001, 1_000_000);
    Object fixing = c.stringValue("fixingDate");
    if (!matches(fixing, DATE_RE)) c.add(mustMatch("fixingDate", "^\\d{4}-\\d{2}-\\d{2}$"));
    Object version = toNumber(c.raw("expectedVersion"));
    intRules(c, "expectedVersion", version, 0, null);
    c.requireValid();
    return new Exchange((String) to, (Double) amount, (String) fixing, ((Double) version).intValue());
  }

  public static ExchangeQuery exchangeQuery(Map<String, Object> query) {
    Checker c = new Checker(query, Set.of("toPortfolioId", "amount"));
    Object to = c.stringValue("toPortfolioId");
    if (!matches(to, UUID_RE)) c.add(mustMatch("toPortfolioId", UUID_PATTERN));
    Object amount = toNumber(c.raw("amount"));
    numberRules(c, "amount", amount, 0.001, 1_000_000);
    c.requireValid();
    return new ExchangeQuery((String) to, (Double) amount);
  }

  public static CashFlow cashFlow(Map<String, Object> body) {
    Checker c = new Checker(body, Set.of("type", "amount", "expectedVersion"));
    Object type = c.stringValue("type");
    if (!isIn(type, CASH_FLOW_TYPES)) c.add(oneOf("type", CASH_FLOW_TYPES));
    Object amount = toNumber(c.raw("amount"));
    numberRules(c, "amount", amount, 0.001, 1_000_000);
    Object version = toNumber(c.raw("expectedVersion"));
    intRules(c, "expectedVersion", version, 0, null);
    c.requireValid();
    return new CashFlow((String) type, (Double) amount, ((Double) version).intValue());
  }

  private static OrderTerms orderTerms(Checker c, Map<String, Object> body) {
    Object symbol = c.stringValue("symbol");
    if (!matches(symbol, SYMBOL)) c.add(mustMatch("symbol", "^[A-Z][A-Z0-9]{1,15}$"));
    if (!isString(symbol)) c.add(mustBeString("symbol"));
    Object side = c.stringValue("side");
    if (!isIn(side, ORDER_SIDES)) c.add(oneOf("side", ORDER_SIDES));
    Object type = c.stringValue("type");
    if (!isIn(type, ORDER_TYPES)) c.add(oneOf("type", ORDER_TYPES));
    Object quantity = toNumber(c.raw("quantity"));
    intRules(c, "quantity", quantity, 1, 1_000_000.0);
    Object limitPrice = toNumber(body.get("limitPrice"));
    if ("LIMIT".equals(type) || body.containsKey("limitPrice")) {
      numberRules(c, "limitPrice", limitPrice, 0.001, 1_000_000);
    }
    Object stopPrice = toNumber(body.get("stopPrice"));
    if ("STOP".equals(type) || "TAKE_PROFIT".equals(type) || body.containsKey("stopPrice")) {
      numberRules(c, "stopPrice", stopPrice, 0.001, 1_000_000);
    }
    return new OrderTerms(symbol instanceof String s ? s : null, side instanceof String s ? s : null,
        type instanceof String s ? s : null, quantity instanceof Double d ? d : Double.NaN,
        limitPrice instanceof Double d ? d : null, stopPrice instanceof Double d ? d : null);
  }

  // ---------- value conversion and checks ----------

  /** @IsNumber({ maxDecimalPlaces: 3, allowNaN: false, allowInfinity: false }) @Min(min) @Max(max). */
  private static void numberRules(Checker c, String field, Object value, double min, double max) {
    if (!max(value, max)) c.add(notGreaterThan(field, NumberText.toText(max)));
    if (!min(value, min)) c.add(notLessThan(field, NumberText.toText(min)));
    if (!isNumber3(value)) c.add(mustBeNumber(field));
  }

  /** @IsInt() @Min(min) [@Max(max)]. */
  private static void intRules(Checker c, String field, Object value, double min, Double max) {
    if (max != null && !max(value, max)) c.add(notGreaterThan(field, NumberText.toText(max)));
    if (!min(value, min)) c.add(notLessThan(field, NumberText.toText(min)));
    if (!isInt(value)) c.add(mustBeInteger(field));
  }

  /**
   * Conversion of a number property: numeric value of the input, null kept, arrays kept as arrays
   * (their elements are converted, but an array never passes a number rule).
   */
  static Object toNumber(Object raw) {
    if (raw == null) return null;
    if (raw instanceof BigInteger b) return b.doubleValue();
    if (raw instanceof Number n) return n.doubleValue();
    if (raw instanceof String s) return AdminDtos.parseNumber(s);
    if (raw instanceof Boolean b) return b ? 1.0 : 0.0;
    if (raw instanceof List<?>) return raw;
    return Double.NaN;
  }

  private static boolean min(Object v, double min) {
    return v instanceof Double d && d >= min;
  }

  private static boolean max(Object v, double max) {
    return v instanceof Double d && d <= max;
  }

  private static boolean isInt(Object v) {
    return v instanceof Double d && Double.isFinite(d) && d == Math.rint(d);
  }

  /**
   * Number with at most 3 decimal places: decimals are counted on the shortest text of the number. A
   * fraction written in exponent form without a dot (1e-7) fails the constraint (400).
   */
  private static boolean isNumber3(Object v) {
    if (!(v instanceof Double d) || d.isNaN() || d.isInfinite()) return false;
    if (d % 1 != 0) {
      String text = NumberText.toText(d);
      int dot = text.indexOf('.');
      if (dot < 0 || text.length() - dot - 1 > 3) return false;
    }
    return true;
  }
}
