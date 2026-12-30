package com.pif.api.turbos;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import com.pif.api.market.EodReplay;
import com.pif.api.market.EuronextReplay;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.PriceFeed;
import com.pif.api.market.Rng;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Turbos infinis BEST on the CAC 40, issued each replayed session by a simulated issuer and quoted on the game clock
 * of the Paris replay (docs/CALIBRATION.md, « Turbos sur le CAC 40 »; measures in market-data/euronext/turbos/MESURES.md):
 * <ul>
 *   <li>price of a call = (S − K) / parity + gap premium, of a put (K − S) / parity + gap premium (Imposé: issuers'
 *       brochures); the premium by distance to the barrier is the median of the four issuers' quotes (Mesuré);</li>
 *   <li>the strike moves each session by the financing cost, €STR + margin for a call, €STR − margin for a put, over
 *       the calendar days on a 360 basis (Imposé), the margin measured on the issues of December 2026 (Mesuré); on an
 *       ex-dividend session it falls by the index's gross dividend points, read in the CAC 40 GR (Conception: the
 *       issuers « integrate » the dividends, the turbo's price does not move on the detachment);</li>
 *   <li>barrier = strike: touched, the turbo is knocked out and worth 0 (Imposé). The index is watched on the replayed
 *       path at every quote period and, between two periods, with the exact crossing probability of the Brownian
 *       bridge the path is drawn from; at the open, against the opening auction (the gap of the night).</li>
 * </ul>
 * Amounts are in thousandths of a euro; the index in thousandths of a point (1 point = 1 € before parity).
 */
@Component
public class TurboMarket {

  public static final String UNDERLYING = EuronextReplay.INDEX;
  /** Turbos per index point: 100 for every product read (262 product sheets). Mesuré. */
  public static final int PARITY = 100;
  /** Price grid: one cent. Imposé (issuers' quotes). */
  public static final double TICK = 10;
  /** Spread: 0.01 €, the median of 1 459 products quoted with a bid and an ask. Mesuré. */
  public static final double SPREAD = 10;
  /** Strikes of an issue: every 5 points (Société Générale's grid). Mesuré. */
  public static final double GRID = 5_000;
  /** The day's issue: strikes from 1 % to 50 % away from the opening level. Conception (real range up to ~65 %). */
  public static final double MIN_DISTANCE = 0.01;
  public static final double MAX_DISTANCE = 0.50;
  /** Financing margin over €STR: median of four issues, 4.78 %, 4.43 %, 4.66 % (calls) and 4.25 % (put). Mesuré. */
  public static final double MARGIN = 0.0455;
  /** A dividend day of the index: more than half a point (the noise of the GR ratio is 0.004 point). Mesuré. */
  static final double DIVIDEND_THRESHOLD_POINTS = 0.5;
  static final int LAST = BUCKETS_PER_DAY - 1;
  private static final String SEED = "pif-turbo-barrier-v1";

  /**
   * Gap premium in % of the index by distance to the barrier: medians of SG, BNP, Goldman Sachs and Vontobel on
   * 23/12/2026 (MESURES.md), placed at the middle of their distance band and joined linearly so that the price does
   * not jump when a distance crosses a band (Conception); flat below 1.5 % and beyond 12 %.
   */
  static final double[][] GAP = {
      {0.015, 0.0018}, {0.025, 0.0017}, {0.040, 0.0012}, {0.065, 0.00084}, {0.100, 0.00069}, {0.120, 0.00058}};

  static double gapRate(double distance) {
    if (distance <= GAP[0][0]) return GAP[0][1];
    for (int i = 1; i < GAP.length; i++) {
      if (distance <= GAP[i][0]) {
        double w = (distance - GAP[i - 1][0]) / (GAP[i][0] - GAP[i - 1][0]);
        return GAP[i - 1][1] + w * (GAP[i][1] - GAP[i - 1][1]);
      }
    }
    return GAP[GAP.length - 1][1];
  }

  public enum Side {
    CALL('C'),
    PUT('P');

    private final char code;

    Side(char code) {
      this.code = code;
    }

    public char code() {
      return code;
    }

    public static Side of(char c) {
      return c == 'C' ? CALL : c == 'P' ? PUT : null;
    }
  }

  /** A product: side, game day of its issue (and replayed date), initial strike on the grid (thousandths of point). */
  public record Product(Side side, long issueDay, LocalDate issueDate, long initialStrike) {
    private static final Pattern CODE = Pattern.compile("TCAC-([CP])-(\\d{1,7})-(\\d{1,6})");

    /** TCAC-C-812-8240: side, issue game day, initial strike in points. */
    public String code() {
      return "TCAC-" + side.code() + "-" + issueDay + "-" + initialStrike / 1_000;
    }

