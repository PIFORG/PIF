package com.pif.api.trading;

import static com.pif.api.trading.TradingViews.dt;
import static com.pif.api.trading.TradingViews.enrichQuoteMeta;
import static com.pif.api.trading.TradingViews.enrichReplayMeta;
import static com.pif.api.trading.TradingViews.instrumentView;
import static com.pif.api.trading.TradingViews.quoteView;

import com.pif.api.backtest.TechnicalIndicators;
import com.pif.api.backtest.TechnicalIndicators.BollingerPoint;
import com.pif.api.backtest.TechnicalIndicators.MacdPoint;
import com.pif.api.data.Db;
import com.pif.api.finance.NumericRules;
import com.pif.api.finance.Money;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.MarketDataWarehouseRepository.Bar;
import com.pif.api.market.MarketDataWarehouseRepository.LatestQuote;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.PricePoint;
import com.pif.api.market.Provenance;
import com.pif.api.market.SimulatedMarketProvider;
import com.pif.api.security.AuthUser;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.web.ApiException;
import com.pif.api.web.Messages;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Instruments, quotes and history. Prices on the game clock come from {@link PriceFeed} (fictional simulator, BVMT
 * replay); other real series (bonds, rights, foreign archives) show their last stored close.
 */
@Service
public class MarketService {

  private static final Duration DAY = Duration.ofDays(1);
  private static final java.util.Set<String> US_SOURCES = java.util.Set.of("YAHOO", "STOOQ", "ARCHIVE_30Y");
  /** Historical warehouse closes (CMF/BVMT, Yahoo). Kind is HISTORICAL; freshness is last session close, not live. */
  private static final Provenance HISTORICAL_PROVENANCE = Provenance.WAREHOUSE_HISTORICAL;

  private final TradingRepository repo;
  private final com.pif.api.market.MarketSessionControl sessions;
  private final SimulatedMarketProvider provider;
  private final PriceFeed feed;
  private final InstrumentCatalog catalog;
  private final MarketDataWarehouseRepository warehouse;
  private final Clock clock;

  public MarketService(TradingRepository repo, SimulatedMarketProvider provider, PriceFeed feed,
      InstrumentCatalog catalog, MarketDataWarehouseRepository warehouse, Clock clock,
      @org.springframework.beans.factory.annotation.Autowired(required = false)
      com.pif.api.market.MarketSessionControl sessions) {
    this.sessions = sessions;
    this.repo = repo;
    this.catalog = catalog;
    this.provider = provider;
    this.feed = feed;
    this.warehouse = warehouse;
    this.clock = clock;
  }

  Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  public Map<String, Object> status() {
    Instant now = now();
    MarketQuote quote = provider.quote("CTB", now);
    Map<String, Object> period = null;
    if (quote != null) {
      period = new LinkedHashMap<>();
      period.put("start", Db.iso(quote.asOf()));
      period.put("end", Db.iso(quote.asOf().plusMillis(SimulatedMarketProvider.BUCKET_MS)));
    }
    Map<String, Object> m = new LinkedHashMap<>();
    Map<String, Object> coverage = warehouse.tablesPresent() ? warehouse.coverageSummary() : Map.of("available", false);
    boolean hasReal = Boolean.TRUE.equals(coverage.get("available"))
        && coverage.get("bars") instanceof Number n && n.longValue() > 0;
    m.put("provenance", (feed.replay().length() > 0 ? feed.replay().provenance()
        : hasReal ? HISTORICAL_PROVENANCE : provider.provenance()).toJson());
    m.put("serverTime", Db.iso(now));
    m.put("dataStart", Db.iso(provider.dataStart()));
    m.put("quotePeriodSeconds", SimulatedMarketProvider.BUCKET_MS / 1000);
    m.put("currentPeriod", period);
    feed.replay().session(now).ifPresent(s -> {
      Map<String, Object> replay = new LinkedHashMap<>();
      replay.put("session", s.date().toString());
      replay.put("loop", s.loop() + 1);
      replay.put("position", s.position() + 1);
      replay.put("sessions", s.length());
      replay.put("provenance", feed.replay().provenance().toJson());
      m.put("replay", replay);
    });
    m.put("tradingHours", hasReal
        ? "Actions tunisiennes : une séance réelle rejouée par jour de jeu, cours toutes les 5 minutes. "
            + "Autres séries réelles : dernière clôture enregistrée."
        : "Le marché simulé cote en continu, 24 h sur 24, 7 jours sur 7.");
    m.put("dataKinds", hasReal ? List.of("FICTIONAL", "REPLAY", "HISTORICAL") : List.of("FICTIONAL"));
    m.put("freshnessPolicy", Map.of(
        "replay", "REPLAY_CONTINUOUS_5M",
        "historical", "LAST_AVAILABLE_SESSION_CLOSE",
        "fictional", "SIMULATED_CONTINUOUS_5M",
        "live", "NOT_CONNECTED"));
    m.put("warehouse", coverage);
    m.put("quality", Map.of(
        "missingObservationPolicy",
        "Avant l'époque de simulation, les cotations sont nulles ; les fenêtres de risque incomplètes signalent les "
            + "indicateurs comme indisponibles, jamais comme un zéro silencieux. "
            + "Les barres historiques absentes ne sont jamais interpolées.",
        "corporateActions", Messages.get("market.corporate_actions"),
        "adjustments", "Historique : clôtures telles que fournies (pas d'ajustement split silencieux)."));
    m.put("assetClassConventions", List.of(
        Map.of("assetClass", "EQUITY", "status", "LIVE", "note",
            "Actions tunisiennes, françaises et américaines : séances réelles rejouées, valorisation au mid, barème de frais du marché."),
        Map.of("assetClass", "FUND", "status", "LIVE", "note",
            "Fonds américains (SPY et six fonds de matières premières) : mêmes règles que les actions américaines."),
        Map.of("assetClass", "BOND", "status", "LIVE", "note",
            "Bons du Trésor (BTA) : 24 lignes à fiche officielle ou à coupon mesuré, évaluées sur la courbe zéro-coupon "
                + "de la séance rejouée, coupon couru J+2, ordres au marché ; coupons nets de la retenue de 20 %, "
                + "remboursement au pair à l'échéance. Les autres lignes restent suspendues."),
        Map.of("assetClass", "COMMODITY", "status", "LIVE", "note",
            "Exposition par les six fonds américains de matières premières (or, argent, pétrole, gaz, cuivre, agricole)."),
        Map.of("assetClass", "FX", "status", "LIVE", "note",
            "Change entre les comptes TND, EUR et USD au cours officiel du jour ; pas de paire de devises négociable.")));
    return m;
  }

