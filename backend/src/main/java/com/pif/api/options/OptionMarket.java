package com.pif.api.options;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import com.pif.api.market.EodReplay;
import com.pif.api.market.MarketDataWarehouseRepository;
import com.pif.api.market.MarketQuote;
import com.pif.api.market.PriceFeed;
import com.pif.api.options.OptionPricer.Greeks;
import com.pif.api.options.OptionPricer.Right;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * European, cash-settled options on SPY, quoted on the game clock of the American replay (docs/CALIBRATION.md,
 * « Options sur SPY »). Every input is read at the eve of the replayed session, never on the day itself:
 * <ul>
 *   <li>σ = {@link #IV_TO_VIX} × the Cboe volatility term structure (VIX9D, VIX, VIX3M) interpolated in total
 *       variance at the option's horizon (Mesuré : ratio of SPY's ATM implied volatility to that curve, 2024-2026);</li>
 *   <li>r = the 3-month Treasury bill (FRED DTB3, discount basis) as a continuous rate (Mesuré);</li>
 *   <li>q = −ln(1 − 12-month SPY dividends / SPY close) (Mesuré).</li>
 * </ul>
 * The price of SPY is the replay's market price, never displaced by the player's own share trades: options are valued
 * and settled on the reference price, so a player cannot push SPY's close to cash in his calls.
 */
@Component
public class OptionMarket {

  public static final String UNDERLYING = "SPY";
  /** Shares per contract (OCC standard contract). Imposé. */
  public static final int MULTIPLIER = 100;
  /** Median of SPY's 30-day ATM implied volatility over the interpolated Cboe curve, 137 dates 2024-2026. Mesuré. */
  public static final double IV_TO_VIX = 0.838;
  /**
   * Commission per contract, in thousandths: 0.65 $, the public schedule of the large American online brokers
   * (Charles Schwab, Fidelity, Interactive Brokers « Fixed »). Imposé. The SEC's Section 31 fee is due on the premium
   * of a sale, as on a sale of shares.
   */
  public static final double COMMISSION_PER_CONTRACT = 650;
  /** Option price grid: one cent (SPY is in the penny interval program). Imposé. */
  public static final double TICK = 10;
  /** Listed expiries: the next three monthly expiries (3rd Friday). Conception. */
  public static final int EXPIRIES = 3;
  /** Strikes shown: every 5 $ within ±10 % of spot, a subset of the real 1 $ grid. Conception. */
  public static final double STRIKE_STEP = 5_000;
  public static final double STRIKE_RANGE = 0.10;
  /** Hours of a regular New York session: the part of a calendar day the options still have on the session's day. */
  static final double SESSION_HOURS = 6.5;
  static final int LAST = BUCKETS_PER_DAY - 1;

  /**
   * Half-spread quoted by the market maker, by option price (thousandths): median over 1 672 SPY contracts (14 to 100
   * days, strikes ±10 %) of the free indicative feed, 23/12/2026, SPY at {@link #SPREAD_SPOT}
   * (market-data/us/options/spreads_by_price_20261223.txt). Mesuré.
   */
  static final NavigableMap<Double, Double> HALF_SPREAD = Collections.unmodifiableNavigableMap(new TreeMap<>(Map.of(
      0.0, 5.0, 500.0, 10.0, 1_000.0, 10.0, 2_000.0, 25.0, 5_000.0, 25.0, 10_000.0, 75.0, 20_000.0, 775.0,
      50_000.0, 1_275.0)));

  /** SPY's price when the half-spreads were measured (thousandths). */
  static final double SPREAD_SPOT = 732_080;

  /**
   * The measured half-spread brought to the scale of the replayed price: an option's price is homogeneous of degree 1
   * in (S, K), C(λS, λK) = λ·C(S, K), so an option of price m at spot S is read in the table at m·S₀/S and its
   * half-spread scaled by S/S₀; never below half a tick (the grid of quotes).
   */
  static double halfSpread(double mid, double spot) {
    double scale = spot / SPREAD_SPOT;
    double measured = HALF_SPREAD.floorEntry(Math.max(0, mid) / scale).getValue();
    return Math.max(TICK / 2, measured * scale);
  }

