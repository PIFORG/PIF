package com.pif.api.market;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The prices that move on the game clock, by provider symbol: fictional instruments from
 * {@link SimulatedMarketProvider}, BVMT shares from {@link BvmtReplay}, Euronext Paris shares from
 * {@link EuronextReplay}, American shares from {@link UsReplay}. All share the same 5-minute quote periods, so a desk
 * order, a resting order and a chart read the same price at the same instant.
 */
@Component
public class PriceFeed {

  private final SimulatedMarketProvider simulator;
  private final BvmtReplay replay;
  private final EuronextReplay paris;
  private final UsReplay us;
  private final BtaMarket bonds;

  @org.springframework.beans.factory.annotation.Autowired
  public PriceFeed(SimulatedMarketProvider simulator, BvmtReplay replay, EuronextReplay paris, UsReplay us,
      BtaMarket bonds) {
    this.simulator = simulator;
    this.replay = replay;
    this.paris = paris;
    this.us = us;
    this.bonds = bonds;
  }

  /** A feed without Tunisian government bonds (tests built before them). */
  public PriceFeed(SimulatedMarketProvider simulator, BvmtReplay replay, EuronextReplay paris, UsReplay us) {
    this(simulator, replay, paris, us, BtaMarket.empty(replay));
  }

  /** A feed without the American markets (tests built before the American replay). */
  public PriceFeed(SimulatedMarketProvider simulator, BvmtReplay replay, EuronextReplay paris) {
    this(simulator, replay, paris, UsReplay.of(List.of(), List.of()));
  }

  /** A feed without Paris (tests built before the Euronext replay). */
  public PriceFeed(SimulatedMarketProvider simulator, BvmtReplay replay) {
    this(simulator, replay, EuronextReplay.of(List.of(), List.of()));
  }

  public EuronextReplay paris() {
    return paris;
  }

  public UsReplay us() {
    return us;
  }

  /** The BTA lines priced on the official curve of the replayed session. */
  public BtaMarket bonds() {
    return bonds;
  }

  /** True for a BTA line priced on the curve. */
  public boolean bond(String symbol) {
    return symbol != null && !simulator.supports(symbol) && bonds.supports(symbol);
  }

  /** The end-of-day replay (Paris, New York) of a real share, or null (fictional, BVMT, unknown). */
  private EodReplay eod(String symbol) {
    if (symbol == null || simulator.supports(symbol)) return null;
    if (paris.supports(symbol)) return paris;
    if (us.supports(symbol)) return us;
    return null;
  }

  /** The factor of the corporate actions after {@code date} (Paris, New York), 1 elsewhere. */
  public double adjustment(String symbol, java.time.LocalDate date) {
    EodReplay e = eod(symbol);
    return e == null ? 1 : e.adjustment(symbol, date);
  }

  /** True for a Euronext Paris share replayed on the game clock. */
  public boolean parisian(String symbol) {
    return eod(symbol) == paris;
  }

  /** True for an American share replayed on the game clock. */
  public boolean american(String symbol) {
    return eod(symbol) == us;
  }

  /**
   * The sessions of {@code symbol} the game has already shown at {@code at}, oldest first: up to the day before the one
   * its market is replaying, whose close is not known yet. None for a bond or a fictional instrument.
   */
  public List<SessionClose> knownSessions(String symbol, Instant at) {
    if (symbol == null || simulator.supports(symbol) || bond(symbol)) return List.of();
    var playing = session(symbol, at);
    if (playing.isEmpty()) return List.of();
    java.time.LocalDate until = playing.get().date().minusDays(1);
    EodReplay e = eod(symbol);
    return e != null ? e.sessions(symbol, until) : replay.sessions(symbol, until);
  }

  /** The replayed session of {@code symbol}'s market at {@code at} (BVMT unless it is a Paris or New York share). */
  public java.util.Optional<BvmtReplay.Session> session(String symbol, Instant at) {
    EodReplay e = eod(symbol);
    return e != null ? e.sessionView(at) : replay.session(at);
  }

