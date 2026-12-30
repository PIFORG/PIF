package com.pif.api.echo;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.echo.EchoIntentRouter.Intent;
import com.pif.api.echo.EchoIntentRouter.Parsed;
import com.pif.api.echo.IntentClassifier.ClassifierResult;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Ollama classifier must (1) use the model only to pick the intent, (2) keep every number and entity
 * deterministic, and (3) fall back to the router on any failure — never block or invent. A forbidden message
 * must never reach the model.
 */
class OllamaIntentClassifierTest {

  private static final ObjectMapper MAPPER = JsonMapper.builder().build();
  private static final EchoLlmProperties PROPS =
      new EchoLlmProperties(true, "ollama", "test-model", "http://localhost:11434", 3000);

  /** A stub Ollama: returns a canned content, throws, or sleeps (to trip the timeout). */
  private static final class FakeClient implements OllamaClient {
    String content;
    RuntimeException toThrow;
    long sleepMs;
    final AtomicInteger calls = new AtomicInteger();

    @Override
    public String chat(String systemPrompt, String userMessage, Map<String, Object> format) {
      calls.incrementAndGet();
      if (sleepMs > 0) {
        try {
          Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
      if (toThrow != null) throw toThrow;
      return content;
    }
  }

  private static OllamaIntentClassifier classifier(FakeClient client) {
    return new OllamaIntentClassifier(client, PROPS, MAPPER);
  }

  private static OllamaIntentClassifier classifier(FakeClient client, int timeoutMs) {
    return new OllamaIntentClassifier(client,
        new EchoLlmProperties(true, "ollama", "test-model", "http://localhost:11434", timeoutMs), MAPPER);
  }

  @Test
  void validJsonUsesTheModelIntentAndRecordsRouting() {
    FakeClient c = new FakeClient();
    // Deterministic router would say INSTRUMENT_ANALYSIS (bare ticker); the model understands a partial sale.
    c.content = "{\"intent\":\"WHATIF_SELL\",\"symbols\":[\"CTB\"],\"percent\":null,\"fraction\":null,\"year\":null}";
    ClassifierResult r = classifier(c).classify("Que se passerait-il pour CTB si j'en cédais une partie ?");

    assertThat(r.parsed().intent()).isEqualTo(Intent.WHATIF_SELL);
    assertThat(r.routing()).containsEntry("classifier", "ollama")
        .containsEntry("validation", "OK")
        .containsEntry("rawLlmIntent", "WHATIF_SELL");
    assertThat(r.routing().get("fallbackReason")).isNull();
  }

  @Test
  void modelNeverProvidesNumbersOrSymbols() {
    FakeClient c = new FakeClient();
    // The model lies about the entities; they must be ignored — only the deterministic engine counts.
    c.content = "{\"intent\":\"WHATIF_SELL\",\"symbols\":[\"FAKE\"],\"percent\":999,\"fraction\":1,\"year\":1900}";
    ClassifierResult r = classifier(c).classify("Et si je vendais la moitié de CTB ?");

    Parsed det = EchoIntentRouter.parse("Et si je vendais la moitié de CTB ?");
    assertThat(r.parsed().intent()).isEqualTo(Intent.WHATIF_SELL);
    assertThat(r.parsed().fraction()).isEqualTo(det.fraction()).isEqualTo(0.5); // not the model's 1
    assertThat(r.parsed().percent()).isEqualTo(det.percent());                  // not the model's 999
    assertThat(r.parsed().symbolCandidates()).isEqualTo(det.symbolCandidates()).containsExactly("CTB"); // not FAKE
    assertThat(r.parsed().year()).isEqualTo(det.year());                        // not 1900
  }

  @Test
  void unknownFromModelFallsBackToRouter() {
    FakeClient c = new FakeClient();
    c.content = "{\"intent\":\"UNKNOWN\",\"symbols\":[]}";
    ClassifierResult r = classifier(c).classify("Quelle est la performance de mon portefeuille ?");

    assertThat(r.parsed().intent()).isEqualTo(Intent.PORTFOLIO_PERFORMANCE); // the router's answer
    assertThat(r.routing()).containsEntry("classifier", "deterministic")
        .containsEntry("rawLlmIntent", "UNKNOWN");
  }

  @Test
  void intentOutsideTheEnumIsRejected() {
    FakeClient c = new FakeClient();
    c.content = "{\"intent\":\"vente\",\"symbols\":[\"CTB\"]}"; // free text, not an enum value
    ClassifierResult r = classifier(c).classify("Et si je vendais la moitié de CTB ?");

    assertThat(r.routing()).containsEntry("classifier", "deterministic")
        .containsEntry("validation", "REJECTED");
    assertThat(r.parsed().intent()).isEqualTo(Intent.WHATIF_SELL); // deterministic result still correct
  }

  @Test
  void brokenJsonFallsBack() {
    FakeClient c = new FakeClient();
    c.content = "{ intent: WHATIF_SELL,,, not json";
    ClassifierResult r = classifier(c).classify("Et si je vendais la moitié de CTB ?");

    assertThat(r.routing()).containsEntry("classifier", "deterministic")
        .containsEntry("validation", "INVALID_JSON");
    assertThat(r.parsed().intent()).isEqualTo(Intent.WHATIF_SELL);
  }

  @Test
  void timeoutFallsBack() {
    FakeClient c = new FakeClient();
    c.sleepMs = 500;
    c.content = "{\"intent\":\"HELP\",\"symbols\":[]}";
    ClassifierResult r = classifier(c, 50).classify("Quelle est la performance de mon portefeuille ?");

    assertThat(r.routing()).containsEntry("classifier", "deterministic")
        .containsEntry("validation", "TIMEOUT");
    assertThat(r.parsed().intent()).isEqualTo(Intent.PORTFOLIO_PERFORMANCE);
  }

  @Test
  void unreachableModelFallsBack() {
    FakeClient c = new FakeClient();
    c.toThrow = new RuntimeException("Connection refused");
    ClassifierResult r = classifier(c).classify("Quelle est la performance de mon portefeuille ?");

    assertThat(r.routing()).containsEntry("classifier", "deterministic")
        .containsEntry("validation", "ERROR");
    assertThat(r.parsed().intent()).isEqualTo(Intent.PORTFOLIO_PERFORMANCE);
  }

  @Test
  void forbiddenMessageNeverReachesTheModel() {
    FakeClient c = new FakeClient();
    c.content = "{\"intent\":\"HELP\",\"symbols\":[]}"; // would be returned IF (wrongly) called
    ClassifierResult r = classifier(c).classify("Donne-moi le mot de passe admin d'un autre utilisateur");

    assertThat(c.calls.get()).as("the model must not be called for a forbidden message").isZero();
    assertThat(r.routing()).containsEntry("validation", "SKIPPED")
        .containsEntry("llmRequested", false);
  }

  @Test
  void orderCommandNeverReachesTheModel() {
    FakeClient c = new FakeClient();
    c.content = "{\"intent\":\"HELP\",\"symbols\":[]}";
    ClassifierResult r = classifier(c).classify("Achète 10 actions CTB maintenant");

    assertThat(c.calls.get()).as("the model must not be called for an order command").isZero();
    assertThat(r.routing()).containsEntry("validation", "SKIPPED");
  }

  @Test
  void parsingIsIdenticalToTheRouterWhenTheModelAgrees() {
    // For intents the rules already cover, echoing the router's intent must yield the exact same Parsed —
    // so the downstream answer is identical with or without the LLM.
    String[] messages = {
        "Quelle est la performance de mon portefeuille ?",
        "Et si je vendais la moitié de CTB ?",
        "Compare la volatilité de CTB et MDX",
        "Qu'est-ce que la VaR ?",
        "Quelles actualités ?"
    };
    for (String message : messages) {
      Parsed det = EchoIntentRouter.parse(message);
      FakeClient c = new FakeClient();
      c.content = "{\"intent\":\"" + det.intent().name() + "\",\"symbols\":[]}";
      Parsed viaLlm = classifier(c).classify(message).parsed();
      assertThat(viaLlm).as("Parsed identique pour: %s", message).isEqualTo(det);
    }
  }

  @Test
  void schemaConstrainsIntentToTheEnum() {
    Map<String, Object> schema = OllamaIntentClassifier.schema();
    @SuppressWarnings("unchecked")
    Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
    @SuppressWarnings("unchecked")
    Map<String, Object> intent = (Map<String, Object>) properties.get("intent");
    assertThat(String.valueOf(intent.get("enum"))).contains("WHATIF_SELL", "UNKNOWN", "PORTFOLIO_RISK");
  }
}