    static Optional<Matcher> parse(String code) {
      Matcher m = CODE.matcher(code == null ? "" : code.trim().toUpperCase());
      return m.matches() ? Optional.of(m) : Optional.empty();
    }
  }

  /** A quote of the issuer, or the knock-out of the product (worth 0 from then on). */
  public record TurboQuote(Product product, Instant asOf, double index, double strike, double distance,
      double intrinsic, double gap, double mid, double bid, double ask, double leverage, double rate,
      boolean tradable, String closedReason, Instant knockedOutAt) {
    public boolean knockedOut() {
      return knockedOutAt != null;
    }
  }

  /** What the issuer needs of the index: the replayed sessions, their path and volatility. */
  public interface Index {
    Optional<EodReplay.Session> session(Instant at);

    /** Level at each quote period of game {@code day} (thousandths of point). */
    double[] levels(long day);

    /** Parkinson σ of the session: the volatility of the bridge over the whole session. */
    double sigma(long day);

    LocalDate dateOf(long day);
  }

  /** The measured inputs: €STR (percent, by date) and the index's dividend fraction δ by ex-date. */
  record Data(TreeMap<LocalDate, Double> estr, Map<LocalDate, Double> dividends) {
    boolean complete() {
      return !estr.isEmpty();
    }
  }

  private final Index index;
  private final java.util.function.Supplier<Data> loader;
  private volatile Data data;
  /** Strikes of each product by session since its issue: deterministic, so kept. */
  private final Map<String, double[]> strikes = new ConcurrentHashMap<>();
  /** Knock-out scans: the bucket scanned through and the knock-out found. */
  private final Map<String, long[]> scans = new ConcurrentHashMap<>();
  private final Map<Long, double[]> uniforms = new ConcurrentHashMap<>();

  @Autowired
  public TurboMarket(PriceFeed feed, MarketDataWarehouseRepository warehouse) {
    this(indexOf(feed.paris()), () -> new Data(warehouse.macroSeries("ECB", "ESTR"),
        dividendFractions(warehouse.macroSeries("EURONEXT_EOD", "CAC40_GR"),
            warehouse.closes(EuronextReplay.SOURCE, UNDERLYING), 10_000)));
  }

  TurboMarket(Index index, java.util.function.Supplier<Data> loader) {
    this.index = index;
    this.loader = loader;
  }

  static Index indexOf(EuronextReplay paris) {
    return new Index() {
      @Override
      public Optional<EodReplay.Session> session(Instant at) {
        return paris.session(at);
      }

      @Override
      public double[] levels(long day) {
        return paris.levels(UNDERLYING, day);
      }

      @Override
      public double sigma(long day) {
        return paris.sessionSigma(UNDERLYING, day);
      }

      @Override
      public LocalDate dateOf(long day) {
        return paris.dateOf(day);
      }
    };
  }

  /**
   * δ(t) = GR(t)/GR(t−1) − P(t)/P(t−1): the index's gross dividends of session t as a fraction of the eve's close
   * (the gross-return index reinvests them, the price index does not). Kept on the days above half a point.
   */
  static Map<LocalDate, Double> dividendFractions(TreeMap<LocalDate, Double> gr, TreeMap<LocalDate, Long> closes,
      double storedPerPoint) {
    Map<LocalDate, Double> out = new java.util.HashMap<>();
    for (Map.Entry<LocalDate, Long> e : closes.entrySet()) {
      LocalDate eve = closes.lowerKey(e.getKey());
      if (eve == null || !gr.containsKey(eve) || !gr.containsKey(e.getKey())) continue;
      double previous = closes.get(eve);
      double delta = gr.get(e.getKey()) / gr.get(eve) - e.getValue() / previous;
      if (delta * previous / storedPerPoint > DIVIDEND_THRESHOLD_POINTS) out.put(e.getKey(), delta);
    }
    return out;
  }

  private Data data() {
    Data d = data;
    if (d == null) {
      d = loader.get();
      data = d;
    }
    return d;
  }

  /** Whether the inputs are loaded (€STR in the market schema, the Paris replay). */
  public boolean available() {
    return data().complete() && index.dateOf(0) != null;
  }

  // ------------------------------------------------------------------ strike

  /** €STR (as a fraction) published on or before {@code on}. */
  public double estrOn(LocalDate on) {
    Map.Entry<LocalDate, Double> e = data().estr.floorEntry(on);
    if (e == null) e = data().estr.firstEntry();
    return e.getValue() / 100;
  }

