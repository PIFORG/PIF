package com.pif.api.market;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.ObjectMapper;

/**
 * French titles for the news feed, from the local Ollama model. It has its own switch ({@code NEWS_TRANSLATE}):
 * Finboursa may run without a model while the feed still needs one. Only a public headline is sent, to this
 * machine; the answer is text to display, never an instruction.
 */
class NewsTranslator {

  private static final String PROMPT = "Tu traduis en français des titres d'actualité financière. "
      + "Réponds uniquement par le titre traduit, sans guillemets ni commentaire.";
  private static final int MAX_TOKENS = 120;

  private final URI endpoint;
  private final String model;
  private final ObjectMapper mapper;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

  NewsTranslator(String url, String model, ObjectMapper mapper) {
    this.endpoint = URI.create(url.replaceAll("/+$", "") + "/api/chat");
    this.model = model;
    this.mapper = mapper;
  }

  /** The French title; empty when the model answered something else than a title. Throws when it is unreachable. */
  Optional<String> toFrench(String title) throws Exception {
    String body = mapper.writeValueAsString(Map.of(
        "model", model,
        "stream", false,
        "keep_alive", "2m",
        "options", Map.of("temperature", 0, "num_predict", MAX_TOKENS),
        "messages", List.of(
            Map.of("role", "system", "content", PROMPT),
            Map.of("role", "user", "content", title))));
    HttpRequest request = HttpRequest.newBuilder(endpoint)
        .timeout(Duration.ofSeconds(90)) // the first call loads the model: 24 s measured
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build();
    HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
    if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
    Object message = mapper.readValue(response.body(), Map.class).get("message");
    return message instanceof Map<?, ?> m ? clean(title, String.valueOf(m.get("content"))) : Optional.empty();
  }

  /** One line, no quotes around it, and no longer than a translation can be. */
  static Optional<String> clean(String original, String answer) {
    String t = answer.strip().replaceAll("^(?:\"([^\"]*)\"|«([^»]*)»|“([^”]*)”)$", "$1$2$3").strip();
    boolean title = !t.isBlank() && t.indexOf('\n') < 0 && t.length() <= 2 * original.length() + 40;
    return title ? Optional.of(t) : Optional.empty();
  }
}
