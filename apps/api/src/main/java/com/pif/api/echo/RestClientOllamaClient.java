package com.pif.api.echo;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * {@link OllamaClient} over Ollama's {@code POST /api/chat}, using Spring's {@link RestClient} (already on
 * the classpath — no new dependency). The request pins the model, disables streaming, sets a low
 * {@code num_predict} (a tiny JSON is all we need) and optionally constrains the output with a
 * JSON-schema {@code format}. News text is never sent: only the system prompt and the user's question.
 * The HTTP read timeout is a backstop; the hard budget is enforced by callers via a bounded future.
 */
final class RestClientOllamaClient implements OllamaClient {

  private final RestClient http;
  private final ObjectMapper mapper;
  private final String model;

  RestClientOllamaClient(EchoLlmProperties props, ObjectMapper mapper) {
    this.mapper = mapper;
    this.model = props.model();
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofMillis(Math.min(props.timeoutMs(), 2000)));
    factory.setReadTimeout(Duration.ofMillis(props.timeoutMs() + 1000L));
    this.http = RestClient.builder().baseUrl(props.url()).requestFactory(factory).build();
  }

  @Override
  public String chat(String systemPrompt, String userMessage, Map<String, Object> format) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("model", model);
    body.put("stream", false);
    body.put("keep_alive", "10m");
    if (format != null) body.put("format", format);
    body.put("options", Map.of("temperature", 0, "num_predict", 64));
    body.put("messages", List.of(
        Map.of("role", "system", "content", systemPrompt),
        Map.of("role", "user", "content", userMessage)));

    String payload = mapper.writeValueAsString(body);
    String response = http.post()
        .uri("/api/chat")
        .contentType(MediaType.APPLICATION_JSON)
        .body(payload)
        .retrieve()
        .body(String.class);

    Map<?, ?> envelope = mapper.readValue(response == null ? "" : response, Map.class);
    Object message = envelope.get("message");
    if (message instanceof Map<?, ?> m) {
      Object content = m.get("content");
      return content == null ? "" : String.valueOf(content);
    }
    return "";
  }
}