  /** Days without an observation keep the last one (bond market closed on Columbus and Veterans Day). */
  public record Inputs(LocalDate session, LocalDate eve, double vix9d, double vix, double vix3m, double dtb3,
      double rate, double dividends12m, double eveClose, double dividendYield) {

    /** σ at a horizon of {@code days} calendar days. */
    public double sigma(double days) {
      return IV_TO_VIX * termStructure(days);
    }

    /** The Cboe curve at {@code days}: linear in total variance between 9, 30 and 93 calendar days, flat outside. */
    public double termStructure(double days) {
      double[] t = {9, 30, 93};
      double[] w = {sq(vix9d / 100) * 9, sq(vix / 100) * 30, sq(vix3m / 100) * 93};
      if (days <= t[0]) return vix9d / 100;
      if (days >= t[2]) return vix3m / 100;
      int i = days <= t[1] ? 0 : 1;
      double total = w[i] + (w[i + 1] - w[i]) * (days - t[i]) / (t[i + 1] - t[i]);
      return Math.sqrt(total / days);
    }

    private static double sq(double x) {
      return x * x;
    }
  }

  /** A contract: its expiry (game day and replayed date), right and strike (thousandths). */
  public record Contract(long expiryDay, LocalDate expiryDate, Right right, long strike) {
    private static final Pattern CODE = Pattern.compile("SPY(\\d{6})([CP])(\\d{8})");

    /** OCC symbology: root, expiry yymmdd, C/P, strike × 1000 on 8 digits (SPY190719C00290000). */
    public String code() {
      return String.format("SPY%s%c%08d", expiryDate.format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd")),
          right.code(), strike);
    }

    /** The game instant of the expiry session's closing auction, where the contract settles. */
    public Instant settlesAt() {
      return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (expiryDay * BUCKETS_PER_DAY + LAST) * BUCKET_MS);
    }

