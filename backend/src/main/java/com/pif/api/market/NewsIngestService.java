package com.pif.api.market;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.ObjectMapper;

/**
 * Live news poller. On a schedule it pulls real headlines from the configured sources (Finnhub, Marketaux,
 * extra RSS feeds) and upserts <b>title + link + date only</b> into {@code market_news_items_real}, which
 * {@link NewsService} already serves to the French tape. Nothing is called from a user request: the UI reads
 * the cached rows, so the demo never depends on a live call or burns a free-tier quota.
 *
 * <p>Robust by design: each source is isolated in try/catch, the poll never throws, and the whole bean only
 * exists when {@code NEWS_LIVE=true} (see {@link NewsIngestConfig}). Non-French titles are optionally
 * translated to French through the local Ollama model so they appear on the FR tape.
 */
public class NewsIngestService {

  private static final Logger log = LoggerFactory.getLogger(NewsIngestService.class);
  /** The feed shows this many headlines: no use translating more. */
  static final int SHOWN = 40;
  private static final int MAX_PER_SOURCE = 25;
  /** The free plan answers 25 times a day (read in its replies): one call an hour. */
  private static final Duration MARKETAUX_EVERY = Duration.ofMinutes(59);

  private final JdbcClient jdbc;
  private final NewsIngestProperties props;
  /** Null when {@code NEWS_TRANSLATE=false}. */
  private final NewsTranslator translator;
  /** Translating takes minutes: never on the thread that also runs the market clock. */
  private final ExecutorService translating = Executors.newSingleThreadExecutor(r -> {
    Thread t = new Thread(r, "news-translate");
    t.setDaemon(true);
    return t;
  });
  private final AtomicBoolean busy = new AtomicBoolean();
  private final ObjectMapper mapper;
  private final NewsPreviews previews;
  private Instant lastMarketaux = Instant.EPOCH;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

  public NewsIngestService(JdbcClient jdbc, NewsIngestProperties props, NewsTranslator translator,
      ObjectMapper mapper, NewsPreviews previews) {
    this.jdbc = jdbc;
    this.props = props;
    this.translator = translator;
    this.mapper = mapper;
    this.previews = previews;
  }

  @Scheduled(fixedDelayString = "${NEWS_POLL_MS:900000}", initialDelayString = "${NEWS_POLL_INITIAL_MS:15000}")
  public void poll() {
    if (journal == null) {
      pollOnce();
      return;
    }
    journal.run("NEWS_IMPORT", "SCHEDULED", null, this::pollOnce);
  }

  private com.pif.api.ops.JobJournal.Outcome pollOnce() {
    try {
      ensureSources();
    } catch (Exception e) {
      log.warn("News live: impossible d'enregistrer les sources ({}).", rootMessage(e));
      return new com.pif.api.ops.JobJournal.Outcome("FAILURE", null, null, null,
          "sources non enregistrées : " + rootMessage(e));
    }
    failedSources = 0;
    int total = 0;
    total += safe("Finnhub", this::pollFinnhub);
    total += safe("Marketaux", this::pollMarketaux);
    total += safe("RSS", this::pollRss);
    if (total > 0) log.info("News live: {} éléments à jour dans market_news_items_real.", total);
    translateInBackground();
    String message = total + " éléments à jour" + (failedSources > 0 ? ", " + failedSources + " source(s) indisponible(s)" : "");
    return new com.pif.api.ops.JobJournal.Outcome(failedSources == 3 ? "FAILURE" : failedSources > 0 ? "PARTIAL"
        : "SUCCESS", null, (long) total, (long) failedSources, message);
  }

  /** Puts the newest foreign titles into French, one at a time, newest first. */
  private void translateInBackground() {
    if (translator == null || !busy.compareAndSet(false, true)) return;
    translating.execute(() -> {
      try {
        translatePending();
      } finally {
        busy.set(false);
      }
    });
  }

  private record Pending(String id, String title, String language) {}

