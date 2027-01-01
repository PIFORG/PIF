package com.pif.api.rooms;

import java.time.Instant;
import com.pif.api.market.BvmtReplay.Footprint;
import java.time.LocalDate;
import java.util.List;

/**
 * Thread-local simulation clock for room trading/valuation.
 * When set, warehouse quotes must be on or before this date (no look-ahead).
 */
public final class RoomQuoteContext {

  private static final ThreadLocal<LocalDate> AS_OF = new ThreadLocal<>();
  private static final ThreadLocal<RoomShock.RoomShocks> SHOCKS = new ThreadLocal<>();

  private RoomQuoteContext() {}

  public static void setAsOf(LocalDate date) {
    AS_OF.set(date);
  }

  public static LocalDate asOf() {
    return AS_OF.get();
  }

  /** Room time of a room replaying BVMT sessions: every price, order and fill of its portfolios is at this instant. */
  private static final ThreadLocal<Instant> NOW = new ThreadLocal<>();

  public static void setNow(Instant now) {
    NOW.set(now);
  }

  /** The room's game instant, or null outside a room replaying BVMT sessions. */
  public static Instant now() {
    return NOW.get();
  }

  /** The room's shocks by share, keyed by the share's code (rooms always bind them, possibly empty). */
  public static void setShocks(RoomShock.RoomShocks shocks) {
    SHOCKS.set(shocks);
  }

  /** The room's shocks on a share (its provider code): displacements every portfolio of the room sees. */
  public static List<Footprint> shocks(String providerSymbol) {
    RoomShock.RoomShocks shocks = SHOCKS.get();
    if (shocks == null || providerSymbol == null) return List.of();
    return shocks.on(providerSymbol);
  }

  /** A « Direct » room: American shares at their real price (last IEX trade), not on the game clock. */
  private static final ThreadLocal<Boolean> LIVE = new ThreadLocal<>();

  public static void setLive(boolean live) {
    if (live) LIVE.set(Boolean.TRUE);
    else LIVE.remove();
  }

  /** True while an action of a « Direct » room runs. */
  public static boolean live() {
    return Boolean.TRUE.equals(LIVE.get());
  }

  /**
   * The portfolio the running room action is about. The room service sets it once it has checked the caller's place in
   * the room (or for its own catch-up): a committee's shared portfolio is then reachable by every member of the
   * committee, not only by the one who opened it. Nothing outside the room service sets it.
   */
  private static final ThreadLocal<java.util.UUID> PORTFOLIO = new ThreadLocal<>();

  public static void setPortfolio(java.util.UUID portfolioId) {
    PORTFOLIO.set(portfolioId);
  }

  /** The room portfolio in play, or null outside a room action. */
  public static java.util.UUID portfolio() {
    return PORTFOLIO.get();
  }

  /** True while a room action runs. */
  public static boolean inRoom() {
    return SHOCKS.get() != null;
  }

  public static void clear() {
    AS_OF.remove();
    SHOCKS.remove();
    NOW.remove();
    LIVE.remove();
    PORTFOLIO.remove();
  }
}
