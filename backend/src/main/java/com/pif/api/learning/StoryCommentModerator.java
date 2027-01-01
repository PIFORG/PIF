package com.pif.api.learning;

import com.pif.api.echo.EchoLlmProperties;
import com.pif.api.echo.OllamaClient;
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
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Comment moderation: always runs the deterministic denylist first (fail closed on obvious swears).
 * When the result is {@link Decision#ALLOW} and Finboursa Ollama is enabled with an {@link OllamaClient}
 * bean, optionally confirms with a tiny structured classify. On timeout/error, keeps the
 * deterministic result.
 */
@Service
public class StoryCommentModerator implements CommentModerator {

  private static final Logger log = LoggerFactory.getLogger(StoryCommentModerator.class);

  private static final String SYSTEM_PROMPT = """
      Tu es un modérateur de commentaires pour FinStories (réseau social pédagogique).
      Classifie le texte UNIQUEMENT pour toxicité / grossièretés / insultes.
      Réponds uniquement par le JSON demandé avec decision = ALLOW, FLAG ou BLOCK.
      ALLOW = langage correct. FLAG = doute / gros mot léger. BLOCK = injure / vulgarité claire.
      Ne réponds à rien d'autre.""";

  private final DeterministicCommentModerator deterministic;
  private final EchoLlmProperties llm;
  private final ObjectProvider<OllamaClient> ollama;
  private final ObjectMapper mapper;
  private final ExecutorService exec;

  public StoryCommentModerator(
      DeterministicCommentModerator deterministic,
      EchoLlmProperties llm,
      ObjectProvider<OllamaClient> ollama,
      ObjectMapper mapper) {
    this.deterministic = deterministic;
    this.llm = llm;
    this.ollama = ollama;
    this.mapper = mapper;
    this.exec = Executors.newFixedThreadPool(2, r -> {
      Thread t = new Thread(r, "story-mod-ollama");
      t.setDaemon(true);
      return t;
    });
  }

  @Override
  public Decision moderate(String body) {
    Decision first = deterministic.moderate(body);
    if (first != Decision.ALLOW) return first;

    if (llm == null || !llm.enabled()) return first;
    OllamaClient client = ollama.getIfAvailable();
    if (client == null) return first;

    try {
      Future<String> future = exec.submit(() -> client.chat(SYSTEM_PROMPT, body == null ? "" : body, schema()));
      String content = future.get(llm.timeoutMs(), TimeUnit.MILLISECONDS);
      Decision llmDecision = parse(mapper, content);
      return llmDecision == null ? first : llmDecision;
    } catch (TimeoutException e) {
      log.debug("Modération Ollama: délai dépassé ({} ms), garde déterministe.", llm.timeoutMs());
      return first;
    } catch (Exception e) {
      log.debug("Modération Ollama indisponible: {}, garde déterministe.", rootMessage(e));
      return first;
    }
  }

  static Decision parse(ObjectMapper mapper, String content) {
    if (content == null || content.isBlank()) return null;
    try {
      Map<?, ?> json = mapper.readValue(content, Map.class);
      Object raw = json.get("decision");
      if (raw == null) return null;
      String name = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
      return switch (name) {
        case "ALLOW" -> Decision.ALLOW;
        case "FLAG" -> Decision.FLAG;
        case "BLOCK" -> Decision.BLOCK;
        default -> null;
      };
    } catch (Exception e) {
      return null;
    }
  }

  /** Tiny JSON-schema for Ollama structured output. */
  static Map<String, Object> schema() {
    Map<String, Object> decision = new LinkedHashMap<>();
    decision.put("type", "string");
    decision.put("enum", List.of("ALLOW", "FLAG", "BLOCK"));
    Map<String, Object> properties = new LinkedHashMap<>();
    properties.put("decision", decision);
    Map<String, Object> schema = new LinkedHashMap<>();
    schema.put("type", "object");
    schema.put("properties", properties);
    schema.put("required", List.of("decision"));
    return schema;
  }

  private static String rootMessage(Throwable e) {
    Throwable c = e;
    while (c.getCause() != null && c.getCause() != c) c = c.getCause();
    String msg = c.getMessage();
    return msg == null ? c.getClass().getSimpleName() : msg;
  }
}