  /**
   * The BTA lines at the replayed session: clean price on the day's curve, accrued interest to J+2, dirty price, the
   * dealer's bid and ask, yield, duration and next coupon; with each rule of the model and its status.
   */
  public Map<String, Object> bonds() {
    Instant now = now();
    com.pif.api.market.BtaMarket desk = feed.bonds();
    java.time.format.DateTimeFormatter fr = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy");
    List<Map<String, Object>> lines = new java.util.ArrayList<>();
    for (com.pif.api.market.BtaMarket.Line l : desk.lines()) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("symbol", l.symbol());
      row.put("name", l.name());
      row.put("couponRatePct", l.bond().couponRate() * 100);
      row.put("maturity", l.bond().maturity().toString());
      row.put("accrualStart", l.bond().accrualStart() == null ? null : l.bond().accrualStart().toString());
      row.put("tradableFrom", l.tradableFrom().toString());
      row.put("terms", l.terms());
      row.put("termsSource", l.source());
      var day = desk.dayAt(l.symbol(), now);
      row.put("quoted", day.isPresent());
      if (day.isPresent()) {
        var v = day.get().valuation();
        MarketQuote q = feed.quote(l.symbol(), now);
        row.put("session", day.get().session().toString());
        row.put("settlement", day.get().settlement().toString());
        row.put("curveDate", day.get().curveDate().toString());
        row.put("cleanPct", v.cleanPct());
        row.put("accrued", v.accrued());
        row.put("dirty", v.dirty());
        row.put("bid", q == null ? null : q.bid() / 1000);
        row.put("ask", q == null ? null : q.ask() / 1000);
        row.put("yieldPct", v.yield() * 100);
        row.put("modifiedDuration", v.modifiedDuration());
        row.put("convexity", v.convexity());
        row.put("nextCoupon", v.nextCoupon().toString());
        row.put("nextCouponAmount", v.nextCouponAmount());
        row.put("outstanding", v.outstanding());
      } else {
        var session = feed.replay().session(now);
        java.time.LocalDate date = session.map(com.pif.api.market.BvmtReplay.Session::date).orElse(null);
        String reason;
        if (date == null) reason = "Le rejeu tunisien n'a pas de séance à cet instant.";
        else if (session.get().loop() > 0) reason = "Hors de la première boucle du rejeu : la ligne ne vit que sur ses dates réelles.";
        else if (date.isBefore(l.tradableFrom())) reason = "Négociable à partir du " + l.tradableFrom().format(fr) + ".";
        else if (!date.isBefore(l.bond().maturity().minusDays(4))) reason = "Remboursée à l'échéance du "
            + l.bond().maturity().format(fr) + ".";
        else reason = "Pas de courbe officielle publiée pour la séance du " + date.format(fr) + ".";
        row.put("reason", reason);
      }
      lines.add(row);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    feed.replay().session(now).ifPresent(s -> m.put("session", s.date().toString()));
    m.put("lines", lines);
    m.put("rules", List.of(
        Map.of("label", "Prix", "value", "Coupons et remboursement actualisés sur la courbe zéro-coupon officielle de la "
            + "séance rejouée (taux actuariels exact/365, interpolés entre les maturités publiées)", "status", "MEASURED",
            "source", "Tunisie Clearing pour le Comité de supervision des courbes (BCT, CMF, ministère des Finances)"),
        Map.of("label", "Validation", "value", "Sur 102 transactions réelles de 2022 à 2026, le prix de la courbe est à "
            + "0,0475 point du nominal du cours traité (médiane)", "status", "MEASURED",
            "source", "Séances tunisiennes stockées, lignes à transaction"),
        Map.of("label", "Coupon couru", "value", "Jours exacts / 365, du dernier coupon (ou de la jouissance) au "
            + "règlement à J+2", "status", "IMPOSED", "source", "Ministère des Finances, « Les Bons du Trésor "
            + "Assimilables » ; J+2 mesuré : capitaux ÷ quantité − cours = couru à J+2, au millime en médiane"),
        Map.of("label", "Fourchette", "value", "± 0,0475 % du capital restant dû autour du prix de la courbe",
            "status", "MEASURED", "source", "Médiane des écarts des 102 transactions au prix de la courbe"),
        Map.of("label", "Commission", "value", "0,05 % du montant, à l'achat et à la vente (minimum 0,5 DT)", "status",
            "IMPOSED", "source", "Bourse de Tunis, « Commission et tarification investisseurs » : plafond des "
            + "autres titres admis à la cote"),
        Map.of("label", "Retenue sur les coupons", "value", "20 % du coupon brut, retenue au paiement", "status",
            "IMPOSED", "source", "Code de l'IRPP et de l'IS, art. 52-I-c ; décret 2007-1870, art. 1 et 2"),
        Map.of("label", "Ordres", "value", "Au marché seulement, contre un spécialiste en valeurs du Trésor qui cote la "
            + "courbe, sans impact sur le prix", "status", "DESIGN",
            "source", "Choix du modèle : la ligne se traite hors carnet (0,6 % des séances avec transaction)"),
        Map.of("label", "Fiches", "value", "17 lignes à fiche officielle (jouissance, échéance, taux) ; 7 à jour de "
            + "coupon mesuré sur les transactions, négociables à partir de leur premier coupon en base", "status",
            "MEASURED", "source", "Avis de la Bourse de Tunis ; mesure du coupon couru"),
        Map.of("label", "Premier coupon", "value", "Pour une jouissance entre deux anniversaires : au prorata exact/365",
            "status", "DESIGN", "source", "Couru remis à zéro à la date du coupon : mesuré sur la transaction du "
            + "03/06/2026 (BTA 7,75 % mars 2035)"),
        Map.of("label", "Fin de boucle", "value", "La ligne ne vit que sur ses dates réelles : au bout de la première "
            + "boucle du rejeu, elle est rachetée à sa valeur de la dernière séance", "status", "DESIGN",
            "source", "Choix du modèle")));
    return m;
  }

