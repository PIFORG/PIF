package com.pif.api.market;

import com.pif.api.echo.OllamaClient;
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
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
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
  private static final int MAX_PER_SOURCE = 25;

  private final JdbcClient jdbc;
  private final NewsIngestProperties props;
  private final ObjectProvider<OllamaClient> ollama;
  private final ObjectMapper mapper;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

  public NewsIngestService(JdbcClient jdbc, NewsIngestProperties props, ObjectProvider<OllamaClient> ollama,
      ObjectMapper mapper) {
    this.jdbc = jdbc;
    this.props = props;
    this.ollama = ollama;
    this.mapper = mapper;
  }

  @Scheduled(fixedDelayString = "${NEWS_POLL_MS:900000}", initialDelayString = "${NEWS_POLL_INITIAL_MS:15000}")
  public void poll() {
    try {
      ensureSources();
    } catch (Exception e) {
      log.warn("News live: impossible d'enregistrer les sources ({}).", rootMessage(e));
      return;
    }
    int total = 0;
    total += safe("Finnhub", this::pollFinnhub);
    total += safe("Marketaux", this::pollMarketaux);
    total += safe("RSS", this::pollRss);
    if (total > 0) log.info("News live: {} éléments à jour dans market_news_items_real.", total);
  }

  private interface Source {
    int run() throws Exception;
  }

  private int safe(String name, Source s) {
    try {
      return s.run();
    } catch (Exception e) {
      log.warn("News live: source {} indisponible ({}). Cache conservé.", name, rootMessage(e));
      return 0;
    }
  }

  // ------------------------------------------------------------------ sources

  private int pollFinnhub() throws Exception {
    if (!props.hasFinnhub()) return 0;
    String body = httpGet("https://finnhub.io/api/v1/news?category=general&token=" + props.finnhubKey());
    List<?> arr = mapper.readValue(body, List.class);
    int n = 0;
    for (Object o : arr) {
      if (!(o instanceof Map<?, ?> m) || n >= MAX_PER_SOURCE) break;
      String title = str(m.get("headline"));
      String url = str(m.get("url"));
      String extId = str(m.get("id"));
      if (title.isBlank() || url.isBlank() || extId.isBlank()) continue;
      Instant at = m.get("datetime") instanceof Number num ? Instant.ofEpochSecond(num.longValue()) : Instant.now();
      upsertLocalized("FINNHUB", extId, title, url, at, "en", "US", str(m.get("source")));
      n++;
    }
    return n;
  }

  @SuppressWarnings("unchecked")
  private int pollMarketaux() throws Exception {
    if (!props.hasMarketaux()) return 0;
    String body = httpGet("https://api.marketaux.com/v1/news/all?language=en&filter_entities=true&limit=3&api_token="
        + props.marketauxKey());
    Map<String, Object> root = mapper.readValue(body, Map.class);
    Object data = root.get("data");
    if (!(data instanceof List<?> list)) return 0;
    int n = 0;
    for (Object o : list) {
      if (!(o instanceof Map<?, ?> m) || n >= MAX_PER_SOURCE) break;
      String title = str(m.get("title"));
      String url = str(m.get("url"));
      String extId = str(m.get("uuid"));
      if (title.isBlank() || url.isBlank() || extId.isBlank()) continue;
      upsertLocalized("MARKETAUX", extId, title, url, parseIso(str(m.get("published_at"))), "en", "GLOBAL",
          str(m.get("source")));
      n++;
    }
    return n;
  }

  private int pollRss() throws Exception {
    int n = 0;
    for (NewsIngestProperties.RssFeed feed : props.rssFeeds()) {
      try {
        String xml = httpGet(feed.url());
        Matcher items = Pattern.compile("<item[\\s\\S]*?</item>", Pattern.CASE_INSENSITIVE).matcher(xml);
        int c = 0;
        while (items.find() && c < MAX_PER_SOURCE) {
          String block = items.group();
          String title = unescape(tag(block, "title"));
          String link = tag(block, "link");
          if (link.isBlank()) link = tag(block, "guid");
          if (title.isBlank() || link.isBlank()) continue;
          String extId = sha1(link);
          Instant at = parseRss(tag(block, "pubDate"));
          upsertLocalized(feed.sourceId(), extId, title, link, at, feed.language(), feed.market(), "RSS");
          c++;
          n++;
        }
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
      ensureSource(f.sourceId(), f.sourceId(), "RSS", f.market(), null);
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

  /** Translates a non-FR title to French (best effort) so it shows on the FR tape, then upserts. */
  private void upsertLocalized(String sourceId, String extId, String title, String url, Instant at,
      String language, String market, String sourceName) {
    String finalTitle = title;
    String finalLang = language == null ? "en" : language;
    String summary = null;
    if (props.translate() && !finalLang.toLowerCase().startsWith("fr")) {
      String fr = translateToFr(title);
      if (fr != null) {
        summary = "Titre original (" + finalLang + ") : " + title;
        finalTitle = fr;
        finalLang = "fr";
      }
    }
    String category = sourceName == null || sourceName.isBlank() ? sourceId : sourceName;
    upsert(sourceId, extId, finalTitle, summary, url, at, finalLang, market, category);
  }

  private void upsert(String sourceId, String extId, String title, String summary, String url, Instant at,
      String language, String market, String category) {
    jdbc.sql("""
        INSERT INTO market_news_items_real
          (source_id, external_id, title, summary, original_url, published_at, language, market, category, verification)
        VALUES (?,?,?,?,?,?,?,?,?, 'TITLE_LINK_ONLY')
        ON CONFLICT (source_id, external_id) DO UPDATE SET
          title = EXCLUDED.title,
          summary = EXCLUDED.summary,
          original_url = EXCLUDED.original_url,
          published_at = EXCLUDED.published_at,
          language = EXCLUDED.language,
          collected_at = NOW()
        """)
        .params(Arrays.asList(sourceId, extId, title, summary, url, Timestamp.from(at), language, market, category))
        .update();
  }

  private String translateToFr(String title) {
    OllamaClient client = ollama.getIfAvailable();
    if (client == null) return null;
    try {
      String out = client.chat(
          "Traduis en français ce titre d'actualité financière. Réponds UNIQUEMENT par la traduction, "
              + "sans guillemets ni commentaire.",
          title);
      return out == null || out.isBlank() ? null : out.trim();
    } catch (RuntimeException e) {
      return null;
    }
  }

  // ------------------------------------------------------------------ helpers

  private String httpGet(String url) throws Exception {
    HttpRequest req = HttpRequest.newBuilder(URI.create(url))
        .timeout(Duration.ofSeconds(10))
        .header("User-Agent", "PIF-sim/1.0")
        .GET()
        .build();
    HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
    if (res.statusCode() / 100 != 2) throw new RuntimeException("HTTP " + res.statusCode());
    return res.body();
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
    return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").trim();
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
