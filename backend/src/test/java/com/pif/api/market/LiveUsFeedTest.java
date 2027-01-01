package com.pif.api.market;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** The « Direct » room's prices: last IEX trade, one tick of spread, the New York clock, few requests. */
class LiveUsFeedTest {

  private static final String OPEN_CLOCK = """
      {"clocks":[{"is_market_day":true,"market":{"acronym":"NYSE"},"next_market_close":"2026-12-23T16:00:00-05:00",
      "next_market_open":"2026-12-24T09:30:00-05:00","phase":"core","phase_until":"2026-12-23T16:00:00-05:00",
      "timestamp":"2026-12-23T11:01:47.937426043-05:00"}]}""";
  private static final String CLOSED_CLOCK = OPEN_CLOCK.replace("\"phase\":\"core\"", "\"phase\":\"post\"");
  private static final String SNAPSHOTS = """
      {"SPY":{"latestTrade":{"p":728.805,"s":40,"t":"2026-12-23T16:01:46.813721116Z","x":"V"},
       "latestQuote":{"ap":728.93,"bp":728.74,"t":"2026-12-23T16:01:49.273451863Z"},
       "dailyBar":{"o":728.48,"c":728.92,"v":199442},"prevDailyBar":{"c":728.62}},
       "TRV":{"latestTrade":{"p":384.29,"s":10,"t":"2026-12-23T15:56:13Z","x":"V"},
       "latestQuote":{"ap":407.0,"bp":361.55,"t":"2026-12-23T16:01:00Z"},
       "dailyBar":{"o":383.0,"c":384.29,"v":12000},"prevDailyBar":{"c":380.0}}}""";

  private static final Instant NOW = Instant.parse("2026-12-23T16:02:00Z");

  private static LiveUsFeed feed(AtomicReference<String> clockJson, AtomicInteger priceCalls,
      AtomicReference<Instant> now) {
    Function<String, String> get = url -> {
      if (url.contains("/clock")) return clockJson.get();
      priceCalls.incrementAndGet();
      return SNAPSHOTS;
    };
    Clock clock = new Clock() {
      @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
      @Override public Clock withZone(java.time.ZoneId zone) { return this; }
      @Override public Instant instant() { return now.get(); }
    };
    return new LiveUsFeed(get, clock, true);
  }

  @Test
  void theQuoteIsOneTickAroundTheLastIexTradeWithoutImpact() {
    var f = feed(new AtomicReference<>(OPEN_CLOCK), new AtomicInteger(), new AtomicReference<>(NOW));
    MarketQuote spy = f.quote("SPY").orElseThrow();
    // 728.805 $ in thousandths; the replay's rule: the 0.01 $ step containing the last trade
    assertThat(spy.bid()).isEqualTo(728_800);
    assertThat(spy.ask()).isEqualTo(728_810);
    assertThat(spy.book().flat()).isTrue();
    assertThat(spy.book().phase()).isEqualTo(MarketQuote.Phase.CONTINUOUS);
    assertThat(spy.asOf()).isEqualTo(Instant.parse("2026-12-23T16:01:46.813Z"));
    // not IEX's own quote (361.55 / 407.00 $ for Travelers): its last trade
    MarketQuote trv = f.quote("TRV").orElseThrow();
    assertThat(trv.bid()).isEqualTo(384_280);
    assertThat(trv.ask()).isEqualTo(384_290);
    assertThat(f.quote("MC")).isEmpty();
  }

  @Test
  void prevAndOpenAreKeptForTheChange() {
    var f = feed(new AtomicReference<>(OPEN_CLOCK), new AtomicInteger(), new AtomicReference<>(NOW));
    var t = f.tick("SPY").orElseThrow();
    assertThat(t.previousClose()).isEqualTo(728_620);
    assertThat(t.sessionOpen()).isEqualTo(728_480);
    assertThat(t.sessionVolume()).isEqualTo(199_442);
  }

  @Test
  void oneRequestForAllSymbolsAtMostEveryFiveSeconds() {
    AtomicInteger calls = new AtomicInteger();
    AtomicReference<Instant> now = new AtomicReference<>(NOW);
    var f = feed(new AtomicReference<>(OPEN_CLOCK), calls, now);
    f.quote("SPY");
    f.quote("TRV");
    now.set(NOW.plusSeconds(4));
    f.quote("SPY");
    assertThat(calls.get()).isEqualTo(1);
    now.set(NOW.plusSeconds(5));
    f.quote("SPY");
    assertThat(calls.get()).isEqualTo(2);
  }

  @Test
  void aClosedMarketValuesButDoesNotTradeAndSaysWhenItOpens() {
    var f = feed(new AtomicReference<>(CLOSED_CLOCK), new AtomicInteger(), new AtomicReference<>(NOW));
    MarketQuote spy = f.quote("SPY").orElseThrow();
    assertThat(spy.book().open()).isFalse();
    assertThat(spy.book().opensAt()).isEqualTo(Instant.parse("2026-12-24T14:30:00Z"));
    assertThat(f.marketClock().orElseThrow().open()).isFalse();
  }

  @Test
  void aFailedRequestKeepsTheLastPrices() {
    AtomicReference<Instant> now = new AtomicReference<>(NOW);
    AtomicInteger calls = new AtomicInteger();
    AtomicReference<Boolean> down = new AtomicReference<>(false);
    Function<String, String> get = url -> {
      if (url.contains("/clock")) return OPEN_CLOCK;
      calls.incrementAndGet();
      if (down.get()) throw new IllegalStateException("HTTP 503");
      return SNAPSHOTS;
    };
    Clock clock = new Clock() {
      @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
      @Override public Clock withZone(java.time.ZoneId zone) { return this; }
      @Override public Instant instant() { return now.get(); }
    };
    var f = new LiveUsFeed(get, clock, true);
    assertThat(f.quote("SPY")).isPresent();
    down.set(true);
    now.set(NOW.plusSeconds(10));
    assertThat(f.quote("SPY")).isPresent();
    assertThat(f.lastError()).contains("503");
  }

  @Test
  void withoutKeysTheFeedIsUnavailable() {
    var f = new LiveUsFeed(url -> { throw new AssertionError("no request"); }, Clock.systemUTC(), false);
    assertThat(f.configured()).isFalse();
    assertThat(f.quote("SPY")).isEmpty();
  }
}