  /** The financing rate of a session: €STR of the eve + margin for a call, − margin for a put. */
  double carry(Side side, long day) {
    double rate = estrOn(index.dateOf(day - 1));
    return side == Side.CALL ? rate + MARGIN : rate - MARGIN;
  }

  /** Calendar days financed by session {@code day}: since the eve's session; 1 across the replay's loop. */
  long financedDays(long day) {
    long days = ChronoUnit.DAYS.between(index.dateOf(day - 1), index.dateOf(day));
    return days > 0 ? days : 1;
  }

  /** The index's dividend points on session {@code day}, in thousandths of point: δ × the eve's replayed close. */
  double dividendPoints(long day) {
    Double delta = data().dividends.get(index.dateOf(day));
    if (delta == null || day <= 0) return 0;
    double[] eve = index.levels(day - 1);
    return delta * eve[eve.length - 1];
  }

  /** The strike in force during session {@code day} (thousandths of point). */
  public double strike(Product p, long day) {
    if (day <= p.issueDay()) return p.initialStrike();
    int offset = (int) (day - p.issueDay());
    double[] known = strikes.get(p.code());
    if (known != null && known.length > offset) return known[offset];
    double[] grown = new double[Math.max(offset + 1, known == null ? 0 : known.length * 2)];
    int from = 1;
    if (known != null) {
      System.arraycopy(known, 0, grown, 0, known.length);
      from = known.length;
    } else {
      grown[0] = p.initialStrike();
    }
    for (int i = from; i < grown.length; i++) {
      long d = p.issueDay() + i;
      grown[i] = grown[i - 1] * (1 + carry(p.side(), d) * financedDays(d) / 360) - dividendPoints(d);
    }
    if (strikes.size() > 20_000) strikes.clear();
    strikes.put(p.code(), grown);
    return grown[offset];
  }

  // ------------------------------------------------------------------ barrier

  private static boolean beyond(Side side, double level, double barrier) {
    return side == Side.CALL ? level <= barrier : level >= barrier;
  }

  /**
   * Probability that a Brownian bridge of variance {@code v} (log) between two levels on the same side of the barrier
   * touches it: exp(−2 (x₀ − b)(x₁ − b) / v) (Karatzas and Shreve, Brownian Motion and Stochastic Calculus, 1991).
   */
  static double crossing(double level0, double level1, double barrier, double v) {
    if (!(v > 0)) return 0;
    double a = Math.log(level0 / barrier);
    double b = Math.log(level1 / barrier);
    if (a * b <= 0) return 1;
    return Math.exp(-2 * a * b / v);
  }

  /** One uniform per quote period and session, the same for every product: a closer barrier is touched first. */
  private double[] uniforms(long day) {
    return uniforms.computeIfAbsent(day, d -> {
      if (uniforms.size() > 5_000) uniforms.clear();
      Rng rng = new Rng(Rng.seedFromString(SEED + ":" + d));
      double[] u = new double[BUCKETS_PER_DAY];
      for (int i = 0; i < u.length; i++) u[i] = rng.uniform();
      return u;
    });
  }

