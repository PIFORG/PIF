package com.pif.api.market;

import com.pif.api.finance.Quote;
import java.time.Instant;

/**
 * A top-of-book quote in millimes, valid from {@code asOf} until the next quote of the same instrument.
 * {@code book} describes the liquidity behind the touch and the trading phase; {@link LatentBook#NONE} means a flat
 * book of {@code depth} units at the best price, always open.
 */
public record MarketQuote(String symbol, Instant asOf, double mid, double bid, double ask, double depth,
    LatentBook book) {

  /** Trading phase of the period (BVMT Règlement de parquet, 2 October 2023, art. 3 and 8.5). */
  public enum Phase {
    /** Continuous trading: orders walk the book at the bid/ask, within the dynamic thresholds. */
    CONTINUOUS,
    /** Opening, closing, fixing or reopening auction: every unit executes at one clearing price. */
    AUCTION,
    /** Share quoted by fixing, between two fixings: orders wait. */
    CLOSED,
    /** Share reserved after crossing a dynamic threshold: orders wait for the reopening auction. */
    RESERVED,
    /** Quotation suspended by the circuit breaker (art. 3.7): no order is accepted, cancellations are. */
    SUSPENDED
  }

  /**
   * Latent order book behind the touch (Tóth et al. 2011): the q-th share bought costs ask·(1 + κ√q), the q-th sold
   * fetches bid·(1 − κ√q), with κ = Y·σ/√V; in an auction every unit clears at last·(1 ± κ√Q). Executions stop at
   * [lower, upper] (millimes): the dynamic thresholds in force, within the session's static thresholds
   * [staticLower, staticUpper]. {@code last} is the last price (0 when unknown: the mid then stands for it);
   * {@code opensAt} is when a closed or reserved share can trade again. {@code market} holds the rules the
   * execution follows (tick, reservation); {@code band} is the share's liquidity band (1 to 6), which sets its tick on
   * a market with a price-dependent grid (MiFID II).
   */
  public record LatentBook(double kappa, double lower, double upper, double last, Phase phase, Instant opensAt,
      double staticLower, double staticUpper, MarketProfile market, int band) {
    public static final LatentBook NONE = new LatentBook(0, 0, Double.POSITIVE_INFINITY, 0, Phase.CONTINUOUS, null,
        0, Double.POSITIVE_INFINITY);

    /** A book on a market whose tick does not depend on the share's liquidity (one tick at every price). */
    public LatentBook(double kappa, double lower, double upper, double last, Phase phase, Instant opensAt,
        double staticLower, double staticUpper, MarketProfile market) {
      this(kappa, lower, upper, last, phase, opensAt, staticLower, staticUpper, market, 1);
    }

    /** The tick of an order at {@code price} (smallest price units), from the market's grid and the share's band. */
    public double tickAt(double price) {
      return market.tickAt(Math.round(price), band);
    }

    /** A book on the Tunisian market (the only market quoted on the game clock so far). */
    public LatentBook(double kappa, double lower, double upper, double last, Phase phase, Instant opensAt,
        double staticLower, double staticUpper) {
      this(kappa, lower, upper, last, phase, opensAt, staticLower, staticUpper, MarketProfile.TUNISIA);
    }

    /** A continuous book whose only bounds are the session's limits (tests, rooms). */
    public LatentBook(double kappa, double lower, double upper) {
      this(kappa, lower, upper, 0, Phase.CONTINUOUS, null, lower, upper);
    }

    public boolean flat() {
      return kappa <= 0;
    }

    /** Whether orders can execute in this period. */
    public boolean open() {
      return phase == Phase.CONTINUOUS || phase == Phase.AUCTION;
    }

    public boolean auction() {
      return phase == Phase.AUCTION;
    }
  }

  public MarketQuote(String symbol, Instant asOf, double mid, double bid, double ask, double depth) {
    this(symbol, asOf, mid, bid, ask, depth, LatentBook.NONE);
  }

  public Quote quote() {
    return new Quote(mid, bid, ask, depth);
  }

  /** Last traded price, or the mid when the book does not know it. */
  public double last() {
    return book.last() > 0 ? book.last() : mid;
  }

  /**
   * The same quote with every price multiplied by {@code factor} (rooms marking a fictional instrument): prices stay
   * whole millimes; κ and the depth are relative to the price and do not change.
   */
  public MarketQuote scaled(double factor) {
    if (factor == 1.0) return this;
    LatentBook b = book.flat() ? book : new LatentBook(book.kappa(), book.lower() * factor, book.upper() * factor,
        Math.round(book.last() * factor), book.phase(), book.opensAt(), book.staticLower() * factor,
        book.staticUpper() * factor, book.market(), book.band());
    return new MarketQuote(symbol, asOf, Math.max(1, Math.round(mid * factor)), Math.max(1, Math.round(bid * factor)),
        Math.max(1, Math.round(ask * factor)), depth, b);
  }

  public MarketQuote withSymbol(String newSymbol) {
    return new MarketQuote(newSymbol, asOf, mid, bid, ask, depth, book);
  }
}