    static Optional<Matcher> parse(String code) {
      Matcher m = CODE.matcher(code == null ? "" : code.trim().toUpperCase());
      return m.matches() ? Optional.of(m) : Optional.empty();
    }
  }

  /** A quote of the market maker: the model price ± the measured half-spread, on the cent grid. */
  public record OptionQuote(Contract contract, Instant asOf, double spot, double days, double sigma, double rate,
      double dividendYield, Greeks greeks, double bid, double ask, double halfSpread, boolean tradable,
      String closedReason, Inputs inputs) {
    public double mid() {
      return greeks.price();
    }
  }

  private final Function<Instant, Optional<EodReplay.Session>> sessionAt;
  private final Function<Instant, MarketQuote> spotAt;
  private final java.util.function.Supplier<List<LocalDate>> calendar;
  private final java.util.function.Supplier<Data> loader;
  private volatile Data data;

  /** The measured series the model reads: Cboe curve, T-bill, SPY's real closes and dividends (thousandths). */
  record Data(TreeMap<LocalDate, Double> vix9d, TreeMap<LocalDate, Double> vix, TreeMap<LocalDate, Double> vix3m,
      TreeMap<LocalDate, Double> dtb3, TreeMap<LocalDate, Long> closes, TreeMap<LocalDate, Long> dividends) {
    boolean complete() {
      return !vix.isEmpty() && !vix9d.isEmpty() && !vix3m.isEmpty() && !dtb3.isEmpty() && !closes.isEmpty();
    }
  }

  @Autowired
  public OptionMarket(PriceFeed feed, MarketDataWarehouseRepository warehouse) {
    this(at -> feed.us().session(at), at -> feed.us().quote(UNDERLYING, at), () -> feed.us().calendar(),
        () -> new Data(warehouse.macroSeries("CBOE", "VIX9D"), warehouse.macroSeries("CBOE", "VIX"),
            warehouse.macroSeries("CBOE", "VIX3M"), warehouse.macroSeries("FRED", "DTB3"),
            warehouse.closes("ALPACA_SIP_EOD", UNDERLYING), warehouse.dividendsOf(UNDERLYING)));
  }

  OptionMarket(Function<Instant, Optional<EodReplay.Session>> sessionAt, Function<Instant, MarketQuote> spotAt,
      java.util.function.Supplier<List<LocalDate>> calendar, java.util.function.Supplier<Data> loader) {
    this.sessionAt = sessionAt;
    this.spotAt = spotAt;
    this.calendar = calendar;
    this.loader = loader;
  }

  private Data data() {
    Data d = data;
    if (d == null) {
      d = loader.get();
      data = d;
    }
    return d;
  }

  /** Whether the inputs are loaded (VIX, rates and SPY's closes in the market schema). */
  public boolean available() {
    return data().complete() && !calendar.get().isEmpty();
  }

  /** DTB3 is a discount yield on a 91-day bill: price 1 − d·91/360, continuous rate ln(1/price) / (91/365). */
  static double continuousRate(double dtb3Pct) {
    double price = 1 - dtb3Pct / 100 * 91 / 360;
    return Math.log(1 / price) / (91.0 / 365);
  }

  /** The inputs of the options quoted during the replayed session of {@code session}, read at its eve. */
  public Inputs inputs(LocalDate session) {
    Data d = data();
    LocalDate eve = d.closes.lowerKey(session);
    if (eve == null) throw new IllegalStateException("No SPY session before " + session);
    double close = d.closes.get(eve);
    long dividends = d.dividends.subMap(eve.minusDays(365), false, eve, true).values().stream()
        .mapToLong(Long::longValue).sum();
    double dtb3 = last(d.dtb3, eve);
    return new Inputs(session, eve, last(d.vix9d, eve), last(d.vix, eve), last(d.vix3m, eve), dtb3,
        continuousRate(dtb3), dividends, close, -Math.log(1 - dividends / close));
  }

  private static double last(TreeMap<LocalDate, Double> series, LocalDate on) {
    Map.Entry<LocalDate, Double> e = series.floorEntry(on);
    if (e == null) throw new IllegalStateException("No observation on or before " + on);
    return e.getValue();
  }

  /**
   * The monthly expiries listed at a replayed session: third Fridays after it (the session before when the market is
   * closed, e.g. Good Friday 19/04/2019), within the replay's calendar, as game days of the current loop.
   */
  public List<Contract> expiries(EodReplay.Session session) {
    List<LocalDate> cal = calendar.get();
    List<Contract> out = new ArrayList<>();
    LocalDate month = session.date().withDayOfMonth(1);
    for (int i = 0; i < 6 && out.size() < EXPIRIES; i++, month = month.plusMonths(1)) {
      LocalDate friday = month.with(TemporalAdjusters.dayOfWeekInMonth(3, DayOfWeek.FRIDAY));
      int index = Collections.binarySearch(cal, friday);
      if (index < 0) index = -index - 2; // the last session before it
      if (index < 0 || index >= cal.size() || index <= session.position()) continue;
      if (friday.isAfter(cal.get(cal.size() - 1))) break; // beyond the data: not listed
      long day = session.day() + (index - session.position());
      out.add(new Contract(day, cal.get(index), Right.CALL, 0));
    }
    return out;
  }

  /** The contract of a code, at its expiry ahead in the replay's current loop (empty when already past). */
  public Optional<Contract> contract(String code, Instant at) {
    Optional<Matcher> m = Contract.parse(code);
    Optional<EodReplay.Session> s = sessionAt.apply(at);
    if (m.isEmpty() || s.isEmpty()) return Optional.empty();
    LocalDate date = LocalDate.parse("20" + m.get().group(1), java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
    List<LocalDate> cal = calendar.get();
    int index = Collections.binarySearch(cal, date);
    if (index < 0) return Optional.empty();
    int position = s.get().position();
    // only expiries ahead in this loop of the replay are listed
    if (index < position) return Optional.empty();
    return Optional.of(new Contract(s.get().day() + (index - position), date, Right.of(m.get().group(2).charAt(0)),
        Long.parseLong(m.get().group(3))));
  }

  /** Calendar days left to the expiry's close: whole days, plus the rest of today's session in hours. */
  static double daysLeft(LocalDate session, int period, LocalDate expiry) {
    double rest = (double) (LAST - period) / LAST * SESSION_HOURS / 24;
    return ChronoUnit.DAYS.between(session, expiry) + rest;
  }

  public Optional<OptionQuote> quote(Contract c, Instant at) {
    Optional<EodReplay.Session> s = sessionAt.apply(at);
    if (s.isEmpty() || !available()) return Optional.empty();
    EodReplay.Session session = s.get();
    if (session.day() > c.expiryDay()) return Optional.empty();
    MarketQuote spot = spotAt.apply(at);
    if (spot == null) return Optional.empty();
    long bucket = Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
    int period = (int) (bucket - session.day() * BUCKETS_PER_DAY);
    Inputs in = inputs(session.date());
    double days = daysLeft(session.date(), period, c.expiryDate());
    double sigma = in.sigma(Math.max(days, 1e-9));
    Greeks g = OptionPricer.greeks(c.right(), spot.mid(), c.strike(), days / 365, in.rate(), in.dividendYield(),
        sigma);
    double half = halfSpread(g.price(), spot.mid());
    double bid = Math.max(0, Math.round((g.price() - half) / TICK) * TICK);
    double ask = Math.max(TICK, Math.round((g.price() + half) / TICK) * TICK);
    if (ask <= bid) ask = bid + TICK;
    MarketQuote.Phase phase = spot.book() == null ? MarketQuote.Phase.CONTINUOUS : spot.book().phase();
    String closed = null;
    if (period >= LAST && session.day() == c.expiryDay()) {
      closed = "Échéance : le contrat se règle au cours de clôture.";
    } else if (phase == MarketQuote.Phase.RESERVED || phase == MarketQuote.Phase.SUSPENDED) {
      closed = "Marché américain en pause (bande LULD ou coupe-circuit) : pas de cotation d'options.";
    } else if (phase != MarketQuote.Phase.CONTINUOUS) {
      closed = "SPY est au fixing : les options cotent pendant la séance continue.";
    }
    return Optional.of(new OptionQuote(c, spot.asOf(), spot.mid(), days, sigma, in.rate(), in.dividendYield(), g,
        bid, ask, half, closed == null, closed, in));
  }

  /** The chain at {@code at}: the listed expiries, each with its strikes (every 5 $, ±10 %), calls and puts. */
  public Optional<Chain> chain(Instant at) {
    Optional<EodReplay.Session> s = sessionAt.apply(at);
    MarketQuote spot = spotAt.apply(at);
    if (s.isEmpty() || spot == null || !available()) return Optional.empty();
    List<Chain.Expiry> expiries = new ArrayList<>();
    double lo = Math.ceil(spot.mid() * (1 - STRIKE_RANGE) / STRIKE_STEP) * STRIKE_STEP;
    double hi = Math.floor(spot.mid() * (1 + STRIKE_RANGE) / STRIKE_STEP) * STRIKE_STEP;
    for (Contract e : expiries(s.get())) {
      List<Chain.Row> rows = new ArrayList<>();
      for (double k = lo; k <= hi; k += STRIKE_STEP) {
        Contract call = new Contract(e.expiryDay(), e.expiryDate(), Right.CALL, (long) k);
        Contract put = new Contract(e.expiryDay(), e.expiryDate(), Right.PUT, (long) k);
        rows.add(new Chain.Row((long) k, quote(call, at).orElseThrow(), quote(put, at).orElseThrow()));
      }
      expiries.add(new Chain.Expiry(e.expiryDay(), e.expiryDate(), rows));
    }
    return Optional.of(new Chain(s.get().date(), spot, inputs(s.get().date()), expiries));
  }

  public record Chain(LocalDate session, MarketQuote spot, Inputs inputs, List<Expiry> expiries) {
    public record Expiry(long day, LocalDate date, List<Row> rows) {}

    public record Row(long strike, OptionQuote call, OptionQuote put) {}
  }

  /** SPY's reference close at the expiry session's closing auction: what a contract settles on. */
  public double settlementPrice(Contract c) {
    MarketQuote q = spotAt.apply(c.settlesAt());
    if (q == null) throw new IllegalStateException("No SPY close for " + c.code());
    return q.mid();
  }
}
