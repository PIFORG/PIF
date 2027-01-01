package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Tunisian market: the real BVMT sessions replayed in a loop on the game clock, one session per game day.
 *
 * <p><b>Calendar.</b> The sessions where the main market (group 11) quoted, from {@link #START} to the last stored
 * session: T sessions, the loop. Game day n ≥ 0 since {@link SimulatedMarketProvider#SIMULATION_EPOCH} replays session
 * t = n mod T of loop n div T, on the same 5-minute quote periods as the fictional market. The sessions from
 * {@link #HISTORY_START} to the loop's start (2018-2021, the COVID crash among them) are the history: game day
 * n &lt; 0 replays the history session that many sessions before the loop's first one, once, without loop. Only a
 * room replaying a dated episode of those years reaches them ({@link #sessionStart}); the desk, Arena and Forecast
 * play the loop. The shares of the history are listed by their old 6-digit BVMT code until early 2022: each is
 * joined to its ISIN (TN000 + code + check digit, {@link #isinOf}). No dividend of the history is stored: its
 * ex-dividend sessions show the real fall of the price, without a payment.
 *
 * <p><b>Session closes.</b> For each share, x_t = ln C_t on the calendar. A session without trades keeps the
 * previous close (BVMT reference price). A move beyond the session's static threshold between two consecutive traded
 * sessions (see the trading rules below, + 0.15 % rounding) cannot be a market move: it is a corporate action
 * (split, free shares) and its return is set to 0, as in the calibration. Closes are back-adjusted, like the
 * "adjusted close" of data vendors: the last stored session shows its real price, earlier sessions are scaled by
 * the corporate actions that followed them.
 *
 * <p><b>Chained loops.</b> With D = x_{T−1} − x_0 (the share's log-return over the period), loop L shows
 * <pre>x_t + L·D</pre>
 * The first session of a loop starts from the last close of the previous loop: no jump, and every return of every
 * loop is a real BVMT return (the series is the real one repeated). With one session per game day a loop lasts
 * T days (about 3.3 years).
 *
 * <p><b>Within a session.</b> A share quoted continuously goes from the reference price (first period, the opening
 * auction) to the session close (last period, the closing auction) along a Brownian bridge on the 288 periods:
 * <pre>Bⱼ = σ/√287 · (Sⱼ − (j/287)·S₂₈₇) + (j/287)·r,   σ = ln(H/L) / (2√ln 2)  (Parkinson, this session's range)</pre>
 * A share quoted by fixing only has the prices of its fixings: two fixings (opening and end of the continuous
 * session, art. 3.4 and annex) show the other extreme of the range from the first period and the close at the last
 * (a fixing share never trades at three prices, so {H, L} are its two fixing prices and C the second); one fixing
 * (groups 99 and 13) shows the close from the first period.
 *
 * <p><b>Trading rules (BVMT Règlement de parquet of 2 October 2023, art. 3.3-3.5, 8.4-8.5 and annex).</b>
 * <ul>
 *   <li>Mode: continuous or fixing, per share and calendar year (groups are reassigned each year, art. 8.2). The
 *       stored group is the current one, so the year's mode is read from the prices: a fixing share trades at two
 *       prices at most per session, so a year with a session where L &lt; C &lt; H was continuous. Checked on
 *       2022-2026: never in the fixing groups, in 34-55 % of the sessions of group 11.</li>
 *   <li>Static thresholds around the reference price, for the whole session: 6 % continuous (group 11), 4.5 %
 *       fixing (groups 12 and 99), 3 % off-list (group 13), on the tick grid; when a threshold rounds onto the
 *       reference price it is moved one tick away (annex note). Measured: 99.9 % of the sessions within 6.00 %,
 *       4.50 % and 3.00 %; before October 2023 too (301 sessions exactly at +6 %, none beyond).</li>
 *   <li>Dynamic thresholds, continuous shares only: ±2 % around the last price in continuous trading, ±4 % in the
 *       opening and closing auctions and at a reopening, always within the static thresholds.</li>
 *   <li>Reservation: an order that would cross a dynamic threshold executes up to it and the rest stays in the book
 *       (art. 8.5.1.1); the share is then reserved for 10 minutes (two periods) and reopens by auction within ±4 %.
 *       At a static threshold the rest waits for the next session.</li>
 *   <li>Auctions: every unit clears at one price, last·(1 ± κ√Q) on the tick grid (no bid-ask spread).</li>
 * </ul>
 *
 * <p><b>Quotes.</b> Relative spread S per share = FHT estimator (Fong, Holden &amp; Trzcinka 2017), the median over
 * months of 2σ·Φ⁻¹((1+z)/2) (z = share of sessions without a price change), floored at one tick. Bid and ask are
 * on the 0.010 TND tick (all closes since 2022 are on it): bid = ⌊P(1 − S/2)⌋, ask = ⌈P(1 + S/2)⌉, mid = (bid+ask)/2.
 *
 * <p><b>Liquidity behind the touch (price impact).</b> Square-root law (Tóth et al. 2011): the q-th share bought
 * costs ask·(1 + κ√q), the q-th sold fetches bid·(1 − κ√q), with κ = Y·σ/√V, Y = 1, σ the standard deviation of the
 * daily log-returns and V the mean daily volume (shares, back-adjusted) over the 21 sessions before the replayed one.
 * Buying Q shares therefore moves the marginal price by Y·σ·√(Q/V) and costs on average 2/3 of that. Executions stop
 * at the thresholds in force (trading rules above).
 *
 * <p><b>Footprint.</b> A portfolio's past trades displace the prices it sees: D = Σ G(τᵢ)·Iᵢ, Iᵢ the move of the
 * marginal price its trade i caused and G the decay measured by Bucci et al. (2019): 1 right after the trade, 2/3 at
 * that session's close, 1/3 (= 1/2 of the end-of-day impact) 50 sessions later and after; linear in between.
 *
 * <p><b>Dividends.</b> On an ex-date the BVMT reference price is the previous close minus the gross dividend D: the
 * replay opens there (a jump at the first period), the price limits apply around it, and the next market return is
 * measured from it. A holder at the start of that session receives y·P per share, y = D / previous reference and P
 * the replayed previous close (so y is the real yield, in every loop).
 *
 * <p>Every price is a pure function of (symbol, period, footprint): the same instant always gives the same quote.
 */
@Component
public class BvmtReplay {

  public static final LocalDate START = LocalDate.of(2022, 1, 1);
  /** First session of the history replayed before the loop (rooms replaying a dated episode of 2018-2021). */
  public static final LocalDate HISTORY_START = LocalDate.of(2018, 1, 1);
  /**
   * The COVID regime: from 18/03/2020 the BVMT halved its static thresholds to 3 % for every share, continuous or by
   * fixing, main and alternative markets and off-list (notice of 18/03/2020, table « Seuils statiques (maximum de la
   * séance) »: 3 %), and went back to its usual rules on Monday 08/06/2020 (notice of 04/06/2020). In the stored
   * sessions: from 18/03 the shares stop at ± 3 % (9 to 15 a session at 3 %, 1 or 2 beyond: ex-dividend or corporate
   * sessions), from 08/06 they move beyond 3 % again every session.
   */
  public static final LocalDate COVID_REGIME_FROM = LocalDate.of(2020, 3, 18);
  public static final LocalDate COVID_REGIME_UNTIL = LocalDate.of(2020, 6, 8);
  public static final double COVID_STATIC = 0.03;
  /** The rules of the market this replay quotes: thresholds, tick, reservation (read here, not written here). */
  public static final MarketProfile PROFILE = MarketProfile.TUNISIA;
  /** Tick for shares, in millimes. */
  public static final long TICK = PROFILE.tick();
  /** Square-root law prefactor Y (Tóth et al. 2011: "of order unity"). */
  static final double IMPACT_Y = 1.0;
  /** Sessions in the window that measures σ and V for the impact (one trading month). */
  static final int IMPACT_WINDOW = 21;
  /** Bucci et al. (2019): share of the peak impact left at the session close, and for good after ~50 sessions. */
  static final double DECAY_AT_CLOSE = 2.0 / 3.0;
  static final double DECAY_PERMANENT = 1.0 / 3.0;
  static final int DECAY_SESSIONS = 50;
  private static final long DAY_MS = BUCKETS_PER_DAY * BUCKET_MS;
  /** Depth of a quote without a latent book (rooms quoting a stored close). */
  static final double FLAT_DEPTH = 10_000;
  static final List<String> EQUITY_GROUPS = List.of("11", "12", "13", "99");
  /** Static thresholds per session: continuous, fixing, off-list. */
  static final double STATIC_CONTINUOUS = PROFILE.staticContinuous();
  static final double STATIC_FIXING = PROFILE.staticFixing();
  static final double STATIC_OFF_LIST = PROFILE.staticOffList();
  /** Dynamic thresholds of continuous shares: continuous trading, and auctions. */
  static final double DYNAMIC_CONTINUOUS = PROFILE.dynamicContinuous();
  static final double DYNAMIC_AUCTION = PROFILE.dynamicAuction();
  /** Reservation after a dynamic threshold is crossed. */
  public static final long RESERVATION_MS = PROFILE.reservationMs();
  /** Quotation modes of a share in a session. */
  static final byte CONTINUOUS = 0;
  static final byte TWO_FIXINGS = 1;
  static final byte ONE_FIXING = 2;
  private static final int LAST = BUCKETS_PER_DAY - 1;
  private static final double LIMIT_TOLERANCE = 0.0015;
  /** The largest move of a share the index counts, as in the calibration (LIMIT of measure-episodes.py). */
  private static final double INDEX_LIMIT = Math.log(1.0615);
  private static final double TWO_SQRT_LN2 = 2 * Math.sqrt(Math.log(2));
  private static final int BRIDGE_CACHE_LIMIT = 4096;

  public static final Provenance REPLAY_PROVENANCE = new Provenance("pif-bvmt-replay-v1", "REPLAY", "TND",
      "Séances tunisiennes réelles rejouées : 2022 à aujourd'hui en boucle (bureau, Arena, Forecast), 2018-2021 pour "
          + "les épisodes datés des salles Archive ; une séance par jour de jeu, cours toutes les 5 minutes entre "
          + "l'ouverture et la clôture réelles, fourchette mesurée par titre, pas de 0,010 TND.");

  /** One daily bar as stored (millimes). */
  public record SessionBar(LocalDate date, long high, long low, long close, long volume) {}

  /** Where the game clock is in the replay. */
  public record Session(long day, int loop, int position, int length, LocalDate date) {}

  private record Series(double[] x, double[] sigma, double spread, double loopReturn, double[] kappa,
      double[] dividendYield, byte[] mode, double[] staticLimit, double[] firstFixing, int firstTraded,
      double[] volume, int loopStart, double[] listed, boolean mainGroup, double[] traded) {

    /** Index of game day {@code day} in the arrays: the loop for day ≥ 0, the history before it for day &lt; 0. */
    int pos(long day) {
      int loopLength = x.length - loopStart;
      if (day >= 0) return loopStart + (int) Math.floorMod(day, (long) loopLength);
      return (int) Math.max(0, loopStart + day);
    }
  }

  /** A dividend paid on game day {@code exAt}: per share in game prices, and the real yield D / reference. */
  public record Dividend(Instant exAt, LocalDate session, double perShare, double yield) {}

  /**
   * A past trade of the portfolio on this share: when, the move of the marginal price it caused (signed), and until
   * when it reserved the share (null if it did not cross a dynamic threshold).
   */
  public record Footprint(Instant at, double impact, Instant reservedUntil, Decay decay, double scale, long path) {
    public Footprint(Instant at, double impact) {
      this(at, impact, null, Decay.TRADE);
    }

    public Footprint(Instant at, double impact, Instant reservedUntil) {
      this(at, impact, reservedUntil, Decay.TRADE);
    }

    public Footprint(Instant at, double impact, Instant reservedUntil, Decay decay) {
      this(at, impact, reservedUntil, decay, 0, 0);
    }

    /**
     * A DIFFUSION footprint: from {@code at} (a session's start) the price drifts along a Brownian bridge of standard
     * deviation {@code scale} (log, over the session) from 0 to ln(1 + {@code impact}), drawn with the seed
     * {@code path}, then keeps that move.
     */
    public static Footprint diffusion(Instant at, double impact, double scale, long path) {
      return new Footprint(at, impact, null, Decay.DIFFUSION, scale, path);
    }
  }

  /**
   * How a displacement fades. TRADE: a trade's impact (Bucci et al. 2019, {@link #decay}). PERMANENT: a room shock
   * (measured on BVMT jumps, market-data/calibration/jump-aftermath.py: 103 % of a jump is still there after 5
   * sessions). ONE_YEAR: a room shock carried by false news, reversed linearly over a year of sessions (Kogan,
   * Moskowitz and Niessner, "Social Media and Financial News Manipulation", Review of Finance 2023: the price impact
   * of fake articles on small firms is fully reversed over about a year). SUSPENDED: no displacement; the market's
   * quotation is suspended from {@code at} to {@code reservedUntil} by the circuit breaker (Règlement de parquet,
   * art. 3.7): the price stays where it was at {@code at}, and a suspension lasting to the end of the session makes
   * that price the close ("le cours de clôture sera alors le dernier cours coté"). DIFFUSION: a room's after-shock
   * on one session (rooms/AfterShock): its extra move builds up period after period along a Brownian bridge, like the
   * session's own path, instead of a jump; from the session's close it is permanent.
   */
  public enum Decay { TRADE, PERMANENT, ONE_YEAR, SUSPENDED, DIFFUSION }

  /**
   * Shares reserved when the quotation is suspended reopen 5 minutes after the resumption (art. 3.7: "une ouverture
   * sera programmée 5 minutes après la reprise").
   */
  public static final long SUSPENSION_REOPENING_MS = 5 * 60_000L;

  /** Sessions in a year, measured on the BVMT calendar 2018-2025 (docs/CALIBRATION.md). */
  public static final double SESSIONS_PER_YEAR = 250.6;

  /** {@code calendar}: every stored session, the history then the loop; {@code loopStart}: index of the loop's first. */
  private record Universe(List<LocalDate> calendar, int loopStart, Map<String, Series> bySymbol) {
    Universe(List<LocalDate> calendar, Map<String, Series> bySymbol) {
      this(calendar, 0, bySymbol);
    }

    List<LocalDate> loop() {
      return calendar.subList(loopStart, calendar.size());
    }

    /** First game day of the history (0 without history). */
    long firstDay() {
      return -loopStart;
    }
  }

  private final MarketDataWarehouseRepository warehouse;
  private volatile Universe universe;
  private final Map<String, double[]> bridges = new ConcurrentHashMap<>();

  @Autowired
  public BvmtReplay(MarketDataWarehouseRepository warehouse) {
    this.warehouse = warehouse;
  }

  /** Fixed universe, for tests: bars by symbol on the given calendar. */
  public static BvmtReplay of(List<LocalDate> calendar, Map<String, List<SessionBar>> bars) {
    return of(calendar, bars, Map.of());
  }

  /** Same, with gross dividends per share (millimes) by symbol and ex-date. */
  public static BvmtReplay of(List<LocalDate> calendar, Map<String, List<SessionBar>> bars,
      Map<String, Map<LocalDate, Long>> dividends) {
    BvmtReplay replay = new BvmtReplay(null);
    replay.universe = build(calendar, bars, dividends, Map.of());
    return replay;
  }

  /** Same, with the stored quotation group by symbol ("11" when absent). */
  public static BvmtReplay of(List<LocalDate> calendar, Map<String, List<SessionBar>> bars,
      Map<String, Map<LocalDate, Long>> dividends, Map<String, String> groups) {
    BvmtReplay replay = new BvmtReplay(null);
    replay.universe = build(calendar, bars, dividends, groups);
    return replay;
  }

  /** Dividends whose ex session starts in (after, upTo], oldest first. */
  public List<Dividend> dividends(String symbol, Instant after, Instant upTo) {
    if (!supports(symbol) || !upTo.isAfter(after)) return List.of();
    Series s = series(symbol);
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long first = Math.max(0, Math.floorDiv(after.toEpochMilli() - epoch, DAY_MS) + 1);
    long last = Math.floorDiv(upTo.toEpochMilli() - epoch, DAY_MS);
    List<Dividend> out = new ArrayList<>();
    for (long d = first; d <= last; d++) {
      int position = s.pos(d);
      double y = s.dividendYield[position];
      if (y <= 0) continue;
      out.add(new Dividend(Instant.ofEpochMilli(epoch + d * DAY_MS), universe().calendar().get(position),
          y * StrictMath.exp(level(s, d - 1)), y));
    }
    return out;
  }

  public Provenance provenance() {
    return REPLAY_PROVENANCE;
  }

  public boolean supports(String symbol) {
    return symbol != null && universe().bySymbol.containsKey(symbol);
  }

  /**
   * Whether {@code symbol} had been traded at the BVMT by {@code date} (a real session on or before it). Before its
   * first traded session a share's replayed price is only its first close carried back: an episode room does not
   * trade it.
   */
  public boolean tradedBy(String symbol, LocalDate date) {
    if (!supports(symbol) || date == null) return false;
    return !universe().calendar().get(series(symbol).firstTraded).isAfter(date);
  }

  /** Whether the session replayed at {@code at} trades {@code symbol} continuously (group 11), not by fixings. */
  public boolean continuous(String symbol, Instant at) {
    if (!supports(symbol)) return false;
    Series s = series(symbol);
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    return day >= universe().firstDay() && s.mode[s.pos(day)] == CONTINUOUS;
  }

  /**
   * The log-return of {@code symbol} on each session of {@link #history()}, the dividend detached that day given back
   * (a detachment is not a loss); NaN up to its first traded session.
   */
  public double[] sessionReturns(String symbol) {
    Series s = series(symbol);
    double[] out = new double[s.x.length];
    for (int t = 0; t < out.length; t++) {
      out[t] = t <= s.firstTraded ? Double.NaN : s.x[t] - s.x[t - 1] - Math.log1p(-s.dividendYield[t]);
    }
    return out;
  }

  /** The real sessions of {@code symbol} up to {@code until} included, from its first traded one, oldest first. */
  public List<SessionClose> sessions(String symbol, LocalDate until) {
    if (!supports(symbol)) return List.of();
    Series s = series(symbol);
    List<SessionClose> out = new ArrayList<>();
    for (int t = s.firstTraded; t < s.x.length && !history().get(t).isAfter(until); t++) {
      double dividend = t == 0 ? 0 : s.dividendYield[t] * StrictMath.exp(s.x[t - 1]);
      out.add(new SessionClose(history().get(t), StrictMath.exp(s.x[t]), dividend, s.kappa[t], s.volume[t],
          t == s.firstTraded || s.traded[t] == 1));
    }
    return out;
  }

  /**
   * The market's log-return on each session of {@link #history()}: the equal-weighted mean of the shares of group 11
   * listed that day whose move stays within the static thresholds, the TUNINDEX proxy of the calibration (market-data/crises/measure-episodes.py); NaN with fewer
   * than {@code minShares} of them.
   */
  public double[] marketReturns(int minShares) {
    int length = history().size();
    double[] sum = new double[length];
    int[] n = new int[length];
    for (String symbol : symbols()) {
      Series s = series(symbol);
      double[] r = sessionReturns(symbol);
      for (int t = 0; t < length; t++) {
        if (!s.mainGroup || s.listed[t] == 0 || Double.isNaN(r[t])) continue;
        LocalDate day = history().get(t);
        boolean covid = !day.isBefore(COVID_REGIME_FROM) && day.isBefore(COVID_REGIME_UNTIL);
        if (Math.abs(r[t]) > (covid ? Math.log1p(COVID_STATIC) + LIMIT_TOLERANCE : INDEX_LIMIT)) continue;
        sum[t] += r[t];
        n[t]++;
      }
    }
    for (int t = 0; t < length; t++) sum[t] = n[t] < minShares ? Double.NaN : sum[t] / n[t];
    return sum;
  }

  /** The replayed shares. */
  public java.util.Set<String> symbols() {
    return Collections.unmodifiableSet(universe().bySymbol.keySet());
  }

  /**
   * The session's reference price at {@code at} (millimes) as these footprints left it: the previous close, less the
   * dividend on an ex-dividend session, displaced as the close really was.
   */
  public double reference(String symbol, Instant at, List<Footprint> footprints) {
    return reference(symbol, at, referenceDisplacement(symbol, Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY), footprints));
  }

  /** Same, the session's reference displacement already known. */
  public double reference(String symbol, Instant at, double referenceDisplacement) {
    Series s = series(symbol);
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    int position = s.pos(day);
    double previous = level(s, day - 1);
    if (s.dividendYield[position] > 0) previous += Math.log1p(-s.dividendYield[position]);
    return StrictMath.exp(previous) * (1 + referenceDisplacement);
  }

  /** The share's static threshold on the session at {@code at} (0.06 for a continuous share: ± 6 %). */
  public double staticLimit(String symbol, Instant at) {
    if (!supports(symbol)) return 0;
    Series s = series(symbol);
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    return s.staticLimit[s.pos(day)];
  }

  /** Sessions in one loop. */
  public int length() {
    return universe().loop().size();
  }

  /** The replayed sessions, in order (the calendar of loop 0, 2022 onwards). */
  public List<LocalDate> calendar() {
    return universe().loop();
  }

  /** Every stored session: the history (2018-2021), then the loop. */
  public List<LocalDate> history() {
    return universe().calendar();
  }

  /** First game day of the history (0 without history): the history's first session. */
  public long firstDay() {
    return universe().firstDay();
  }

  /**
   * Start of the loop-0 game day that replays the first session on or after {@code date} (rooms replaying a dated
   * episode: their prices are the real ones, with no loop shift), or empty after the last session.
   */
  public Optional<Instant> sessionStart(LocalDate date) {
    Universe u = universe();
    List<LocalDate> calendar = u.calendar();
    int p = java.util.Collections.binarySearch(calendar, date);
    if (p < 0) p = -p - 1;
    if (p >= calendar.size()) return Optional.empty();
    // a history session is a negative game day: it is replayed once, before the loop
    return Optional.of(Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (p - (long) u.loopStart()) * DAY_MS));
  }

  /** The replayed session in force at {@code at}, if the replay has data and the clock has started. */
  public Optional<Session> session(Instant at) {
    Universe u = universe();
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    if (u.calendar().isEmpty() || day < u.firstDay()) return Optional.empty();
    int length = u.loop().size();
    if (day < 0) return Optional.of(new Session(day, 0, (int) day, length, u.calendar().get((int) (u.loopStart() + day))));
    int position = (int) Math.floorMod(day, (long) length);
    return Optional.of(new Session(day, (int) (day / length), position, length, u.loop().get(position)));
  }

  /** Relative spread used for {@code symbol}. */
  public double spread(String symbol) {
    return series(symbol).spread;
  }

  /** Log-return of one loop, D = x_{T−1} − x_0: loop L is shifted by L·D. */
  public double loopReturn(String symbol) {
    return series(symbol).loopReturn;
  }

  /** The quote in force at {@code at}, or null before the epoch or for an unknown symbol. */
  public MarketQuote quote(String symbol, Instant at) {
    return quote(symbol, at, List.of());
  }

  /**
   * The quote in force at {@code at} as seen by a portfolio with these past trades: trades before the quote period
   * displace it by D = Σ G(τᵢ)·Iᵢ; trades in the same period are already in the depth used of the latent book.
   */
  public MarketQuote quote(String symbol, Instant at, List<Footprint> footprints) {
    long bucket = bucketOf(at);
    if (bucket < universe().firstDay() * BUCKETS_PER_DAY || !supports(symbol)) return null;
    Instant periodStart = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
    Footprint halt = suspension(footprints, at);
    if (halt != null) return suspended(symbol, at, footprints, halt);
    // The session's reference price is the previous close as this portfolio sees it: displaced by what had
    // happened before the session opened (a shock or a trade on an earlier day moves the static thresholds too).
    return quoteAtBucket(symbol, bucket, displacement(footprints, periodStart), reservedUntil(footprints, at),
        referenceDisplacement(symbol, Math.floorDiv(bucket, BUCKETS_PER_DAY), footprints));
  }

  /**
   * The quote at {@code at} when the session's reference displacement is already known (from
   * {@link #referenceDisplacement} for that session): the same quote, without computing it again.
   */
  public MarketQuote quote(String symbol, Instant at, List<Footprint> footprints, double referenceDisplacement) {
    long bucket = bucketOf(at);
    if (bucket < universe().firstDay() * BUCKETS_PER_DAY || !supports(symbol)) return null;
    Footprint halt = suspension(footprints, at);
    if (halt != null) return suspended(symbol, at, footprints, halt);
    Instant periodStart = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
    return quoteAtBucket(symbol, bucket, displacement(footprints, periodStart), reservedUntil(footprints, at),
        referenceDisplacement);
  }

  /** The game day of {@code at}. */
  public static long dayOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), DAY_MS);
  }

  /** The circuit-breaker suspension in force at {@code at}, or null. */
  static Footprint suspension(List<Footprint> footprints, Instant at) {
    Footprint in = null;
    if (footprints == null) return null;
    for (Footprint f : footprints) {
      if (f.decay() == Decay.SUSPENDED && f.reservedUntil() != null && f.at().isBefore(at)
          && at.isBefore(f.reservedUntil()) && (in == null || f.at().isAfter(in.at()))) {
        in = f;
      }
    }
    return in;
  }

  /**
   * The quote while the quotation is suspended: the last price of the period where the suspension began, no order
   * executes, and the share reopens at the resumption (5 minutes later if it was reserved), or with the next session.
   */
  private MarketQuote suspended(String symbol, Instant at, List<Footprint> footprints, Footprint halt) {
    List<Footprint> before = new ArrayList<>();
    for (Footprint f : footprints) if (f != halt) before.add(f);
    MarketQuote base = quote(symbol, halt.at(), before);
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long nextDay = epoch + (Math.floorDiv(halt.at().toEpochMilli() - epoch, DAY_MS) + 1) * DAY_MS;
    Instant until = reservedUntil(footprints, at);
    long reopening = until == null ? nextDay
        : Math.min(nextDay, epoch + Math.ceilDiv(until.toEpochMilli() - epoch, BUCKET_MS) * BUCKET_MS);
    Instant asOf = Instant.ofEpochMilli(epoch + bucketOf(at) * BUCKET_MS);
    double last = base.book().last();
    return withBook(symbol, asOf, base.book().kappa(), last, last, last, base.book().staticLower(),
        base.book().staticUpper(), MarketQuote.Phase.SUSPENDED, Instant.ofEpochMilli(reopening), 0);
  }

  /** The suspension of session {@code day} that lasts to its end (circuit breaker, level 2), or null. */
  private static Footprint closingSuspension(List<Footprint> footprints, long day) {
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    for (Footprint f : footprints) {
      if (f.decay() == Decay.SUSPENDED && f.reservedUntil() != null
          && Math.floorDiv(f.at().toEpochMilli() - epoch, DAY_MS) == day
          && f.reservedUntil().toEpochMilli() >= epoch + (day + 1) * DAY_MS) {
        return f;
      }
    }
    return null;
  }

  /**
   * The displacement the share had really reached at the close before session {@code day}. The reference price of
   * a session is the previous close, and a close cannot leave its static thresholds: a displacement larger than one
   * threshold is reached one threshold per session, as at the BVMT, where a share stopped at its lower limit opens
   * the next session with that limit price as its reference. Within the thresholds, it is the displacement at the
   * session's opening.
   */
  public double referenceDisplacement(String symbol, long day, List<Footprint> footprints) {
    if (footprints == null || footprints.isEmpty()) return 0;
    Series s = series(symbol);
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long first = day;
    for (Footprint f : footprints) first = Math.min(first, Math.floorDiv(f.at().toEpochMilli() - epoch, DAY_MS));
    double realized = 0;
    for (long d = Math.max(universe().firstDay(), first); d < day; d++) {
      int position = s.pos(d);
      double previous = level(s, d - 1);
      if (s.dividendYield[position] > 0) previous += Math.log1p(-s.dividendYield[position]);
      double[] statics = band(StrictMath.exp(previous) * (1 + realized), s.staticLimit[position]);
      double replayed = StrictMath.exp(level(s, d));
      Footprint closing = closingSuspension(footprints, d);
      if (closing != null) {
        // Suspended to the end of the session: the close is the last price before the suspension.
        long b = bucketOf(closing.at());
        double last = quoteAtBucket(symbol, b, displacement(footprints, Instant.ofEpochMilli(epoch + b * BUCKET_MS)),
            null, realized).book().last();
        realized = last / replayed - 1;
        continue;
      }
      double wanted = replayed * (1 + displacement(footprints, Instant.ofEpochMilli(epoch + (d + 1) * DAY_MS)));
      realized = Math.min(statics[1], Math.max(statics[0], wanted)) / replayed - 1;
    }
    return realized;
  }

  /**
   * End of the latest reservation caused by a trade before {@code at}, or null. The reservation starts at the trade
   * (the share is reserved as soon as the threshold is crossed), while the trade's displacement starts with the next
   * period (within its own period the depth used accounts for it).
   */
  static Instant reservedUntil(List<Footprint> footprints, Instant at) {
    Instant until = null;
    if (footprints == null) return null;
    // A reservation ends with its session at the latest: the next session opens on its own thresholds.
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    Instant dayStart = Instant.ofEpochMilli(epoch + Math.floorDiv(at.toEpochMilli() - epoch, DAY_MS) * DAY_MS);
    for (Footprint f : footprints) {
      if (f.reservedUntil() == null || !f.at().isBefore(at) || f.at().isBefore(dayStart)) continue;
      Instant end = f.reservedUntil();
      // A share reserved when the quotation was suspended reopens 5 minutes after the resumption (art. 3.7).
      if (f.decay() == Decay.SUSPENDED && reservedAt(footprints, f.at())) end = end.plusMillis(SUSPENSION_REOPENING_MS);
      if (until == null || end.isAfter(until)) until = end;
    }
    return until;
  }

  /** Whether a reservation (not a suspension) was in force at {@code at}. */
  private static boolean reservedAt(List<Footprint> footprints, Instant at) {
    for (Footprint f : footprints) {
      if (f.decay() != Decay.SUSPENDED && f.reservedUntil() != null && f.at().isBefore(at)
          && f.reservedUntil().isAfter(at)) {
        return true;
      }
    }
    return false;
  }

  /** D = Σ G(τᵢ)·Iᵢ over the trades made before {@code periodStart}. */
  public static double displacement(List<Footprint> footprints, Instant periodStart) {
    double d = 0;
    if (footprints == null) return d;
    for (Footprint f : footprints) {
      if (!f.at().isBefore(periodStart)) continue;
      d += f.decay() == Decay.DIFFUSION ? diffused(f, periodStart) : weight(f, periodStart) * f.impact();
    }
    return d;
  }

  /** Standard random walks (variance 1 at the last period) of the DIFFUSION footprints, by seed. */
  private static final Map<Long, double[]> DIFFUSION_PATHS = new ConcurrentHashMap<>();

  /**
   * A DIFFUSION footprint's move at {@code at}: x_j = scale·(S_j − (j/N)·S_N) + (j/N)·ln(1 + impact), N =
   * {@value SimulatedMarketProvider#BUCKETS_PER_DAY} periods, j the periods elapsed since its start, S a standard
   * random walk drawn with its seed; the whole move from the session's end on.
   */
  static double diffused(Footprint f, Instant at) {
    long j = Math.floorDiv(at.toEpochMilli() - f.at().toEpochMilli(), BUCKET_MS);
    if (j <= 0) return 0;
    if (j >= BUCKETS_PER_DAY) return f.impact();
    double[] s = DIFFUSION_PATHS.computeIfAbsent(f.path(), seed -> {
      java.util.SplittableRandom rng = new java.util.SplittableRandom(seed);
      double[] walk = new double[BUCKETS_PER_DAY + 1];
      double step = 1 / Math.sqrt(BUCKETS_PER_DAY);
      for (int i = 1; i <= BUCKETS_PER_DAY; i++) walk[i] = walk[i - 1] + step * rng.nextGaussian();
      return walk;
    });
    if (DIFFUSION_PATHS.size() > 50_000) DIFFUSION_PATHS.clear();
    double w = (double) j / BUCKETS_PER_DAY;
    return Math.expm1(f.scale() * (s[(int) j] - w * s[BUCKETS_PER_DAY]) + w * Math.log1p(f.impact()));
  }

  /** The share of a footprint's impact still in the price at {@code at}, by its kind. */
  static double weight(Footprint f, Instant at) {
    return switch (f.decay() == null ? Decay.TRADE : f.decay()) {
      case TRADE -> decay(f.at(), at);
      case PERMANENT -> 1;
      case ONE_YEAR -> Math.max(0, 1 - (at.toEpochMilli() - f.at().toEpochMilli()) / (SESSIONS_PER_YEAR * DAY_MS));
      case SUSPENDED -> 0;
      case DIFFUSION -> 1; // read through diffused(): the whole move once its session is over
    };
  }

  /**
   * Bucci et al. (2019) decay of a trade's impact: 1 at the trade, 2/3 at that session's close (start of the next
   * game day), 1/3 fifty sessions later and from then on; linear between these published points.
   */
  public static double decay(Instant executedAt, Instant at) {
    long exec = executedAt.toEpochMilli();
    long now = at.toEpochMilli();
    if (now <= exec) return 1;
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long close = epoch + (Math.floorDiv(exec - epoch, DAY_MS) + 1) * DAY_MS;
    if (now <= close) return 1 - (1 - DECAY_AT_CLOSE) * (now - exec) / (double) (close - exec);
    double sessions = (now - close) / (double) DAY_MS;
    if (sessions >= DECAY_SESSIONS) return DECAY_PERMANENT;
    return DECAY_AT_CLOSE - (DECAY_AT_CLOSE - DECAY_PERMANENT) * sessions / DECAY_SESSIONS;
  }

  /**
   * V of the session replayed at {@code at}: the mean daily volume of the {@value #IMPACT_WINDOW} sessions before
   * it (shares). Buying V at once moves the marginal price by κ√V = Y·σ, one daily standard deviation.
   */
  public double meanVolume(String symbol, Instant at) {
    Series s = series(symbol);
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    return s.volume[s.pos(day)];
  }

  /** κ = Y·σ/√V of the session replayed on game day {@code day}. */
  public double kappa(String symbol, Instant at) {
    Series s = series(symbol);
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    return s.kappa[s.pos(day)];
  }

  /** Every quote that came into force in (after, upTo], oldest first. */
  public List<MarketQuote> quotesBetween(String symbol, Instant after, Instant upTo) {
    if (!supports(symbol)) return List.of();
    long first = Math.max(0, bucketOf(after) + 1);
    long last = bucketOf(upTo);
    List<MarketQuote> out = new ArrayList<>();
    for (long b = first; b <= last; b++) out.add(quoteAtBucket(symbol, b, 0));
    return out;
  }

  /** Mids at the close of the sessions completed within [from, to], oldest first. */
  public List<PricePoint> dailyCloses(String symbol, Instant from, Instant to) {
    if (!supports(symbol)) return List.of();
    long dayMs = BUCKET_MS * BUCKETS_PER_DAY;
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long first = Math.max(1, (long) Math.ceil((double) (from.toEpochMilli() - epoch) / dayMs));
    long last = Math.floorDiv(to.toEpochMilli() - epoch, dayMs);
    List<PricePoint> out = new ArrayList<>();
    for (long d = first; d <= last; d++) {
      // The close of game day d − 1 is its last period (closing auction).
      MarketQuote q = quoteAtBucket(symbol, d * BUCKETS_PER_DAY - 1, 0);
      out.add(new PricePoint(Instant.ofEpochMilli(epoch + d * dayMs), q.mid()));
    }
    return out;
  }

  /** Mids sampled every {@code every} quote periods within [from, to], oldest first. */
  public List<PricePoint> intraday(String symbol, Instant from, Instant to, int every) {
    if (every < 1) throw new IllegalArgumentException("every must be a positive integer");
    if (!supports(symbol)) return List.of();
    long first = Math.max(0, bucketOf(from));
    long last = bucketOf(to);
    List<PricePoint> out = new ArrayList<>();
    for (long b = first; b <= last; b += every) {
      MarketQuote q = quoteAtBucket(symbol, b, 0);
      out.add(new PricePoint(q.asOf(), q.mid()));
    }
    return out;
  }

  /** A quote around a given price with this share's spread and the tick grid (rooms replaying a real date). */
  public MarketQuote quoteAround(String symbol, Instant asOf, double price) {
    double spread = supports(symbol) ? series(symbol).spread : 0.002;
    return onTick(symbol, asOf, price, spread);
  }

  /**
   * The quote of a replayed share at the close {@code price} of a real session (rooms replaying a date): the
   * session's own latent book (κ from the 21 sessions before it), static thresholds around its reference price and
   * its trading mode. A continuous share trades around the close (dynamic threshold ± 2 %); a fixing share trades
   * at the fixing price (auction). Sessions outside the replayed calendar keep the flat quote.
   */
  public MarketQuote quoteAround(String symbol, Instant asOf, double price, LocalDate session) {
    if (!supports(symbol)) return quoteAround(symbol, asOf, price);
    List<LocalDate> calendar = universe().calendar;
    int position = Collections.binarySearch(calendar, session);
    if (position < 1) return quoteAround(symbol, asOf, price);
    Series s = series(symbol);
    // Reference price: the close less the session's market move (adjusted for corporate actions, art. 8.3), and
    // less the dividend on an ex-dividend session.
    double move = s.x[position] - s.x[position - 1];
    if (s.dividendYield[position] > 0) move -= Math.log1p(-s.dividendYield[position]);
    double[] statics = band(price * StrictMath.exp(-move), s.staticLimit[position]);
    double lower = statics[0];
    double upper = statics[1];
    double close = Math.min(upper, Math.max(lower, price));
    double last = Math.min(upper, Math.max(lower, Math.round(close / TICK) * (double) TICK));
    boolean continuous = s.mode[position] == CONTINUOUS;
    MarketQuote touch = continuous ? onTick(symbol, asOf, close, s.spread) : null;
    double bid = continuous ? Math.min(upper - TICK, Math.max(lower, touch.bid())) : last;
    double ask = continuous ? Math.min(upper, Math.max(bid + TICK, touch.ask())) : last;
    return withBook(symbol, asOf, s.kappa[position], bid, ask, last, lower, upper,
        continuous ? MarketQuote.Phase.CONTINUOUS : MarketQuote.Phase.AUCTION, null,
        continuous ? DYNAMIC_CONTINUOUS : 0);
  }

  MarketQuote quoteAtBucket(String symbol, long bucket) {
    return quoteAtBucket(symbol, bucket, 0, null);
  }

  MarketQuote quoteAtBucket(String symbol, long bucket, double displacement) {
    return quoteAtBucket(symbol, bucket, displacement, null);
  }

  MarketQuote quoteAtBucket(String symbol, long bucket, double displacement, Instant reservedUntil) {
    return quoteAtBucket(symbol, bucket, displacement, reservedUntil, 0);
  }

  /** {@code referenceDisplacement}: the displacement at the session's opening, which moves its reference price. */
  MarketQuote quoteAtBucket(String symbol, long bucket, double displacement, Instant reservedUntil,
      double referenceDisplacement) {
    Series s = series(symbol);
    long day = Math.floorDiv(bucket, BUCKETS_PER_DAY);
    int j = (int) (bucket - day * BUCKETS_PER_DAY);
    int position = s.pos(day);
    double previous = level(s, day - 1);
    // Ex-dividend session: the reference price is the previous close minus the dividend, from the opening.
    if (s.dividendYield[position] > 0) previous += Math.log1p(-s.dividendYield[position]);
    double r = level(s, day) - previous;
    byte mode = s.mode[position];
    double logPrice = previous + switch (mode) {
      case CONTINUOUS -> bridge(symbol, day, r, s.sigma[position])[j];
      case TWO_FIXINGS -> j < LAST ? r + s.firstFixing[position] : r;
      default -> r;
    };
    // Static thresholds of the session around the reference price.
    double[] statics = band(StrictMath.exp(previous) * (1 + referenceDisplacement), s.staticLimit[position]);
    double lower = statics[0];
    double upper = statics[1];
    double price = Math.min(upper, Math.max(lower, StrictMath.exp(logPrice) * (1 + displacement)));
    long periodStart = SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS;
    Instant asOf = Instant.ofEpochMilli(periodStart);
    double last = Math.min(upper, Math.max(lower, Math.round(price / TICK) * (double) TICK));
    MarketQuote touch = onTick(symbol, asOf, price, s.spread);
    double bid = Math.min(upper - TICK, Math.max(lower, touch.bid()));
    double ask = Math.min(upper, Math.max(bid + TICK, touch.ask()));

    // Phase of the period and dynamic threshold in force (0: static thresholds only).
    MarketQuote.Phase phase;
    Instant opensAt = null;
    double dynamic = 0;
    if (mode != CONTINUOUS) {
      boolean fixing = j == 0 || (mode == TWO_FIXINGS && j == LAST);
      phase = fixing ? MarketQuote.Phase.AUCTION : MarketQuote.Phase.CLOSED;
      if (!fixing) {
        int next = mode == TWO_FIXINGS ? LAST : BUCKETS_PER_DAY;
        opensAt = Instant.ofEpochMilli(periodStart + (next - j) * BUCKET_MS);
      }
    } else if (reservedUntil != null && asOf.isBefore(reservedUntil)) {
      phase = MarketQuote.Phase.RESERVED;
      long reopening = Math.ceilDiv(reservedUntil.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
      opensAt = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + reopening * BUCKET_MS);
      dynamic = DYNAMIC_AUCTION;
    } else if (j == 0 || j == LAST
        || (reservedUntil != null && asOf.isBefore(reservedUntil.plusMillis(BUCKET_MS)))) {
      phase = MarketQuote.Phase.AUCTION;
      dynamic = DYNAMIC_AUCTION;
    } else {
      phase = MarketQuote.Phase.CONTINUOUS;
      dynamic = DYNAMIC_CONTINUOUS;
    }
    return withBook(symbol, asOf, s.kappa[position], bid, ask, last, lower, upper, phase, opensAt, dynamic);
  }

  /** Quote with its latent book: dynamic bounds around the last price (0: static only) and the depth they allow. */
  static MarketQuote withBook(String symbol, Instant asOf, double kappa, double bid, double ask, double last,
      double lower, double upper, MarketQuote.Phase phase, Instant opensAt, double dynamic) {
    double low = lower;
    double high = upper;
    if (dynamic > 0) {
      // Around the last price, within the static thresholds; the resting touch is always inside.
      double[] around = band(last, dynamic);
      low = Math.max(lower, Math.min(around[0], bid));
      high = Math.min(upper, Math.max(around[1], ask));
    }
    var book = new MarketQuote.LatentBook(kappa, low, high, last, phase, opensAt, lower, upper, PROFILE);
    boolean atTouch = phase == MarketQuote.Phase.CONTINUOUS;
    double depth = book.flat() ? FLAT_DEPTH : Math.min(
        com.pif.api.finance.ExecutionRules.latentCapacity(com.pif.api.finance.OrderSide.BUY, atTouch ? ask : last,
            book.kappa(), high, TICK),
        com.pif.api.finance.ExecutionRules.latentCapacity(com.pif.api.finance.OrderSide.SELL, atTouch ? bid : last,
            book.kappa(), low, TICK));
    return new MarketQuote(symbol, asOf, (bid + ask) / 2.0, bid, ask, depth, book);
  }

  /**
   * Thresholds ref·(1 ∓ limit) on the tick grid (inward), at least one tick away from the reference price: "si le
   * seuil haut et le seuil bas sont égaux au cours de référence, le système ajustera automatiquement les seuils d'un
   * pas de cotation" (annex). 1e-9 tick absorbs binary rounding (9 500 × 0.94 = 8 930.000000001 stays 8 930).
   */
  static double[] band(double reference, double limit) {
    long lower = (long) Math.ceil(reference * (1 - limit) / TICK - 1e-9) * TICK;
    long upper = (long) Math.floor(reference * (1 + limit) / TICK + 1e-9) * TICK;
    upper = Math.max(upper, (long) Math.floor(reference / TICK + 1e-9) * TICK + TICK);
    lower = Math.min(lower, (long) Math.ceil(reference / TICK - 1e-9) * TICK - TICK);
    return new double[] {Math.max(TICK, lower), upper};
  }

  private static MarketQuote onTick(String symbol, Instant asOf, double price, double spread) {
    double half = price * spread / 2;
    long bid = Math.max(TICK, (long) Math.floor((price - half) / TICK) * TICK);
    long ask = Math.max(bid + TICK, (long) Math.ceil((price + half) / TICK) * TICK);
    return new MarketQuote(symbol, asOf, (bid + ask) / 2.0, bid, ask, FLAT_DEPTH);
  }

  /** Log close of game day {@code day}: x_t + L·D in the loop; the history's own close before it. */
  private static double level(Series s, long day) {
    if (day < 0) return s.x[s.pos(day)];
    int length = s.x.length - s.loopStart;
    long loop = Math.floorDiv(day, length);
    return s.x[(int) (s.loopStart + day - loop * length)] + loop * s.loopReturn;
  }

  private double[] bridge(String symbol, long day, double r, double sigma) {
    String key = symbol + ":" + day;
    double[] cached = bridges.get(key);
    if (cached != null) return cached;
    // From the reference price (first period, opening auction) to the close (last period, closing auction).
    double[] path = new double[BUCKETS_PER_DAY];
    if (sigma <= 0) {
      Arrays.fill(path, 1, path.length, r);
    } else {
      Rng rng = new Rng(Rng.seedFromString("pif-bvmt-replay-v1:" + symbol + ":" + day));
      double[] sums = new double[LAST + 1];
      for (int j = 1; j <= LAST; j++) sums[j] = sums[j - 1] + rng.normal();
      double total = sums[LAST];
      double scale = sigma / Math.sqrt(LAST);
      for (int j = 0; j <= LAST; j++) {
        double w = (double) j / LAST;
        path[j] = scale * (sums[j] - w * total) + w * r;
      }
    }
    if (bridges.size() >= BRIDGE_CACHE_LIMIT) bridges.clear();
    bridges.put(key, path);
    return path;
  }

  private Series series(String symbol) {
    Series s = universe().bySymbol.get(symbol);
    if (s == null) throw new IllegalArgumentException("Unknown replayed instrument " + symbol);
    return s;
  }

  private static long bucketOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
  }

  private Universe universe() {
    Universe u = universe;
    if (u != null) return u;
    synchronized (this) {
      if (universe == null) universe = load();
      return universe;
    }
  }

  private Universe load() {
    if (warehouse == null || !warehouse.tablesPresent()) return new Universe(List.of(), Map.of());
    TreeSet<LocalDate> calendar = new TreeSet<>();
    Map<String, List<SessionBar>> bars = new LinkedHashMap<>();
    Map<String, Map<LocalDate, Long>> dividends = new HashMap<>();
    Map<String, String> groups = new HashMap<>();
    for (MarketDataWarehouseRepository.DividendRow d : warehouse.dividendsSince(HISTORY_START)) {
      dividends.computeIfAbsent(d.sourceSymbol(), k -> new HashMap<>()).put(d.exDate(), d.amount());
    }
    // A share is listed by its old BVMT code until early 2022 and by its ISIN after: both are the same series. When
    // a session is stored under both, the ISIN line is kept. Codes sort before ISINs, so the ISIN's group wins.
    Map<String, java.util.TreeMap<LocalDate, SessionBar>> bySeries = new LinkedHashMap<>();
    for (MarketDataWarehouseRepository.EquityBar b : warehouse.equityBarsSince(HISTORY_START, EQUITY_GROUPS)) {
      if ("11".equals(b.group())) calendar.add(b.date());
      String symbol = isinOf(b.sourceSymbol());
      boolean isinLine = symbol.equals(b.sourceSymbol());
      if (isinLine || !groups.containsKey(symbol)) groups.put(symbol, b.group());
      var series = bySeries.computeIfAbsent(symbol, k -> new java.util.TreeMap<>());
      if (isinLine || !series.containsKey(b.date())) {
        series.put(b.date(), new SessionBar(b.date(), b.high(), b.low(), b.close(), b.volume()));
      }
    }
    bySeries.forEach((k, v) -> bars.put(k, new ArrayList<>(v.values())));
    return build(List.copyOf(calendar), bars, dividends, groups);
  }

  /**
   * The ISIN of a share listed by its old 6-digit BVMT code: TN000 + code + check digit (ISO 6166, Luhn on the
   * letters turned into numbers, A = 10 … Z = 35); BIAT 180045 → TN0001800457. Any other symbol is returned as is.
   */
  public static String isinOf(String symbol) {
    if (symbol == null || !symbol.matches("\\d{6}")) return symbol;
    String body = "TN000" + symbol;
    StringBuilder digits = new StringBuilder();
    for (char c : body.toCharArray()) digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
    int sum = 0;
    boolean twice = true;
    for (int i = digits.length() - 1; i >= 0; i--) {
      int d = digits.charAt(i) - '0';
      if (twice) {
        d *= 2;
        if (d > 9) d -= 9;
      }
      sum += d;
      twice = !twice;
    }
    return body + (10 - sum % 10) % 10;
  }

  private static Universe build(List<LocalDate> calendar, Map<String, List<SessionBar>> bars,
      Map<String, Map<LocalDate, Long>> dividends, Map<String, String> groups) {
    int length = calendar.size();
    Map<String, Series> out = new HashMap<>();
    if (length < 2) return new Universe(calendar, out);
    // the loop starts at the first session from START on; the sessions before it are the history
    int loopStart = 0;
    while (loopStart < length - 2 && calendar.get(loopStart).isBefore(START)) loopStart++;
    Map<LocalDate, Integer> index = new HashMap<>();
    for (int t = 0; t < length; t++) index.put(calendar.get(t), t);
    List<String> noSpread = new ArrayList<>();
    Map<String, double[][]> raw = new HashMap<>();
    for (Map.Entry<String, List<SessionBar>> e : bars.entrySet()) {
      SessionBar[] onCalendar = new SessionBar[length];
      for (SessionBar b : e.getValue()) {
        Integer t = index.get(b.date());
        if (t != null) onCalendar[t] = b;
      }
      // A dividend detached on a day without a session counts on the next session.
      long[] dividendOn = new long[length];
      for (Map.Entry<LocalDate, Long> d : dividends.getOrDefault(e.getKey(), Map.of()).entrySet()) {
        int t = Collections.binarySearch(calendar, d.getKey());
        if (t < 0) t = -t - 1;
        if (t < length) dividendOn[t] += d.getValue();
      }
      double[][] built = series(calendar, onCalendar, dividendOn, groups.getOrDefault(e.getKey(), "11"));
      if (built == null) continue;
      raw.put(e.getKey(), built);
    }
    Map<String, Double> spreads = new HashMap<>();
    for (Map.Entry<String, double[][]> e : raw.entrySet()) {
      // the spread is measured on the loop's sessions, those the desk and the rooms trade
      double s = fht(calendar, e.getValue()[0], e.getValue()[2], e.getValue()[3], loopStart + 1);
      if (Double.isNaN(s)) noSpread.add(e.getKey());
      else spreads.put(e.getKey(), s);
    }
    double fallback = spreads.isEmpty() ? 0.01 : median(spreads.values().stream().mapToDouble(Double::doubleValue).toArray());
    for (Map.Entry<String, double[][]> e : raw.entrySet()) {
      double[] x = e.getValue()[0];
      double tickRel = TICK / StrictMath.exp(median(Arrays.copyOfRange(x, loopStart, length)));
      double spread = Math.max(tickRel, spreads.getOrDefault(e.getKey(), fallback));
      byte[] mode = new byte[length];
      for (int t = 0; t < length; t++) mode[t] = (byte) e.getValue()[6][t];
      out.put(e.getKey(), new Series(x, e.getValue()[1], spread, x[length - 1] - x[loopStart], e.getValue()[4],
          e.getValue()[5], mode, e.getValue()[7], e.getValue()[8], (int) e.getValue()[9][0], e.getValue()[10],
          loopStart, e.getValue()[11], "11".equals(groups.getOrDefault(e.getKey(), "11")), e.getValue()[2]));
    }
    return new Universe(calendar, loopStart, out);
  }

  /**
   * {log-close, Parkinson σ, traded (1 = traded session with a market return), corporate action (1), κ, dividend
   * yield, quotation mode, static threshold, log(first fixing / close), {first session}, V, listed (1 = a line that
   * day, even without a trade)} per session, or null when the share never traded.
   */
  private static double[][] series(List<LocalDate> calendar, SessionBar[] bars, long[] dividendOn, String group) {
    int length = bars.length;
    double[] mode = new double[length];
    double[] staticLimit = new double[length];
    double[] firstFixing = new double[length];
    // Mode per calendar year (groups are reassigned yearly): continuous if a session traded at three prices.
    boolean singleFixingGroup = "99".equals(group) || "13".equals(group);
    byte byGroup = "11".equals(group) ? CONTINUOUS : singleFixingGroup ? ONE_FIXING : TWO_FIXINGS;
    Map<Integer, boolean[]> years = new HashMap<>();
    for (int t = 0; t < length; t++) {
      SessionBar b = bars[t];
      if (!isTraded(b)) continue;
      boolean[] seen = years.computeIfAbsent(calendar.get(t).getYear(), k -> new boolean[2]);
      if (b.low() < b.close() && b.close() < b.high()) seen[0] = true;
      if (b.high() > b.low()) seen[1] = true;
    }
    for (int t = 0; t < length; t++) {
      boolean[] seen = years.get(calendar.get(t).getYear());
      byte m = seen == null ? byGroup
          : seen[0] ? CONTINUOUS : (seen[1] || !singleFixingGroup) ? TWO_FIXINGS : ONE_FIXING;
      mode[t] = m;
      staticLimit[t] = m == CONTINUOUS ? STATIC_CONTINUOUS : "13".equals(group) ? STATIC_OFF_LIST : STATIC_FIXING;
      LocalDate day = calendar.get(t);
      if (!day.isBefore(COVID_REGIME_FROM) && day.isBefore(COVID_REGIME_UNTIL)) staticLimit[t] = COVID_STATIC;
    }
    double[] x = new double[length];
    double[] sigma = new double[length];
    double[] traded = new double[length];
    double[] corporate = new double[length];
    double[] value = new double[length];
    double[] yield = new double[length];
    int first = -1;
    for (int t = 0; t < length; t++) {
      if (isTraded(bars[t])) {
        first = t;
        break;
      }
    }
    if (first < 0) return null;
    // Reference price (millimes): the last close, minus the dividends detached since.
    double reference = bars[first].close();
    boolean previousTraded = true;
    for (int t = 0; t < length; t++) {
      SessionBar b = bars[t];
      if (t <= first) {
        x[t] = StrictMath.log(reference);
        if (t == first) {
          sigma[t] = parkinson(b);
          value[t] = (double) b.volume() * b.close();
        }
        continue;
      }
      double base = x[t - 1];
      if (dividendOn[t] > 0 && dividendOn[t] < reference) {
        yield[t] = dividendOn[t] / reference;
        base += Math.log1p(-yield[t]);
        reference -= dividendOn[t];
      }
      if (!isTraded(b)) {
        x[t] = base;
        previousTraded = false;
        continue;
      }
      double r = StrictMath.log(b.close() / reference);
      // The close must lie within the session's static thresholds (on the price, one tick at least).
      double[] limits = band(reference, staticLimit[t]);
      boolean corporateAction = previousTraded
          && (r > Math.log(limits[1] / reference) + LIMIT_TOLERANCE
              || r < Math.log(limits[0] / reference) - LIMIT_TOLERANCE);
      if (!corporateAction && mode[t] == TWO_FIXINGS && b.high() > b.low()) {
        // Two fixings, two prices: the close is the second, the other end of the range the first.
        firstFixing[t] = StrictMath.log((double) (b.close() == b.high() ? b.low() : b.high()) / b.close());
      }
      x[t] = base + (corporateAction ? 0 : r);
      sigma[t] = corporateAction ? 0 : parkinson(b);
      traded[t] = corporateAction ? 0 : 1;
      corporate[t] = corporateAction ? 1 : 0;
      value[t] = (double) b.volume() * b.close();
      reference = b.close();
      previousTraded = true;
    }
    // Back-adjustment: the last close is the real last price (corporate actions scale the sessions before them).
    double shift = StrictMath.log(reference) - x[length - 1];
    double[] listed = new double[length];
    for (int t = 0; t < length; t++) listed[t] = bars[t] != null && bars[t].close() > 0 && corporate[t] == 0 ? 1 : 0;
    for (int t = 0; t < length; t++) x[t] += shift;
    return new double[][] {x, sigma, traded, corporate, kappa(x, value, yield), yield, mode, staticLimit,
        firstFixing, {first}, meanVolume(x, value), listed};
  }

  /**
   * κ = Y·σ/√V per session, from the {@value #IMPACT_WINDOW} sessions before it (the calendar is a loop, and the
   * first session of a loop has a zero return): σ = standard deviation of the daily log-returns, V = mean daily volume
   * in back-adjusted shares (traded value / adjusted price, so splits and free shares do not distort it). A window
   * without trades or without price changes takes the whole-sample value.
   */
  static double[] kappa(double[] x, double[] value) {
    return kappa(x, value, new double[x.length]);
  }

  /** Same; the drop of the reference price on ex-dividend sessions is not a market return and is left out of σ. */
  static double[] kappa(double[] x, double[] value, double[] dividendYield) {
    int length = x.length;
    double[] r = new double[length];
    double[] shares = new double[length];
    for (int t = 0; t < length; t++) {
      r[t] = t == 0 ? 0 : x[t] - x[t - 1] - Math.log1p(-dividendYield[t]);
      shares[t] = value[t] / StrictMath.exp(x[t]);
    }
    double sigmaAll = std(r, 0, length);
    double volumeAll = Arrays.stream(shares).average().orElse(0);
    double[] kappa = new double[length];
    int w = Math.min(IMPACT_WINDOW, length - 1);
    for (int t = 0; t < length; t++) {
      double[] rw = new double[w];
      double v = 0;
      for (int k = 1; k <= w; k++) {
        int i = Math.floorMod(t - k, length);
        rw[k - 1] = r[i];
        v += shares[i];
      }
      double sigma = std(rw, 0, w);
      v /= w;
      if (sigma <= 0) sigma = sigmaAll;
      if (v <= 0) v = volumeAll;
      kappa[t] = sigma > 0 && v > 0 ? IMPACT_Y * sigma / Math.sqrt(v) : 0;
    }
    return kappa;
  }

  /**
   * V per session: the mean daily volume of the {@value #IMPACT_WINDOW} sessions before it, in back-adjusted shares,
   * the V of κ = Y·σ/√V (a window without trades takes the whole-sample mean).
   */
  static double[] meanVolume(double[] x, double[] value) {
    int length = x.length;
    double[] shares = new double[length];
    for (int t = 0; t < length; t++) shares[t] = value[t] / StrictMath.exp(x[t]);
    double volumeAll = Arrays.stream(shares).average().orElse(0);
    double[] out = new double[length];
    int w = Math.min(IMPACT_WINDOW, length - 1);
    for (int t = 0; t < length; t++) {
      double v = 0;
      for (int k = 1; k <= w; k++) v += shares[Math.floorMod(t - k, length)];
      v = w > 0 ? v / w : 0;
      out[t] = v > 0 ? v : volumeAll;
    }
    return out;
  }

  private static double std(double[] values, int from, int to) {
    int n = to - from;
    if (n < 2) return 0;
    double mean = 0;
    for (int i = from; i < to; i++) mean += values[i];
    mean /= n;
    double ss = 0;
    for (int i = from; i < to; i++) ss += (values[i] - mean) * (values[i] - mean);
    return Math.sqrt(ss / (n - 1));
  }

  private static boolean isTraded(SessionBar b) {
    return b != null && b.volume() > 0 && b.close() > 0;
  }

  private static double parkinson(SessionBar b) {
    if (b.low() <= 0 || b.high() <= b.low() || b.close() < b.low() || b.close() > b.high()) return 0;
    return StrictMath.log((double) b.high() / b.low()) / TWO_SQRT_LN2;
  }

  /**
   * FHT relative spread: for each calendar month with at least 10 sessions, z = share of sessions without a price
   * change, σ = standard deviation of the daily log-returns, S = 2σ·Φ⁻¹((1+z)/2); median over months. Corporate
   * actions are left out. NaN when no month qualifies.
   */
  static double fht(List<LocalDate> calendar, double[] x, double[] traded, double[] corporate) {
    return fht(calendar, x, traded, corporate, 0);
  }

  /** Same, on the sessions from {@code from} on. */
  static double fht(List<LocalDate> calendar, double[] x, double[] traded, double[] corporate, int from) {
    Map<YearMonth, List<Integer>> months = new LinkedHashMap<>();
    for (int t = Math.max(1, from); t < calendar.size(); t++) {
      if (corporate[t] == 1) continue;
      months.computeIfAbsent(YearMonth.from(calendar.get(t)), k -> new ArrayList<>()).add(t);
    }
    List<Double> values = new ArrayList<>();
    for (List<Integer> days : months.values()) {
      if (days.size() < 10) continue;
      double[] r = new double[days.size()];
      int zero = 0;
      for (int i = 0; i < r.length; i++) {
        int t = days.get(i);
        r[i] = x[t] - x[t - 1];
        if (traded[t] == 0 || r[i] == 0) zero++;
      }
      double z = (double) zero / r.length;
      double sd = sd(r);
      if (z > 0 && z < 1 && sd > 0) values.add(2 * sd * normalQuantile((1 + z) / 2));
    }
    return values.isEmpty() ? Double.NaN : median(values.stream().mapToDouble(Double::doubleValue).toArray());
  }

  private static double sd(double[] v) {
    double mean = 0;
    for (double a : v) mean += a;
    mean /= v.length;
    double ss = 0;
    for (double a : v) ss += (a - mean) * (a - mean);
    return v.length < 2 ? 0 : Math.sqrt(ss / (v.length - 1));
  }

  private static double median(double[] v) {
    double[] s = v.clone();
    Arrays.sort(s);
    int n = s.length;
    return n % 2 == 1 ? s[n / 2] : (s[n / 2 - 1] + s[n / 2]) / 2;
  }

  /** Φ⁻¹(p), Acklam's rational approximation (relative error below 1.2·10⁻⁹). */
  static double normalQuantile(double p) {
    double[] a = {-3.969683028665376e+01, 2.209460984245205e+02, -2.759285104469687e+02, 1.383577518672690e+02,
        -3.066479806614716e+01, 2.506628277459239e+00};
    double[] b = {-5.447609879822406e+01, 1.615858368580409e+02, -1.556989798598866e+02, 6.680131188771972e+01,
        -1.328068155288572e+01};
    double[] c = {-7.784894002430293e-03, -3.223964580411365e-01, -2.400758277161838e+00, -2.549732539343734e+00,
        4.374664141464968e+00, 2.938163982698783e+00};
    double[] d = {7.784695709041462e-03, 3.224671290700398e-01, 2.445134137142996e+00, 3.754408661907416e+00};
    double low = 0.02425;
    if (p <= 0 || p >= 1) throw new IllegalArgumentException("p must be in (0, 1)");
    if (p < low) {
      double q = Math.sqrt(-2 * Math.log(p));
      return (((((c[0] * q + c[1]) * q + c[2]) * q + c[3]) * q + c[4]) * q + c[5])
          / ((((d[0] * q + d[1]) * q + d[2]) * q + d[3]) * q + 1);
    }
    if (p > 1 - low) return -normalQuantile(1 - p);
    double q = p - 0.5;
    double r = q * q;
    return (((((a[0] * r + a[1]) * r + a[2]) * r + a[3]) * r + a[4]) * r + a[5]) * q
        / (((((b[0] * r + b[1]) * r + b[2]) * r + b[3]) * r + b[4]) * r + 1);
  }
}
