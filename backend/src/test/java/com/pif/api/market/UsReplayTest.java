package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.market.MarketDataWarehouseRepository.EodBar;
import com.pif.api.market.MarketDataWarehouseRepository.EodInstrument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The American markets replayed with their rules: LULD bands, market-wide circuit breakers, 0.01 $ tick. */
class UsReplayTest {

  private static final int SESSIONS = 20;
  /** 500 $ and 100 $, in thousandths of a dollar. */
  private static final long SPY = 500_000;
  private static final long SHARE_PRICE = 100_000;

  private static List<LocalDate> calendar() {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = LocalDate.of(2020, 3, 2); out.size() < SESSIONS; d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    }
    return out;
  }

  /**
   * SPY and one share. SPY opens 8 % under the previous close on session 5 (level 1 at the open), opens 21 % under it on
   * session 10 (level 3). The share's session 15 has an erroneous low (a fifth of its price).
   */
  private static UsReplay replay() {
    List<LocalDate> cal = calendar();
    List<EodBar> bars = new ArrayList<>();
    for (int t = 0; t < SESSIONS; t++) {
      LocalDate d = cal.get(t);
      long open = t == 5 ? SPY * 92 / 100 : t == 10 ? SPY * 79 / 100 : SPY;
      bars.add(new EodBar(UsReplay.MARKET, d, open, Math.max(open, SPY) + 1_000, Math.min(open, SPY) - 1_000, SPY,
          50_000_000, 0));
      long low = t == 15 ? SHARE_PRICE / 5 : SHARE_PRICE - 1_000;
      bars.add(new EodBar("ACME", d, SHARE_PRICE, SHARE_PRICE + 1_000, low, SHARE_PRICE, 5_000_000, 0));
    }
    return UsReplay.of(bars, List.of(
        new EodInstrument(UsReplay.MARKET, "SPDR S&P 500 ETF Trust", "ETF", "{\"market\":\"US\"}"),
        new EodInstrument("ACME", "Acme", "EQUITY", "{\"market\":\"US\",\"group\":\"DJIA\","
            + "\"corporateActions\":[{\"date\":\"2020-03-20\",\"factor\":0.25}]}")));
  }

  private static Instant at(long day, int period) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (day * BUCKETS_PER_DAY + period) * BUCKET_MS);
  }

  @Test
  void theLuldBandIsFivePercentDoubledInTheLastTwentyFiveMinutes() {
    assertThat(UsReplay.band(0)).isEqualTo(0.05);
    assertThat(UsReplay.band(BUCKETS_PER_DAY - 7)).isEqualTo(0.05);
    assertThat(UsReplay.band(BUCKETS_PER_DAY - 6)).isEqualTo(0.10);
    MarketQuote q = replay().quote("ACME", at(3, 100));
    // the band is around the previous period's price, the reference of the last five minutes
    double reference = replay().quote("ACME", at(3, 99)).book().last();
    assertThat(q.book().staticUpper()).isCloseTo(reference * 1.05, org.assertj.core.data.Offset.offset(15.0));
    assertThat(q.book().staticLower()).isCloseTo(reference * 0.95, org.assertj.core.data.Offset.offset(15.0));
  }

  @Test
  void theTickIsOneCent() {
    MarketQuote q = replay().quote("ACME", at(3, 100));
    assertThat(q.ask() - q.bid()).isEqualTo(10);
    assertThat(q.bid() % 10).isZero();
  }

  @Test
  void aFallOfSevenPercentHaltsEveryShareFifteenMinutesThenReopensByAuction() {
    UsReplay r = replay();
    int[] h = r.halts(5);
    assertThat(h[0]).isEqualTo(3);
    assertThat(h[2]).isEqualTo(3);
    assertThat(h[3]).isEqualTo(-1);
    MarketQuote halted = r.quote("ACME", at(5, 1));
    assertThat(halted.book().phase()).isEqualTo(MarketQuote.Phase.RESERVED);
    assertThat(halted.book().opensAt()).isEqualTo(at(5, 3));
    assertThat(r.quote("ACME", at(5, 3)).book().phase()).isEqualTo(MarketQuote.Phase.AUCTION);
    // an ordinary day: no halt
    assertThat(r.halts(4)).containsOnly(-1);
  }

  @Test
  void aFallOfTwentyPercentEndsTheSession() {
    int[] h = replay().halts(10);
    assertThat(h[0]).isEqualTo(BUCKETS_PER_DAY);
    assertThat(h[BUCKETS_PER_DAY - 1]).isEqualTo(BUCKETS_PER_DAY);
  }

  @Test
  void anErroneousPrintDoesNotMakeTheSessionVolatile() {
    UsReplay r = replay();
    assertThat(r.erroneousPrints()).containsKey("ACME");
    assertThat(r.erroneousPrints().get("ACME")).containsExactly(calendar().get(15));
    // its path stays close to its open and close (100 $): the median σ, not a fall to 20 $
    for (int j = 0; j < BUCKETS_PER_DAY; j += 12) {
      assertThat(r.quote("ACME", at(15, j)).mid()).isBetween(90_000.0, 110_000.0);
    }
  }

  @Test
  void aSplitScalesTheSessionsBeforeIt() {
    UsReplay r = replay();
    assertThat(r.adjustment("ACME", LocalDate.of(2020, 3, 19))).isEqualTo(0.25);
    assertThat(r.adjustment("ACME", LocalDate.of(2020, 3, 20))).isEqualTo(1);
    assertThat(r.adjustment(UsReplay.MARKET, LocalDate.of(2020, 3, 2))).isEqualTo(1);
    // the replayed close of a session before the split is a quarter of the real one
    int before = calendar().indexOf(LocalDate.of(2020, 3, 19));
    assertThat(r.quote("ACME", at(before, BUCKETS_PER_DAY - 1)).mid()).isBetween(24_000.0, 26_000.0);
  }
}
