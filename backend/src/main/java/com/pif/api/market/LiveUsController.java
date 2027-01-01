package com.pif.api.market;

import com.pif.api.finance.Money;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The real prices of the « Direct » room: the 31 American symbols on IEX and the New York market's clock. */
@RestController
@RequestMapping("/market/live")
@Tag(name = "Markets")
public class LiveUsController {

  private final LiveUsFeed live;
  private final Clock clock;

  public LiveUsController(LiveUsFeed live, Clock clock) {
    this.live = live;
    this.clock = clock;
  }

  @GetMapping
  @Operation(summary = "Live American quotes", description = "Last IEX trade of the 30 Dow Jones shares and SPY "
      + "(Alpaca free market data), the quote built on it (one 0.01 $ tick of spread), the change since the previous "
      + "session's IEX close, the trade's age, and the New York market's clock (phase, next open and close). "
      + "available is false without Alpaca keys.")
  public Map<String, Object> live() {
    Instant now = clock.instant();
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("available", live.configured());
    m.put("source", LiveUsFeed.SOURCE);
    m.put("refreshSeconds", LiveUsFeed.REFRESH.toSeconds());
    var marketClock = live.marketClock();
    Map<String, Object> c = new LinkedHashMap<>();
    marketClock.ifPresent(k -> {
      c.put("phase", k.phase());
      c.put("open", k.open());
      c.put("nextOpen", k.nextOpen() == null ? null : k.nextOpen().toString());
      c.put("nextClose", k.nextClose() == null ? null : k.nextClose().toString());
    });
    m.put("clock", marketClock.isPresent() ? c : null);
    List<Map<String, Object>> quotes = new ArrayList<>();
    var ticks = live.ticks();
    for (String symbol : LiveUsFeed.SYMBOLS) {
      var t = ticks.get(symbol);
      if (t == null || marketClock.isEmpty()) continue;
      MarketQuote q = LiveUsFeed.quoteOf(t, marketClock.get());
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("symbol", symbol);
      row.put("last", Money.fromAmount(Math.round(q.last())));
      row.put("bid", Money.fromAmount(Math.round(q.bid())));
      row.put("ask", Money.fromAmount(Math.round(q.ask())));
      row.put("previousClose", t.previousClose() > 0 ? Money.fromAmount(Math.round(t.previousClose())) : null);
      row.put("changePct", t.previousClose() > 0 ? Math.round((t.price() / t.previousClose() - 1) * 10_000) / 100.0
          : null);
      row.put("tradedAt", t.tradedAt().toString());
      row.put("ageSeconds", Math.max(0, Duration.between(t.tradedAt(), now).toSeconds()));
      row.put("iexVolume", t.sessionVolume());
      quotes.add(row);
    }
    m.put("quotes", quotes);
    m.put("readAt", live.ticksReadAt() == null ? null : live.ticksReadAt().toString());
    m.put("error", live.lastError());
    return m;
  }
}
