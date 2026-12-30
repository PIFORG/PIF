package com.pif.api.echo;

import com.pif.api.echo.EchoIntentRouter.Intent;
import com.pif.api.echo.EchoIntentRouter.Parsed;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

/**
 * Intent classification backed by a local Ollama model, active only when {@code ECHO_LLM_PROVIDER=ollama}.
 *
 * <p><b>The model is treated as unreliable.</b> It does exactly one thing: pick an {@link Intent} from the
 * fixed enum (enforced by Ollama's structured output {@code format} with an {@code enum}). It never sees a
 * computed result and it never produces a figure used in an answer: every entity (symbol, percentage,
 * fraction, year) and every downstream number comes from the deterministic {@link EchoIntentRouter}. The
 * model's own entity guesses are kept only for the audit trail.
 *
 * <p>Safety:
 * <ul>
 *   <li>Refusals ({@link EchoGuards}) are checked first; a forbidden or order-command message is NEVER sent
 *       to the model.
 *   <li>The call is bounded by {@code ECHO_OLLAMA_TIMEOUT_MS}; past it, or on any error / invalid JSON /
 *       intent outside the enum, the deterministic router answers instead.
 * </ul>
 */
public final class OllamaIntentClassifier implements IntentClassifier {

  private static final Logger log = LoggerFactory.getLogger(OllamaIntentClassifier.class);

  private final OllamaClient client;
  private final EchoLlmProperties props;
  private final ObjectMapper mapper;
  private final ExecutorService exec;
  private final String systemPrompt;

  public OllamaIntentClassifier(OllamaClient client, EchoLlmProperties props, ObjectMapper mapper) {
    this.client = client;
    this.props = props;
    this.mapper = mapper;
    this.exec = Executors.newFixedThreadPool(2, r -> {
      Thread t = new Thread(r, "echo-ollama");
      t.setDaemon(true);
      return t;
    });
    this.systemPrompt = buildSystemPrompt();
  }

