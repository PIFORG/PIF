package com.pif.api.echo;

import com.pif.api.echo.EchoIntentRouter.Parsed;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Default classifier: the ordered French rules of {@link EchoIntentRouter}. No model, no network, no
 * timeout. This is what Finboursa uses unless {@code ECHO_LLM_PROVIDER=ollama} is set.
 */
public final class DeterministicIntentClassifier implements IntentClassifier {

  @Override
  public ClassifierResult classify(String message) {
    Parsed parsed = EchoIntentRouter.parse(message);
    Map<String, Object> routing = new LinkedHashMap<>();
    routing.put("classifier", "deterministic");
    routing.put("provider", "none");
    routing.put("model", null);
    routing.put("llmRequested", false);
    routing.put("latencyMs", 0L);
    routing.put("rawLlmIntent", null);
    routing.put("validation", "N/A");
    routing.put("fallbackReason", null);
    routing.put("deterministicIntent", parsed.intent().name());
    return new ClassifierResult(parsed, routing);
  }
}
