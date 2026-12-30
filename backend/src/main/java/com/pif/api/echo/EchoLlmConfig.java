package com.pif.api.echo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import tools.jackson.databind.ObjectMapper;

/**
 * Wires the active {@link IntentClassifier}. Default is the deterministic router; the Ollama classifier is
 * selected only when {@code ECHO_LLM_PROVIDER=ollama} is present in {@code backend/.env}. Related settings:
 * {@code ECHO_OLLAMA_URL} (default {@code http://localhost:11434}), {@code ECHO_OLLAMA_MODEL} (default
 * {@code llama3.1:8b}), {@code ECHO_OLLAMA_TIMEOUT_MS} (default {@code 3000}). No new dependency, no external
 * service when disabled.
 *
 * <p>When Ollama is enabled, a shared {@link OllamaClient} bean is also registered so FinStories comment
 * moderation can reuse the same HTTP client.
 */
@Configuration
public class EchoLlmConfig {

  private static final Logger log = LoggerFactory.getLogger(EchoLlmConfig.class);

  @Bean
  EchoLlmProperties echoLlmProperties(Environment env) {
    boolean enabled = "ollama".equalsIgnoreCase(trim(env.getProperty("ECHO_LLM_PROVIDER")));
    String url = orDefault(env.getProperty("ECHO_OLLAMA_URL"), "http://localhost:11434");
    String model = orDefault(env.getProperty("ECHO_OLLAMA_MODEL"), "llama3.1:8b");
    int timeout = parseInt(env.getProperty("ECHO_OLLAMA_TIMEOUT_MS"), 3000);
    return new EchoLlmProperties(enabled, enabled ? "ollama" : "none", model, url, timeout);
  }

  @Bean
  @ConditionalOnProperty(name = "ECHO_LLM_PROVIDER", havingValue = "ollama", matchIfMissing = false)
  OllamaClient ollamaClient(EchoLlmProperties props, ObjectMapper mapper) {
    return new RestClientOllamaClient(props, mapper);
  }

  @Bean
  IntentClassifier intentClassifier(
      EchoLlmProperties props, ObjectMapper mapper, ObjectProvider<OllamaClient> ollama) {
    if (!props.enabled()) {
      log.info("Finboursa: classifieur d'intentions = routeur déterministe (aucun LLM).");
      return new DeterministicIntentClassifier();
    }
    OllamaClient client = ollama.getIfAvailable();
    if (client == null) {
      log.warn("Finboursa: ECHO_LLM_PROVIDER=ollama mais aucun bean OllamaClient — repli déterministe.");
      return new DeterministicIntentClassifier();
    }
    log.info("Finboursa: classifieur d'intentions = Ollama (modèle {}, {}ms, {}). Repli déterministe garanti.",
        props.model(), props.timeoutMs(), props.url());
    return new OllamaIntentClassifier(client, props, mapper);
  }

  private static String trim(String s) {
    return s == null ? "" : s.trim();
  }

  private static String orDefault(String s, String fallback) {
    return s == null || s.isBlank() ? fallback : s.trim();
  }

  private static int parseInt(String s, int fallback) {
    if (s == null || s.isBlank()) return fallback;
    try {
      int v = Integer.parseInt(s.trim());
      return v > 0 ? v : fallback;
    } catch (NumberFormatException e) {
      return fallback;
    }
  }
}
