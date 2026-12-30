package com.pif.api.market;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Euronext Paris replayed on the game clock: the CAC 40 and its shares, with the market's rules (read only). */
@RestController
@RequestMapping("/market/france")
@Tag(name = "Markets")
public class FranceMarketController {

  private final EuronextReplay replay;
  private final Clock clock;

  public FranceMarketController(EuronextReplay replay, Clock clock) {
    this.replay = replay;
    this.clock = clock;
  }

  @GetMapping
  @Operation(summary = "Euronext Paris replayed", description = "The CAC 40 and its 40 shares at the game instant: "
      + "replayed session, phase (auction, continuous, reservation), price, MiFID II tick and liquidity band, collars.")
  public Map<String, Object> quotes() {
    Instant now = clock.instant();
    Map<String, Object> out = new LinkedHashMap<>();
    MarketProfile p = MarketProfile.FRANCE_CAC40;
    out.put("market", p.name());
    out.put("currency", p.currency());
    out.put("rulebook", p.rulebook());
    out.put("rules", Map.of(
        "dynamicCollarPct", p.dynamicContinuous() * 100,
        "staticCollarPct", p.staticContinuous() * 100,
        "auctionCollarPct", p.dynamicAuction() * 100,
        "reservationSeconds", p.reservationMs() / 1000,
        "timetable", p.timetable()));
    replay.session(now).ifPresent(s -> {
      out.put("session", s.date().toString());
      out.put("loop", s.loop() + 1);
      out.put("sessions", replay.calendar().size());
      out.put("firstSession", replay.calendar().get(0).toString());
      out.put("lastSession", replay.calendar().get(replay.calendar().size() - 1).toString());
    });
    List<Map<String, Object>> rows = new ArrayList<>();
    for (String isin : replay.symbols()) {
      MarketQuote q = replay.quote(isin, now);
      if (q == null) continue;
      double scale = replay.profile(isin).priceScale();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("isin", isin);
      m.put("name", replay.name(isin));
      if (replay.isIndex(isin)) {
        m.put("index", true);
        m.put("level", round(q.mid() / scale, 2));
      } else {
        var b = q.book();
        m.put("phase", b.phase().name());
        m.put("last", round(b.last() / scale, 4));
        m.put("bid", round(q.bid() / scale, 4));
        m.put("ask", round(q.ask() / scale, 4));
        m.put("tick", round(b.tickAt(b.last()) / scale, 4));
        m.put("mifidBand", b.band());
        m.put("staticLow", round(b.staticLower() / scale, 4));
        m.put("staticHigh", round(b.staticUpper() / scale, 4));
        m.put("low", round(b.lower() / scale, 4));
        m.put("high", round(b.upper() / scale, 4));
        if (b.opensAt() != null) m.put("opensAt", b.opensAt().toString());
      }
      rows.add(m);
    }
    out.put("instruments", rows);
    out.put("source", "Séances françaises réelles, données différées, usage pédagogique interne");
    return out;
  }

  private static double round(double v, int decimals) {
    double f = Math.pow(10, decimals);
    return Math.round(v * f) / f;
  }
}
