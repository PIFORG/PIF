package com.pif.api.trading;

import com.pif.api.data.Db;
import com.pif.api.finance.NumericRules;
import com.pif.api.finance.Money;
import com.pif.api.finance.PreTrade.FeeSchedule;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.MarketDisplay;
import com.pif.api.market.Provenance;
import com.pif.api.market.BvmtReplay;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.trading.Engine.Evaluation;
import com.pif.api.trading.TradingRepository.ExecutionRow;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRepository.OrderRow;
import com.pif.api.web.Messages;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Trading response views. Amounts leave the API in DT with 3 decimals; balances are never computed by
 * the client. Keys keep a stable insertion order.
 */
final class TradingViews {

  private TradingViews() {}

  static double dt(double amount) {
    return Money.fromAmount(amount);
  }

  static Double dtOrNull(Long amount) {
    return amount == null ? null : dt(amount);
  }

  /**
   * Quote JSON for clients.
   * <ul>
   *   <li>{@code asOf} — observation time (sim bucket start <em>or</em> historical session close). Never rewritten.</li>
   *   <li>{@code validUntil} — preview confirmation deadline: after this instant the client must refresh before
   *       submit. For a live sim bucket still open, that is {@code asOf + 5m}. For a historical close whose native
   *       window is already past, that is the end of the <em>current</em> sim bucket (paper-trading confirm TTL),
   *       <strong>not</strong> a claim that the warehouse observation is fresh.</li>
   *   <li>{@code freshness} / {@code dataKind} — observation provenance; set by {@link #enrichQuoteMeta}.</li>
   * </ul>
   */
  static Map<String, Object> quoteView(MarketQuote quote) {
    return quoteView(quote, Instant.now());
  }

