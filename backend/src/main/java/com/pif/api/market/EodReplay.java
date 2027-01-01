package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The common engine of the markets replayed from end-of-day sessions (Euronext Paris, the American markets): one real
 * session per game day, in a loop on the game clock; within a session an opening auction at the real open, a Brownian
 * bridge of the session's Parkinson volatility to the real close, a closing auction at the real close; price limits,
 * reservations and halts as each market's rules say (the hooks below); one tick of spread and the latent book of the
 * square-root law behind it. The subclasses give the source, the calendar, the units and the market's rules.
 */
public abstract class EodReplay {

  protected static final int LAST = BUCKETS_PER_DAY - 1;
  protected static final double TWO_SQRT_LN2 = 2 * Math.sqrt(Math.log(2));
  private static final ObjectMapper JSON = new ObjectMapper();

  /** One replayed instrument: log closes, opens and lows (adjusted), Parkinson σ, κ and V per session. */
  protected record Series(String name, MarketProfile profile, int band, boolean index, double[] x, double[] open,
      double[] sigma, double[] kappa, double[] volume, double loopReturn, double[] low) {}

  protected record Universe(List<LocalDate> calendar, Map<String, Series> bySymbol,
      Map<String, List<Map.Entry<LocalDate, Double>>> actions) {
    Universe(List<LocalDate> calendar, Map<String, Series> bySymbol) {
      this(calendar, bySymbol, Map.of());
    }
  }

  /** A session of the replay: game day, loop, position in the loop, date. */
  public record Session(long day, int loop, int position, LocalDate date) {}

  private final MarketDataWarehouseRepository warehouse;
  private volatile Universe universe;
  private final Map<String, double[]> paths = new ConcurrentHashMap<>();
  private final Map<String, Object[]> collars = new ConcurrentHashMap<>();

  protected EodReplay(MarketDataWarehouseRepository warehouse) {
    this.warehouse = warehouse;
  }

  // ------------------------------------------------------------------ what a market gives

  /** The warehouse source of the sessions. */
  protected abstract String source();

  /** The instrument whose sessions make the calendar (the index, or the fund that stands for it). */
  protected abstract String calendarSymbol();

  /** Stored price units per replayed unit (the platform's thousandths of the currency). */
  protected abstract double storedPerUnit();

  /** The prefix of the seeds of the intraday paths (a replay's paths never depend on another's). */
  protected abstract String seedPrefix();

  /** The rules of an instrument, from its metadata. */
  protected abstract MarketProfile profileOf(JsonNode meta, boolean index);

  /** The instrument's liquidity band for a price-dependent tick grid (6 when the market has a fixed tick). */
  protected int bandOf(JsonNode meta) {
    return 6;
  }

  public abstract Provenance provenance();

  /** A chance to review the series once built (data checks); the default keeps them as they are. */
  protected void review(List<LocalDate> calendar, Map<String, Series> series) {}

  /** The static limit at period {@code j}, a fraction around the static reference. */
  protected double staticBand(MarketProfile p, int j) {
    return p.staticContinuous();
  }

  /** The dynamic limit of continuous trading at period {@code j}, a fraction around the last price. */
  protected double dynamicBand(MarketProfile p, int j) {
    return p.dynamicContinuous();
  }

  /**
   * Whether the replayed path crosses a limit at period {@code j}: Euronext's collars, by default, the static one
   * around the reference, the dynamic one around the previous period's price.
   */
  protected boolean crosses(MarketProfile p, int j, double price, double previous, double reference) {
    return Math.abs(price / reference - 1) > staticBand(p, j) || Math.abs(price / previous - 1) > dynamicBand(p, j);
  }

  /**
   * The static reference in force at period {@code j}: by default (Euronext) the opening price, then each reopening
   * price.
   */
  protected double nextReference(int j, double reference, double price, double previous, boolean reopens) {
    return reopens ? price : reference;
  }

  /**
   * When the whole market is halted at this game day's period {@code j}: the first period of trading again (a
   * reopening auction), or -1 when it is not halted. None by default.
   */
  protected int haltedUntil(long day, int j) {
    return -1;
  }

  /** The bars and instruments of the source as the warehouse returns them (tests). */
  protected void fix(List<MarketDataWarehouseRepository.EodBar> bars,
      List<MarketDataWarehouseRepository.EodInstrument> instruments) {
    this.universe = build(bars, instruments);
  }

