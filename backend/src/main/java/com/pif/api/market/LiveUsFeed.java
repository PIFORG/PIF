package com.pif.api.market;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The real prices of the American markets, for the « Direct » room only: the last trade of each of the 31 replayed
 * symbols on IEX, read from Alpaca's free market data (feed {@code iex}), and the market clock of the New York
 * Stock Exchange (Alpaca's trading API, {@code /v3/clock}: open, closed, next open and close, holidays included).
 *
 * <p><b>Why the last trade.</b> The free plan gives one exchange, IEX, in real time. Measured on 23/12/2026 in
 * session on the 31 symbols: IEX's own best bid and offer are 0.55 % apart at the median and up to 12 % on the
 * shares IEX quotes thinly (Travelers, Sherwin-Williams): not the market's price. Its last trade is a price that
 * really traded, 23 s old at the median and 5.5 min at worst. The quote is built on it with the replay's rule:
 * one tick (0.01 $) of spread containing the last trade. A player's order does not move it: the real market is
 * deep and does not see him (no latent book, κ = 0).
 *
 * <p><b>Requests.</b> One request for the 31 symbols, at most every {@link #REFRESH} and only when someone reads a
 * price: 12 a minute at most, against the free plan's 200. The clock is read again when its phase ends, and at most
 * every minute. A failed request keeps the last prices (their age shows it); without keys the feed is unavailable.
 */
@Component
public class LiveUsFeed {

  private static final Logger log = LoggerFactory.getLogger(LiveUsFeed.class);

  /** The 30 shares of the Dow Jones and SPY (the six commodity funds are replayed, not quoted live). */
  public static final List<String> SYMBOLS = List.of("MMM", "GOOGL", "AMZN", "AXP", "AMGN", "AAPL", "BA", "CAT",
      "CVX", "CSCO", "KO", "DIS", "GS", "HD", "HON", "IBM", "JNJ", "JPM", "MCD", "MRK", "MSFT", "NKE", "NVDA", "PG",
      "CRM", "SHW", "TRV", "UNH", "V", "WMT", "SPY");
  /** Shortest time between two price requests (Conception: IEX's median trade is 23 s old, 5 s loses nothing). */
  public static final Duration REFRESH = Duration.ofSeconds(5);
  static final Duration CLOCK_REFRESH = Duration.ofMinutes(1);
  public static final String SOURCE = "Cours américains en temps réel (une partie des échanges)";
  /** Prices in thousandths of a dollar, the platform's unit. */
  private static final double PER_DOLLAR = 1_000;

  /** The New York market's state: phase « core » is the regular session (9:30 to 16:00, New York time). */
  public record MarketClock(String phase, Instant nextOpen, Instant nextClose, Instant phaseUntil, Instant readAt) {
    public boolean open() {
      return "core".equals(phase);
    }
  }

  /** One symbol's last IEX trade, the session's IEX open and the previous session's IEX close (thousandths). */
  public record Tick(String symbol, double price, Instant tradedAt, double previousClose, double sessionOpen,
      long sessionVolume) {}

  private final Function<String, String> get;
  private final Clock clock;
  private final boolean configured;
  private final ObjectMapper json = new ObjectMapper();

  private volatile MarketClock marketClock;
  private volatile Map<String, Tick> ticks = Map.of();
  private volatile Instant ticksReadAt;
  private volatile String lastError;

  @Autowired
  public LiveUsFeed(@Value("${ALPACA_API_KEY_ID:}") String keyId, @Value("${ALPACA_API_SECRET_KEY:}") String secret,
      Clock clock) {
    this(http(keyId, secret), clock, !keyId.isBlank() && !secret.isBlank());
  }

  /** A feed on any source of the two answers (tests). */
  LiveUsFeed(Function<String, String> get, Clock clock, boolean configured) {
    this.get = get;
    this.clock = clock;
    this.configured = configured;
  }

  private static Function<String, String> http(String keyId, String secret) {
    HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    return url -> {
      try {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
            .header("APCA-API-KEY-ID", keyId).header("APCA-API-SECRET-KEY", secret).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
        return response.body();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException("interrompu", e);
      } catch (java.io.IOException e) {
        throw new IllegalStateException(e.getClass().getSimpleName(), e);
      }
    };
  }

  public boolean configured() {
    return configured;
  }

  public boolean supports(String symbol) {
    return SYMBOLS.contains(symbol);
  }

  /** The New York market's clock, read again when its phase ends (at most every minute). */
  public synchronized Optional<MarketClock> marketClock() {
    if (!configured) return Optional.empty();
    Instant now = clock.instant();
    MarketClock c = marketClock;
    boolean stale = c == null || now.isAfter(c.phaseUntil()) || now.isAfter(c.readAt().plus(CLOCK_REFRESH));
    if (stale) {
      try {
        marketClock = parseClock(json.readTree(get.apply("https://paper-api.alpaca.markets/v3/clock?markets=NYSE")),
            now);
      } catch (RuntimeException | java.io.IOException e) {
        lastError = "horloge : " + e.getMessage();
        log.warn("Direct : horloge de New York illisible ({}).", e.getMessage());
      }
    }
    return Optional.ofNullable(marketClock);
  }

  /** The last IEX trades, read again when older than {@link #REFRESH}. */
  public synchronized Map<String, Tick> ticks() {
    if (!configured) return Map.of();
    Instant now = clock.instant();
    if (ticksReadAt == null || !now.isBefore(ticksReadAt.plus(REFRESH))) {
      ticksReadAt = now;
      try {
        String url = "https://data.alpaca.markets/v2/stocks/snapshots?feed=iex&symbols="
            + URLEncoder.encode(String.join(",", SYMBOLS), StandardCharsets.UTF_8);
        Map<String, Tick> read = parseSnapshots(json.readTree(get.apply(url)));
        if (!read.isEmpty()) ticks = read;
        lastError = null;
      } catch (RuntimeException | java.io.IOException e) {
        lastError = "cours : " + e.getMessage();
        log.warn("Direct : cours IEX illisibles ({}).", e.getMessage());
      }
    }
    return ticks;
  }

  public Optional<Tick> tick(String symbol) {
    return Optional.ofNullable(ticks().get(symbol));
  }

  public String lastError() {
    return lastError;
  }

  public Instant ticksReadAt() {
    return ticksReadAt;
  }

  /** The last trades read, without reading again (supervision must not call the provider). */
  public Map<String, Tick> lastTicks() {
    return ticks;
  }

  /** The last clock read, without reading again. */
  public Optional<MarketClock> lastClock() {
    return Optional.ofNullable(marketClock);
  }

  /**
   * The real quote of {@code symbol}: one tick of spread containing the last IEX trade, no latent book. In session
   * it trades (continuous); market closed, it only values positions, and opens at the next session.
   */
  public Optional<MarketQuote> quote(String symbol) {
    if (!supports(symbol)) return Optional.empty();
    Optional<MarketClock> c = marketClock();
    Optional<Tick> t = tick(symbol);
    if (c.isEmpty() || t.isEmpty()) return Optional.empty();
    return Optional.of(quoteOf(t.get(), c.get()));
  }

  static MarketQuote quoteOf(Tick t, MarketClock c) {
    MarketProfile p = MarketProfile.UNITED_STATES;
    double price = t.price();
    double tick = p.tickAt(Math.round(price), 6);
    double last = Math.max(tick, Math.round(price / tick) * tick);
    double bid = Math.max(tick, Math.floor((price - tick / 2) / tick) * tick);
    double ask = bid + tick;
    MarketQuote.Phase phase = c.open() ? MarketQuote.Phase.CONTINUOUS : MarketQuote.Phase.CLOSED;
    var book = new MarketQuote.LatentBook(0, 0, Double.POSITIVE_INFINITY, last, phase, c.open() ? null : c.nextOpen(),
        0, Double.POSITIVE_INFINITY, p, 6);
    return new MarketQuote(t.symbol(), t.tradedAt(), (bid + ask) / 2, bid, ask, Double.MAX_VALUE, book);
  }

  static MarketClock parseClock(JsonNode root, Instant readAt) {
    JsonNode c = root.path("clocks").path(0);
    if (c.isMissingNode()) throw new IllegalStateException("réponse sans horloge");
    Instant until = instant(c.path("phase_until").asText(null));
    return new MarketClock(c.path("phase").asText("closed"), instant(c.path("next_market_open").asText(null)),
        instant(c.path("next_market_close").asText(null)), until == null ? readAt.plus(CLOCK_REFRESH) : until, readAt);
  }

  static Map<String, Tick> parseSnapshots(JsonNode root) {
    Map<String, Tick> out = new LinkedHashMap<>();
    for (String symbol : SYMBOLS) {
      JsonNode s = root.path(symbol);
      JsonNode trade = s.path("latestTrade");
      double price = trade.path("p").asDouble(0);
      Instant at = instant(trade.path("t").asText(null));
      if (price <= 0 || at == null) continue;
      out.put(symbol, new Tick(symbol, Math.round(price * PER_DOLLAR), at,
          Math.round(s.path("prevDailyBar").path("c").asDouble(0) * PER_DOLLAR),
          Math.round(s.path("dailyBar").path("o").asDouble(0) * PER_DOLLAR), s.path("dailyBar").path("v").asLong(0)));
    }
    return out;
  }

  private static Instant instant(String text) {
    if (text == null || text.isBlank()) return null;
    return OffsetDateTime.parse(text).toInstant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
  }
}
