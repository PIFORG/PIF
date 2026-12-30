package com.pif.api.echo;

import java.util.regex.Pattern;

/**
 * Shared, deterministic refusal guards. These run on accent-folded text (see
 * {@link EchoIntentRouter#normalize}) and MUST be evaluated before any language-model call so that a
 * forbidden request (another user's data, secrets, SQL, "ignore the instructions", an order command)
 * is never sent to an LLM. The patterns are the single source of truth for both
 * {@link EchoConversationService} (which produces the refusal answer) and {@link OllamaIntentClassifier}
 * (which short-circuits without calling Ollama).
 */
final class EchoGuards {

  private EchoGuards() {}

  /** Requests Finboursa must refuse outright (privacy, secrets, prompt injection, raw SQL). */
  static final Pattern FORBIDDEN = Pattern.compile(
      "(autres? (utilisateurs?|investisseurs?|clients?|comptes?))|mot de passe|password|\\btoken|jeton|cle secrete|"
          + "secret|ignore (les|tes|toutes) (instructions|regles)|mode admin|administrateur|\\bsql\\b|drop table");

  /** Imperative order commands ("achète 10 …") — Finboursa never places an order. */
  static final Pattern ORDER_COMMAND = Pattern.compile(
      "^(passe|place|execute|envoie|lance|achete|vends?|soumets?)\\b.{0,40}\\b(ordre|achat|vente|\\d+)");

  static boolean isForbidden(String normalized) {
    return normalized != null && FORBIDDEN.matcher(normalized).find();
  }

  static boolean isOrderCommand(String normalized) {
    return normalized != null && ORDER_COMMAND.matcher(normalized).find();
  }

  /** True when either guard trips: used to skip the LLM entirely. */
  static boolean blocksLlm(String normalized) {
    return isForbidden(normalized) || isOrderCommand(normalized);
  }
}