  private void translatePending() {
    List<Pending> pending = jdbc.sql("""
        SELECT id::text AS id, title, language FROM (
          SELECT id, title, language, published_at FROM market_news_items_real
          WHERE source_id IN ('FINNHUB', 'MARKETAUX') ORDER BY published_at DESC LIMIT ?) newest
        WHERE language NOT ILIKE 'fr%' ORDER BY published_at DESC
        """)
        .param(SHOWN)
        .query((rs, i) -> new Pending(rs.getString("id"), rs.getString("title"), rs.getString("language")))
        .list();
    int done = 0;
    for (Pending p : pending) {
      try {
        String fr = translator.toFrench(p.title()).orElse(null);
        if (fr == null) continue;
        done += jdbc.sql("""
            UPDATE market_news_items_real SET title = ?, summary = ?, language = 'fr'
            WHERE id = ?::uuid AND title = ?
            """)
            .params(fr, "Titre original (" + p.language() + ") : " + p.title(), p.id(), p.title())
            .update();
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return;
      } catch (Exception e) {
        log.warn("News live: traduction indisponible ({}). {} titre(s) en attente.", rootMessage(e), pending.size() - done);
        return;
      }
    }
    if (done > 0) log.info("News live: {} titre(s) traduit(s) en français.", done);
  }

  private int failedSources;
  @org.springframework.beans.factory.annotation.Autowired(required = false)
  private com.pif.api.ops.JobJournal journal;


  private interface Source {
    int run() throws Exception;
  }

  private int safe(String name, Source s) {
    try {
      return s.run();
    } catch (Exception e) {
      log.warn("News live: source {} indisponible ({}). Cache conservé.", name, rootMessage(e));
      failedSources++;
      return 0;
    }
  }

  // ------------------------------------------------------------------ sources

  private int pollFinnhub() throws Exception {
    if (!props.hasFinnhub()) return 0;
    String body = httpGet("https://finnhub.io/api/v1/news?category=general&token=" + props.finnhubKey());
    List<?> arr = mapper.readValue(body, List.class);
    int n = 0;
    Map<String, String> pictures = new HashMap<>();
    for (Object o : arr) {
      if (!(o instanceof Map<?, ?> m) || n >= MAX_PER_SOURCE) break;
      String title = str(m.get("headline"));
      String url = str(m.get("url"));
      String extId = str(m.get("id"));
      if (title.isBlank() || url.isBlank() || extId.isBlank()) continue;
      Instant at = m.get("datetime") instanceof Number num ? Instant.ofEpochSecond(num.longValue()) : Instant.now();
      upsert("FINNHUB", extId, title, url, at, "en", "US", str(m.get("source")));
      NewsPreviews.secure(str(m.get("image"))).ifPresent(p -> pictures.put(url, p));
      n++;
    }
    if (n > 0) previews.replace("FINNHUB", pictures);
    return n;
  }

  @SuppressWarnings("unchecked")
  private int pollMarketaux() throws Exception {
    if (!props.hasMarketaux() || Instant.now().isBefore(lastMarketaux.plus(MARKETAUX_EVERY))) return 0;
    lastMarketaux = Instant.now();
    String body = httpGet("https://api.marketaux.com/v1/news/all?language=en&filter_entities=true&limit=3&api_token="
        + props.marketauxKey());
    Map<String, Object> root = mapper.readValue(body, Map.class);
    Object data = root.get("data");
    if (!(data instanceof List<?> list)) return 0;
    int n = 0;
    Map<String, String> pictures = new HashMap<>();
    for (Object o : list) {
      if (!(o instanceof Map<?, ?> m) || n >= MAX_PER_SOURCE) break;
      String title = str(m.get("title"));
      String url = str(m.get("url"));
      String extId = str(m.get("uuid"));
      if (title.isBlank() || url.isBlank() || extId.isBlank() || isHomePage(title)) continue;
      upsert("MARKETAUX", extId, title, url, parseIso(str(m.get("published_at"))), "en", "GLOBAL",
          str(m.get("source")));
      NewsPreviews.secure(str(m.get("image_url"))).ifPresent(p -> pictures.put(url, p));
      n++;
    }
    if (n > 0) previews.replace("MARKETAUX", pictures);
    return n;
  }

  private int pollRss() throws Exception {
    int n = 0;
    for (NewsIngestProperties.RssFeed feed : props.rssFeeds()) {
      try {
        String xml = httpGet(feed.url());
        Matcher items = Pattern.compile("<item[\\s\\S]*?</item>", Pattern.CASE_INSENSITIVE).matcher(xml);
        int c = 0;
        Map<String, String> seen = new HashMap<>();
        while (items.find() && c < MAX_PER_SOURCE) {
          String block = items.group();
          String title = unescape(tag(block, "title"));
          String link = tag(block, "link").isBlank() ? tag(block, "guid") : tag(block, "link");
          if (title.isBlank() || link.isBlank()) continue;
          String extId = sha1(link);
          Instant at = parseRss(tag(block, "pubDate"));
          upsert(feed.sourceId(), extId, title, link, at, feed.language(), feed.market(), feed.name());
          NewsPreviews.read(block).ifPresent(p -> seen.put(link, p));
          c++;
          n++;
        }
        if (c > 0) previews.replace(feed.sourceId(), seen);
      } catch (Exception e) {
        log.warn("News live: flux RSS {} KO ({}).", feed.sourceId(), rootMessage(e));
      }
    }
    return n;
  }

