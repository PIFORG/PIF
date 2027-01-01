package com.pif.api.market;

import com.pif.api.trading.TradingRepository;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.web.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Fundamental analysis of an instrument. A replayed BVMT share shows its published accounts
 * ({@link BvmtFundamentals}) as known on the replayed session: the last fiscal year published by then, and ratios
 * on the price of that session. The fictional teaching instruments keep their synthetic statements.
 */
@Service
public class FundamentalsService {

  /** Quotes are in millimes; accounts and ratios in dinars. */
  private static final double MILLIMES_PER_DINAR = 1000;

  private final SimulatedMarketProvider provider;
  private final PriceFeed feed;
  private final TradingRepository instruments;
  private final Clock clock;

  public FundamentalsService(SimulatedMarketProvider provider, PriceFeed feed, TradingRepository instruments,
      Clock clock) {
    this.provider = provider;
    this.feed = feed;
    this.instruments = instruments;
    this.clock = clock;
  }

  public Map<String, Object> forSymbol(String symbol) {
    String sym = symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
    InstrumentRow instrument = instruments.instrumentBySymbol(sym).orElse(null);
    if (instrument != null && !instrument.fictional()) return reported(instrument);
    FundamentalsCatalog.Statement statement = FundamentalsCatalog.of(sym);
    if (statement == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Instrument introuvable pour l'analyse fondamentale.");
    }
    Double price = null;
    try {
      MarketQuote q = provider.quote(sym, clock.instant());
      if (q != null) price = q.mid() / MILLIMES_PER_DINAR;
    } catch (RuntimeException ignored) {
      // optional
    }
    return FundamentalsCatalog.view(statement, price);
  }

  /**
   * The published accounts of a replayed share on the replayed session. Ratios use the market capitalisation
   * C = P × N, with P the real price of the session (the quote of loop L divided by e^{L·D}, see
   * {@link BvmtReplay#loopReturn}) and N today's number of shares: replayed prices are on today's share basis, so
   * P × N is the capitalisation of that day. PER = C / net income, P/B = C / equity, dividend yield = dividend per
   * share × (shares of the year / shares today) / P.
   */
  private Map<String, Object> reported(InstrumentRow instrument) {
    String isin = instrument.providerSymbol();
    BvmtFundamentals.Company company = BvmtFundamentals.get().company(isin).orElse(null);
    BvmtReplay replay = feed.replay();
    Instant now = clock.instant();
    BvmtReplay.Session session = feed.replayed(isin) ? replay.session(now).orElse(null) : null;
    if (company == null || session == null) {
      throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
          "Pas de comptes publiés dans nos sources pour " + instrument.name() + ".");
    }
    LocalDate day = session.date();
    List<BvmtFundamentals.Year> published = BvmtFundamentals.publishedBy(company, day);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("symbol", instrument.symbol());
    body.put("company", instrument.name());
    body.put("currency", "TND");
    body.put("sessionDate", day.toString());
    List<Map<String, Object>> history = new ArrayList<>();
    for (BvmtFundamentals.Year y : published) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("fiscalYear", y.fiscalYear());
      row.put("revenue", y.revenue());
      row.put("earnings", y.netIncome());
      history.add(row);
    }
    body.put("history", history);
    body.put("limitations", List.of(
        "Exercice N affiché à partir du 1er juillet N+1 (assemblée dans les six mois, art. 275 CSC) : pas d'anticipation.",
        "Capitaux propres repris de la fiche boursière seulement quand son résultat net concorde à 1 % avec la série.",
        "Le chiffre d'affaires est celui publié (pour une banque ou une assurance, ses produits d'activité)."));
    if (published.isEmpty()) {
      int first = company.years().getFirst().fiscalYear();
      body.put("fiscalYear", null);
      body.put("statements", Map.of());
      body.put("ratios", Map.of());
      body.put("priceUsed", null);
      body.put("provenance", Map.of("kind", "REPORTED", "description",
          "Séance du " + fr(day) + " : aucun exercice de nos sources n'était encore publié (le premier, " + first
              + ", l'est le " + fr(BvmtFundamentals.publishedFrom(first)) + ")."));
      return body;
    }
    BvmtFundamentals.Year y = published.getLast();
    long shares = company.sharesOutstanding();
    MarketQuote q = replay.quote(isin, now);
    Double price = q == null ? null
        : q.mid() / MILLIMES_PER_DINAR / Math.exp(session.loop() * replay.loopReturn(isin));
    Double cap = price == null || shares <= 0 ? null : price * shares;
    Double basis = y.shareBasis(shares);

    Map<String, Object> statements = new LinkedHashMap<>();
    statements.put("revenue", y.revenue());
    statements.put("operatingIncome", y.operatingIncome());
    statements.put("earnings", y.netIncome());
    statements.put("equity", y.equity());
    statements.put("dividendPerShare", y.dividendPerShare());
    statements.put("sharesOutstandingMillions", shares > 0 ? round(shares / 1e6, 4) : null);
    statements.put("marketCap", cap == null ? null : round(cap, 0));
    body.put("fiscalYear", y.fiscalYear());
    body.put("statements", statements);

    Map<String, Object> ratios = new LinkedHashMap<>();
    ratios.put("priceToEarnings", cap != null && positive(y.netIncome()) ? round(cap / y.netIncome(), 4) : null);
    ratios.put("returnOnEquity", y.netIncome() != null && positive(y.equity()) ? round(y.netIncome() / y.equity(), 4) : null);
    ratios.put("netProfitMargin", y.netIncome() != null && positive(y.revenue()) ? round(y.netIncome() / y.revenue(), 4) : null);
    ratios.put("priceToBook", cap != null && positive(y.equity()) ? round(cap / y.equity(), 4) : null);
    ratios.put("dividendYield", price != null && basis != null && y.dividendPerShare() != null
        ? round(y.dividendPerShare() * basis / price, 4) : null);
    ratios.put("debtToEquity", null);
    body.put("ratios", ratios);
    body.put("priceUsed", price == null ? null : round(price, 3));
    body.put("provenance", Map.of("kind", "REPORTED", "description",
        "Comptes publiés de l'exercice " + y.fiscalYear() + " (les derniers "
            + "connus à la séance rejouée du " + fr(day) + "). Ratios au cours de cette séance."));
    return body;
  }

  private static boolean positive(Double v) {
    return v != null && v > 0;
  }

  private static double round(double v, int decimals) {
    double f = Math.pow(10, decimals);
    return Math.round(v * f) / f;
  }

  private static String fr(LocalDate d) {
    return String.format(Locale.ROOT, "%02d/%02d/%d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
  }

  public Map<String, Object> compare(String symbolsCsv) {
    if (symbolsCsv == null || symbolsCsv.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Indiquez au moins deux symboles.");
    }
    List<String> symbols = Arrays.stream(symbolsCsv.split(","))
        .map(s -> s.trim().toUpperCase(Locale.ROOT))
        .filter(s -> !s.isEmpty())
        .distinct()
        .limit(5)
        .toList();
    if (symbols.size() < 2) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La comparaison exige au moins deux symboles.");
    }
    List<Map<String, Object>> rows = new ArrayList<>();
    for (String symbol : symbols) rows.add(forSymbol(symbol));
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("items", rows);
    body.put("note", "Comparaison sur les comptes publiés connus à la séance rejouée (instruments fictifs : données synthétiques).");
    return body;
  }
}