  @Override
  public ClassifierResult classify(String message) {
    String normalized = EchoIntentRouter.normalize(message);
    Parsed deterministic = EchoIntentRouter.parse(message);

    // 4d: refusals are decided before any model call — forbidden text never reaches the LLM.
    if (EchoGuards.blocksLlm(normalized)) {
      return fallback(deterministic, 0L, null, "SKIPPED",
          "Refus détecté (confidentialité / ordre) : aucun appel au modèle.", false);
    }

    long start = System.nanoTime();
    String content;
    try {
      Future<String> future = exec.submit(() -> client.chat(systemPrompt, message, schema()));
      content = future.get(props.timeoutMs(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      return fallback(deterministic, millis(start), null, "TIMEOUT",
          "Délai dépassé (" + props.timeoutMs() + " ms).", true);
    } catch (Exception e) {
      return fallback(deterministic, millis(start), null, "ERROR",
          "Modèle indisponible : " + rootMessage(e), true);
    }
    long latency = millis(start);

    String rawIntent = null;
    Map<String, Object> rawEntities = null;
    try {
      Map<?, ?> json = mapper.readValue(content == null ? "" : content, Map.class);
      rawIntent = asString(json.get("intent"));
      rawEntities = auditEntities(json);
      Intent intent = toIntent(rawIntent);
      if (intent == null) {
        return fallback(deterministic, latency, rawIntent, "REJECTED",
            "Intention hors de l'énumération.", true);
      }
      if (intent == Intent.UNKNOWN) {
        return fallback(deterministic, latency, rawIntent, "OK",
            "Le modèle a répondu UNKNOWN : repli sur le routeur déterministe.", true);
      }
      // The model only chooses the intent. Numbers, symbols and concept stay deterministic.
      Parsed merged = new Parsed(intent, deterministic.normalized(), deterministic.symbolCandidates(),
          deterministic.percent(), deterministic.fraction(), deterministic.year(),
          deterministic.concept(), deterministic.refersToPrevious());
      Map<String, Object> routing = baseRouting("ollama", latency, rawIntent, "OK", null, true);
      routing.put("deterministicIntent", deterministic.intent().name());
      routing.put("rawLlmEntities", rawEntities);
      return new ClassifierResult(merged, routing);
    } catch (Exception e) {
      log.debug("Réponse Ollama non parsable: {}", rootMessage(e));
      return fallback(deterministic, latency, rawIntent, "INVALID_JSON",
          "JSON du modèle illisible : repli déterministe.", true);
    }
  }

  // --------------------------------------------------------------- helpers

  private ClassifierResult fallback(Parsed deterministic, long latency, String rawIntent, String validation,
      String reason, boolean llmRequested) {
    Map<String, Object> routing = baseRouting("deterministic", latency, rawIntent, validation, reason, llmRequested);
    routing.put("deterministicIntent", deterministic.intent().name());
    return new ClassifierResult(deterministic, routing);
  }

  private Map<String, Object> baseRouting(String classifier, long latency, String rawIntent, String validation,
      String fallbackReason, boolean llmRequested) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("classifier", classifier);
    m.put("provider", props.provider());
    m.put("model", props.model());
    m.put("llmRequested", llmRequested);
    m.put("latencyMs", latency);
    m.put("rawLlmIntent", rawIntent);
    m.put("validation", validation);
    m.put("fallbackReason", fallbackReason);
    return m;
  }

  /** Accepts the exact enum name (case-insensitive); anything else is rejected (→ deterministic fallback). */
  static Intent toIntent(String raw) {
    if (raw == null) return null;
    String name = raw.trim().toUpperCase(Locale.ROOT);
    for (Intent i : Intent.values()) {
      if (i.name().equals(name)) return i;
    }
    return null;
  }

  private static String asString(Object o) {
    return o == null ? null : String.valueOf(o);
  }

  /** The model's own entity guesses, kept for the audit panel only — never used to compute an answer. */
  private static Map<String, Object> auditEntities(Map<?, ?> json) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("symbols", json.get("symbols"));
    m.put("percent", json.get("percent"));
    m.put("fraction", json.get("fraction"));
    m.put("year", json.get("year"));
    return m;
  }

  private static long millis(long startNanos) {
    return Math.round((System.nanoTime() - startNanos) / 1_000_000.0);
  }

  private static String rootMessage(Throwable e) {
    Throwable c = e;
    while (c.getCause() != null && c.getCause() != c) c = c.getCause();
    String msg = c.getMessage();
    return msg == null ? c.getClass().getSimpleName() : msg;
  }

  private String buildSystemPrompt() {
    StringBuilder sb = new StringBuilder();
    sb.append("Tu es un routeur d'intentions pour un assistant d'investissement en français. ")
        .append("Ta SEULE tâche est de lire la question et de choisir UNE intention dans la liste ci-dessous, ")
        .append("puis d'extraire les entités citées (symboles en majuscules, pourcentage, fraction, année). ")
        .append("Tu NE réponds PAS à la question, tu NE calcules RIEN, tu N'inventes AUCUN chiffre. ")
        .append("Si aucune intention ne convient, choisis UNKNOWN. Réponds uniquement par le JSON demandé.\n")
        .append("Intentions possibles :\n");
    for (Map.Entry<Intent, String> e : INTENT_GLOSSARY.entrySet()) {
      sb.append("- ").append(e.getKey().name()).append(" : ").append(e.getValue()).append('\n');
    }
    return sb.toString();
  }

