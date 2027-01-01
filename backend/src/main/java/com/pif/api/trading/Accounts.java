package com.pif.api.trading;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pif.api.finance.Money;
import com.pif.api.trading.TradingRepository.InstrumentRow;
import com.pif.api.trading.TradingRepository.PortfolioRow;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * What a portfolio's account allows, and what French taxation it bears. The currency fixes the market: a dinar account
 * trades the BVMT, a euro account trades Euronext Paris, a dollar account the American markets (a Tunisian resident
 * may not freely hold foreign shares: the player of a euro account plays an investor resident in France, the player of
 * a dollar account a non-resident of the United States at an American broker).
 *
 * <ul>
 *   <li><b>CTO</b> (compte-titres ordinaire): any share of its market. Realised gains and dividends bear the flat tax
 *       (PFU): 12.8 % income tax (CGI art. 200 A) + 18.6 % social contributions (LFSS 2026 art. 12) = 31.4 %.</li>
 *   <li><b>PEA</b> (plan d'épargne en actions, CMF art. L221-30 s.): euros only, shares of companies with their seat
 *       in the EU/EEA, contributions up to 150 000 €. A withdrawal before 5 years closes the plan and the gain bears
 *       31.4 %; after 5 years only the 18.6 % social contributions. The 5 years are counted in replayed sessions (one
 *       per game day): 5 × the sessions of a full replayed year (2025: 255).</li>
 *   <li><b>Taxe sur les transactions financières</b> (CGI art. 235 ter ZD): on the purchase of a share of a company
 *       with its seat in France and a market value above 1 Md€ on 1 December of the year before (BOFiP list
 *       BOI-ANNX-000467), 0.3 % until 31/03/2025, 0.4 % from 01/04/2025 (LF 2025 art. 98), at the date of the
 *       replayed session.</li>
 *   <li><b>SEC fee</b> (Securities Exchange Act, Section 31): on the sale of an American share, the rate per million
 *       dollars in force at the date of the replayed session, from the SEC's fee rate advisories (below). A
 *       non-resident pays no American tax on his gains (Internal Revenue Code § 871(a)(2)); his country's tax is not
 *       modelled.</li>
 * </ul>
 */
public final class Accounts {

  private Accounts() {}

  public static final List<String> CURRENCIES = List.of("TND", "EUR", "USD");
  public static final List<String> TYPES = List.of("CTO", "PEA");

  /** PEA contributions ceiling (CMF art. L221-30). */
  public static final double PEA_CONTRIBUTION_CAP = Money.toAmount(150_000);
  public static final int PEA_YEARS = 5;
  /** Income tax of the flat tax (PFU), CGI art. 200 A. */
  public static final double INCOME_TAX = 0.128;
  /** Social contributions on capital income since 1 January 2026 (LFSS 2026 art. 12: CSG 10.6 %). */
  public static final double SOCIAL_CONTRIBUTIONS = 0.186;
  /** The French transaction tax rose from 0.3 % to 0.4 % on 1 April 2025 (LF 2025 art. 98). */
  public static final LocalDate TTF_RATE_CHANGE = LocalDate.of(2025, 4, 1);
  public static final double TTF_BPS_BEFORE = 30;
  public static final double TTF_BPS = 40;

  /**
   * The SEC's Section 31 fee rate, dollars per million of sales, and the first day it applied: fee rate advisories of
   * 29/09/2017 (23.10 $), 17/04/2018, 12/03/2019, 09/01/2020, 15/01/2021, 08/04/2022, 23/01/2023, 17/04/2024,
   * 08/04/2025 and 27/02/2026 (read on sec.gov on 23/12/2026).
   */
  public static final java.util.NavigableMap<LocalDate, Double> SEC_FEE_PER_MILLION = java.util.Collections
      .unmodifiableNavigableMap(new java.util.TreeMap<>(java.util.Map.of(
      LocalDate.of(2017, 10, 1), 23.10, LocalDate.of(2018, 5, 22), 13.00, LocalDate.of(2019, 4, 16), 20.70,
      LocalDate.of(2020, 2, 18), 22.10, LocalDate.of(2021, 2, 25), 5.10, LocalDate.of(2022, 5, 14), 22.90,
      LocalDate.of(2023, 2, 27), 8.00, LocalDate.of(2024, 5, 22), 27.80, LocalDate.of(2025, 5, 14), 0.00,
      LocalDate.of(2026, 4, 4), 20.60)));

  private static final long DAY_MS = BUCKET_MS * BUCKETS_PER_DAY;
  private static final ObjectMapper JSON = new ObjectMapper();

  /** The market a currency trades: TN for the dinar, FR for the euro, US for the dollar. */
  public static String marketOf(String currency) {
    if ("EUR".equalsIgnoreCase(currency)) return "FR";
    return "USD".equalsIgnoreCase(currency) ? "US" : "TN";
  }

  /** The market of an instrument: FR for Euronext Paris, US for New York, TN otherwise (BVMT, teaching instruments). */
  public static String marketOf(InstrumentRow instrument) {
    if (instrument.fictional()) return "TN";
    if ("EUR".equalsIgnoreCase(instrument.quoteCurrency())) return "FR";
    if ("USD".equalsIgnoreCase(instrument.quoteCurrency())) return "US";
    String market = meta(instrument).path("market").asText();
    return "FR".equals(market) || "US".equals(market) ? market : "TN";
  }

  /** The country of a replayed market, as players read it after "le marché" in a notice. */
  public static String marketLabel(String market) {
    return switch (market) {
      case "FR" -> "français";
      case "US" -> "américain";
      default -> "tunisien";
    };
  }

  private static String marketName(String market) {
    return switch (market) {
      case "FR" -> "le marché français";
      case "US" -> "le marché américain";
      default -> "le marché tunisien";
    };
  }

  private static String currencyName(String currency) {
    return switch (currency == null ? "" : currency.toUpperCase()) {
      case "EUR" -> "en euros";
      case "USD" -> "en dollars";
      default -> "en dinars";
    };
  }

  private static String accountName(String market) {
    return switch (market) {
      case "FR" -> "un compte en euros (PEA ou compte-titres)";
      case "US" -> "un compte en dollars";
      default -> "un portefeuille en dinars";
    };
  }

  /** Why this portfolio may not trade this instrument, or null when it may. */
  public static String refusal(PortfolioRow portfolio, InstrumentRow instrument) {
    String account = marketOf(portfolio.baseCurrency());
    String market = marketOf(instrument);
    if (!account.equals(market)) {
      return "Ce portefeuille est " + currencyName(portfolio.baseCurrency()) + " : il négocie " + marketName(account) + ". "
          + instrument.symbol() + " se négocie sur " + marketName(market) + ", depuis " + accountName(market) + ".";
    }
    if ("PEA".equals(portfolio.accountType()) && !meta(instrument).path("pea").asBoolean(false)) {
      return instrument.symbol() + " n'est pas éligible au PEA (siège hors de l'Union européenne ou de l'EEE).";
    }
    return null;
  }

  /** The transaction tax on a purchase of {@code instrument} at a session of {@code date}, in basis points. */
  public static double buyTaxBps(InstrumentRow instrument, LocalDate date) {
    if (!meta(instrument).path("ttf").asBoolean(false)) return 0;
    return date != null && date.isBefore(TTF_RATE_CHANGE) ? TTF_BPS_BEFORE : TTF_BPS;
  }

  /** The SEC fee on a sale of an American share at a session of {@code date}, in basis points (1 bp = 100 $/M). */
  public static double sellTaxBps(InstrumentRow instrument, LocalDate date) {
    if (!"US".equals(marketOf(instrument)) || date == null) return 0;
    var rate = SEC_FEE_PER_MILLION.floorEntry(date);
    return rate == null ? 0 : rate.getValue() / 100;
  }

  /** Replayed sessions since the account was opened (one per game day). */
  public static long sessionsHeld(Instant openedAt, Instant now) {
    return Math.max(0, Math.floorDiv(now.toEpochMilli() - openedAt.toEpochMilli(), DAY_MS));
  }

  /** The French tax of the account as it stands. Null for a dinar account (Tunisian taxation is not modelled here). */
  public record TaxEstimate(String account, double rate, double base, double tax, Long sessionsHeld,
      Long sessionsForExemption) {}

  /**
   * PEA: the tax if the plan were closed today, on the gain (equity − contributions), 31.4 % before 5 years, 18.6 %
   * after. CTO in euros: the flat tax on the realised gains (31.4 %).
   */
  public static TaxEstimate tax(PortfolioRow portfolio, double equity, double realizedPnl, Instant now,
      int sessionsPerYear) {
    if (!"EUR".equalsIgnoreCase(portfolio.baseCurrency())) return null;
    double flat = INCOME_TAX + SOCIAL_CONTRIBUTIONS;
    if ("PEA".equals(portfolio.accountType())) {
      long held = sessionsHeld(portfolio.createdAt(), now);
      long exemption = (long) PEA_YEARS * sessionsPerYear;
      double rate = held < exemption ? flat : SOCIAL_CONTRIBUTIONS;
      double gain = Math.max(0, equity - portfolio.netContributions());
      return new TaxEstimate("PEA", rate, gain, Math.round(gain * rate), held, exemption);
    }
    double realised = Math.max(0, realizedPnl);
    return new TaxEstimate("CTO", flat, realised, Math.round(realised * flat), null, null);
  }

  /** A PEA withdrawal before 5 years closes the plan: the game refuses it rather than close the portfolio. */
  public static String withdrawalRefusal(PortfolioRow portfolio, Instant now, int sessionsPerYear) {
    if (!"PEA".equals(portfolio.accountType())) return null;
    long held = sessionsHeld(portfolio.createdAt(), now);
    long exemption = (long) PEA_YEARS * sessionsPerYear;
    if (held >= exemption) return null;
    return "Un retrait d'un PEA avant 5 ans entraîne sa clôture (art. L221-32 CMF) : ce plan a " + held
        + " séances, il en faut " + exemption + " (5 ans de séances rejouées).";
  }

  private static JsonNode meta(InstrumentRow instrument) {
    try {
      String json = instrument.metadataJson();
      return JSON.readTree(json == null ? "{}" : json);
    } catch (Exception e) {
      return JSON.createObjectNode();
    }
  }
}
