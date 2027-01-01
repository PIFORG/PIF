package com.pif.api.echo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Resolved Finboursa language-model configuration, read once from the environment (the same {@code .env}
 * mechanism as the rest of the service). The model is OFF unless {@code ECHO_LLM_PROVIDER=ollama}.
 *
 * @param enabled true only when the provider is "ollama"
 * @param provider "ollama" or "none"
 * @param model the Ollama model tag (e.g. {@code llama3.1:8b})
 * @param url the Ollama base URL (e.g. {@code http://localhost:11434})
 * @param timeoutMs per-request budget; past it the deterministic router answers
 */
public record EchoLlmProperties(boolean enabled, String provider, String model, String url, int timeoutMs) {

  /** What {@code GET /echo/capabilities} exposes under {@code languageModel}. */
  Map<String, Object> capabilityInfo() {
    Map<String, Object> m = new LinkedHashMap<>();
    if (!enabled) {
      m.put("available", false);
      m.put("provider", "none");
      m.put("reason", "Aucun modèle conversationnel n'est activé ; Finboursa combine un routeur d'intentions français "
          + "déterministe et les moteurs de calcul existants.");
      return m;
    }
    m.put("available", true);
    m.put("provider", provider);
    m.put("model", model);
    m.put("role", "Le modèle local comprend la question et choisit UNE intention. Il ne voit aucun résultat et "
        + "n'écrit aucun chiffre : toutes les valeurs proviennent des moteurs. Repli déterministe en cas de "
        + "timeout, de JSON invalide ou de modèle indisponible.");
    m.put("timeoutMs", timeoutMs);
    return m;
  }
}