  protected Universe universe() {
    Universe u = universe;
    if (u != null) return u;
    synchronized (this) {
      if (universe == null) {
        universe = warehouse == null || !warehouse.tablesPresent() ? new Universe(List.of(), Map.of())
            : build(warehouse.eodBars(source()), warehouse.eodInstruments(source()));
      }
      return universe;
    }
  }

  Universe build(List<MarketDataWarehouseRepository.EodBar> bars,
      List<MarketDataWarehouseRepository.EodInstrument> instruments) {
    Map<String, TreeMap<LocalDate, MarketDataWarehouseRepository.EodBar>> bySymbol = new HashMap<>();
    for (var b : bars) bySymbol.computeIfAbsent(b.symbol(), k -> new TreeMap<>()).put(b.date(), b);
    // the calendar is the index's: a share's line of a session in progress (not in the index yet) is not read
    var indexBars = bySymbol.get(calendarSymbol());
    if (indexBars == null || indexBars.size() < 2) return new Universe(List.of(), Map.of());
    List<LocalDate> calendar = List.copyOf(new TreeSet<>(indexBars.keySet()));
    int length = calendar.size();
    Map<String, Series> out = new HashMap<>();
    Map<String, List<Map.Entry<LocalDate, Double>>> allActions = new HashMap<>();
    for (var ins : instruments) {
      var rows = bySymbol.get(ins.symbol());
      if (rows == null) continue;
      JsonNode meta = readJson(ins.metadata());
      boolean index = "INDEX".equalsIgnoreCase(ins.assetClass());
      MarketProfile profile = profileOf(meta, index);
      int band = bandOf(meta);
      // corporate actions: an action on date d scales every session before d by its factor
      List<Map.Entry<LocalDate, Double>> actions = new ArrayList<>();
      for (JsonNode a : meta.path("corporateActions")) {
        actions.add(Map.entry(LocalDate.parse(a.path("date").asText()), a.path("factor").asDouble(1)));
      }
      if (!actions.isEmpty()) allActions.put(ins.symbol(), List.copyOf(actions));
      double[] x = new double[length];
      double[] open = new double[length];
      double[] low = new double[length];
      double[] sigma = new double[length];
      double[] value = new double[length];
      double previous = Double.NaN;
      for (int t = 0; t < length; t++) {
        LocalDate d = calendar.get(t);
        double factor = 1;
        for (var a : actions) if (a.getKey().isAfter(d)) factor *= a.getValue();
        var b = rows.get(d);
        if (b == null || b.close() <= 0) {
          // no session for this instrument: it keeps its previous close
          x[t] = Double.isNaN(previous) ? Double.NaN : previous;
          open[t] = x[t];
          low[t] = x[t];
          continue;
        }
        x[t] = Math.log(b.close() * factor / storedPerUnit());
        open[t] = b.open() > 0 ? Math.log(b.open() * factor / storedPerUnit()) : x[t];
        low[t] = b.low() > 0 ? Math.log(b.low() * factor / storedPerUnit()) : Math.min(open[t], x[t]);
        sigma[t] = b.low() > 0 && b.high() > b.low() ? Math.log((double) b.high() / b.low()) / TWO_SQRT_LN2 : 0;
        value[t] = (double) b.volume() * b.close() / storedPerUnit();
        previous = x[t];
      }
      // sessions before the first one carry the first close back
      int first = 0;
      while (first < length && Double.isNaN(x[first])) first++;
      if (first == length) continue;
      for (int t = 0; t < first; t++) {
        x[t] = x[first];
        open[t] = x[first];
        low[t] = x[first];
      }
      double[] kappa = index ? new double[length] : BvmtReplay.kappa(x, value);
      double[] volume = index ? new double[length] : BvmtReplay.meanVolume(x, value);
      out.put(ins.symbol(), new Series(ins.name(), profile, band, index, x, open, sigma, kappa, volume,
          x[length - 1] - x[0], low));
    }
    review(calendar, out);
    return new Universe(calendar, Collections.unmodifiableMap(out), Map.copyOf(allActions));
  }

  private static JsonNode readJson(String text) {
    try {
      return JSON.readTree(text == null ? "{}" : text);
    } catch (Exception e) {
      return JSON.createObjectNode();
    }
  }

  // ------------------------------------------------------------------ what is replayed

  public boolean supports(String symbol) {
    return symbol != null && universe().bySymbol.containsKey(symbol);
  }

  /** The replayed instruments (ISIN), the index included. */
  public java.util.Set<String> symbols() {
    return Collections.unmodifiableSet(new TreeSet<>(universe().bySymbol.keySet()));
  }

  public List<LocalDate> calendar() {
    return universe().calendar;
  }

