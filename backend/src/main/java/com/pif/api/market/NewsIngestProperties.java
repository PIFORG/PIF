package com.pif.api.market;

import java.util.List;

/**
 * Resolved configuration for the live news poller, read once from {@code backend/.env}. The whole module is
 * OFF unless {@code NEWS_LIVE=true}; then it polls whichever sources have a key / feed and upserts titles +
 * links into {@code market_news_items_real} (which {@link NewsService} already serves). Keys are read from the
 * environment and never logged.
 *
 * @param live        master switch ({@code NEWS_LIVE})
 * @param finnhubKey  Finnhub token ({@code NEWS_FINNHUB_KEY}); blank disables that source
 * @param marketauxKey Marketaux token ({@code NEWS_MARKETAUX_KEY}); blank disables that source
 * @param rssFeeds    extra RSS feeds as {@code source_id|url|lang|market|name} ({@code NEWS_RSS_FEEDS}, comma-separated);
 *                    without that setting, {@link #FRENCH_PRESS}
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
  public record RssFeed(String sourceId, String url, String language, String market, String name) {}

  /** The economy pages of four French newsrooms: public feeds, no key, each headline with a picture and a summary. */
  static final List<RssFeed> FRENCH_PRESS = List.of(
      new RssFeed("RSS_LEMONDE", "https://www.lemonde.fr/economie/rss_full.xml", "fr", "FR", "Le Monde"),
      new RssFeed("RSS_LEFIGARO", "https://www.lefigaro.fr/rss/figaro_economie.xml", "fr", "FR", "Le Figaro"),
      new RssFeed("RSS_BFM", "https://www.bfmtv.com/rss/economie/", "fr", "FR", "BFM Business"),
      new RssFeed("RSS_FRANCE24", "https://www.france24.com/fr/%C3%A9co-tech/rss", "fr", "FR", "France 24"));

  boolean hasFinnhub() {
    return finnhubKey != null && !finnhubKey.isBlank();
  }

  boolean hasMarketaux() {
    return marketauxKey != null && !marketauxKey.isBlank();
  }
}
