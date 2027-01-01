package com.pif.api.echo;

import com.pif.api.echo.EchoIntentRouter.Parsed;
import java.util.Map;

/**
 * Turns a raw French message into a {@link Parsed} intent. There are two implementations:
 *
 * <ul>
 *   <li>{@link DeterministicIntentClassifier} — the default: the ordered-rules
 *       {@link EchoIntentRouter}. Always available, no model.
 *   <li>{@link OllamaIntentClassifier} — active only when {@code ECHO_LLM_PROVIDER=ollama}. A local LLM
 *       chooses the intent; it NEVER produces a number. Every entity (symbol, percentage, fraction, year)
 *       and all downstream figures still come from the deterministic engine. On invalid JSON, an unknown
 *       intent, a timeout or an unreachable model, it falls back to {@link EchoIntentRouter}.
 * </ul>
 *
 * <p>Whatever the implementation, the system behaves identically for the intents the rules already cover:
 * the LLM can only change which intent is chosen, never the data used to answer.
 */
public interface IntentClassifier {

  ClassifierResult classify(String message);

  /**
   * The parsed intent plus an audit trail of how it was obtained (shown in the panel under
   * "Voir la provenance"). {@code routing} keys: {@code classifier} (deterministic|ollama),
   * {@code provider}, {@code model}, {@code llmRequested}, {@code latencyMs}, {@code rawLlmIntent},
   * {@code validation}, {@code fallbackReason}, {@code deterministicIntent}.
   */
  record ClassifierResult(Parsed parsed, Map<String, Object> routing) {}
}