  static Map<String, Object> quoteView(MarketQuote quote, Instant now) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("mid", dt(quote.mid()));
    m.put("bid", dt(quote.bid()));
    m.put("ask", dt(quote.ask()));
    double mid = quote.mid();
    m.put("spreadBps", mid == 0 ? 0 : NumericRules.round(((quote.ask() - quote.bid()) / mid) * 10_000 * 10) / 10);
    m.put("depth", quote.depth());
    MarketQuote.LatentBook book = quote.book();
    if (!book.flat()) {
      // BVMT trading phase and thresholds in force (Règlement de parquet, art. 3 and 8.5). Fictional instruments
      // quote around the clock: dynamic thresholds only, no session and so no static ones.
      m.put("last", dt(quote.last()));
      m.put("phase", book.phase().name());
      if (book.opensAt() != null) m.put("opensAt", Db.iso(book.opensAt()));
      m.put("thresholdLow", dt(book.lower()));
      m.put("thresholdHigh", dt(book.upper()));
      if (Double.isFinite(book.staticUpper())) {
        m.put("staticLow", dt(book.staticLower()));
        m.put("staticHigh", dt(book.staticUpper()));
      }
    }
    m.put("asOf", Db.iso(quote.asOf()));
    Instant until = validUntil(quote.asOf(), now);
    m.put("validUntil", Db.iso(until));
    m.put("confirmUntil", Db.iso(until));
    return m;
  }

  /** Attach observation metadata so clients never confuse a historical close with a live/sim tick. */
  static void enrichQuoteMeta(Map<String, Object> quoteJson, boolean historical, Instant observationAsOf) {
    if (historical) {
      quoteJson.put("dataKind", "HISTORICAL");
      quoteJson.put("freshness", "LAST_AVAILABLE_SESSION_CLOSE");
      quoteJson.put("observationAsOf", Db.iso(observationAsOf));
      quoteJson.put("priceLabel", "Clôture historique (dernière séance disponible)");
    } else {
      quoteJson.put("dataKind", "FICTIONAL");
      quoteJson.put("freshness", "SIMULATED_CONTINUOUS_5M");
    }
  }

  /** Observation metadata of a BVMT session replayed on the game clock: a moving, tradable price. */
  static void enrichReplayMeta(Map<String, Object> quoteJson, java.util.Optional<BvmtReplay.Session> session) {
    enrichReplayMeta(quoteJson, session, "tunisienne");
  }

  /** {@code place}: the country of the session, as an adjective (tunisienne, française). */
  static void enrichReplayMeta(Map<String, Object> quoteJson, java.util.Optional<BvmtReplay.Session> session,
      String place) {
    quoteJson.put("dataKind", "REPLAY");
    quoteJson.put("freshness", "REPLAY_CONTINUOUS_5M");
    session.ifPresent(s -> {
      quoteJson.put("replayedSession", s.date().toString());
      String date = s.date().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
      if (s.day() < 0) {
        // a session of the history (2018-2021): replayed once, by an Archive room's dated episode, not in a loop
        quoteJson.put("replayLoop", null);
        quoteJson.put("priceLabel", "Séance " + place + " du " + date + " rejouée (épisode historique)");
      } else {
        quoteJson.put("replayLoop", s.loop() + 1);
        quoteJson.put("priceLabel", "Séance " + place + " du " + date + " rejouée (boucle " + (s.loop() + 1) + ")");
      }
    });
  }

  /**
   * Preview confirmation deadline. Does <em>not</em> rejuvenate a historical observation: {@code asOf} stays the
   * warehouse session close; only the client confirm window advances with the current sim bucket.
   */
  static Instant validUntil(Instant asOf, Instant now) {
    Instant nativeExpiry = asOf.plusMillis(SimulatedMarketProvider.BUCKET_MS);
    if (nativeExpiry.isAfter(now)) return nativeExpiry;
    long epoch = SimulatedMarketProvider.SIMULATION_EPOCH.toEpochMilli();
    long bucket = Math.floorDiv(now.toEpochMilli() - epoch, SimulatedMarketProvider.BUCKET_MS);
    if (bucket < 0) bucket = 0;
    return Instant.ofEpochMilli(epoch + (bucket + 1) * SimulatedMarketProvider.BUCKET_MS);
  }

  static Map<String, Object> instrumentView(InstrumentRow instrument, Provenance provenance) {
    FeeSchedule fees = TradingRules.FEE_SCHEDULES.get(instrument.assetClass());
    Map<String, Object> feeView = new LinkedHashMap<>();
    feeView.put("feeBps", fees.feeBps());
    feeView.put("minFee", dt(fees.minFee()));
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", instrument.id().toString());
    m.put("symbol", instrument.symbol());
    m.put("name", instrument.name());
    m.put("assetClass", instrument.assetClass());
    m.put("sector", instrument.sector());
    m.put("sectorLabel", MarketDisplay.sectorLabel(instrument.sector()));
    m.put("currency", instrument.quoteCurrency());
    m.put("status", instrument.status());
    m.put("priceDecimals", instrument.priceDecimals());
    m.put("quantityDecimals", instrument.quantityDecimals());
    m.put("lotSize", instrument.lotSize());
    m.put("fees", feeView);
    m.put("fictional", instrument.fictional());
    m.put("provenance", provenance.toJson());
    // What the instrument exposes to: a commodity fund is a FUND (its legal form) exposed to a commodity.
    Map<String, Object> meta = metadata(instrument.metadataJson());
    boolean commodity = "COMMODITY".equals(meta.get("group"));
    m.put("exposure", commodity ? "COMMODITY" : instrument.assetClass());
    if (commodity) {
      m.put("commodity", meta.get("commodity"));
      m.put("backing", meta.get("backing"));
    }
    return m;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> metadata(String json) {
    if (json == null || json.isBlank()) return Map.of();
    try {
      return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Map.class);
    } catch (Exception e) {
      return Map.of();
    }
  }

  static Map<String, Object> orderView(OrderRow order) {
    boolean working = Engine.isWorking(order.status());
    Map<String, Object> quote = new LinkedHashMap<>();
    quote.put("mid", dt(order.quoteMid()));
    quote.put("bid", dt(order.quoteBid()));
    quote.put("ask", dt(order.quoteAsk()));
    quote.put("asOf", Db.iso(order.quoteAsOf()));
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", order.id().toString());
    m.put("clientOrderId", order.clientOrderId());
    m.put("symbol", order.symbol());
    m.put("side", order.side());
    m.put("type", order.type());
    m.put("quantity", order.quantity());
    m.put("filledQuantity", order.filledQuantity());
    m.put("remainingQuantity", working ? order.quantity() - order.filledQuantity() : 0);
    m.put("limitPrice", dtOrNull(order.limitPrice()));
    m.put("stopPrice", dtOrNull(order.stopPrice()));
    m.put("triggered", order.triggered());
    m.put("status", order.status());
    m.put("averagePrice", dtOrNull(order.averagePrice()));
    m.put("rejectionCode", order.rejectionCode());
    m.put("statusReason", order.statusReason());
    m.put("quoteAtSubmission", quote);
    m.put("providerId", order.providerId());
    m.put("submittedAt", Db.iso(order.submittedAt()));
    m.put("sequence", order.sequence());
    m.put("expiresAt", Db.iso(order.expiresAt()));
    m.put("closedAt", Db.iso(order.closedAt()));
    return m;
  }

  static Map<String, Object> executionView(ExecutionRow execution) {
    boolean buy = "BUY".equals(execution.side());
    Map<String, Object> quote = new LinkedHashMap<>();
    quote.put("mid", dt(execution.quoteMid()));
    quote.put("bid", dt(execution.quoteBid()));
    quote.put("ask", dt(execution.quoteAsk()));
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", execution.id().toString());
    m.put("orderId", execution.orderId().toString());
    m.put("symbol", execution.symbol());
    m.put("side", execution.side());
    m.put("quantity", execution.quantity());
    m.put("price", dt(execution.price()));
    m.put("notional", dt(execution.notional()));
    m.put("fee", dt(execution.fee()));
    m.put("spreadCost", dt(execution.spreadCost()));
    m.put("realizedPnl", buy ? null : dt(execution.realizedPnl()));
    m.put("cashImpact", dt(buy ? -(execution.notional() + execution.fee()) : execution.notional() - execution.fee()));
    m.put("quote", quote);
    m.put("providerId", execution.providerId());
    m.put("executedAt", Db.iso(execution.executedAt()));
    m.put("sequence", execution.sequence());
    m.put("recordedAt", Db.iso(execution.recordedAt()));
    return m;
  }

  static Map<String, Object> evaluationView(Evaluation evaluation) {
    Map<String, Object> rejection = null;
    if (evaluation.rejection() != null) {
      rejection = new LinkedHashMap<>();
      String code = evaluation.rejection().code();
      rejection.put("code", code);
      rejection.put("message", frRejection(code, evaluation.rejection().message()));
    }
    Map<String, Object> estimate = new LinkedHashMap<>();
    estimate.put("notional", dt(evaluation.estimate().notional()));
    estimate.put("fee", dt(evaluation.estimate().fee()));
    estimate.put("total", dt(evaluation.estimate().total()));
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("accepted", evaluation.rejection() == null);
    m.put("rejection", rejection);
    m.put("referencePrice", dt(evaluation.referencePrice()));
    m.put("estimate", estimate);
    m.put("executesNow", evaluation.executesNow());
    m.put("fillableNow", evaluation.fillableNow());
    m.put("availableCash", dt(evaluation.availableCash()));
    m.put("held", evaluation.held());
    m.put("equity", dt(evaluation.equity()));
    m.put("warnings", evaluation.warnings().stream().map(TradingViews::frWarning).toList());
    return m;
  }

  /** Libellés français de l'API ; le moteur garde ses codes et textes en anglais. */
  private static String frRejection(String code, String fallback) {
    String key = "trading.reject." + code;
    String localized = Messages.get(key);
    return key.equals(localized) ? fallback : localized;
  }

  private static final java.util.regex.Pattern IMPACT_WARNING = java.util.regex.Pattern.compile(
      "Price impact: (\\S+) units walk the book from (\\S+) to an average of (\\S+) DT \\((\\S+) bps\\) and move "
          + "the price by (\\S+) bps\\.");
  private static final java.util.regex.Pattern AUCTION_IMPACT_WARNING = java.util.regex.Pattern.compile(
      "Price impact: (\\S+) units clear at (\\S+) DT, (\\S+) bps from the last price \\((\\S+) DT\\)\\.");
  private static final java.util.regex.Pattern DYNAMIC_WARNING = java.util.regex.Pattern.compile(
      "Only (\\S+) units can execute before the price reaches the dynamic threshold \\(2 % from the last price: "
          + "(\\S+) DT\\)\\..*");
  private static final java.util.regex.Pattern STATIC_WARNING = java.util.regex.Pattern.compile(
      "Only (\\S+) units can execute before the price reaches the session's threshold \\((\\S+) DT\\)\\..*");
  private static final java.util.regex.Pattern AT_DYNAMIC_WARNING = java.util.regex.Pattern.compile(
      "The price is at the dynamic threshold \\(2 % from the last price: (\\S+) DT\\).*");
  private static final java.util.regex.Pattern AT_STATIC_WARNING = java.util.regex.Pattern.compile(
      "The price is at the session's threshold \\((\\S+) DT\\).*");
  private static final java.util.regex.Pattern FIXING_WARNING = java.util.regex.Pattern.compile(
      "(\\S+) is quoted by fixing: orders execute only at its fixings\\. This order waits for the next fixing, "
          + "in about (.+)\\.");
  private static final java.util.regex.Pattern RESERVED_WARNING = java.util.regex.Pattern.compile(
      "(\\S+) is reserved for 10 minutes after crossing its dynamic threshold \\(2 %\\): orders accumulate and "
          + "execute at the reopening auction, in about (.+)\\.");
  private static final java.util.regex.Pattern AUCTION_WARNING = java.util.regex.Pattern.compile(
      "This period is an auction: every unit executes at one clearing price \\((\\S+) DT\\).*");

  private static String frWarning(String english) {
    var impact = IMPACT_WARNING.matcher(english);
    if (impact.matches()) {
      return "Impact de marché : " + impact.group(1) + " titres remontent le carnet de " + impact.group(2)
          + " à un prix moyen de " + impact.group(3) + " DT (" + impact.group(4) + " pb) et déplacent le cours de "
          + impact.group(5) + " pb (loi en racine carrée).";
    }
    var m = AUCTION_IMPACT_WARNING.matcher(english);
    if (m.matches()) {
      return "Impact de marché : " + m.group(1) + " titres s'échangent au cours d'équilibre de " + m.group(2)
          + " DT, à " + m.group(3) + " pb du dernier cours (" + m.group(4) + " DT) (loi en racine carrée).";
    }
    m = DYNAMIC_WARNING.matcher(english);
    if (m.matches()) {
      return "Seuls " + m.group(1) + " titres peuvent s'exécuter avant le seuil dynamique (2 % autour du dernier "
          + "cours : " + m.group(2) + " DT). Le solde reste dans le carnet ; la valeur est alors réservée 10 minutes "
          + "puis rouvre par un fixing dans ±4 % (règlement de parquet, art. 8.5).";
    }
    m = STATIC_WARNING.matcher(english);
    if (m.matches()) {
      return "Seuls " + m.group(1) + " titres peuvent s'exécuter avant le seuil statique de la séance ("
          + m.group(2) + " DT). Le solde reste dans le carnet jusqu'à la séance suivante.";
    }
    m = AT_DYNAMIC_WARNING.matcher(english);
    if (m.matches()) {
      return "Le cours est au seuil dynamique (2 % autour du dernier cours : " + m.group(1) + " DT) : l'ordre "
          + "attend dans le carnet la prochaine cotation.";
    }
    m = AT_STATIC_WARNING.matcher(english);
    if (m.matches()) {
      return "Le cours est au seuil statique de la séance (" + m.group(1) + " DT) : la valeur est réservée, "
          + "l'ordre attend dans le carnet la séance suivante.";
    }
    m = FIXING_WARNING.matcher(english);
    if (m.matches()) {
      return m.group(1) + " est cotée au fixing : les ordres ne s'exécutent qu'aux fixings. Cet ordre attend le "
          + "prochain fixing, dans environ " + m.group(2) + ".";
    }
    m = RESERVED_WARNING.matcher(english);
    if (m.matches()) {
      return m.group(1) + " est réservée 10 minutes après avoir franchi son seuil dynamique (2 %) : les ordres "
          + "s'accumulent et s'exécutent au fixing de reprise, dans environ " + m.group(2) + ".";
    }
    m = AUCTION_WARNING.matcher(english);
    if (m.matches()) {
      return "Cette période est un fixing : tous les titres s'échangent à un seul cours d'équilibre ("
          + m.group(1) + " DT), sans fourchette achat-vente.";
    }
    if (english.startsWith("Only ") && english.contains("units are offered")) {
      return Messages.get("trading.warn.partial_depth");
    }
    if (english.startsWith("This limit price is marketable")) {
      return Messages.get("trading.warn.limit_marketable");
    }
    if (english.startsWith("Only ") && english.contains("units can fill now")) {
      return Messages.get("trading.warn.partial_limit_fill");
    }
    if (english.startsWith("Open sell orders already cover")) {
      return Messages.get("trading.warn.open_sells");
    }
    return english;
  }
}