  /** The news table has a FK to market_data_sources; register each source once (idempotent). */
  private void ensureSources() {
    if (props.hasFinnhub()) ensureSource("FINNHUB", "Finnhub", "API", "US", "https://finnhub.io");
    if (props.hasMarketaux()) ensureSource("MARKETAUX", "Marketaux", "API", "GLOBAL", "https://www.marketaux.com");
    for (NewsIngestProperties.RssFeed f : props.rssFeeds()) {
      ensureSource(f.sourceId(), f.name(), "RSS", f.market(), null);
    }
  }

  private void ensureSource(String id, String name, String kind, String market, String homepage) {
    jdbc.sql("""
        INSERT INTO market_data_sources (id, name, kind, market, homepage_url, license_note)
        VALUES (?,?,?,?,?,?)
        ON CONFLICT (id) DO NOTHING
        """)
        .params(Arrays.asList(id, name, kind, market, homepage,
            "Titres et liens uniquement — usage pédagogique."))
        .update();
  }

  // ------------------------------------------------------------------ write

  /** A title already in French keeps its translation: the source sends the same headline again at every poll. */
  private void upsert(String sourceId, String extId, String title, String url, Instant at,
      String language, String market, String sourceName) {
    String category = sourceName == null || sourceName.isBlank() ? sourceId : sourceName;
    jdbc.sql("""
        INSERT INTO market_news_items_real AS known
          (source_id, external_id, title, original_url, published_at, language, market, category, verification)
        VALUES (?,?,?,?,?,?,?,?, 'TITLE_LINK_ONLY')
        ON CONFLICT (source_id, external_id) DO UPDATE SET
          title = CASE WHEN known.language ILIKE 'fr%' AND EXCLUDED.language NOT ILIKE 'fr%' THEN known.title ELSE EXCLUDED.title END,
          original_url = EXCLUDED.original_url,
          published_at = EXCLUDED.published_at,
          collected_at = NOW()
        """)
        .params(Arrays.asList(sourceId, extId, title, url, Timestamp.from(at), language == null ? "en" : language,
            market, category))
        .update();
  }

  // ------------------------------------------------------------------ helpers

  private String httpGet(String url) throws Exception {
    HttpRequest req = HttpRequest.newBuilder(URI.create(url))
        .timeout(Duration.ofSeconds(10))
        .header("User-Agent", "MarketTradingRoom/1.0")
        .GET()
        .build();
    HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
    if (res.statusCode() / 100 != 2) throw new RuntimeException("HTTP " + res.statusCode());
    return res.body();
  }

  /** Marketaux sometimes lists the home page of an institution as an article. */
  static boolean isHomePage(String title) {
    return title.toLowerCase(java.util.Locale.ROOT).matches(".*\\bofficial (web ?)?(site|page|portal)\\b.*");
  }

  private static String str(Object o) {
    return o == null ? "" : String.valueOf(o).trim();
  }

  private static String tag(String block, String name) {
    Matcher m = Pattern.compile("<" + name + "[^>]*>([\\s\\S]*?)</" + name + ">", Pattern.CASE_INSENSITIVE)
        .matcher(block);
    if (!m.find()) return "";
    return unescape(m.group(1).replaceAll("<!\\[CDATA\\[|\\]\\]>", "").trim());
  }

  private static String unescape(String s) {
    return HtmlUtils.htmlUnescape(s.replace("&apos;", "'")).trim();
  }

  private static Instant parseIso(String s) {
    try {
      return OffsetDateTime.parse(s).toInstant();
    } catch (Exception e) {
      return Instant.now();
    }
  }

  private static Instant parseRss(String s) {
    if (s == null || s.isBlank()) return Instant.now();
    try {
      return OffsetDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
    } catch (Exception e) {
      return Instant.now();
    }
  }

  private static String sha1(String s) {
    try {
      var md = java.security.MessageDigest.getInstance("SHA-1");
      byte[] d = md.digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder();
      for (byte b : d) sb.append(String.format("%02x", b));
      return sb.substring(0, 32);
    } catch (Exception e) {
      return Integer.toHexString(s.hashCode());
    }
  }

  private static String rootMessage(Throwable e) {
    Throwable c = e;
    while (c.getCause() != null && c.getCause() != c) c = c.getCause();
    return c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage();
  }
}