  static long bucketOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
  }

  static Instant instantOf(long bucket) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
  }

  /**
   * The quote period at which the product is knocked out, if it is by {@code at}: at an open beyond the barrier, at a
   * period whose level is beyond it, or at the end of an interval whose bridge touches it (a seeded uniform below the
   * crossing probability).
   */
  public Optional<Instant> knockOut(Product p, Instant at) {
    long to = bucketOf(at);
    long start = p.issueDay() * BUCKETS_PER_DAY;
    if (to <= start) return Optional.empty();
    long[] scan = scans.get(p.code());
    if (scan != null && scan[1] >= 0) {
      return scan[1] <= to ? Optional.of(instantOf(scan[1])) : Optional.empty();
    }
    // every period up to `from` is checked: the issue's open needs none (the strikes are 1 % away from it)
    long from = scan == null ? start : scan[0];
    if (from >= to) return Optional.empty();
    long found = -1;
    outer:
    for (long day = Math.floorDiv(from + 1, BUCKETS_PER_DAY); day * BUCKETS_PER_DAY <= to; day++) {
      double[] levels = index.levels(day);
      if (levels == null) break;
      double barrier = strike(p, day);
      double sigma = index.sigma(day);
      double v = sigma * sigma / LAST;
      double[] u = uniforms(day);
      long base = day * BUCKETS_PER_DAY;
      int first = (int) Math.max(0, from + 1 - base);
      int last = (int) Math.min(LAST, to - base);
      for (int j = first; j <= last; j++) {
        // the open: the night's gap, no path between the eve's close and it (the index is not computed)
        boolean touched = j == 0 ? beyond(p.side(), levels[0], barrier)
            : beyond(p.side(), levels[j], barrier) || u[j] < crossing(levels[j - 1], levels[j], barrier, v);
        if (touched) {
          found = base + j;
          break outer;
        }
      }
    }
    if (scans.size() > 20_000) scans.clear();
    scans.put(p.code(), new long[] {found >= 0 ? found : to, found});
    return found >= 0 && found <= to ? Optional.of(instantOf(found)) : Optional.empty();
  }

  // ------------------------------------------------------------------ quotes

  /** The product of a code, if it is issued by {@code at}. */
  public Optional<Product> product(String code, Instant at) {
    Optional<Matcher> m = Product.parse(code);
    Optional<EodReplay.Session> s = index.session(at);
    if (m.isEmpty() || s.isEmpty()) return Optional.empty();
    long day = Long.parseLong(m.get().group(2));
    if (day > s.get().day()) return Optional.empty();
    return Optional.of(new Product(Side.of(m.get().group(1).charAt(0)), day, index.dateOf(day),
        Long.parseLong(m.get().group(3)) * 1_000));
  }

  /** Whether {@code p} belongs to the issue of session {@code day}: on the grid, 1 % to 50 % from the open. */
  public boolean issuedOn(Product p, long day) {
    if (p.issueDay() != day || p.initialStrike() % (long) GRID != 0) return false;
    double[] levels = index.levels(day);
    if (levels == null) return false;
    double open = levels[0];
    double distance = p.side() == Side.CALL ? 1 - p.initialStrike() / open : p.initialStrike() / open - 1;
    return distance >= MIN_DISTANCE - 1e-12 && distance <= MAX_DISTANCE + 1e-12;
  }

  /** The issue of the session replayed at {@code at}: calls below the open, puts above, every 5 points. */
  public List<Product> issue(Instant at, Side side) {
    Optional<EodReplay.Session> s = index.session(at);
    List<Product> out = new ArrayList<>();
    if (s.isEmpty()) return out;
    long day = s.get().day();
    double[] levels = index.levels(day);
    if (levels == null) return out;
    double open = levels[0];
    double lo = side == Side.CALL ? open * (1 - MAX_DISTANCE) : open * (1 + MIN_DISTANCE);
    double hi = side == Side.CALL ? open * (1 - MIN_DISTANCE) : open * (1 + MAX_DISTANCE);
    for (double k = Math.ceil(lo / GRID) * GRID; k <= hi; k += GRID) {
      out.add(new Product(side, day, s.get().date(), (long) k));
    }
    if (side == Side.CALL) java.util.Collections.reverse(out); // nearest first
    return out;
  }

  public Optional<TurboQuote> quote(Product p, Instant at) {
    Optional<EodReplay.Session> s = index.session(at);
    if (s.isEmpty() || !available()) return Optional.empty();
    long day = s.get().day();
    if (day < p.issueDay()) return Optional.empty();
    long bucket = bucketOf(at);
    int period = (int) (bucket - day * BUCKETS_PER_DAY);
    Instant asOf = instantOf(bucket);
    double[] levels = index.levels(day);
    if (levels == null) return Optional.empty();
    double level = levels[period];
    double k = strike(p, day);
    double rate = day > p.issueDay() ? carry(p.side(), day) : carry(p.side(), day + 1);
    Optional<Instant> ko = knockOut(p, at);
    if (ko.isPresent()) {
      return Optional.of(new TurboQuote(p, asOf, level, k, 0, 0, 0, 0, 0, 0, 0, rate, false,
          "Barrière touchée : le turbo est désactivé et ne vaut plus rien.", ko.get()));
    }
    double distance = p.side() == Side.CALL ? (level - k) / level : (k - level) / level;
    double intrinsic = (p.side() == Side.CALL ? level - k : k - level) / PARITY;
    double gap = gapRate(distance) * level / PARITY;
    double mid = intrinsic + gap;
    // the spread around the price, on the cent grid: bid ≤ mid ≤ ask
    double bid = Math.max(0, Math.round((mid - SPREAD / 2) / TICK) * TICK);
    double ask = bid + SPREAD;
    String closed = null;
    if (period == 0) {
      closed = "Fixing d'ouverture du CAC 40 : les turbos se traitent pendant la séance continue.";
    } else if (period >= LAST) {
      closed = "Fixing de clôture du CAC 40 : les turbos se traitent pendant la séance continue.";
    }
    double leverage = level / PARITY / ask;
    return Optional.of(new TurboQuote(p, asOf, level, k, distance, intrinsic, gap, mid, bid, ask, leverage, rate,
        closed == null, closed, null));
  }
}