  /** The {@code format} schema (JSON-schema object) constraining the model output; intent is an enum. */
  static Map<String, Object> schema() {
    List<String> names = new ArrayList<>();
    for (Intent i : Intent.values()) names.add(i.name());
    Map<String, Object> intent = new LinkedHashMap<>();
    intent.put("type", "string");
    intent.put("enum", names);
    Map<String, Object> symbols = Map.of("type", "array", "items", Map.of("type", "string"));
    Map<String, Object> percent = Map.of("type", List.of("number", "null"));
    Map<String, Object> fraction = Map.of("type", List.of("number", "null"));
    Map<String, Object> year = Map.of("type", List.of("integer", "null"));
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("intent", intent);
    properties.put("symbols", symbols);
    properties.put("percent", percent);
    properties.put("fraction", fraction);
    properties.put("year", year);
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.of("intent", "symbols"));
    return schema;
  }

  /** Short French gloss per intent, injected into the system prompt. */
  private static final Map<Intent, String> INTENT_GLOSSARY = new LinkedHashMap<>();

  static {
    INTENT_GLOSSARY.put(Intent.GREETING, "salutation ou remerciement");
    INTENT_GLOSSARY.put(Intent.HELP, "que peux-tu faire, aide, tes capacités");
    INTENT_GLOSSARY.put(Intent.ORDER_REJECTION, "pourquoi mon ordre a été rejeté/refusé/bloqué");
    INTENT_GLOSSARY.put(Intent.PRETRADE, "examiner le risque d'un ordre en préparation (ticket), avant de confirmer");
    INTENT_GLOSSARY.put(Intent.STRESS_SCENARIO, "impact d'une baisse/hausse/choc de marché chiffré en pourcentage");
    INTENT_GLOSSARY.put(Intent.WHATIF_SELL, "et si je vendais la moitié/un tiers/un quart/tout d'une position");
    INTENT_GLOSSARY.put(Intent.COMPARE_BEFORE_AFTER, "comparer la situation avant et après un scénario");
    INTENT_GLOSSARY.put(Intent.ALTERNATIVE, "qu'aurais-je pu faire différemment, et si je n'avais pas passé cet ordre");
    INTENT_GLOSSARY.put(Intent.FORECAST, "prévision/prédiction d'un modèle et son incertitude");
    INTENT_GLOSSARY.put(Intent.CRISIS, "que s'est-il passé pendant une crise (covid, subprimes, krach)");
    INTENT_GLOSSARY.put(Intent.COMPARE_INSTRUMENTS, "comparer deux instruments (volatilité, etc.)");
    INTENT_GLOSSARY.put(Intent.MISSION_REVIEW, "ma mission MarketQuest, mon score, ma dernière décision/session");
    INTENT_GLOSSARY.put(Intent.STORY, "un épisode FinStories, mon choix dans une histoire");
    INTENT_GLOSSARY.put(Intent.ACTUARIAL, "prime d'assurance, sinistre, provision, actuariat, capital économique");
    INTENT_GLOSSARY.put(Intent.BANK_STRESS, "vulnérabilité d'une banque, stress bancaire, CET1, LCR");
    INTENT_GLOSSARY.put(Intent.JOURNAL, "mon journal, mes décisions/intentions enregistrées");
    INTENT_GLOSSARY.put(Intent.CONCEPT, "définition d'une notion (VaR, ES, HHI, diversification…)");
    INTENT_GLOSSARY.put(Intent.PORTFOLIO_EXPOSURE, "mon exposition, concentration, répartition, plus grande position");
    INTENT_GLOSSARY.put(Intent.PORTFOLIO_RISK, "mon risque, VaR, volatilité, perte potentielle, drawdown");
    INTENT_GLOSSARY.put(Intent.PORTFOLIO_PERFORMANCE, "ma performance, mon rendement, mes gains/pertes, P&L");
    INTENT_GLOSSARY.put(Intent.INSTRUMENT_ANALYSIS, "analyser cet actif/titre/instrument/action/fonds");
    INTENT_GLOSSARY.put(Intent.NEWS, "actualités, nouvelles, annonces (Fed, SEC)");
    INTENT_GLOSSARY.put(Intent.DATA_COVERAGE, "couverture des données, sources, historique disponible, fraîcheur");
    INTENT_GLOSSARY.put(Intent.UNKNOWN, "aucune des intentions ci-dessus");
  }
}