  public String name(String symbol) {
    return supports(symbol) ? universe().bySymbol.get(symbol).name() : null;
  }

  public MarketProfile profile(String symbol) {
    return supports(symbol) ? universe().bySymbol.get(symbol).profile() : null;
  }

  public int band(String symbol) {
    return supports(symbol) ? universe().bySymbol.get(symbol).band() : 6;
  }

  /**
   * The factor that puts a real session of {@code date} in the replayed prices: the product of the factors of the
   * corporate actions (splits, free shares) after it, 1 when there is none.
   */
  public double adjustment(String symbol, LocalDate date) {
    double factor = 1;
    for (var a : universe().actions().getOrDefault(symbol, List.of())) {
      if (a.getKey().isAfter(date)) factor *= a.getValue();
    }
    return factor;
  }

  public boolean isIndex(String symbol) {
    return supports(symbol) && universe().bySymbol.get(symbol).index();
  }

  /** The session replayed at {@code at}, if the replay has data and the clock has started. */
  public Optional<Session> session(Instant at) {
    Universe u = universe();
    long day = Math.floorDiv(bucketOf(at), BUCKETS_PER_DAY);
    if (u.calendar.isEmpty() || day < 0) return Optional.empty();
    int length = u.calendar.size();
    int position = (int) Math.floorMod(day, (long) length);
    return Optional.of(new Session(day, (int) (day / length), position, u.calendar.get(position)));
  }

  /** The session replayed at {@code at} in the shape of the BVMT replay's (shared views of a replayed quote). */
  public Optional<BvmtReplay.Session> sessionView(Instant at) {
    return session(at).map(s -> new BvmtReplay.Session(s.day(), s.loop(), s.position(), calendar().size(), s.date()));
  }

