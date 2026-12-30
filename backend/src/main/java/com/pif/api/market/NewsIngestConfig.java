package com.pif.api.market;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import tools.jackson.databind.ObjectMapper;

/**
 * Enables the live news poller only when {@code NEWS_LIVE=true} in {@code backend/.env}. Without it, none of
 * these beans load: the app is byte-for-byte the current behaviour (the pedagogical FR catalog / warehouse
 * news). Settings: {@code NEWS_FINNHUB_KEY}, {@code NEWS_MARKETAUX_KEY}, {@code NEWS_RSS_FEEDS}
 * (comma-separated {@code source_id|url|lang|market|name}; four French newsrooms by default), {@code NEWS_POLL_MS} (default 900000),
 * {@code NEWS_TRANSLATE} (default true — translate non-FR titles via the local Ollama model),
 * {@code NEWS_TRANSLATE_MODEL} (default {@code llama3.1:8b}).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "NEWS_LIVE", havingValue = "true")
public class NewsIngestConfig {

  private static final Logger log = LoggerFactory.getLogger(NewsIngestConfig.class);

  @Bean
  NewsIngestProperties newsIngestProperties(Environment env) {
    String finnhub = trim(env.getProperty("NEWS_FINNHUB_KEY"));
    String marketaux = trim(env.getProperty("NEWS_MARKETAUX_KEY"));
    List<NewsIngestProperties.RssFeed> feeds = parseFeeds(env.getProperty("NEWS_RSS_FEEDS"));
    long pollMs = parseLong(env.getProperty("NEWS_POLL_MS"), 900_000L);
    boolean translate = !"false".equalsIgnoreCase(trim(env.getProperty("NEWS_TRANSLATE")));
    log.info("News live ACTIVÉ — Finnhub:{} Marketaux:{} RSS:{} traduction FR:{} (clés masquées).",
        !finnhub.isBlank(), !marketaux.isBlank(), feeds.size(), translate);
    return new NewsIngestProperties(true, finnhub, marketaux, feeds, pollMs, translate);
  }

  @Bean
  NewsIngestService newsIngestService(JdbcClient jdbc, NewsIngestProperties props, Environment env,
      ObjectMapper mapper, NewsPreviews previews) {
    NewsTranslator translator = props.translate()
        ? new NewsTranslator(orDefault(env.getProperty("ECHO_OLLAMA_URL"), "http://localhost:11434"),
            orDefault(env.getProperty("NEWS_TRANSLATE_MODEL"), "llama3.1:8b"), mapper)
        : null;
    return new NewsIngestService(jdbc, props, translator, mapper, previews);
  }

  private static List<NewsIngestProperties.RssFeed> parseFeeds(String raw) {
    List<NewsIngestProperties.RssFeed> out = new ArrayList<>();
    if (raw == null || raw.isBlank()) return NewsIngestProperties.FRENCH_PRESS;
    for (String entry : raw.split(",")) {
      String[] p = entry.split("\\|");
      if (p.length < 2 || p[1].trim().isBlank()) continue;
      out.add(new NewsIngestProperties.RssFeed(
          p[0].trim(),
          p[1].trim(),
          p.length > 2 && !p[2].isBlank() ? p[2].trim() : "fr",
          p.length > 3 && !p[3].isBlank() ? p[3].trim() : "TN",
          p.length > 4 && !p[4].isBlank() ? p[4].trim() : p[0].trim()));
    }
    return out;
  }

  private static String orDefault(String s, String fallback) {
    return trim(s).isBlank() ? fallback : trim(s);
  }

  private static String trim(String s) {
    return s == null ? "" : s.trim();
  }

  private static long parseLong(String s, long fallback) {
    if (s == null || s.isBlank()) return fallback;
    try {
      long v = Long.parseLong(s.trim());
      return v > 0 ? v : fallback;
    } catch (NumberFormatException e) {
      return fallback;
    }
  }
}
