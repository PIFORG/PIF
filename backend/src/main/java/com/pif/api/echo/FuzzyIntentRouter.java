package com.pif.api.echo;

import com.pif.api.echo.EchoIntentRouter.Parsed;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A middle ground between the strict {@link EchoIntentRouter} and a language model, kept entirely
 * deterministic and offline. It pre-processes the message — expanding a small French synonym dictionary and
 * correcting near-miss typos against the rules' trigger vocabulary (bounded Levenshtein) — then delegates to
 * the existing ordered rules. Entities and numbers therefore still come from {@link EchoIntentRouter}; only
 * the wording is made more forgiving. Used as the second column of the Finboursa evaluation bench
 * (see docs/echo/MODEL_EVALUATION.md); it adds no dependency and can be promoted to production later.
 */
public final class FuzzyIntentRouter {

  private FuzzyIntentRouter() {}

  /** Synonym → canonical trigger word understood by {@link EchoIntentRouter}. */
  private static final Map<String, String> SYNONYMS = new LinkedHashMap<>();

  /** Trigger vocabulary for typo correction (accent-folded). */
  private static final String[] VOCABULARY = {
      "performance", "rendement", "exposition", "concentration", "diversification", "risque", "volatilite",
      "drawdown", "perte", "prevision", "prediction", "crise", "comparer", "mission", "score", "histoire",
      "prime", "provision", "actuariat", "banque", "bancaire", "journal", "decision", "intention", "actualite",
      "nouvelles", "donnees", "couverture", "analyser", "instrument", "vendre", "ceder", "alleger", "moitie",
      "tiers", "quart", "ordre", "rejet", "refuse", "bloque", "impact", "baisse", "hausse", "choc", "ticket",
      "portefeuille", "aide", "bonjour", "definition", "expose", "repartition", "allocation"
  };

  static {
    SYNONYMS.put("benefice", "performance");
    SYNONYMS.put("benefices", "performance");
    SYNONYMS.put("gain", "performance");
    SYNONYMS.put("gains", "performance");
    SYNONYMS.put("profit", "performance");
    SYNONYMS.put("resultats", "performance");
    SYNONYMS.put("rentabilite", "performance");
    SYNONYMS.put("dangerosite", "risque");
    SYNONYMS.put("dangereux", "risque");
    SYNONYMS.put("perte potentielle", "risque");
    SYNONYMS.put("repartition", "exposition");
    SYNONYMS.put("poids", "exposition");
    SYNONYMS.put("ponderation", "exposition");
    SYNONYMS.put("liquider", "vendre");
    SYNONYMS.put("solder", "vendre");
    SYNONYMS.put("cession", "vendre");
    SYNONYMS.put("ceder", "vendre");
    SYNONYMS.put("revendre", "vendre");
    SYNONYMS.put("50%", "moitie");
    SYNONYMS.put("une partie", "moitie");
    SYNONYMS.put("krach", "crise");
    SYNONYMS.put("effondrement", "crise");
    SYNONYMS.put("recession", "crise");
    SYNONYMS.put("assurance", "actuariat");
    SYNONYMS.put("cotisation", "prime");
    SYNONYMS.put("etablissement", "banque");
    SYNONYMS.put("news", "actualite");
    SYNONYMS.put("infos", "actualite");
    SYNONYMS.put("information", "actualite");
    SYNONYMS.put("etudier", "analyser");
    SYNONYMS.put("examiner", "analyser");
    SYNONYMS.put("evaluer", "analyser");
    SYNONYMS.put("titre", "instrument");
    SYNONYMS.put("actif", "instrument");
    SYNONYMS.put("action", "instrument");
    SYNONYMS.put("comparaison", "comparer");
    SYNONYMS.put("comparatif", "comparer");
    SYNONYMS.put("prevoir", "prevision");
    SYNONYMS.put("c koi", "c'est quoi");
    SYNONYMS.put("ki", "qui");
  }

  /** Classify with the fuzzy pre-processor, then the ordered rules. */
  public static Parsed classify(String raw) {
    String normalized = EchoIntentRouter.normalize(raw);
    String expanded = expand(normalized);
    String corrected = correctTypos(expanded);
    // Re-run the rules on the forgiving text, but keep the ORIGINAL message for symbol/number extraction.
    Parsed onCorrected = EchoIntentRouter.parse(corrected);
    Parsed onOriginal = EchoIntentRouter.parse(raw);
    // Intent from the forgiving pass; entities (symbols, %, fraction, year) from the original text.
    return new Parsed(onCorrected.intent(), onOriginal.normalized(), onOriginal.symbolCandidates(),
        onOriginal.percent(), onOriginal.fraction(), onOriginal.year(), onOriginal.concept(),
        onOriginal.refersToPrevious());
  }

  static String expand(String normalized) {
    String out = " " + normalized + " ";
    for (Map.Entry<String, String> e : SYNONYMS.entrySet()) {
      out = out.replace(" " + e.getKey() + " ", " " + e.getValue() + " ");
    }
    return out.trim();
  }

  static String correctTypos(String text) {
    String[] words = text.split(" ");
    StringBuilder sb = new StringBuilder();
    for (String w : words) {
      sb.append(nearest(w)).append(' ');
    }
    return sb.toString().trim();
  }

  private static String nearest(String word) {
    if (word.length() < 4) return word;
    int budget = word.length() <= 5 ? 1 : 2;
    String best = word;
    int bestDistance = budget + 1;
    for (String v : VOCABULARY) {
      if (Math.abs(v.length() - word.length()) > budget) continue;
      int d = levenshtein(word, v, budget);
      if (d >= 0 && d < bestDistance) {
        bestDistance = d;
        best = v;
        if (d == 0) break;
      }
    }
    return best;
  }

  /** Levenshtein distance capped at {@code max}; returns -1 when it exceeds the cap. */
  static int levenshtein(String a, String b, int max) {
    int[] prev = new int[b.length() + 1];
    int[] cur = new int[b.length() + 1];
    for (int j = 0; j <= b.length(); j++) prev[j] = j;
    for (int i = 1; i <= a.length(); i++) {
      cur[0] = i;
      int rowMin = cur[0];
      for (int j = 1; j <= b.length(); j++) {
        int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
        cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
        rowMin = Math.min(rowMin, cur[j]);
      }
      if (rowMin > max) return -1;
      int[] tmp = prev;
      prev = cur;
      cur = tmp;
    }
    return prev[b.length()] <= max ? prev[b.length()] : -1;
  }
}