  public Map<String, Object> listInstruments(TradingDtos.InstrumentQuery query) {
    String q = query.q() == null || query.q().isEmpty() ? null : query.q();
    // The desk lists what moves on the game clock; frozen BVMT series stay reachable by symbol (consultation).
    List<InstrumentRow> instruments = repo.searchInstruments(query.assetClass(), q, query.market()).stream()
        .filter(catalog::listed).filter(i -> query.fictional() || !i.fictional()).toList();
    Instant now = now();
    boolean anyReal = instruments.stream().anyMatch(i -> !i.fictional());
    Map<String, LatestQuote> warehouseQuotes = prefetchWarehouseQuotes(instruments);
    Map<String, Object> m = new LinkedHashMap<>();
    boolean anyReplayed = instruments.stream().anyMatch(i -> feed.replayed(i.providerSymbol()));
    m.put("provenance", (anyReplayed ? feed.replay().provenance()
        : anyReal ? HISTORICAL_PROVENANCE : provider.provenance()).toJson());
    m.put("asOf", Db.iso(now));
    m.put("count", instruments.size());
    m.put("marketFilter", query.market());
    m.put("warehouseQuotes", warehouseQuotes.size());
    // Real instruments: batch last-session closes from warehouse. Fictional: simulator quotes.
    m.put("instruments", instruments.stream().map(i -> {
      if (feed.replayed(i.providerSymbol())) return withQuote(i, now, true);
      if (!i.fictional()) {
        LatestQuote lq = warehouseQuoteFor(i, warehouseQuotes);
        if (lq != null) return withWarehouseListQuote(i, lq);
      }
      return withQuote(i, now, i.fictional());
    }).toList());
    // the operator's notice: which replayed markets are closed, since when and why
    m.put("closedMarkets", sessions == null ? List.of()
        : sessions.status(now).stream().filter(x -> Boolean.FALSE.equals(x.get("open"))).toList());
    return m;
  }

  private Map<String, LatestQuote> prefetchWarehouseQuotes(List<InstrumentRow> instruments) {
    if (!warehouse.tablesPresent()) return Map.of();
    List<String> keys = new ArrayList<>();
    for (InstrumentRow i : instruments) {
      if (i.fictional() || feed.replayed(i.providerSymbol())) continue;
      if (i.providerSymbol() != null && !i.providerSymbol().isBlank()) keys.add(i.providerSymbol());
      if (i.symbol() != null && !i.symbol().isBlank()) keys.add(i.symbol());
    }
    return warehouse.latestQuotesBySourceSymbols(keys);
  }

