package com.pif.api.market;

import static com.pif.api.market.SimulatedMarketProvider.BUCKETS_PER_DAY;
import static com.pif.api.market.SimulatedMarketProvider.BUCKET_MS;
import static com.pif.api.market.SimulatedMarketProvider.SIMULATION_EPOCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.pif.api.market.MarketDataWarehouseRepository.EodBar;
import com.pif.api.market.MarketDataWarehouseRepository.EodInstrument;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Euronext Paris replayed with its own rules: auctions, collars and reservations, MiFID II tick, corporate actions. */
class EuronextReplayTest {

  private static final int SESSIONS = 30;
  private static final String SHARE = "FR0000000001";
  /** Prices as stored, in 0.0001 €: 150 € = 1 500 000; replayed in thousandths of a euro: 150 000. */
  private static final long P = 1_500_000;
  private static final long U = P / 10;

  private static List<LocalDate> calendar() {
    List<LocalDate> out = new ArrayList<>();
    for (LocalDate d = LocalDate.of(2025, 1, 2); out.size() < SESSIONS; d = d.plusDays(1)) {
      if (d.getDayOfWeek().getValue() <= 5) out.add(d);
    }
    return out;
  }

  /** The index and one CAC 40 share (band 6); session 10 falls 20 % from open to close; a free share on session 20. */
  private static EuronextReplay replay(String corporateActions) {
    List<LocalDate> cal = calendar();
    List<EodBar> bars = new ArrayList<>();
    for (int t = 0; t < SESSIONS; t++) {
      LocalDate d = cal.get(t);
      bars.add(new EodBar(EuronextReplay.INDEX, d, 80_000_000, 80_500_000, 79_500_000, 80_000_000, 0, 0));
      long close = t == 10 ? P * 8 / 10 : P + 2_000L * (t % 3);
      long open = t == 10 ? P : P;
      long high = Math.max(open, close) + 5_000;
      long low = Math.min(open, close) - 5_000;
      bars.add(new EodBar(SHARE, d, open, high, low, close, 1_000_000, 10_000));
    }
    // a line of a session the index does not have yet (a session in progress): not read
    bars.add(new EodBar(SHARE, cal.get(SESSIONS - 1).plusDays(1), P, P, P, 1, 1, 1));
    List<EodInstrument> instruments = List.of(
        new EodInstrument(EuronextReplay.INDEX, "CAC 40", "INDEX", "{\"group\":\"INDEX\"}"),
        new EodInstrument(SHARE, "TEST SA", "EQUITY",
            "{\"group\":\"CAC40\",\"mifidBand\":6,\"corporateActions\":" + corporateActions + "}"));
    return EuronextReplay.of(bars, instruments);
  }

  private static Instant at(long day, int period) {
    return Instant.ofEpochMilli(SIMULATION_EPOCH.toEpochMilli() + (day * BUCKETS_PER_DAY + period) * BUCKET_MS);
  }

  @Test
  void theSessionOpensAndClosesByAuctionAtTheRealPrices() {
    EuronextReplay r = replay("[]");
    assertThat(r.calendar()).hasSize(SESSIONS);
    MarketQuote open = r.quote(SHARE, at(5, 0));
    MarketQuote close = r.quote(SHARE, at(5, BUCKETS_PER_DAY - 1));
    assertThat(open.book().phase()).isEqualTo(MarketQuote.Phase.AUCTION);
    assertThat(close.book().phase()).isEqualTo(MarketQuote.Phase.AUCTION);
    assertThat(r.quote(SHARE, at(5, 100)).book().phase()).isEqualTo(MarketQuote.Phase.CONTINUOUS);
    assertThat(open.book().last()).isEqualTo(U);
    assertThat(close.book().last()).isEqualTo(U + 200L * (5 % 3));
    // the rules of the CAC 40: ± 3 % dynamic in continuous trading, ± 8 % static around the opening price
    MarketQuote q = r.quote(SHARE, at(5, 100));
    assertThat(q.book().staticUpper()).isCloseTo(U * 1.08, within(0.1));
    assertThat(q.book().market()).isSameAs(MarketProfile.FRANCE_CAC40);
  }

