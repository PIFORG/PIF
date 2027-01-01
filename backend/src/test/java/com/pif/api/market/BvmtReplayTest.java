package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.pif.api.market.BvmtReplay.SessionBar;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BvmtReplayTest {

  private static final long DAY_MS = BUCKET_MS * BUCKETS_PER_DAY;

  /** 60 weekday sessions; LIQ trades every day and rises 20 %, THIN trades one day in three at a single price. */
  private static final List<LocalDate> CALENDAR = weekdays(LocalDate.of(2024, 1, 1), 60);

  private static BvmtReplay replay() {
    List<SessionBar> liquid = new ArrayList<>();
    List<SessionBar> thin = new ArrayList<>();
    for (int t = 0; t < CALENDAR.size(); t++) {
      LocalDate d = CALENDAR.get(t);
      long close = liquidClose(t);
      liquid.add(new SessionBar(d, close + 100, close - 100, close, 1_000));
      if (t % 3 == 0) thin.add(new SessionBar(d, 5_000 + t * 10L, 5_000 + t * 10L, 5_000 + t * 10L, 50));
    }
    return BvmtReplay.of(CALENDAR, Map.of("LIQ", liquid, "THIN", thin));
  }

  private static long liquidClose(int t) {
    return Math.round(10_000 * Math.pow(1.2, t / 59.0) * (1 + 0.01 * Math.sin(t)) / 10) * 10;
  }

  private static Instant day(long n, int period) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + n * DAY_MS + period * BUCKET_MS);
  }

  @Test
  void eachSessionReplaysItsRealCloseAndTheLastOneIsTheRealPrice() {
    BvmtReplay replay = replay();
    for (int t : new int[] {0, 1, 30, 59}) {
      // Game day t + 1 opens at the close of session t.
      assertEquals(liquidClose(t), replay.quote("LIQ", day(t + 1, 0)).mid(), BvmtReplay.TICK);
    }
  }

  @Test
  void loopsAreChainedWithoutAJumpAndRepeatTheRealReturns() {
    BvmtReplay replay = replay();
    int length = replay.length();
    double d = Math.log((double) liquidClose(59) / liquidClose(0));
    assertEquals(d, replay.loopReturn("LIQ"), 1e-12);
    // The first session of loop 2 starts from the last close of loop 1 and has no return of its own.
    double endOfLoop = replay.quote("LIQ", day(length, 0)).mid();
    assertEquals(endOfLoop, replay.quote("LIQ", day(length + 1, 0)).mid(), BvmtReplay.TICK);
    // Loop 2 = loop 1 shifted by D: same session returns.
    for (int t : new int[] {5, 30}) {
      double ratio = replay.quote("LIQ", day(length + t + 1, 0)).mid() / replay.quote("LIQ", day(t + 1, 0)).mid();
      assertEquals(Math.exp(d), ratio, 0.003);
    }
  }

  @Test
  void aSessionWithoutTradesDoesNotMoveAndASinglePriceSessionJumpsOnce() {
    BvmtReplay replay = replay();
    // THIN does not trade at t = 1: the whole session is flat at the t = 0 price.
    double open = replay.quote("THIN", day(1, 0)).mid();
    assertEquals(open, replay.quote("THIN", day(1, 150)).mid());
    assertEquals(open, replay.quote("THIN", day(1, 287)).mid());
    // At t = 3 it trades at one price (H = L): the price is set at the first period and stays.
    double atFirst = replay.quote("THIN", day(3, 1)).mid();
    assertEquals(atFirst, replay.quote("THIN", day(3, 287)).mid());
  }

  @Test
  void quotesAreOnTheTickGridAndAroundTheMid() {
    BvmtReplay replay = replay();
    for (int period = 0; period < BUCKETS_PER_DAY; period += 37) {
      MarketQuote q = replay.quote("LIQ", day(12, period));
      assertEquals(0, (long) q.bid() % BvmtReplay.TICK);
      assertEquals(0, (long) q.ask() % BvmtReplay.TICK);
      assertTrue(q.ask() - q.bid() >= BvmtReplay.TICK);
      assertEquals((q.bid() + q.ask()) / 2, q.mid());
    }
    assertTrue(replay.spread("LIQ") >= BvmtReplay.TICK / 12_000.0);
  }

  @Test
  void theSameInstantAlwaysGivesTheSameQuote() {
    MarketQuote a = replay().quote("LIQ", day(7, 123));
    MarketQuote b = replay().quote("LIQ", day(7, 123));
    assertEquals(a, b);
  }

  @Test
  void aMoveBeyondTheDailyThresholdIsACorporateActionNotAMarketMove() {
    List<SessionBar> bars = new ArrayList<>();
    for (int t = 0; t < CALENDAR.size(); t++) {
      long close = t < 20 ? 20_000 : 10_000; // 1-for-2 split at t = 20
      bars.add(new SessionBar(CALENDAR.get(t), close + 50, close - 50, close, 100));
    }
    BvmtReplay replay = BvmtReplay.of(CALENDAR, Map.of("SPLIT", bars));
    assertEquals(0, replay.loopReturn("SPLIT"), 1e-12);
    // Back-adjusted: no drop on the split, and the sessions before it show the post-split price.
    assertEquals(replay.quote("SPLIT", day(20, 0)).mid(), replay.quote("SPLIT", day(21, 0)).mid(), BvmtReplay.TICK);
    assertEquals(10_000, replay.quote("SPLIT", day(5, 0)).mid(), BvmtReplay.TICK);
  }

  @Test
  void aDropOfSixPercentIsWithinTheLimitEvenThoughItsLogReturnIsBelowMinusSixPercent() {
    // −5.95 % on the price is a log-return of −6.13 %: still inside the ±6 % limit (October 2023 rules).
    List<LocalDate> calendar = weekdays(LocalDate.of(2024, 1, 1), 40);
    List<SessionBar> bars = new ArrayList<>();
    for (int t = 0; t < calendar.size(); t++) {
      long close = t < 20 ? 100_000 : 94_050;
      bars.add(new SessionBar(calendar.get(t), close + 50, close - 50, close, 100));
    }
    BvmtReplay replay = BvmtReplay.of(calendar, Map.of("DIV", bars));
    assertEquals(Math.log(0.9405), replay.loopReturn("DIV"), 1e-12);
  }

  @Test
  void dailyClosesAreTheQuotesAtEachSessionClose() {
    BvmtReplay replay = replay();
    List<PricePoint> closes = replay.dailyCloses("LIQ", day(3, 10), day(8, 10));
    assertEquals(5, closes.size());
    assertEquals(replay.quote("LIQ", day(4, 0)).mid(), closes.get(0).mid());
  }

  @Test
  void fhtMatchesItsFormula() {
    // σ = 0.01, z = 0.5 → S = 2·0.01·Φ⁻¹(0.75) = 0.0134898
    assertEquals(0.6744897501960817, BvmtReplay.normalQuantile(0.75), 1e-8);
    assertEquals(-2.3263478740408408, BvmtReplay.normalQuantile(0.01), 1e-8);
  }

  @Test
  void theFootprintDecaysAsMeasuredByBucciEtAl() {
    Instant trade = day(10, 144);
    assertEquals(1.0, BvmtReplay.decay(trade, trade), 1e-12);
    // Half-way to the close: 1 − (1/3)/2. At the close (start of game day 11): 2/3.
    assertEquals(1 - 1.0 / 6, BvmtReplay.decay(trade, day(10, 216)), 1e-12);
    assertEquals(2.0 / 3, BvmtReplay.decay(trade, day(11, 0)), 1e-12);
    // 25 sessions later: half-way from 2/3 to 1/3; from 50 sessions on: 1/3 for good.
    assertEquals(0.5, BvmtReplay.decay(trade, day(36, 0)), 1e-12);
    assertEquals(1.0 / 3, BvmtReplay.decay(trade, day(61, 0)), 1e-12);
    assertEquals(1.0 / 3, BvmtReplay.decay(trade, day(400, 0)), 1e-12);
  }

  @Test
  void pastTradesDisplaceThePortfolioQuotesButNotTheSamePeriod() {
    BvmtReplay replay = replay();
    Instant at = day(20, 100);
    MarketQuote raw = replay.quote("LIQ", at);
    // A buy that moved the marginal price by +2 % in the last period of the previous session; 100 periods after
    // that close, G = 2/3 − (1/3)·(100/288)/50.
    var past = List.of(new BvmtReplay.Footprint(day(19, 287), 0.02));
    MarketQuote displaced = replay.quote("LIQ", at, past);
    double d = BvmtReplay.displacement(past, raw.asOf());
    assertEquals(0.02 * (2.0 / 3 - (1.0 / 3) * (100.0 / 288) / 50), d, 1e-12);
    assertEquals(raw.mid() * (1 + d), displaced.mid(), BvmtReplay.TICK);
    // A trade inside the current period is not a footprint yet: the depth used already accounts for it.
    assertEquals(raw.mid(), replay.quote("LIQ", at, List.of(new BvmtReplay.Footprint(at, 0.02))).mid());
  }

  @Test
  void aRoomShockIsPermanentAndFalseNewsFadesOverAYear() {
    Instant at = day(10, 50);
    var permanent = new BvmtReplay.Footprint(at, -0.05, null, BvmtReplay.Decay.PERMANENT);
    var fake = new BvmtReplay.Footprint(at, -0.05, null, BvmtReplay.Decay.ONE_YEAR);
    var trade = new BvmtReplay.Footprint(at, -0.05);
    Instant later = Instant.ofEpochMilli(at.toEpochMilli() + Math.round(BvmtReplay.SESSIONS_PER_YEAR / 2 * DAY_MS));
    assertEquals(1, BvmtReplay.weight(permanent, later), 1e-12);
    // Half a year later, half of the false news' move is reversed; a year later, all of it.
    assertEquals(0.5, BvmtReplay.weight(fake, later), 1e-9);
    assertEquals(0, BvmtReplay.weight(fake, later.plusMillis(Math.round(BvmtReplay.SESSIONS_PER_YEAR * DAY_MS))), 0);
    // A trade's impact keeps Bucci's decay (1/3 after 50 sessions).
    assertEquals(1.0 / 3.0, BvmtReplay.weight(trade, later), 1e-12);
  }

  @Test
  void aShockFromAnEarlierSessionMovesTheReferencePriceAndItsThresholds() {
    BvmtReplay replay = replay();
    // −5 % on session 29 (game day 29, period 100), permanent: on game day 30 the reference is the displaced close.
    var shock = List.of(new BvmtReplay.Footprint(day(29, 100), -0.05, null, BvmtReplay.Decay.PERMANENT));
    MarketQuote plain = replay.quote("LIQ", day(30, 100));
    MarketQuote shocked = replay.quote("LIQ", day(30, 100), shock);
    assertEquals(plain.mid() * 0.95, shocked.mid(), 2 * BvmtReplay.TICK);
    assertEquals(plain.book().staticLower() * 0.95, shocked.book().staticLower(), 2 * BvmtReplay.TICK);
    assertEquals(plain.book().staticUpper() * 0.95, shocked.book().staticUpper(), 2 * BvmtReplay.TICK);
    // A second −5 % the next session is not stopped by thresholds still drawn around the undisplaced reference.
    var twice = new ArrayList<>(shock);
    twice.add(new BvmtReplay.Footprint(day(30, 100), -0.05, null, BvmtReplay.Decay.PERMANENT));
    MarketQuote plainNext = replay.quote("LIQ", day(30, 101));
    MarketQuote twiceNext = replay.quote("LIQ", day(30, 101), twice);
    // D = −0.05 − 0.05: the price is 0.90 × the replayed one, below the old floor (undisplaced reference × 0.94).
    assertEquals(plainNext.mid() * 0.90, twiceNext.mid(), 2 * BvmtReplay.TICK);
    assertTrue(twiceNext.mid() < plainNext.book().staticLower());
    assertTrue(replay.continuous("LIQ", day(30, 100)));
  }

  @Test
  void aCrashBeyondTheStaticThresholdIsReachedOneThresholdPerSession() {
    BvmtReplay replay = replay();
    // −30 % on session 20 (permanent): each close stops at the lower limit (−6 % of the previous close), until the
    // displacement is reached.
    var crash = List.of(new BvmtReplay.Footprint(day(20, 10), -0.30, null, BvmtReplay.Decay.PERMANENT));
    double[] ratio = new double[8];
    for (int k = 0; k < 8; k++) {
      ratio[k] = replay.quote("LIQ", day(20 + k, 287), crash).mid() / replay.quote("LIQ", day(20 + k, 287)).mid();
    }
    for (int k = 0; k < 6; k++) {
      // until the displacement is reached, each close is exactly one threshold below the previous displaced close
      double previous = k == 0 ? replay.quote("LIQ", day(19, 287)).mid()
          : replay.quote("LIQ", day(20 + k - 1, 287), crash).mid();
      double close = replay.quote("LIQ", day(20 + k, 287), crash).mid();
      if (ratio[k] > 0.70 + 1e-3) assertEquals(previous * 0.94, close, 2 * BvmtReplay.TICK);
    }
    assertTrue(ratio[0] > 0.9, "the first session stops at its threshold");
    assertTrue(ratio[1] < ratio[0] && ratio[2] < ratio[1], "the fall goes on over the next sessions");
    assertEquals(0.70, ratio[7], 0.01);
  }

  @Test
  void eachSessionHasALatentBookBoundedByItsPriceLimits() {
    BvmtReplay replay = replay();
    MarketQuote q = replay.quote("LIQ", day(30, 100));
    assertFalse(q.book().flat());
    double previousClose = replay.quote("LIQ", day(30, 0)).mid();
    // Static thresholds of a continuous share: reference ± 6 %; dynamic ones: last price ± 2 %.
    assertEquals(previousClose * 0.94, q.book().staticLower(), 2 * BvmtReplay.TICK);
    assertEquals(previousClose * 1.06, q.book().staticUpper(), 2 * BvmtReplay.TICK);
    assertEquals(MarketQuote.Phase.CONTINUOUS, q.book().phase());
    assertEquals(q.last() * 0.98, q.book().lower(), BvmtReplay.TICK);
    assertEquals(q.last() * 1.02, q.book().upper(), BvmtReplay.TICK);
    // κ = σ/√V with V = 1 000 shares a day (back-adjusted).
    double[] x = new double[60];
    double[] value = new double[60];
    for (int t = 0; t < 60; t++) {
      x[t] = Math.log(liquidClose(t));
      value[t] = 1_000.0 * liquidClose(t);
    }
    double[] kappa = BvmtReplay.kappa(x, value);
    double sigma = 0;
    double mean = 0;
    for (int k = 9; k <= 29; k++) mean += x[k] - x[k - 1];
    mean /= 21;
    for (int k = 9; k <= 29; k++) sigma += Math.pow(x[k] - x[k - 1] - mean, 2);
    sigma = Math.sqrt(sigma / 20);
    assertEquals(sigma / Math.sqrt(1_000), kappa[30], 1e-12);
  }

  @Test
  void anExDividendSessionOpensAtTheReferencePriceAndPaysTheRealYield() {
    // DIV (continuous) closes at 10 000 every day; session 20 detaches 500 and closes at 9 200 (−8 %): the market
    // move is ln(9 200 / 9 500) = −3.2 %, inside the limit, so it is not a corporate action and nothing is
    // back-adjusted.
    List<SessionBar> bars = new ArrayList<>();
    for (int t = 0; t < CALENDAR.size(); t++) {
      long close = t < 20 ? 10_000 : 9_200;
      bars.add(new SessionBar(CALENDAR.get(t), close + 50, close - 50, close, 1_000));
    }
    BvmtReplay replay = BvmtReplay.of(CALENDAR, Map.of("DIV", bars),
        Map.of("DIV", Map.of(CALENDAR.get(20), 500L)));
    assertEquals(10_000, replay.quote("DIV", day(19, 100)).mid(), BvmtReplay.TICK);
    // Game day 20 replays session 20: it opens at the reference price 10 000 − 500 and closes at the real 9 200.
    assertEquals(9_500, replay.quote("DIV", day(20, 0)).mid(), BvmtReplay.TICK);
    assertEquals(9_200, replay.quote("DIV", day(21, 0)).mid(), BvmtReplay.TICK);
    // Static thresholds around the reference price: 9 500 × (1 ± 6 %).
    assertEquals(8_930, replay.quote("DIV", day(20, 50)).book().staticLower(), 0.5);
    var paid = replay.dividends("DIV", day(19, 0), day(21, 0));
    assertEquals(1, paid.size());
    assertEquals(day(20, 0), paid.get(0).exAt());
    assertEquals(500, paid.get(0).perShare(), 1e-6);
    assertEquals(0.05, paid.get(0).yield(), 1e-12);
    // Next loop: the same 5 % yield on that loop's price level.
    int length = replay.length();
    var next = replay.dividends("DIV", day(length + 19, 0), day(length + 21, 0));
    assertEquals(0.05 * replay.quote("DIV", day(length + 20, 0)).mid() / 0.95, next.get(0).perShare(),
        BvmtReplay.TICK);
  }

  /** Flat bars at {@code price} on CALENDAR, except {@code changes} (session → {high, low, close}). */
  private static List<SessionBar> fixingBars(long price, Map<Integer, long[]> changes) {
    List<SessionBar> bars = new ArrayList<>();
    long last = price;
    for (int t = 0; t < CALENDAR.size(); t++) {
      long[] c = changes.get(t);
      if (c != null) last = c[2];
      bars.add(c == null ? new SessionBar(CALENDAR.get(t), last, last, last, 100)
          : new SessionBar(CALENDAR.get(t), c[0], c[1], c[2], 100));
    }
    return bars;
  }

  @Test
  void aFixingShareShowsItsTwoFixingPricesAndTradesOnlyAtThem() {
    // Group 12, never three prices in a session: two fixings. Session 10 fixes at 10 400 then closes at 10 200.
    BvmtReplay replay = BvmtReplay.of(CALENDAR,
        Map.of("FIX", fixingBars(10_000, Map.of(10, new long[] {10_400, 10_200, 10_200}))), Map.of(),
        Map.of("FIX", "12"));
    MarketQuote opening = replay.quote("FIX", day(10, 0));
    assertEquals(10_400, opening.last());
    assertEquals(MarketQuote.Phase.AUCTION, opening.book().phase());
    // Static thresholds of a fixing share: reference 10 000 ± 4.5 %, no dynamic threshold.
    assertEquals(9_550, opening.book().staticLower());
    assertEquals(10_450, opening.book().staticUpper());
    assertEquals(10_450, opening.book().upper());
    MarketQuote between = replay.quote("FIX", day(10, 150));
    assertEquals(10_400, between.last());
    assertEquals(MarketQuote.Phase.CLOSED, between.book().phase());
    assertEquals(day(10, 287), between.book().opensAt());
    MarketQuote closing = replay.quote("FIX", day(10, 287));
    assertEquals(10_200, closing.last());
    assertEquals(MarketQuote.Phase.AUCTION, closing.book().phase());
    // The 4 % first fixing is a market price, not a corporate action: the loop ends at the real 10 200.
    assertEquals(Math.log(1.02), replay.loopReturn("FIX"), 1e-12);
  }

  @Test
  void oneFixingGroupsAndOffListSharesHaveTheirOwnThresholds() {
    BvmtReplay replay = BvmtReplay.of(CALENDAR,
        Map.of("ONE", fixingBars(5_000, Map.of(30, new long[] {5_200, 5_200, 5_200})),
            "OFF", fixingBars(5_000, Map.of(30, new long[] {5_150, 5_150, 5_150})),
            "PENNY", fixingBars(90, Map.of(15, new long[] {100, 100, 100}))),
        Map.of(), Map.of("ONE", "99", "OFF", "13", "PENNY", "99"));
    // Group 99, one fixing: the session price from the first period, the next fixing at the next session.
    MarketQuote one = replay.quote("ONE", day(30, 100));
    assertEquals(5_200, one.last());
    assertEquals(MarketQuote.Phase.CLOSED, one.book().phase());
    assertEquals(day(31, 0), one.book().opensAt());
    assertEquals(5_220, one.book().staticUpper()); // 5 000 × 1.045 = 5 225 → 5 220 on the tick grid
    // Group 13 (off-list): ± 3 %.
    assertEquals(5_150, replay.quote("OFF", day(30, 100)).book().staticUpper());
    // 90 millimes × 1.045 rounds back to 90: the threshold moves one tick away, so +1 tick (+11 %) is a market move.
    assertEquals(100, replay.quote("PENNY", day(15, 100)).book().staticUpper());
    assertEquals(Math.log(100 / 90.0), replay.loopReturn("PENNY"), 1e-12);
  }

  @Test
  void aRoomReplayingADateTradesOnThatSessionsBook() {
    BvmtReplay replay = replay();
    Instant at = Instant.parse("2024-02-12T15:00:00Z");
    LocalDate session = CALENDAR.get(30);
    MarketQuote q = replay.quoteAround("LIQ", at, liquidClose(30), session);
    // The session's own book: κ from the 21 sessions before it, thresholds around its reference (previous close).
    MarketQuote replayed = replay.quote("LIQ", day(30, 100));
    assertEquals(replayed.book().kappa(), q.book().kappa(), 0);
    assertEquals(replayed.book().staticUpper(), q.book().staticUpper(), 0);
    assertEquals(replayed.book().staticLower(), q.book().staticLower(), 0);
    // Continuous share: trades around the close, dynamic threshold ± 2 %.
    assertEquals(MarketQuote.Phase.CONTINUOUS, q.book().phase());
    assertEquals(liquidClose(30), q.last(), 0);
    assertEquals(liquidClose(30) * 1.02, q.book().upper(), BvmtReplay.TICK);
    assertTrue(q.depth() < BvmtReplay.FLAT_DEPTH);
    // A fixing share trades at the fixing price, without spread.
    BvmtReplay fixing = BvmtReplay.of(CALENDAR, Map.of("FIX", fixingBars(5_000, Map.of(30, new long[] {5_200, 5_200,
        5_200}))), Map.of(), Map.of("FIX", "12"));
    MarketQuote f = fixing.quoteAround("FIX", at, 5_200, session);
    assertEquals(MarketQuote.Phase.AUCTION, f.book().phase());
    assertEquals(5_200, f.bid());
    assertEquals(5_200, f.ask());
    // A session outside the replayed calendar keeps the flat quote.
    assertTrue(replay.quoteAround("LIQ", at, 10_000, LocalDate.of(2019, 6, 3)).book().flat());
  }

  @Test
  void aContinuousSessionOpensAndClosesByAuction() {
    BvmtReplay replay = replay();
    MarketQuote open = replay.quote("LIQ", day(12, 0));
    assertEquals(MarketQuote.Phase.AUCTION, open.book().phase());
    // Opening auction at the reference price (previous close), dynamic thresholds widened to ± 4 %.
    assertEquals(liquidClose(11), open.last(), BvmtReplay.TICK);
    assertEquals(open.last() * 1.04, open.book().upper(), BvmtReplay.TICK);
    assertEquals(MarketQuote.Phase.CONTINUOUS, replay.quote("LIQ", day(12, 1)).book().phase());
    MarketQuote close = replay.quote("LIQ", day(12, 287));
    assertEquals(MarketQuote.Phase.AUCTION, close.book().phase());
    assertEquals(liquidClose(12), close.last(), BvmtReplay.TICK);
  }

  @Test
  void aTradeStoppedByTheDynamicThresholdReservesTheShareForTenMinutes() {
    BvmtReplay replay = replay();
    Instant at = day(20, 100);
    var trade = List.of(new BvmtReplay.Footprint(at, 0.02, at.plusMillis(BvmtReplay.RESERVATION_MS)));
    // Reserved from the trade itself: the rest of its own period too.
    assertEquals(MarketQuote.Phase.RESERVED,
        replay.quote("LIQ", at.plusSeconds(60), trade).book().phase());
    MarketQuote reserved = replay.quote("LIQ", day(20, 101), trade);
    assertEquals(MarketQuote.Phase.RESERVED, reserved.book().phase());
    assertEquals(day(20, 102), reserved.book().opensAt());
    // Reopening auction after 10 minutes, within ± 4 % of the last price, then continuous trading again.
    MarketQuote reopening = replay.quote("LIQ", day(20, 102), trade);
    assertEquals(MarketQuote.Phase.AUCTION, reopening.book().phase());
    // ± 4 % around the last price, capped by the static threshold (here + 2 % of footprint leaves less than 4 %).
    assertEquals(Math.min(reopening.book().staticUpper(), reopening.last() * 1.04), reopening.book().upper(),
        BvmtReplay.TICK);
    assertEquals(MarketQuote.Phase.CONTINUOUS, replay.quote("LIQ", day(20, 103), trade).book().phase());
    // A reservation ends with its session: reserved until 00:05 of the next day, which still opens normally.
    Instant late = day(20, 287);
    var lateTrade = List.of(new BvmtReplay.Footprint(late, 0.02, late.plusMillis(BvmtReplay.RESERVATION_MS)));
    assertEquals(MarketQuote.Phase.AUCTION, replay.quote("LIQ", day(21, 0), lateTrade).book().phase());
    assertEquals(MarketQuote.Phase.CONTINUOUS, replay.quote("LIQ", day(21, 1), lateTrade).book().phase());
  }

  @Test
  void unknownSymbolsAndInstantsBeforeTheEpochHaveNoQuote() {
    BvmtReplay replay = replay();
    assertFalse(replay.supports("NOPE"));
    assertNull(replay.quote("NOPE", day(1, 0)));
    assertNull(replay.quote("LIQ", SIMULATION_EPOCH.minusSeconds(1)));
    assertEquals(CALENDAR.get(5), replay.session(day(5, 100)).orElseThrow().date());
    assertEquals(1, replay.session(day(CALENDAR.size() + 5, 0)).orElseThrow().loop());
  }

  @Test
  void anOldBvmtCodeIsJoinedToItsIsin() {
    // ISO 6166 check digit: the ISINs the BVMT publishes today
    assertEquals("TN0001800457", BvmtReplay.isinOf("180045")); // BIAT
    assertEquals("TN0001100254", BvmtReplay.isinOf("110025")); // SFBT
    assertEquals("TN0001000108", BvmtReplay.isinOf("100010")); // MONOPRIX
    assertEquals("TN0001400704", BvmtReplay.isinOf("140070")); // SPDIT
    assertEquals("TN0001800457", BvmtReplay.isinOf("TN0001800457"));
  }

  @Test
  void theHistoryIsReplayedBeforeTheLoopWithoutChangingIt() {
    // 40 sessions of history (late 2021) before 60 sessions of loop (2022): game day n ≥ 0 plays the loop as
    // without history, game day n < 0 the history, once
    List<LocalDate> history = weekdays(LocalDate.of(2021, 10, 1), 40);
    List<LocalDate> loop = weekdays(LocalDate.of(2022, 1, 3), 60);
    List<LocalDate> all = new ArrayList<>(history);
    all.addAll(loop);
    List<SessionBar> withHistory = new ArrayList<>();
    List<SessionBar> loopOnly = new ArrayList<>();
    for (int t = 0; t < all.size(); t++) {
      long close = 10_000 + 40L * (t % 7) - 20L * (t % 5); // moves within the ± 6 % thresholds
      SessionBar b = new SessionBar(all.get(t), close + 100, close - 100, close, 1_000 + t);
      withHistory.add(b);
      if (t >= history.size()) loopOnly.add(b);
    }
    BvmtReplay full = BvmtReplay.of(all, Map.of("LIQ", withHistory));
    BvmtReplay bare = BvmtReplay.of(loop, Map.of("LIQ", loopOnly));
    assertEquals(loop, full.calendar());
    assertEquals(all, full.history());
    assertEquals(-40, full.firstDay());
    // the loop's mids are the same at every period of every session, and in the next loop; game day 0 alone
    // differs: its reference is now the real previous close (the history's last), where it was its own close
    for (long day = 1; day < 2L * loop.size(); day++) {
      for (int j = 0; j < BUCKETS_PER_DAY; j += 23) {
        Instant at = Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (day * BUCKETS_PER_DAY + j) * BUCKET_MS);
        assertEquals(bare.quote("LIQ", at).mid(), full.quote("LIQ", at).mid(), 1e-9, "day " + day + " period " + j);
      }
    }
    // a history session: a negative game day, reached by its date, quoting its real close
    Instant start = full.sessionStart(history.get(10)).orElseThrow();
    assertTrue(start.isBefore(SIMULATION_EPOCH));
    assertEquals(history.get(10), full.session(start).orElseThrow().date());
    Instant close = start.plusMillis((BUCKETS_PER_DAY - 1) * BUCKET_MS);
    assertEquals(withHistory.get(10).close(), full.quote("LIQ", close).mid(), 10);
    // before the history there is nothing
    assertNull(full.quote("LIQ", SIMULATION_EPOCH.minusMillis(41L * BUCKETS_PER_DAY * BUCKET_MS)));
  }

  private static List<LocalDate> weekdays(LocalDate from, int n) {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = from; out.size() < n; d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    }
    return out;
  }
}
