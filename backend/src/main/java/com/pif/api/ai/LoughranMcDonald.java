package com.pif.api.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The tone of an English financial headline, read with the Loughran-McDonald word lists (Loughran &amp; McDonald 2011,
 * Journal of Finance 66(1); master dictionary 1993-2025, University of Notre Dame, free for academic research).
 *
 * <p>A word counts if it is in the positive or the negative list. A positive word preceded within three words by
 * no, not, none, neither, never or nobody is not counted (the simple negation rule of Loughran &amp; McDonald 2011).
 * The tone is (P − N) / (P + N), between −1 and 1, and 0 when no word of either list appears (Henry 2008). Nothing
 * is fitted to our data: the lists were built on 10-K filings, so every headline here is an honest test.
 */
final class LoughranMcDonald {

  private static final Set<String> NEGATIONS = Set.of("no", "not", "none", "neither", "never", "nobody");
  private static final int NEGATION_WINDOW = 3;

  private final Set<String> positive;
  private final Set<String> negative;
  private final Set<String> uncertainty;

  LoughranMcDonald(Set<String> positive, Set<String> negative, Set<String> uncertainty) {
    this.positive = positive;
    this.negative = negative;
    this.uncertainty = uncertainty;
  }

  /** The lists shipped with the server ({@code resources/sentiment}). */
  static LoughranMcDonald load() {
    return new LoughranMcDonald(list("positive"), list("negative"), list("uncertainty"));
  }

  private static Set<String> list(String name) {
    String path = "/sentiment/lm-" + name + ".txt";
    var in = LoughranMcDonald.class.getResourceAsStream(path);
    if (in == null) throw new IllegalStateException("Liste Loughran-McDonald absente : " + path);
    Set<String> out = new HashSet<>();
    try (var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      for (String line; (line = r.readLine()) != null; ) {
        String w = line.strip();
        if (!w.isEmpty() && !w.startsWith("#")) out.add(w);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out;
  }

  /** The words found, and the tone. */
  record Tone(int positive, int negative, int uncertainty, List<String> positiveWords, List<String> negativeWords,
      double tone) {
    String label() {
      return tone > 0 ? "POSITIF" : tone < 0 ? "NEGATIF" : "NEUTRE";
    }
  }

  static List<String> words(String text) {
    List<String> out = new ArrayList<>();
    for (String w : text.toLowerCase(Locale.ROOT).replace('’', '\'').split("[^a-z']+")) {
      w = w.replaceAll("^'+|'+$", "");
      if (w.endsWith("'s")) w = w.substring(0, w.length() - 2);
      if (!w.isEmpty()) out.add(w);
    }
    return out;
  }

  Tone score(String headline) {
    List<String> words = words(headline);
    List<String> pos = new ArrayList<>();
    List<String> neg = new ArrayList<>();
    int unc = 0;
    for (int i = 0; i < words.size(); i++) {
      String w = words.get(i);
      if (negative.contains(w)) neg.add(w);
      if (positive.contains(w) && !negated(words, i)) pos.add(w);
      if (uncertainty.contains(w)) unc++;
    }
    int p = pos.size();
    int n = neg.size();
    double tone = p + n == 0 ? 0 : (double) (p - n) / (p + n);
    return new Tone(p, n, unc, pos, neg, tone);
  }

  private static boolean negated(List<String> words, int i) {
    for (int k = Math.max(0, i - NEGATION_WINDOW); k < i; k++) if (NEGATIONS.contains(words.get(k))) return true;
    return false;
  }
}
