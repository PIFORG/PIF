package com.pif.api.actuarial;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.zip.GZIPInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Real pump-and-dump events: the Telegram log of Hu et al. (SIGMOD 2023), Binance BTC pair, with public Binance bars,
 * built by {@code market-data/crypto/fetch-pump-events.mjs}. The file is local only (the source repository has no
 * licence); without it the Market Integrity tab says the event set is not loaded.
 *
 * <p>Hourly bars run on a regular grid from τ − 30 days: bar i opens at start + i h and closes one hour later, so bar
 * {@link #PUMP_BAR} holds the pump. Read-only: nothing here touches a portfolio, an order or the database.
 */
@Component
class PumpEvents {

  static final int HOURS_BEFORE = 30 * 24;
  static final int PUMP_BAR = HOURS_BEFORE;
  /** [A1] protocol: parameters are estimated on [τ − 30 d, τ − 72 h]; the event window starts at τ − 72 h. */
  static final int ESTIMATION_END = HOURS_BEFORE - 72;
  /** Bar closing 24 hours after the start of the pump hour: the late participant's exit price. */
  static final int EXIT_BAR = PUMP_BAR + 23;
  /** [A1] chronological split: the test set starts on 2021-05-10. Scenarios are taken from it only. */
  static final Instant TEST_START = Instant.parse("2021-05-10T00:00:00Z");
  static final int SCENARIOS = 5;

  record Event(String id, String coin, Instant tau, int channels, Instant hourlyStart, double[] close, double[] quote,
      double open, Double vwap5, double peak) {

    /** Share of the amount paid in the first five minutes of the pump that is lost 24 hours later; null if unknown. */
    Double lossRate() {
      if (vwap5 == null || !(vwap5 > 0) || EXIT_BAR >= close.length || !Double.isFinite(close[EXIT_BAR])) return null;
      return Math.max(0, 1 - close[EXIT_BAR] / vwap5);
    }

    Instant barClose(int i) {
      return hourlyStart.plus(Duration.ofHours(i + 1L));
    }

    /** r_i = ln(c_i / c_{i−1}), NaN when either close is missing. */
    double[] logReturns() {
      double[] r = new double[close.length];
      r[0] = Double.NaN;
      for (int i = 1; i < close.length; i++) {
        r[i] = close[i] > 0 && close[i - 1] > 0 ? Math.log(close[i] / close[i - 1]) : Double.NaN;
      }
      return r;
    }

    /** ln of the quote volume (BTC), NaN when the hour is missing or had no trade. */
    double[] logVolumes() {
      double[] v = new double[quote.length];
      for (int i = 0; i < quote.length; i++) v[i] = quote[i] > 0 ? Math.log(quote[i]) : Double.NaN;
      return v;
    }
  }

  /** {@code announced}: the date of every logged event, with or without Binance bars. */
  record Dataset(String source, Instant fetchedAt, List<Instant> announced, List<Event> events) {}

  private final ObjectMapper mapper;
  private final String configured;
  private volatile Dataset cached;

  PumpEvents(ObjectMapper mapper, @Value("${pif.integrity.events:}") String configured) {
    this.mapper = mapper;
    this.configured = configured;
  }

  Optional<Dataset> dataset() {
    Dataset d = cached;
    if (d != null) return Optional.of(d);
    Optional<Path> file = locate();
    if (file.isEmpty()) return Optional.empty();
    synchronized (this) {
      if (cached == null) cached = read(file.get());
      return Optional.of(cached);
    }
  }

  /** The {@value #SCENARIOS} test-period events announced by the most channels (ties: earliest first). */
  static List<Event> scenarios(Dataset d) {
    return d.events().stream().filter(e -> !e.tau().isBefore(TEST_START))
        .sorted(Comparator.comparingInt(Event::channels).reversed().thenComparing(Event::tau))
        .limit(SCENARIOS).sorted(Comparator.comparing(Event::tau)).toList();
  }

  private Optional<Path> locate() {
    List<String> candidates = configured.isBlank()
        ? List.of("market-data/crypto/data/pump-events.json.gz", "../market-data/crypto/data/pump-events.json.gz")
        : List.of(configured);
    return candidates.stream().map(Path::of).filter(Files::isRegularFile).findFirst();
  }

  private Dataset read(Path file) {
    try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
      JsonNode root = mapper.readTree(in);
      List<Event> events = new ArrayList<>();
      List<Instant> announced = new ArrayList<>();
      for (JsonNode e : root.path("events")) {
        Instant tau = Instant.parse(e.path("tau").asString());
        announced.add(tau);
        if (!e.path("available").asBoolean(false)) continue;
        JsonNode h = e.path("hourly");
        JsonNode m = e.path("minute");
        String coin = e.path("coin").asString();
        events.add(new Event(coin + "-" + tau.toString().substring(0, 10).replace("-", ""), coin, tau,
            e.path("channels").asInt(), Instant.parse(h.path("start").asString()), numbers(h.path("close")),
            numbers(h.path("quote")), m.path("open").asDouble(), m.path("vwap5").isNumber() ? m.path("vwap5").asDouble()
                : null, m.path("peak").asDouble()));
      }
      events.sort(Comparator.comparing(Event::tau));
      announced.sort(Comparator.naturalOrder());
      return new Dataset(root.path("source").asString(), Instant.parse(root.path("fetchedAt").asString()),
          List.copyOf(announced), List.copyOf(events));
    } catch (IOException e) {
      throw new IllegalStateException("pump-and-dump event file unreadable: " + file, e);
    }
  }

  private static double[] numbers(JsonNode array) {
    double[] out = new double[array.size()];
    for (int i = 0; i < out.length; i++) out[i] = array.get(i).isNumber() ? array.get(i).asDouble() : Double.NaN;
    return out;
  }
}
