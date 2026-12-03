package com.pif.api.market;

import java.util.List;

/**
 * Resolved configuration for the live news poller, read once from {@code apps/api/.env}. The whole module is
 * OFF unless {@code NEWS_LIVE=true}; then it polls whichever sources have a key / feed and upserts titles +
 * links into {@code market_news_items_real} (which {@link NewsService} already serves). Keys are read from the
 * environment and never logged.
 *
 * @param live        master switch ({@code NEWS_LIVE})
 * @param finnhubKey  Finnhub token ({@code NEWS_FINNHUB_KEY}); blank disables that source
 * @param marketauxKey Marketaux token ({@code NEWS_MARKETAUX_KEY}); blank disables that source
 * @param rssFeeds    extra RSS feeds as {@code source_id|url|lang|market} ({@code NEWS_RSS_FEEDS}, comma-separated)
 * @param pollMs      delay between polls in ms ({@code NEWS_POLL_MS}, default 15 min)
 * @param translate   translate non-FR titles to French via the local Ollama model ({@code NEWS_TRANSLATE})
 */
public record NewsIngestProperties(
    boolean live,
    String finnhubKey,
    String marketauxKey,
    List<RssFeed> rssFeeds,
    long pollMs,
    boolean translate) {

  /** One authorized RSS feed. */
  public record RssFeed(String sourceId, String url, String language, String market) {}

  boolean hasFinnhub() {
    return finnhubKey != null && !finnhubKey.isBlank();
  }

  boolean hasMarketaux() {
    return marketauxKey != null && !marketauxKey.isBlank();
  }
}