  @Test
  void theMifidTickSetsTheQuotes() {
    EuronextReplay r = replay("[]");
    MarketQuote q = r.quote(SHARE, at(5, 100));
    // 150 € in band 6: tick 0.02 € = 20 thousandths; one tick between bid and ask; prices on the grid
    assertThat(q.book().tickAt(q.book().last())).isEqualTo(20);
    assertThat(q.ask() - q.bid()).isEqualTo(20);
    assertThat(q.bid() % 20).isZero();
    assertThat(q.book().last() % 20).isZero();
  }

  @Test
  void aFallThroughTheCollarsReservesTheShareAndReopensByAuction() {
    EuronextReplay r = replay("[]");
    // session 10: −20 % from open to close, beyond the ± 8 % static collar: the path crosses it, the share is
    // reserved and reopens by an auction, with a new static reference
    int reopenings = 0;
    double firstReference = r.quote(SHARE, at(10, 1)).book().staticUpper() / 1.08;
    double lastReference = firstReference;
    for (int j = 1; j < BUCKETS_PER_DAY - 1; j++) {
      MarketQuote q = r.quote(SHARE, at(10, j));
      if (q.book().phase() == MarketQuote.Phase.AUCTION) reopenings++;
      lastReference = q.book().staticUpper() / 1.08;
    }
    assertThat(reopenings).isGreaterThanOrEqualTo(2);
    assertThat(lastReference).isLessThan(firstReference * 0.92);
    // the real close is reached: the replay never caps a real move
    assertThat(r.quote(SHARE, at(10, BUCKETS_PER_DAY - 1)).book().last()).isCloseTo(U * 0.8, within(20.0));
    // a calm session has no reopening
    long calm = 0;
    for (int j = 1; j < BUCKETS_PER_DAY - 1; j++) {
      if (r.quote(SHARE, at(5, j)).book().phase() == MarketQuote.Phase.AUCTION) calm++;
    }
    assertThat(calm).isZero();
  }

  @Test
  void aCorporateActionScalesTheSessionsBeforeIt() {
    // a free share for 10 on session 20: the closes before are × 0.909091, those from it on are real
    LocalDate d = calendar().get(20);
    EuronextReplay r = replay("[{\"date\":\"" + d + "\",\"factor\":0.909091}]");
    EuronextReplay plain = replay("[]");
    double before = r.quote(SHARE, at(19, BUCKETS_PER_DAY - 1)).mid();
    double beforePlain = plain.quote(SHARE, at(19, BUCKETS_PER_DAY - 1)).mid();
    assertThat(before / beforePlain).isCloseTo(0.909091, within(0.0005));
    assertThat(r.quote(SHARE, at(21, BUCKETS_PER_DAY - 1)).mid())
        .isEqualTo(plain.quote(SHARE, at(21, BUCKETS_PER_DAY - 1)).mid());
  }

  @Test
  void theNextLoopStartsWhereThePreviousEnded() {
    EuronextReplay r = replay("[]");
    double lastClose = r.quote(SHARE, at(SESSIONS - 1, BUCKETS_PER_DAY - 1)).book().last();
    double nextOpen = r.quote(SHARE, at(SESSIONS, 0)).book().last();
    // the first session's open is its close (no gap in the data): the new loop opens at the last close
    assertThat(nextOpen).isCloseTo(lastClose, within(40.0));
    assertThat(r.session(at(SESSIONS, 0)).orElseThrow().loop()).isEqualTo(1);
    // the index is replayed too, without a book
    assertThat(r.isIndex(EuronextReplay.INDEX)).isTrue();
    assertThat(r.quote(EuronextReplay.INDEX, at(3, 287)).book().flat()).isTrue();
  }
}
