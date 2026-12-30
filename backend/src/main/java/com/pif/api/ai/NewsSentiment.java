package com.pif.api.ai;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The tone of the real news of each company, session by session (cahier §3.4.3).
 *
 * <p>Source: the company news of the 30 Dow Jones shares (Alpaca, title and link only), measured available from
 * 29 April 2026. A headline belongs to the first session whose close (16:00 in New York) comes after it: what is
 * published after the close, or on a closed day, belongs to the next session. The tone of a share on a session is the
 * mean Loughran-McDonald tone of its headlines; it is known at that session's close, and so can be used, with the
 * closes, to decide the next session. Tunis and Paris have no company news in base: the service says so.
 */
@Component
public class NewsSentiment {

  static final String SOURCE = "ALPACA_NEWS";
  static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
  static final LocalTime CLOSE = LocalTime.of(16, 0);
  /** Alpaca files Alphabet's news under GOOG (class C share); the Dow holds GOOGL (class A): same company. */
  static final Map<String, String> ALIASES = Map.of("GOOG", "GOOGL");

  /** One real headline, as stored. */
  record Headline(Instant publishedAt, String title, String url, List<String> symbols) {}

  /** A scored headline. */
  record Scored(Headline headline, LoughranMcDonald.Tone tone) {}

  /** The news of a share on one session: their mean tone and the headlines, latest first. */
  record Day(double tone, List<Scored> items) {
    int count() {
      return items.size();
    }
  }

  private final JdbcClient jdbc;
  private final LoughranMcDonald lexicon = LoughranMcDonald.load();
  private List<Headline> headlines;
  private final Map<AiMarket, Map<String, Map<LocalDate, Day>>> cache = new HashMap<>();

  @Autowired
  public NewsSentiment(@Autowired(required = false) JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Fixed headlines, for tests. */
  static NewsSentiment of(List<Headline> headlines) {
    NewsSentiment n = new NewsSentiment(null);
    n.headlines = List.copyOf(headlines);
    return n;
  }

  LoughranMcDonald lexicon() {
    return lexicon;
  }

  /** Whether the market has company news in base. */
  static boolean covers(AiMarket market) {
    return market == AiMarket.US;
  }

  private synchronized List<Headline> headlines() {
    if (headlines == null) {
      headlines = jdbc == null ? List.of() : jdbc.sql("""
          SELECT title, original_url, published_at, symbols FROM market_news_items_real
          WHERE source_id = :source ORDER BY published_at
          """).param("source", SOURCE).query((rs, n) -> new Headline(rs.getTimestamp("published_at").toInstant(),
              rs.getString("title"), rs.getString("original_url"),
              rs.getArray("symbols") == null ? List.of() : List.of((String[]) rs.getArray("symbols").getArray())))
          .list();
    }
    return headlines;
  }

  /** Per share, per session: the news known at that session's close. */
  synchronized Map<String, Map<LocalDate, Day>> days(AiPanel panel) {
    if (!covers(panel.market()) || panel.calendar().isEmpty()) return Map.of();
    return cache.computeIfAbsent(panel.market(), m -> build(panel));
  }

  private Map<String, Map<LocalDate, Day>> build(AiPanel panel) {
    java.util.Set<String> symbols = new java.util.HashSet<>();
    for (AiPanel.Series s : panel.series()) symbols.add(s.symbol());
    Map<String, Map<LocalDate, List<Scored>>> grouped = new HashMap<>();
    for (Headline h : headlines()) {
      Optional<LocalDate> session = session(panel.calendar(), h.publishedAt());
      if (session.isEmpty()) continue;
      LoughranMcDonald.Tone tone = lexicon.score(h.title());
      for (String raw : java.util.Set.copyOf(h.symbols().stream().map(x -> ALIASES.getOrDefault(x, x)).toList())) {
        String s = raw;
        if (!symbols.contains(s)) continue;
        grouped.computeIfAbsent(s, k -> new HashMap<>()).computeIfAbsent(session.get(), k -> new ArrayList<>())
            .add(new Scored(h, tone));
      }
    }
    Map<String, Map<LocalDate, Day>> out = new HashMap<>();
    for (var bySymbol : grouped.entrySet()) {
      Map<LocalDate, Day> days = new HashMap<>();
      for (var e : bySymbol.getValue().entrySet()) {
        List<Scored> items = new ArrayList<>(e.getValue());
        items.sort((a, b) -> b.headline().publishedAt().compareTo(a.headline().publishedAt()));
        double tone = items.stream().mapToDouble(x -> x.tone().tone()).average().orElse(0);
        days.put(e.getKey(), new Day(tone, List.copyOf(items)));
      }
      out.put(bySymbol.getKey(), days);
    }
    return out;
  }

  /** The session a headline belongs to: the first whose close comes after it, or none past the calendar. */
  static Optional<LocalDate> session(List<LocalDate> calendar, Instant publishedAt) {
    ZonedDateTime local = publishedAt.atZone(NEW_YORK);
    LocalDate day = local.toLocalDate();
    if (!local.toLocalTime().isBefore(CLOSE)) day = day.plusDays(1);
    int p = Collections.binarySearch(calendar, day);
    int i = p >= 0 ? p : -p - 1;
    return i < calendar.size() ? Optional.of(calendar.get(i)) : Optional.empty();
  }

  /** The first and last session with news, for the screen. */
  Optional<LocalDate[]> coverage(AiPanel panel) {
    LocalDate first = null;
    LocalDate last = null;
    for (var days : days(panel).values()) {
      for (LocalDate d : days.keySet()) {
        if (first == null || d.isBefore(first)) first = d;
        if (last == null || d.isAfter(last)) last = d;
      }
    }
    return first == null ? Optional.empty() : Optional.of(new LocalDate[] {first, last});
  }
}