  /** The country of {@code symbol}'s replayed session, as an adjective for "séance …". */
  public String place(String symbol) {
    EodReplay e = eod(symbol);
    return e == paris ? "française" : e == us ? "américaine" : "tunisienne";
  }

  public BvmtReplay replay() {
    return replay;
  }

  public boolean supports(String symbol) {
    return symbol != null && (simulator.supports(symbol) || replay.supports(symbol) || eod(symbol) != null
        || bond(symbol));
  }

  /** True for a real share replayed on the game clock. */
  public boolean replayed(String symbol) {
    return symbol != null && !simulator.supports(symbol)
        && (replay.supports(symbol) || eod(symbol) != null || bond(symbol));
  }

  public Provenance provenance(String symbol) {
    EodReplay e = eod(symbol);
    if (e != null) return e.provenance();
    if (bond(symbol)) return bonds.provenance();
    return replayed(symbol) ? replay.provenance() : simulator.provenance();
  }

  public Instant dataStart() {
    return simulator.dataStart();
  }

  public MarketQuote quote(String symbol, Instant at) {
    if (symbol == null) return null;
    if (simulator.supports(symbol)) return simulator.quote(symbol, at);
    EodReplay e = eod(symbol);
    if (e != null) return e.quote(symbol, at);
    if (bond(symbol)) return bonds.quote(symbol, at);
    return replay.supports(symbol) ? replay.quote(symbol, at) : null;
  }

  /** The quote as seen by a portfolio whose past trades on this instrument left these footprints. */
  public MarketQuote quote(String symbol, Instant at, List<BvmtReplay.Footprint> footprints) {
    if (symbol == null) return null;
    if (simulator.supports(symbol)) return simulator.quote(symbol, at, footprints);
    EodReplay e = eod(symbol);
    if (e != null) return e.quote(symbol, at, footprints);
    if (bond(symbol)) return bonds.quote(symbol, at);
    return replay.supports(symbol) ? replay.quote(symbol, at, footprints) : null;
  }

  /** Dividends of a replayed BVMT share detached in (after, upTo]; none elsewhere yet. */
  public List<BvmtReplay.Dividend> dividends(String symbol, Instant after, Instant upTo) {
    if (symbol == null || simulator.supports(symbol) || eod(symbol) != null || !replay.supports(symbol)) {
      return List.of();
    }
    return replay.dividends(symbol, after, upTo);
  }

  public List<MarketQuote> quotesBetween(String symbol, Instant after, Instant upTo) {
    if (symbol == null) return List.of();
    if (simulator.supports(symbol)) return simulator.quotesBetween(symbol, after, upTo);
    EodReplay e = eod(symbol);
    if (e != null) return e.quotesBetween(symbol, after, upTo);
    if (bond(symbol)) return bonds.quotesBetween(symbol, after, upTo);
    return replay.quotesBetween(symbol, after, upTo);
  }

  public List<PricePoint> dailyCloses(String symbol, Instant from, Instant to) {
    if (symbol == null) return List.of();
    if (simulator.supports(symbol)) return simulator.dailyCloses(symbol, from, to);
    EodReplay e = eod(symbol);
    if (e != null) return e.dailyCloses(symbol, from, to);
    if (bond(symbol)) return bonds.dailyCloses(symbol, from, to);
    return replay.dailyCloses(symbol, from, to);
  }

  public List<PricePoint> intraday(String symbol, Instant from, Instant to, int every) {
    if (symbol == null) return List.of();
    if (simulator.supports(symbol)) return simulator.intraday(symbol, from, to, every);
    EodReplay e = eod(symbol);
    if (e != null) return e.intraday(symbol, from, to, every);
    if (bond(symbol)) return bonds.intraday(symbol, from, to, every);
    return replay.intraday(symbol, from, to, every);
  }
}