  /** Every quote that came into force in (after, upTo], oldest first. */
  public List<MarketQuote> quotesBetween(String symbol, Instant after, Instant upTo) {
    if (!supports(symbol)) return List.of();
    long first = Math.max(0, bucketOf(after) + 1);
    long last = bucketOf(upTo);
    List<MarketQuote> out = new ArrayList<>();
    for (long b = first; b <= last; b++) out.add(quote(symbol, instantOf(b)));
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
      // the close of game day d − 1 is its last period (closing auction)
      MarketQuote q = quote(symbol, instantOf(d * BUCKETS_PER_DAY - 1));
      out.add(new PricePoint(Instant.ofEpochMilli(epoch + d * dayMs), q.mid()));
    }
    return out;
  }

  /** Mids sampled every {@code every} quote periods within [from, to], oldest first. */
  public List<PricePoint> intraday(String symbol, Instant from, Instant to, int every) {
    if (every < 1) throw new IllegalArgumentException("every must be a positive integer");
    if (!supports(symbol)) return List.of();
    List<PricePoint> out = new ArrayList<>();
    for (long b = Math.max(0, bucketOf(from)); b <= bucketOf(to); b += every) {
      MarketQuote q = quote(symbol, instantOf(b));
      out.add(new PricePoint(q.asOf(), q.mid()));
    }
    return out;
  }

  /** Replayed sessions in one calendar year of the data. */
  public int sessionsInYear(int year) {
    return (int) calendar().stream().filter(d -> d.getYear() == year).count();
  }

  /**
   * Sessions of a full replayed year: the most sessions in one calendar year of the data (2025: 255). The PEA's five
   * years are counted in replayed sessions, one per game day. 252 when the replay has no data.
   */
  public int sessionsPerYear() {
    return calendar().stream().collect(java.util.stream.Collectors.groupingBy(LocalDate::getYear,
            java.util.stream.Collectors.counting())).values().stream().mapToInt(Long::intValue).max().orElse(252);
  }

  protected static Instant instantOf(long bucket) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
  }

  /**
   * The real sessions of {@code symbol} up to {@code until} included, oldest first. Ordinary dividends are not paid on
   * these markets of the desk, so none is given here.
   */
  public List<SessionClose> sessions(String symbol, LocalDate until) {
    if (!supports(symbol)) return List.of();
    Series s = universe().bySymbol.get(symbol);
    List<SessionClose> out = new ArrayList<>();
    for (int t = 0; t < s.x().length && !calendar().get(t).isAfter(until); t++) {
      out.add(new SessionClose(calendar().get(t), Math.exp(s.x()[t]), 0, s.kappa()[t], s.volume()[t], true));
    }
    return out;
  }

  /** The replayed log-price path of {@code symbol} on game {@code day} (null if it is not replayed). */
  protected double[] pathOf(String symbol, long day) {
    if (!supports(symbol) || day < 0) return null;
    Series s = universe().bySymbol.get(symbol);
    int length = s.x().length;
    int position = (int) Math.floorMod(day, (long) length);
    return path(symbol, s, day, position, Math.floorDiv(day, length) * s.loopReturn());
  }

  /**
   * The reference level of {@code symbol} at each quote period of game {@code day}, without any footprint: the opening
   * auction (period 0), the Brownian bridge, the closing auction (last period). Null when it is not replayed.
   */
  public double[] levels(String symbol, long day) {
    double[] path = pathOf(symbol, day);
    if (path == null) return null;
    double[] out = new double[path.length];
    for (int i = 0; i < path.length; i++) out[i] = Math.exp(path[i]);
    return out;
  }

  /** The Parkinson σ of the session replayed on game {@code day}: the bridge's volatility over the whole session. */
  public double sessionSigma(String symbol, long day) {
    if (!supports(symbol) || day < 0) return Double.NaN;
    Series s = universe().bySymbol.get(symbol);
    return s.sigma()[(int) Math.floorMod(day, (long) s.x().length)];
  }

  /** The replayed close of game {@code day} (its closing auction, loop shift included), without footprint. */
  public double close(String symbol, long day) {
    if (!supports(symbol) || day < 0) return Double.NaN;
    Series s = universe().bySymbol.get(symbol);
    int length = s.x().length;
    return Math.exp(s.x()[(int) Math.floorMod(day, (long) length)] + Math.floorDiv(day, length) * s.loopReturn());
  }

  /**
   * The log-return of {@code symbol} on each session of {@link #calendar()}; NaN on the first one and as long as the
   * instrument was not quoted yet (its first close is only carried back).
   */
  public double[] sessionReturns(String symbol) {
    double[] x = universe().bySymbol.get(symbol).x();
    int first = 0;
    while (first < x.length - 1 && x[first + 1] == x[0]) first++;
    double[] out = new double[x.length];
    for (int t = 0; t < x.length; t++) out[t] = t <= first ? Double.NaN : x[t] - x[t - 1];
    return out;
  }

  /** The market's log-return on each session: the index (or the fund that stands for it) of the calendar. */
  public double[] marketReturns() {
    return supports(calendarSymbol()) ? sessionReturns(calendarSymbol()) : new double[0];
  }

  /** The replayed date of game {@code day} (the calendar position of its loop). */
  public LocalDate dateOf(long day) {
    List<LocalDate> cal = calendar();
    return cal.isEmpty() || day < 0 ? null : cal.get((int) Math.floorMod(day, (long) cal.size()));
  }

  // ------------------------------------------------------------------ quotes

  /** The market quote at {@code at}. */
  public MarketQuote quote(String symbol, Instant at) {
    return quote(symbol, at, List.of());
  }

  /** The quote at {@code at} as seen by a portfolio with these footprints (its trades, the room's shocks). */
  public MarketQuote quote(String symbol, Instant at, List<BvmtReplay.Footprint> footprints) {
    long bucket = bucketOf(at);
    if (bucket < 0 || !supports(symbol)) return null;
    Series s = universe().bySymbol.get(symbol);
    int length = s.x().length;
    long day = Math.floorDiv(bucket, BUCKETS_PER_DAY);
    int j = (int) (bucket - day * BUCKETS_PER_DAY);
    int position = (int) Math.floorMod(day, (long) length);
    long loop = Math.floorDiv(day, length);
    double shift = loop * s.loopReturn();
    double[] path = path(symbol, s, day, position, shift);
    Object[] c = collars(symbol, s, day, path);
    boolean[] reopening = (boolean[]) c[0];
    double[] staticReference = (double[]) c[1];
    Instant asOf = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + bucket * BUCKET_MS);
    double displacement = BvmtReplay.displacement(footprints, asOf);
    double price = Math.exp(path[j]) * (1 + displacement);
    MarketProfile p = s.profile();
    if (s.index()) {
      // an index is not traded: its level, without a book
      return new MarketQuote(symbol, asOf, price, price, price, 0);
    }
    double tick = p.tickAt(Math.round(price), s.band());
    double last = Math.max(tick, Math.round(price / tick) * tick);
    double bid = Math.max(tick, Math.floor((price - tick / 2) / tick) * tick);
    double ask = bid + tick;
    double reference = staticReference[j] * (1 + displacement);
    double staticLower = reference * (1 - staticBand(p, j));
    double staticUpper = reference * (1 + staticBand(p, j));
    Instant reservedUntil = BvmtReplay.reservedUntil(footprints, at);
    int halt = haltedUntil(day, j);
    if (halt >= 0) {
      // the whole market is halted: orders wait for the reopening auction
      Instant reopens = instantOf(day * BUCKETS_PER_DAY + halt);
      if (reservedUntil == null || reservedUntil.isBefore(reopens)) reservedUntil = reopens;
    }
    MarketQuote.Phase phase;
    Instant opensAt = null;
    double dynamic;
    if (reservedUntil != null && asOf.isBefore(reservedUntil)) {
      phase = MarketQuote.Phase.RESERVED;
      long resumes = Math.ceilDiv(reservedUntil.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
      opensAt = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + resumes * BUCKET_MS);
      dynamic = p.dynamicAuction();
    } else if (j == 0 || j == LAST || reopening[j] || (j > 0 && haltedUntil(day, j - 1) == j)) {
      phase = MarketQuote.Phase.AUCTION;
      dynamic = p.dynamicAuction();
    } else {
      phase = MarketQuote.Phase.CONTINUOUS;
      dynamic = dynamicBand(p, j);
    }
    double low = Math.max(staticLower, Math.min(last * (1 - dynamic), bid));
    double high = Math.min(staticUpper, Math.max(last * (1 + dynamic), ask));
    var book = new MarketQuote.LatentBook(s.kappa()[position], low, high, last, phase, opensAt, staticLower,
        staticUpper, p, s.band());
    boolean atTouch = phase == MarketQuote.Phase.CONTINUOUS;
    double depth = Math.min(
        com.pif.api.finance.ExecutionRules.latentCapacity(com.pif.api.finance.OrderSide.BUY, atTouch ? ask : last,
            book.kappa(), high, tick),
        com.pif.api.finance.ExecutionRules.latentCapacity(com.pif.api.finance.OrderSide.SELL, atTouch ? bid : last,
            book.kappa(), low, tick));
    return new MarketQuote(symbol, asOf, (bid + ask) / 2.0, bid, ask, depth, book);
  }

  /**
   * The log price path of a session: the opening auction at the real open (period 0), a Brownian bridge of the
   * session's Parkinson σ to the real close at the closing auction (last period).
   */
  protected double[] path(String symbol, Series s, long day, int position, double shift) {
    String key = symbol + ":" + day;
    double[] cached = paths.get(key);
    if (cached != null) return cached;
    double from = s.open()[position] + shift;
    double to = s.x()[position] + shift;
    double sigma = s.sigma()[position];
    double[] path = new double[BUCKETS_PER_DAY];
    Rng rng = new Rng(Rng.seedFromString(seedPrefix() + ":" + symbol + ":" + day));
    double[] sums = new double[LAST + 1];
    for (int i = 1; i <= LAST; i++) sums[i] = sums[i - 1] + rng.normal();
    double scale = sigma / Math.sqrt(LAST);
    for (int i = 0; i <= LAST; i++) {
      double w = (double) i / LAST;
      path[i] = from + scale * (sums[i] - w * sums[LAST]) + w * (to - from);
    }
    if (paths.size() > 50_000) paths.clear();
    paths.put(key, path);
    return path;
  }

  /**
   * Where the replayed path crosses a collar, and the static reference in force at each period: the static collar
   * around the reference (the opening price, then each reopening price), the dynamic collar around the previous
   * period's price. A crossing makes the period a reopening auction and resets the static reference.
   */
  private Object[] collars(String symbol, Series s, long day, double[] path) {
    String key = symbol + ":" + day;
    Object[] cached = collars.get(key);
    if (cached != null) return cached;
    MarketProfile p = s.profile();
    boolean[] reopening = new boolean[BUCKETS_PER_DAY];
    double[] reference = new double[BUCKETS_PER_DAY];
    double ref = Math.exp(path[0]);
    reference[0] = ref;
    for (int i = 1; i < BUCKETS_PER_DAY; i++) {
      double price = Math.exp(path[i]);
      double previous = Math.exp(path[i - 1]);
      boolean reopens = crosses(p, i, price, previous, ref) && i < LAST;
      if (reopens) reopening[i] = true;
      ref = nextReference(i, ref, price, previous, reopens);
      reference[i] = ref;
    }
    Object[] out = {reopening, reference};
    if (collars.size() > 50_000) collars.clear();
    collars.put(key, out);
    return out;
  }

  protected static long bucketOf(Instant at) {
    return Math.floorDiv(at.toEpochMilli() - SIMULATION_EPOCH.toEpochMilli(), BUCKET_MS);
  }
}
