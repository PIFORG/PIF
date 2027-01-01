package com.pif.api.echo;

import java.util.Map;

/**
 * Minimal seam over the Ollama chat endpoint so classifiers can be unit-tested without a network.
 * The production implementation is {@link RestClientOllamaClient} (Spring {@code RestClient},
 * no new dependency). Implementations return the model's raw message content (the constrained JSON
 * string) or throw — any throw is treated as "model unavailable" and triggers the deterministic
 * fallback.
 */
public interface OllamaClient {

  /**
   * @param systemPrompt routing / moderation instructions
   * @param userMessage the user text (never news text — see docs/echo/SECURITY.md)
   * @param format optional JSON-schema object for Ollama {@code format}; null = unconstrained
   * @return the model's message content, expected to be the constrained JSON object
   */
  String chat(String systemPrompt, String userMessage, Map<String, Object> format);

  /** Convenience: chat without a format constraint. */
  default String chat(String systemPrompt, String userMessage) {
    return chat(systemPrompt, userMessage, null);
  }
}
