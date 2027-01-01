package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import com.pif.api.bonds.BondPricer;
import com.pif.api.bonds.BondPricer.Bond;
import com.pif.api.bonds.BondPricer.Curve;
import com.pif.api.bonds.BondPricer.CurvePoint;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Tunisian government bonds (BTA) on the game clock. A BTA trades among the Treasury's primary dealers (spécialistes
 * en valeurs du Trésor) far more than on the Bourse: a line trades on 0.6 % of the stored sessions, and the close of
 * the others is the last price carried forward. Its price here is the official curve of the replayed session instead:
 * the line's coupons and repayment discounted on that day's zero-coupon curve (Tunisie Clearing), settled J+2.
 * Measured on the 102 real BVMT trades of the 24 lines, 2022-2026: the curve price is within 0.0475 point of the
 * nominal of the traded price in the median, and the accrued interest the market paid (capital ÷ quantity − price) is
 * the exact/365 accrual to J+2 in the median to the millime.
 *
 * <ul>
 *   <li>Quote: clean price on the curve, plus accrued interest, ± a half-spread of {@link #HALF_SPREAD} of the capital
 *       owed (Mesuré: the median distance of the 102 trades to the curve). No impact: the player trades with a
 *       primary dealer quoting the curve (Conception, as the Direct room), market orders only.</li>
 *   <li>A coupon goes to whoever holds the line at the opening of the session whose settlement date reaches the coupon
 *       date: bought from then on, the line settles ex-coupon (its accrued interest restarts at the coupon date).</li>
 *   <li>At maturity the line is repaid at par with its last coupon, the same way.</li>
 *   <li>The replay plays 2022 to today in a loop; a bond's life is a run of real dates, so it is quoted in the first
 *       loop only. At the end of the loop a line still held is bought back at its last value (Conception).</li>
 * </ul>
 */
@Component
public class BtaMarket {

  /** Half-spread, share of the capital owed (Mesuré: median |traded − curve| of 102 trades, 0.0475 point). */
  public static final double HALF_SPREAD = 0.000475;
  /** Settlement lag in sessions (Mesuré on the trades: the accrued interest paid runs to J+2). */
  public static final int SETTLEMENT_SESSIONS = 2;
  /** A curve older than this is not used (a session without its curve is not quoted). */
  static final int CURVE_STALENESS_DAYS = 7;
  /** Platform units (millimes) per dinar. */
  static final double MILLIMES = 1000;
  private static final long DAY_MS = BUCKETS_PER_DAY * BUCKET_MS;
  private static final ObjectMapper JSON = new ObjectMapper();

  public static final Provenance PROVENANCE = new Provenance("pif-bta-curve-v1", "REPLAY", "TND",
      "BTA évalués sur la courbe zéro-coupon officielle de la séance rejouée (Tunisie Clearing), règlement J+2, "
          + "coupon couru exact/365, fourchette mesurée sur les transactions réelles.");

  /** A tradable line: its term sheet and where it comes from. */
  public record Line(String symbol, String name, Bond bond, LocalDate tradableFrom, String terms, String source) {}

  /** What a coupon, a repayment or the loop's end pays per bond (millimes), and when. */
  public record Event(Kind kind, Instant at, LocalDate session, LocalDate paymentDate, double coupon,
      double principal) {
    public enum Kind { COUPON, REDEMPTION, LOOP_END }
  }

  /** A line on one session: the replayed date, its settlement date and the valuation on that day's curve. */
  public record Day(LocalDate session, LocalDate settlement, BondPricer.Valuation valuation, LocalDate curveDate) {}

  private record State(Map<String, Line> lines, TreeMap<LocalDate, Curve> curves) {}

  private final MarketDataWarehouseRepository warehouse;
  private final BvmtReplay replay;
  private volatile State state;
  private final Map<String, Optional<Day>> days = new ConcurrentHashMap<>();

  @Autowired
  public BtaMarket(MarketDataWarehouseRepository warehouse, BvmtReplay replay) {
    this.warehouse = warehouse;
    this.replay = replay;
  }

  private BtaMarket(BvmtReplay replay, State state) {
    this.warehouse = null;
    this.replay = replay;
    this.state = state;
  }

  /** Fixed lines and curves on a replay, for tests. */
  public static BtaMarket of(BvmtReplay replay, List<Line> lines, Map<LocalDate, Curve> curves) {
    Map<String, Line> bySymbol = new LinkedHashMap<>();
    for (Line l : lines) bySymbol.put(l.symbol(), l);
    return new BtaMarket(replay, new State(bySymbol, new TreeMap<>(curves)));
  }

  /** No bonds (feeds built without them). */
  public static BtaMarket empty(BvmtReplay replay) {
    return of(replay, List.of(), Map.of());
  }

  private State state() {
    State s = state;
    if (s != null) return s;
    synchronized (this) {
      if (state == null) state = load();
      return state;
    }
  }

  private State load() {
    if (warehouse == null || !warehouse.tablesPresent()) return new State(Map.of(), new TreeMap<>());
    TreeMap<LocalDate, List<CurvePoint>> points = new TreeMap<>();
    for (var o : warehouse.tunisianCurve()) {
      points.computeIfAbsent(o.date(), k -> new ArrayList<>()).add(new CurvePoint(o.years(), o.rate()));
    }
    TreeMap<LocalDate, Curve> curves = new TreeMap<>();
    points.forEach((d, p) -> curves.put(d, new Curve(d, p)));
    Map<String, Line> lines = new LinkedHashMap<>();
    for (var row : warehouse.bondSheets()) {
      Line line = line(row.symbol(), row.name(), row.sheet());
      if (line != null) lines.put(line.symbol(), line);
    }
    return new State(lines, curves);
  }

  /** A line from its term sheet (metadata.bond), or null when the sheet is incomplete. */
  static Line line(String symbol, String name, String sheet) {
    try {
      JsonNode b = JSON.readTree(sheet);
      double nominal = b.path("nominal").asDouble(1000);
      double rate = b.path("couponRate").asDouble(Double.NaN);
      LocalDate maturity = LocalDate.parse(b.path("maturity").asString());
      LocalDate from = LocalDate.parse(b.path("tradableFrom").asString());
      String start = b.path("accrualStart").isString() ? b.path("accrualStart").asString() : null;
      if (Double.isNaN(rate)) return null;
      // Without a date de jouissance, the line is quoted from a coupon date on: a whole number of years back.
      Bond bond = start != null ? Bond.bta(nominal, rate, maturity, LocalDate.parse(start))
          : Bond.inFine(nominal, rate, maturity, Math.max(1, maturity.getYear() - from.getYear() + 1));
      return new Line(symbol, name == null ? symbol : name.strip(), bond, from, b.path("terms").asString(""),
          b.path("source").asString(""));
    } catch (RuntimeException e) {
      return null;
    }
  }

  public boolean supports(String symbol) {
    return symbol != null && state().lines().containsKey(symbol);
  }

  public Optional<Line> line(String symbol) {
    return Optional.ofNullable(symbol == null ? null : state().lines().get(symbol));
  }

  public List<Line> lines() {
    return List.copyOf(state().lines().values());
  }

  public Provenance provenance() {
    return PROVENANCE;
  }

  /** Index in the replay's calendar of game day {@code day}, or −1 outside the first loop and the history. */
  private int index(long day) {
    List<LocalDate> calendar = replay.history();
    if (calendar.isEmpty()) return -1;
    long first = replay.firstDay();
    int loopStart = (int) -first;
    int loopLength = calendar.size() - loopStart;
    if (day < first || day >= loopLength) return -1;
    return (int) (loopStart + day);
  }

  /** Settlement date of a trade in the session at {@code index}: two sessions later. */
  private LocalDate settlement(int index) {
    List<LocalDate> calendar = replay.history();
    if (index + SETTLEMENT_SESSIONS < calendar.size()) return calendar.get(index + SETTLEMENT_SESSIONS);
    LocalDate d = calendar.get(index);
    for (int n = 0; n < SETTLEMENT_SESSIONS; ) {
      d = d.plusDays(1);
      if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY) n++;
    }
    return d;
  }

  /** The line on game day {@code day}, when it is quoted: issued, not yet repaid, and the session has its curve. */
  public Optional<Day> day(String symbol, long day) {
    Line line = state().lines().get(symbol);
    int index = index(day);
    if (line == null || index < 0) return Optional.empty();
    return days.computeIfAbsent(symbol + "|" + index, k -> compute(line, index));
  }

  private Optional<Day> compute(Line line, int index) {
    LocalDate session = replay.history().get(index);
    LocalDate settlement = settlement(index);
    if (session.isBefore(line.tradableFrom()) || !settlement.isBefore(line.bond().maturity())) return Optional.empty();
    var curve = state().curves().floorEntry(session);
    if (curve == null || curve.getKey().plusDays(CURVE_STALENESS_DAYS).isBefore(session)) return Optional.empty();
    BondPricer.Valuation v = BondPricer.value(line.bond(), curve.getValue(), settlement);
    return Optional.of(new Day(session, settlement, v, curve.getKey()));
  }

  /** The line on the session in force at {@code at}. */
  public Optional<Day> dayAt(String symbol, Instant at) {
    return day(symbol, Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), DAY_MS));
  }

  private static long bucketOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
  }

  /** The quote of period {@code bucket}: dirty price per bond (millimes) ± the half-spread; null when not quoted. */
  private MarketQuote quoteAtBucket(String symbol, long bucket) {
    Optional<Day> d = day(symbol, Math.floorDiv(bucket, BUCKETS_PER_DAY));
    if (d.isEmpty()) return null;
    BondPricer.Valuation v = d.get().valuation();
    double dirty = Math.round(v.dirty() * MILLIMES);
    double half = Math.max(1, Math.round(HALF_SPREAD * v.outstanding() * MILLIMES));
    Instant asOf = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
    return new MarketQuote(symbol, asOf, dirty, dirty - half, dirty + half, BvmtReplay.FLAT_DEPTH);
  }

  public MarketQuote quote(String symbol, Instant at) {
    if (!supports(symbol) || at.isBefore(SIMULATION_EPOCH.plusMillis(replay.firstDay() * DAY_MS))) return null;
    return quoteAtBucket(symbol, bucketOf(at));
  }

  /** Every quote that came into force in (after, upTo], oldest first (sessions where the line is quoted). */
  public List<MarketQuote> quotesBetween(String symbol, Instant after, Instant upTo) {
    if (!supports(symbol)) return List.of();
    List<MarketQuote> out = new ArrayList<>();
    for (long b = bucketOf(after) + 1, last = bucketOf(upTo); b <= last; b++) {
      MarketQuote q = quoteAtBucket(symbol, b);
      if (q != null) out.add(q);
      else b = (Math.floorDiv(b, BUCKETS_PER_DAY) + 1) * BUCKETS_PER_DAY - 1; // the whole day is unquoted
    }
    return out;
  }

  /** Mids at the close of the sessions completed within [from, to] where the line was quoted, oldest first. */
  public List<PricePoint> dailyCloses(String symbol, Instant from, Instant to) {
    if (!supports(symbol)) return List.of();
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long first = (long) Math.ceil((double) (from.toEpochMilli() - epoch) / DAY_MS);
    long last = Math.floorDiv(to.toEpochMilli() - epoch, DAY_MS);
    List<PricePoint> out = new ArrayList<>();
    for (long d = Math.max(first, replay.firstDay() + 1); d <= last; d++) {
      MarketQuote q = quoteAtBucket(symbol, d * BUCKETS_PER_DAY - 1);
      if (q != null) out.add(new PricePoint(Instant.ofEpochMilli(epoch + d * DAY_MS), q.mid()));
    }
    return out;
  }

  /** Mids sampled every {@code every} periods within [from, to], where the line is quoted. */
  public List<PricePoint> intraday(String symbol, Instant from, Instant to, int every) {
    if (every < 1) throw new IllegalArgumentException("every must be a positive integer");
    if (!supports(symbol)) return List.of();
    List<PricePoint> out = new ArrayList<>();
    for (long b = bucketOf(from), last = bucketOf(to); b <= last; b += every) {
      MarketQuote q = quoteAtBucket(symbol, b);
      if (q != null) out.add(new PricePoint(q.asOf(), q.mid()));
    }
    return out;
  }

  /**
   * Coupons, repayment and the loop's end whose session opens in (after, upTo], oldest first. Each pays the holders at
   * the opening of that session: the first whose settlement date reaches the payment date.
   */
  public List<Event> events(String symbol, Instant after, Instant upTo) {
    Line line = state().lines().get(symbol);
    if (line == null || !upTo.isAfter(after) || replay.history().isEmpty()) return List.of();
    long epoch = SIMULATION_EPOCH.toEpochMilli();
    long first = Math.max(replay.firstDay() + 1, Math.floorDiv(after.toEpochMilli() - epoch, DAY_MS) + 1);
    long last = Math.floorDiv(upTo.toEpochMilli() - epoch, DAY_MS);
    int loopLength = replay.history().size() + (int) replay.firstDay();
    List<BondPricer.Flow> flows = BondPricer.schedule(line.bond());
    List<Event> out = new ArrayList<>();
    for (long d = first; d <= Math.min(last, loopLength); d++) {
      Instant at = Instant.ofEpochMilli(epoch + d * DAY_MS);
      if (d == loopLength) {
        // The first loop ends: the line still quoted on its last session is bought back at that value.
        day(symbol, d - 1).ifPresent(p -> out.add(new Event(Event.Kind.LOOP_END, at, p.session(), p.session(), 0,
            Math.round(p.valuation().dirty() * MILLIMES))));
        break;
      }
      int index = index(d);
      if (index < 1) continue;
      LocalDate before = settlement(index - 1);
      LocalDate now = settlement(index);
      LocalDate session = replay.history().get(index);
      if (session.isBefore(line.tradableFrom())) continue;
      for (BondPricer.Flow f : flows) {
        if (f.date().isAfter(before) && !f.date().isAfter(now)) {
          boolean repaid = f.date().equals(line.bond().maturity());
          out.add(new Event(repaid ? Event.Kind.REDEMPTION : Event.Kind.COUPON, at, session, f.date(),
              Math.round(f.coupon() * MILLIMES), Math.round(f.principal() * MILLIMES)));
        }
      }
    }
    return out;
  }

  /** Every session in [from, to] where the line is quoted (history and first loop), oldest first. */
  public List<Day> sessions(String symbol, LocalDate from, LocalDate to) {
    if (!supports(symbol)) return List.of();
    List<LocalDate> calendar = replay.history();
    long first = replay.firstDay();
    List<Day> out = new ArrayList<>();
    for (int i = 0; i < calendar.size(); i++) {
      LocalDate d = calendar.get(i);
      if ((from != null && d.isBefore(from)) || (to != null && d.isAfter(to))) continue;
      day(symbol, first + i).ifPresent(out::add);
    }
    return out;
  }

  /** Sessions of the history and first loop, for the screen: the replay's calendar. */
  public List<LocalDate> calendar() {
    return Collections.unmodifiableList(replay.history());
  }

  /** Clears the cached days (term sheets or curve reloaded). */
  public void reload() {
    synchronized (this) {
      state = warehouse == null ? state : null;
      days.clear();
    }
  }

  /** Term sheets for the screen, by symbol. */
  public Map<String, Line> bySymbol() {
    return new HashMap<>(state().lines());
  }
}
