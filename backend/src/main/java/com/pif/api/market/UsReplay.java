package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The American markets: the real sessions of the 30 shares of the Dow Jones, of SPY and of six commodity funds (gold
 * GLD, silver SLV, oil USO, natural gas UNG, copper CPER, farm basket DBA; all in LULD Tier 1) (Alpaca, consolidated tape,
 * source ALPACA_SIP_EOD, 02/01/2018 → 22/12/2026) replayed in a loop on the game clock, one session per game day, with
 * the American rules ({@link MarketProfile#UNITED_STATES}). Same engine as Paris ({@link EodReplay}); what differs:
 *
 * <p><b>Calendar and index.</b> SPY's sessions, the calendar of the New York exchanges. SPY follows the S&amp;P 500, the
 * index of the market-wide circuit breakers; its replayed path stands for the index.
 *
 * <p><b>Limit Up-Limit Down.</b> The reference price is the mean of the previous five minutes: one game period, so the
 * previous period's price. The band is ± 5 %, doubled in the last 25 minutes (the 5 periods of 5 minutes before the
 * closing auction). A path crossing it makes that period the 5-minute pause (one period) closed by a reopening auction,
 * whose price becomes the reference.
 *
 * <p><b>Market-wide circuit breakers</b> (investor.gov; NYSE Rule 7.12): SPY 7 % or 13 % under the previous session's
 * close halts every share for 15 minutes (3 periods), only once per level and only before 15:25, i.e. more than 35
 * minutes (7 periods) before the close; 20 % halts them for the rest of the session. Trading resumes by a reopening
 * auction. The replayed path is a Brownian bridge between the real open and close: it may wander under the session's
 * real low. A level fires only if the real session reached it too (SPY's real low at least that far under the previous
 * real close): the replay then halts on the days the market halted (9, 12, 16 and 18 March 2020) and on no other.
 *
 * <p><b>Prices.</b> Stored and replayed in thousandths of a dollar. Splits confirmed by the traded prices scale the
 * sessions before them (market-data/us/ingest-alpaca.mjs).
 *
 * <p><b>Erroneous prints.</b> The consolidated high or low of a few sessions is a print the market never traded at
 * (Merck at 15.32 $ on 11/06/2021 for a close at 76.27 $). A session's Parkinson σ is set aside when it exceeds 10
 * times the larger of the market's σ that day (SPY) and the share's median σ: measured on the 69 936 sessions, the two
 * erroneous ones stand at 94 and 16 times, the highest real ones at 9.5 (the NYSE opening incident of 24/01/2023); its
 * σ is then the share's median.
 */
@Component
public class UsReplay extends EodReplay {

  public static final String SOURCE = "ALPACA_SIP_EOD";
  public static final String MARKET = "SPY";
  /** LULD band, Tier 1 above 3 $. */
  static final double LULD = 0.05;
  /** The last 25 minutes, in 5-minute periods before the closing auction. */
  static final int LULD_DOUBLED_PERIODS = 5;
  /** Market-wide circuit breaker levels, on the previous close of the S&P 500 (SPY). */
  static final double[] MWCB = {0.07, 0.13, 0.20};
  /** A level 1 or 2 halt lasts 15 minutes: 3 periods. */
  static final int MWCB_HALT_PERIODS = 3;
  /** Levels 1 and 2 halt only before 15:25: more than 35 minutes, 7 periods, before the close. */
  static final int MWCB_LAST_HALT_PERIOD = LAST - 7 - 1;
  /** A session's σ more than this many times the market's and the share's usual is an erroneous print. */
  static final double ERRONEOUS_SIGMA_RATIO = 10;

  public static final Provenance PROVENANCE = new Provenance("pif-us-replay-v1", "REPLAY", "USD",
      "Séances américaines réelles de 30 grandes valeurs, de SPY et de six fonds de matières premières (or, argent, pétrole, "
          + "gaz naturel, cuivre, panier agricole) (02/01/2018 au 22/12/2026, cours consolidés de toutes les "
          + "bourses américaines) rejouées en boucle, une séance par jour de jeu : ouverture et clôture aux vrais cours, "
          + "bandes LULD de ± 5 %, coupe-circuits de marché à −7 / −13 / −20 % du S&P 500, pas de 0,01 $.");

  /** Sessions whose σ was set aside as an erroneous print: symbol → dates. */
  private final Map<String, List<LocalDate>> erroneous = new ConcurrentHashMap<>();
  private final Map<Long, int[]> halts = new ConcurrentHashMap<>();

  @Autowired
  public UsReplay(MarketDataWarehouseRepository warehouse) {
    super(warehouse);
  }

  /** A fixed universe (tests). */
  public static UsReplay of(List<MarketDataWarehouseRepository.EodBar> bars,
      List<MarketDataWarehouseRepository.EodInstrument> instruments) {
    UsReplay r = new UsReplay(null);
    r.fix(bars, instruments);
    return r;
  }

  @Override
  protected String source() {
    return SOURCE;
  }

  @Override
  protected String calendarSymbol() {
    return MARKET;
  }

  @Override
  protected double storedPerUnit() {
    return 1;
  }

  @Override
  protected String seedPrefix() {
    return "pif-us-replay-v1";
  }

  @Override
  protected MarketProfile profileOf(JsonNode meta, boolean index) {
    return MarketProfile.UNITED_STATES;
  }

  @Override
  public Provenance provenance() {
    return PROVENANCE;
  }

  @Override
  public MarketProfile profile(String symbol) {
    return MarketProfile.UNITED_STATES;
  }

  /** The sessions whose consolidated high or low was set aside as an erroneous print. */
  public Map<String, List<LocalDate>> erroneousPrints() {
    universe();
    return Map.copyOf(erroneous);
  }

  @Override
  protected void review(List<LocalDate> calendar, Map<String, Series> series) {
    Series market = series.get(MARKET);
    if (market == null) return;
    for (var e : series.entrySet()) {
      if (e.getKey().equals(MARKET)) continue;
      double[] sigma = e.getValue().sigma();
      double median = median(sigma);
      List<LocalDate> set = new ArrayList<>();
      for (int t = 0; t < sigma.length; t++) {
        if (sigma[t] > ERRONEOUS_SIGMA_RATIO * Math.max(market.sigma()[t], median)) {
          sigma[t] = median;
          set.add(calendar.get(t));
        }
      }
      if (!set.isEmpty()) erroneous.put(e.getKey(), List.copyOf(set));
    }
  }

  private static double median(double[] values) {
    double[] v = Arrays.stream(values).filter(x -> x > 0).sorted().toArray();
    if (v.length == 0) return 0;
    return v.length % 2 == 1 ? v[v.length / 2] : (v[v.length / 2 - 1] + v[v.length / 2]) / 2;
  }

  /** LULD: ± 5 %, doubled in the last 25 minutes. */
  static double band(int j) {
    return j >= LAST - LULD_DOUBLED_PERIODS ? 2 * LULD : LULD;
  }

  @Override
  protected double staticBand(MarketProfile p, int j) {
    return band(j);
  }

  @Override
  protected double dynamicBand(MarketProfile p, int j) {
    return band(j);
  }

  @Override
  protected boolean crosses(MarketProfile p, int j, double price, double previous, double reference) {
    return Math.abs(price / reference - 1) > band(j);
  }

  /** The reference of period j is the mean of the previous five minutes: the previous period's price. */
  @Override
  protected double nextReference(int j, double reference, double price, double previous, boolean reopens) {
    return reopens ? price : previous;
  }

  @Override
  protected int haltedUntil(long day, int j) {
    int[] h = halts(day);
    return h[j];
  }

  /**
   * For each period of the game day, the period trading resumes at when the market is halted, else -1. The index's
   * fall is read on SPY's replayed path against the previous game day's close.
   */
  int[] halts(long day) {
    int[] cached = halts.get(day);
    if (cached != null) return cached;
    int[] h = new int[BUCKETS_PER_DAY];
    Arrays.fill(h, -1);
    double[] today = pathOf(MARKET, day);
    double[] yesterday = pathOf(MARKET, day - 1);
    Series spy = universe().bySymbol().get(MARKET);
    int length = calendar().size();
    int position = length == 0 ? 0 : (int) Math.floorMod(day, (long) length);
    if (today != null && yesterday != null && spy != null && position > 0) {
      double close = Math.exp(yesterday[LAST]);
      // the deepest level the real session reached
      double realFall = 1 - Math.exp(spy.low()[position] - spy.x()[position - 1]);
      int reachable = realFall >= MWCB[2] ? 3 : realFall >= MWCB[1] ? 2 : realFall >= MWCB[0] ? 1 : 0;
      int level = 0;
      for (int j = 0; j <= LAST && reachable > 0; j++) {
        if (h[j] >= 0) continue;
        double fall = 1 - Math.exp(today[j]) / close;
        if (reachable >= 3 && fall >= MWCB[2]) {
          // level 3: no more trading this session
          for (int k = j; k <= LAST; k++) h[k] = BUCKETS_PER_DAY;
          break;
        }
        int reached = Math.min(reachable, fall >= MWCB[1] ? 2 : fall >= MWCB[0] ? 1 : 0);
        if (reached > level) {
          level = reached;
          if (j <= MWCB_LAST_HALT_PERIOD) {
            int resumes = j + MWCB_HALT_PERIODS;
            for (int k = j; k < resumes; k++) h[k] = resumes;
          }
        }
      }
    }
    if (halts.size() > 10_000) halts.clear();
    halts.put(day, h);
    return h;
  }
}