  private static LatestQuote warehouseQuoteFor(InstrumentRow i, Map<String, LatestQuote> bySource) {
    if (bySource.isEmpty()) return null;
    LatestQuote byProvider = i.providerSymbol() == null ? null : bySource.get(i.providerSymbol());
    if (byProvider != null) return byProvider;
    return i.symbol() == null ? null : bySource.get(i.symbol());
  }

  private Map<String, Object> withWarehouseListQuote(InstrumentRow instrument, LatestQuote lq) {
    Bar b = lq.latest();
    Instant asOf = b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC);
    MarketQuote quote = feed.replay().quoteAround(instrument.providerSymbol(), asOf, b.close(), b.sessionDate())
        .withSymbol(instrument.symbol());
    Double previousClose = lq.previousCloseMillimes() == null ? null : lq.previousCloseMillimes().doubleValue();
    Map<String, Object> m = instrumentView(instrument, HISTORICAL_PROVENANCE);
    Map<String, Object> q = quoteView(quote, now());
    enrichQuoteMeta(q, true, asOf);
    m.put("quote", q);
    m.put("previousClose", previousClose == null ? null : dt(previousClose));
    // Null unreliable day moves (sparse/illiquid bars) so tape/KPIs never show absurd %.
    m.put("changePct", reliableChangePct(quote.mid(), previousClose));
    m.put("dataKind", "HISTORICAL");
    m.put("freshness", "LAST_AVAILABLE_SESSION_CLOSE");
    m.put("tradable", isTradable(instrument));
    m.put("market", marketOf(instrument));
    m.put("observationAsOf", Db.iso(asOf));
    m.put("priceLabel", "Clôture historique (dernière séance disponible)");
    Map<String, Object> meta = parseMetadata(instrument.metadataJson());
    if (meta.get("minDate") != null || meta.get("maxDate") != null || meta.get("bars") != null) {
      Map<String, Object> coverage = new LinkedHashMap<>();
      coverage.put("from", meta.get("minDate"));
      coverage.put("to", meta.get("maxDate"));
      coverage.put("bars", meta.get("bars"));
      coverage.put("sourceId", instrument.providerId());
      coverage.put("sourceSymbol", instrument.providerSymbol());
      m.put("coverage", coverage);
    }
    return m;
  }

  public Map<String, Object> getInstrument(String symbol) {
    return withQuote(findInstrument(symbol), now(), true);
  }

  public Map<String, Object> history(String symbol, TradingDtos.HistoryQuery query) {
    InstrumentRow instrument = findInstrument(symbol);
    String range = query.range() == null ? "1M" : query.range();
    Instant now = now();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", instrument.symbol());
    m.put("range", range);
    boolean live = feed.supports(instrument.providerSymbol());
    m.put("resolution", live
        ? ("1D".equals(range) ? "5m" : "5D".equals(range) ? "30m" : "1d")
        : "1d");
    m.put("currency", instrument.quoteCurrency());
    m.put("provenance", provenanceOf(instrument).toJson());
    m.put("dataKind", dataKindOf(instrument));
    m.put("freshness", freshnessOf(instrument));
    m.put("tradable", isTradable(instrument));
    m.put("market", marketOf(instrument));
    // Warehouse bars keep OHLC; fictional/sim mid series stays mid-only (clients synthesize candles).
    List<Bar> bars = warehouseBars(instrument, range, now);
    if (!bars.isEmpty()) {
      m.put("points", bars.stream().map(MarketService::barToHistoryPoint).toList());
    } else {
      List<PricePoint> points = points(instrument, range, now);
      m.put("points", points.stream().map(MarketService::midOnlyPoint).toList());
    }
    return m;
  }

  /**
   * Every stored real session of an instrument, oldest first, for an accelerated client-side replay. Fictional
   * instruments have no recorded sessions and are refused rather than replaying simulator output as history.
   */
  public Map<String, Object> replay(String symbol, LocalDate from, LocalDate to) {
    return replay(symbol, from, to, HistoricalReplay.DEFAULT_SPEED);
  }

  public Map<String, Object> replay(String symbol, LocalDate from, LocalDate to, int speed) {
    InstrumentRow instrument = findInstrument(symbol);
    if (instrument.fictional() || !warehouse.tablesPresent()) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "REPLAY_UNAVAILABLE",
          "Le rejeu historique n'existe que pour les instruments réels (cotations enregistrées).");
    }
    if (feed.bond(instrument.providerSymbol())) {
      // A BTA replays the sessions where it is quoted on the official curve: its dirty price per bond, the price
      // the desk trades (the stored close is the last traded clean price, carried forward between rare trades).
      List<Bar> bars = feed.bonds().sessions(instrument.providerSymbol(), from, to).stream().map(d -> {
        long dirty = Math.round(d.valuation().dirty() * 1000);
        return new Bar(d.session(), dirty, dirty, dirty, dirty, null, "CURVE", "TN_YIELD_CURVE");
      }).toList();
      if (bars.isEmpty()) {
        throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "REPLAY_UNAVAILABLE",
            "Aucune séance cotée sur la courbe pour cette ligne dans cet intervalle.");
      }
      return HistoricalReplay.payload(instrument.symbol(), instrument.quoteCurrency(), bars,
          feed.bonds().provenance(), speed);
    }
    Optional<String> src = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
    Optional<Bar> latest = src.flatMap(warehouse::latestBar);
    if (latest.isEmpty()) {
      throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "REPLAY_UNAVAILABLE",
          "Aucune cotation réelle enregistrée pour cet instrument.");
    }
    LocalDate end = to != null ? to : latest.get().sessionDate();
    LocalDate start = from != null ? from : LocalDate.of(1990, 1, 1);
    if (start.isAfter(end)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "from doit précéder to.");
    }
    // sessions before a split or a free share are put in the prices the replay quotes today
    String provider = instrument.providerSymbol();
    List<Bar> bars = warehouse.barsBetween(src.get(), start, end).stream().map(b -> {
      double f = feed.adjustment(provider, b.sessionDate());
      if (f == 1) return b;
      return new Bar(b.sessionDate(), Math.round(b.open() * f), Math.round(b.high() * f), Math.round(b.low() * f),
          Math.round(b.close() * f), b.volume() == null ? null : Math.round(b.volume() / f), b.quality(), b.sourceId());
    }).toList();
    return HistoricalReplay.payload(instrument.symbol(), instrument.quoteCurrency(), bars, HISTORICAL_PROVENANCE,
        speed);
  }

  /** Mid-only history point (fictional intraday / daily closes without OHLC). */
  private static Map<String, Object> midOnlyPoint(PricePoint p) {
    Map<String, Object> point = new LinkedHashMap<>();
    point.put("at", Db.iso(p.at()));
    point.put("mid", dt(p.mid()));
    return point;
  }

  /** Warehouse bar → history point with OHLC (+ volume when present). mid = close for old clients. */
  private static Map<String, Object> barToHistoryPoint(Bar b) {
    Instant at = b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC);
    Map<String, Object> point = new LinkedHashMap<>();
    point.put("at", Db.iso(at));
    point.put("mid", dt(b.close()));
    point.put("open", dt(b.open()));
    point.put("high", dt(b.high()));
    point.put("low", dt(b.low()));
    point.put("close", dt(b.close()));
    if (b.volume() != null) point.put("volume", b.volume());
    return point;
  }

  /**
   * Technical overlays on the same mid series as history. Indicator values are null during warm-up. Daily ranges
   * use daily closes; 1D/5D use the intraday mid samples from {@link #history}.
   */
  public Map<String, Object> indicators(String symbol, String range, List<String> kinds) {
    InstrumentRow instrument = findInstrument(symbol);
    Instant now = now();
    List<PricePoint> points = points(instrument, range, now);
    double[] closes = points.stream().mapToDouble(p -> Money.fromAmount(p.mid())).toArray();
    Map<String, Object> series = new LinkedHashMap<>();
    for (String kind : kinds) {
      switch (kind) {
        case "SMA" -> series.put("SMA", nullableSeries(TechnicalIndicators.sma(closes, 20)));
        case "EMA" -> series.put("EMA", nullableSeries(TechnicalIndicators.ema(closes, 20)));
        case "RSI" -> series.put("RSI", nullableSeries(TechnicalIndicators.rsi(closes, 14)));
        case "MACD" -> {
          MacdPoint[] macd = TechnicalIndicators.macd(closes);
          List<Map<String, Object>> rows = new ArrayList<>(macd.length);
          for (MacdPoint p : macd) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("macd", p.macd());
            row.put("signal", p.signal());
            row.put("histogram", p.histogram());
            rows.add(row);
          }
          series.put("MACD", rows);
        }
        case "BB" -> {
          BollingerPoint[] bb = TechnicalIndicators.bollinger(closes);
          List<Map<String, Object>> rows = new ArrayList<>(bb.length);
          for (BollingerPoint p : bb) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("mid", p.mid());
            row.put("upper", p.upper());
            row.put("lower", p.lower());
            rows.add(row);
          }
          series.put("BB", rows);
        }
        default -> throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
            Messages.format("backtest.unknown_indicator", kind));
      }
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbol", instrument.symbol());
    m.put("range", range);
    m.put("resolution", "1D".equals(range) ? "5m" : "5D".equals(range) ? "30m" : "1d");
    m.put("currency", instrument.quoteCurrency());
    m.put("provenance", provenanceOf(instrument).toJson());
    m.put("points", points.stream().map(p -> {
      Map<String, Object> point = new LinkedHashMap<>();
      point.put("at", Db.iso(p.at()));
      point.put("mid", dt(p.mid()));
      return point;
    }).toList());
    m.put("indicators", series);
    m.put("defaults", Map.of(
        "SMA", "period=20",
        "EMA", "period=20",
        "RSI", "period=14 Wilder",
        "MACD", "12/26/9",
        "BB", "period=20 k=2 sample stdev"));
    return m;
  }

  private static List<Double> nullableSeries(Double[] values) {
    List<Double> out = new ArrayList<>(values.length);
    for (Double v : values) out.add(v);
    return out;
  }

  public Map<String, Object> watchlist(AuthUser user) {
    Instant now = now();
    List<Map<String, Object>> items = repo.watchlist(user.id()).stream().map(w -> {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("addedAt", Db.iso(w.createdAt()));
      item.put("instrument", withQuote(w.instrument(), now, true));
      return item;
    }).toList();
    return Map.of("items", items);
  }

  public Map<String, Object> addToWatchlist(AuthUser user, String symbol) {
    InstrumentRow instrument = findInstrument(symbol);
    repo.watch(user.id(), instrument.id(), Db.now());
    return watchlist(user);
  }

  public Map<String, Object> removeFromWatchlist(AuthUser user, String symbol) {
    InstrumentRow instrument = findInstrument(symbol);
    repo.unwatch(user.id(), instrument.id());
    return watchlist(user);
  }

  InstrumentRow findInstrument(String symbol) {
    return repo.instrumentBySymbol(symbol.toUpperCase(Locale.ROOT)).orElseThrow(() ->
        new ApiException(HttpStatus.NOT_FOUND, "INSTRUMENT_NOT_FOUND", Messages.get("portfolio.instrument_not_found")));
  }

  private Map<String, Object> withQuote(InstrumentRow instrument, Instant now, boolean loadLiveQuote) {
    Provenance prov = provenanceOf(instrument);
    boolean replayed = feed.replayed(instrument.providerSymbol());
    MarketQuote quote = null;
    Double previousClose = null;
    if (loadLiveQuote) {
      quote = quoteFor(instrument, now);
      if (replayed) {
        // Previous close = close of the last completed replayed session.
        List<PricePoint> closes = feed.dailyCloses(instrument.providerSymbol(), now.minus(DAY.multipliedBy(2)), now);
        previousClose = closes.isEmpty() ? null : closes.get(closes.size() - 1).mid();
      } else if (!instrument.fictional() && warehouse.tablesPresent()) {
        // Prefer warehouse previous session (works even when the last bar is older than 5 days).
        Optional<String> src = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
        if (src.isPresent()) {
          Map<String, LatestQuote> one = warehouse.latestQuotesBySourceSymbols(List.of(src.get()));
          LatestQuote lq = one.get(src.get());
          if (lq != null && lq.previousCloseMillimes() != null) {
            previousClose = lq.previousCloseMillimes().doubleValue();
          }
        }
        if (previousClose == null) {
          List<PricePoint> closes = historicalTail(instrument, 10);
          previousClose = closes.size() >= 2 ? closes.get(closes.size() - 2).mid()
              : closes.isEmpty() ? null : closes.get(closes.size() - 1).mid();
        }
      } else {
        List<PricePoint> closes = historicalPoints(instrument,
            now.minus(DAY.multipliedBy(5)).atZone(ZoneOffset.UTC).toLocalDate(),
            now.atZone(ZoneOffset.UTC).toLocalDate());
        if (closes.isEmpty() && quote != null && instrument.fictional() && provider.supports(instrument.providerSymbol())) {
          closes = provider.dailyCloses(instrument.providerSymbol(), now.minus(DAY.multipliedBy(2)), now);
        }
        previousClose = closes.size() >= 2 ? closes.get(closes.size() - 2).mid()
            : closes.isEmpty() ? null : closes.get(closes.size() - 1).mid();
      }
    } else if (instrument.fictional() && provider.supports(instrument.providerSymbol())) {
      quote = provider.quote(instrument.providerSymbol(), now);
    }
    Map<String, Object> m = instrumentView(instrument, prov);
    Map<String, Object> q = quote == null ? null : quoteView(quote, now);
    if (q != null && replayed) {
      enrichReplayMeta(q, feed.session(instrument.providerSymbol(), quote.asOf()), feed.place(instrument.providerSymbol()));
    }
    else if (q != null) enrichQuoteMeta(q, !instrument.fictional(), quote.asOf());
    m.put("quote", q);
    m.put("previousClose", previousClose == null ? null : dt(previousClose));
    m.put("changePct", quote == null ? null : reliableChangePct(quote.mid(), previousClose));
    m.put("dataKind", dataKindOf(instrument));
    m.put("freshness", freshnessOf(instrument));
    m.put("tradable", isTradable(instrument));
    m.put("catalog", catalog.role(instrument).name());
    m.put("market", marketOf(instrument));
    Map<String, Object> meta = parseMetadata(instrument.metadataJson());
    if (meta.get("minDate") != null || meta.get("maxDate") != null || meta.get("bars") != null) {
      Map<String, Object> coverage = new LinkedHashMap<>();
      coverage.put("from", meta.get("minDate"));
      coverage.put("to", meta.get("maxDate"));
      coverage.put("bars", meta.get("bars"));
      coverage.put("sourceId", instrument.providerId());
      coverage.put("sourceSymbol", instrument.providerSymbol());
      m.put("coverage", coverage);
    }
    if (quote != null && replayed) {
      m.put("priceLabel", q.get("priceLabel"));
      m.put("replayedSession", q.get("replayedSession"));
    } else if (quote != null && !instrument.fictional()) {
      m.put("observationAsOf", Db.iso(quote.asOf()));
      m.put("priceLabel", "Clôture historique (dernière séance disponible)");
    }
    return m;
  }

  private List<PricePoint> points(InstrumentRow instrument, String range, Instant now) {
    List<Bar> bars = warehouseBars(instrument, range, now);
    if (!bars.isEmpty()) {
      List<PricePoint> out = new ArrayList<>(bars.size());
      for (Bar b : bars) {
        out.add(new PricePoint(b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC), b.close()));
      }
      return out;
    }
    String providerSymbol = instrument.providerSymbol();
    if (!feed.supports(providerSymbol)) return List.of();
    if ("1D".equals(range)) return feed.intraday(providerSymbol, now.minus(DAY), now, 1);
    if ("5D".equals(range)) {
      return withCurrent(providerSymbol, feed.intraday(providerSymbol, now.minus(DAY.multipliedBy(5)), now, 6), now);
    }
    Integer days = switch (range) {
      case "1M" -> 30;
      case "3M" -> 90;
      case "6M" -> 180;
      default -> null;
    };
    Instant from = days == null ? feed.dataStart() : now.minus(DAY.multipliedBy(days));
    return withCurrent(providerSymbol, feed.dailyCloses(providerSymbol, from, now), now);
  }

  /** Warehouse OHLC bars for a history range, or empty for prices on the game clock / warehouse unavailable. */
  private List<Bar> warehouseBars(InstrumentRow instrument, String range, Instant now) {
    if (instrument.fictional() || feed.replayed(instrument.providerSymbol()) || !warehouse.tablesPresent()) {
      return List.of();
    }
    int days = switch (range) {
      case "1D", "5D" -> 10;
      case "1M" -> 30;
      case "3M" -> 90;
      case "6M" -> 180;
      default -> 3650;
    };
    LocalDate to = now.atZone(ZoneOffset.UTC).toLocalDate();
    LocalDate from = to.minusDays(days);
    List<Bar> hist = historicalBars(instrument, from, to);
    // Sparse/stale warehouse series (last bar older than the window) → last available bars.
    // Never fall through to the fictional simulator (provider symbols like ISIN are unknown there).
    if (hist.isEmpty()) hist = historicalBarsTail(instrument, days);
    return hist;
  }

  /** Last {@code minDays} calendar days ending at the latest warehouse session for this instrument. */
  private List<Bar> historicalBarsTail(InstrumentRow instrument, int minDays) {
    Optional<String> src = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
    if (src.isEmpty()) return List.of();
    Optional<Bar> latest = warehouse.latestBar(src.get());
    if (latest.isEmpty()) return List.of();
    LocalDate to = latest.get().sessionDate();
    LocalDate from = to.minusDays(Math.max(minDays, 30));
    return historicalBars(instrument, from, to);
  }

  /** Last {@code minDays} calendar days as close-only points (analytics / previous-close helpers). */
  private List<PricePoint> historicalTail(InstrumentRow instrument, int minDays) {
    List<Bar> bars = historicalBarsTail(instrument, minDays);
    List<PricePoint> out = new ArrayList<>(bars.size());
    for (Bar b : bars) {
      out.add(new PricePoint(b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC), b.close()));
    }
    return out;
  }

  private List<PricePoint> withCurrent(String symbol, List<PricePoint> points, Instant now) {
    MarketQuote quote = feed.quote(symbol, now);
    if (quote == null || (!points.isEmpty() && !points.get(points.size() - 1).at().isBefore(quote.asOf()))) {
      return points;
    }
    List<PricePoint> out = new ArrayList<>(points);
    out.add(new PricePoint(quote.asOf(), quote.mid()));
    return out;
  }

  private MarketQuote quoteFor(InstrumentRow instrument, Instant now) {
    if (feed.supports(instrument.providerSymbol())) {
      MarketQuote q = feed.quote(instrument.providerSymbol(), now);
      return q == null ? null : q.withSymbol(instrument.symbol());
    }
    if (!instrument.fictional() && warehouse.tablesPresent()) {
      Optional<String> src = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
      if (src.isPresent()) {
        Optional<Bar> bar = warehouse.latestBar(src.get());
        if (bar.isPresent()) {
          Bar b = bar.get();
          Instant asOf = b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC);
          return feed.replay().quoteAround(src.get(), asOf, b.close(), b.sessionDate()).withSymbol(instrument.symbol());
        }
      }
    }
    return null;
  }

  private Provenance provenanceOf(InstrumentRow instrument) {
    if (feed.supports(instrument.providerSymbol())) return feed.provenance(instrument.providerSymbol());
    return instrument.fictional() ? provider.provenance() : HISTORICAL_PROVENANCE;
  }

  private String dataKindOf(InstrumentRow instrument) {
    if (feed.replayed(instrument.providerSymbol())) return "REPLAY";
    return instrument.fictional() ? "FICTIONAL" : "HISTORICAL";
  }

  private String freshnessOf(InstrumentRow instrument) {
    if (feed.replayed(instrument.providerSymbol())) return "REPLAY_CONTINUOUS_5M";
    return instrument.fictional() ? "SIMULATED_CONTINUOUS_5M" : "LAST_AVAILABLE_SESSION_CLOSE";
  }

  private List<Bar> historicalBars(InstrumentRow instrument, LocalDate from, LocalDate to) {
    if (instrument.fictional() || !warehouse.tablesPresent()) return List.of();
    Optional<String> src = warehouse.resolveSourceSymbol(instrument.providerSymbol(), instrument.symbol());
    if (src.isEmpty()) return List.of();
    return warehouse.barsBetween(src.get(), from, to);
  }

  private List<PricePoint> historicalPoints(InstrumentRow instrument, LocalDate from, LocalDate to) {
    List<Bar> bars = historicalBars(instrument, from, to);
    List<PricePoint> out = new ArrayList<>(bars.size());
    for (Bar b : bars) {
      out.add(new PricePoint(b.sessionDate().atTime(15, 0).toInstant(ZoneOffset.UTC), b.close()));
    }
    return out;
  }

  public Map<String, Object> crisisEpisodes() {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("kind", "HISTORICAL_EPISODES");
    m.put("note",
        "Épisodes documentés pour simulations. Les séries renvoyées sont bornées à [startDate, endDate] "
            + "pour éviter toute fuite d'information future. Couverture tunisienne dès 2018 ; US selon les séries "
            + "chargées (archive 30 ans dès 1995).");
    List<Map<String, Object>> episodes = warehouse.tablesPresent() ? warehouse.crisisEpisodes() : List.of();
    if (warehouse.tablesPresent()) {
      for (Map<String, Object> ep : episodes) {
        LocalDate start = LocalDate.parse(String.valueOf(ep.get("startDate")));
        LocalDate end = LocalDate.parse(String.valueOf(ep.get("endDate")));
        List<Map<String, Object>> series = warehouse.crisisSeriesCoverage(start, end);
        ep.put("series", series);
        ep.put("bvmtCoverage", !end.isBefore(LocalDate.of(2018, 1, 1)));
        // US coverage comes from the data actually loaded (Yahoo, Stooq or the 30-year archive), not a fixed year.
        ep.put("usCoverage", series.stream().anyMatch(s -> US_SOURCES.contains(String.valueOf(s.get("sourceId")))));
      }
    }
    m.put("episodes", episodes);
    return m;
  }

  public boolean isTradable(InstrumentRow instrument) {
    if (!catalog.listed(instrument)) return false;
    if (instrument.fictional()) return true;
    Map<String, Object> meta = parseMetadata(instrument.metadataJson());
    Object tradable = meta.get("tradable");
    if (tradable instanceof Boolean b) return b;
    if ("Indice".equalsIgnoreCase(instrument.sector())) return false;
    return true;
  }

  private static String marketOf(InstrumentRow instrument) {
    Map<String, Object> meta = parseMetadata(instrument.metadataJson());
    Object market = meta.get("market");
    if (market != null) return String.valueOf(market);
    if ("TND".equalsIgnoreCase(instrument.quoteCurrency()) || "CMF_BVMT_HIST".equals(instrument.providerId())) {
      return "TN";
    }
    if ("USD".equalsIgnoreCase(instrument.quoteCurrency()) || "YAHOO".equals(instrument.providerId())) {
      return "US";
    }
    return "UNKNOWN";
  }

  /**
   * Day change for UI (percentage points). Returns null when the previous close is too thin
   * or the implied move is implausible for a single session — keeps tape/KPIs honest.
   */
  static Double reliableChangePct(double midMillimes, Double previousCloseMillimes) {
    if (previousCloseMillimes == null || previousCloseMillimes == 0) return null;
    if (Math.abs(previousCloseMillimes) < 50) return null; // < 0.05 unit
    double pct = (midMillimes / previousCloseMillimes - 1.0) * 100.0;
    if (!Double.isFinite(pct) || Math.abs(pct) > 40.0) return null;
    return NumericRules.round(pct * 100.0) / 100.0;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> parseMetadata(String json) {
    if (json == null || json.isBlank()) return Map.of();
    try {
      return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Map.class);
    } catch (Exception e) {
      return Map.of();
    }
  }
}
