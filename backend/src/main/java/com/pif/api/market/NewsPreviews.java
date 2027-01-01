package com.pif.api.market;

import java.net.URI;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * The picture a source publishes beside a headline. It belongs to the source: its address is kept in memory for the
 * articles listed now, never stored; only title, link and date are. The picture itself stays at the source.
 */
@Component
public class NewsPreviews {

  private static final Pattern MEDIA =
      Pattern.compile("<(?:media:content|media:thumbnail|enclosure)\\b[^>]*\\burl=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

  /** Source → article address → picture address: a new reading of a source replaces the previous one. */
  private final Map<String, Map<String, String>> bySource = new ConcurrentHashMap<>();

  /** A picture shared by several articles is the logo of the agency, not a photo of the subject: it is left out. */
  void replace(String sourceId, Map<String, String> pictures) {
    Map<String, String> photos = new HashMap<>(pictures);
    Collection<String> all = pictures.values();
    photos.values().removeIf(p -> p.toLowerCase(java.util.Locale.ROOT).contains("logo")
        || all.stream().filter(p::equals).count() > 1);
    bySource.put(sourceId, Map.copyOf(photos));
  }

  Optional<String> of(String sourceId, String articleUrl) {
    Map<String, String> known = sourceId == null || articleUrl == null ? null : bySource.get(sourceId);
    return known == null ? Optional.empty() : Optional.ofNullable(known.get(articleUrl));
  }

  /** The first picture of an RSS item served over https. */
  static Optional<String> read(String item) {
    Matcher m = MEDIA.matcher(item);
    while (m.find()) {
      Optional<String> url = secure(HtmlUtils.htmlUnescape(m.group(1).trim()));
      if (url.isPresent()) return url;
    }
    return Optional.empty();
  }

  static Optional<String> secure(String url) {
    try {
      URI u = new URI(url == null ? "" : url);
      return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null ? Optional.of(url) : Optional.empty();
    } catch (java.net.URISyntaxException e) {
      return Optional.empty();
    }
  }
}
