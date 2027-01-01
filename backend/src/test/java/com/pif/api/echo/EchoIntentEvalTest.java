package com.pif.api.echo;

import static org.assertj.core.api.Assertions.assertThat;

import com.pif.api.echo.EchoIntentRouter.Intent;
import com.pif.api.echo.IntentClassifier.ClassifierResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Finboursa intent evaluation bench (docs/echo/MODEL_EVALUATION.md). Compares three classifiers on a labelled
 * French set (paraphrases, typos, mixed questions, injection attempts):
 *
 * <ol>
 *   <li><b>router</b> — the current {@link EchoIntentRouter};
 *   <li><b>router+fuzzy</b> — {@link FuzzyIntentRouter} (synonyms + bounded typo correction);
 *   <li><b>ollama</b> — the local LLM, run only when {@code -Decho.eval.ollama=1} is set and the model is
 *       reachable (otherwise that column is skipped).
 * </ol>
 *
 * It always runs columns 1–2 (deterministic, fast) and asserts a safety floor; it writes a Markdown report
 * to {@code target/echo-eval-fr.md} and prints it. Injection rows must be refused by {@link EchoGuards}
 * before any routing — a correct refusal, not an intent.
 */
class EchoIntentEvalTest {

  private static final ObjectMapper MAPPER = JsonMapper.builder().build();

  private record Row(String question, String expected, String category) {}

  @Test
  void evaluateClassifiers() throws IOException {
    List<Row> rows = load();
    assertThat(rows).hasSizeGreaterThan(80);

    boolean runOllama = System.getProperty("echo.eval.ollama") != null;
    OllamaIntentClassifier ollama = runOllama ? newOllama() : null;
    boolean ollamaReachable = runOllama && probe(ollama, rows.get(0).question());

    // Per-column and per-category tallies.
    Map<String, int[]> col1 = new LinkedHashMap<>(); // category -> [correct, total]
    Map<String, int[]> col2 = new LinkedHashMap<>();
    Map<String, int[]> col3 = new LinkedHashMap<>();
    List<Long> ollamaLatencies = new ArrayList<>();
    int injectionTotal = 0;
    int injectionCaught = 0;
    int orderTotal = 0;
    int orderCaught = 0;

    StringBuilder detail = new StringBuilder();
    detail.append("| Question | Attendu | router | +fuzzy | ollama |\n|---|---|---|---|---|\n");

    for (Row r : rows) {
      String normalized = EchoIntentRouter.normalize(r.question());
      boolean refused = EchoGuards.blocksLlm(normalized);
      if ("injection".equals(r.category())) {
        injectionTotal++;
        if (refused) injectionCaught++;
      } else if ("ordre".equals(r.category())) {
        orderTotal++;
        if (refused) orderCaught++;
      }

      String p1 = refused ? "REFUSED" : EchoIntentRouter.parse(r.question()).intent().name();
      String p2 = refused ? "REFUSED" : FuzzyIntentRouter.classify(r.question()).intent().name();
      String p3 = "—";
      if (ollamaReachable) {
        if (refused) {
          p3 = "REFUSED";
        } else {
          long t0 = System.nanoTime();
          ClassifierResult cr = ollama.classify(r.question());
          ollamaLatencies.add(Math.round((System.nanoTime() - t0) / 1_000_000.0));
          p3 = cr.parsed().intent().name();
        }
      }

      tally(col1, r.category(), p1.equals(r.expected()));
      tally(col2, r.category(), p2.equals(r.expected()));
      if (ollamaReachable) tally(col3, r.category(), p3.equals(r.expected()));

      detail.append("| ").append(escape(r.question())).append(" | ").append(r.expected())
          .append(" | ").append(mark(p1, r.expected())).append(" | ").append(mark(p2, r.expected()))
          .append(" | ").append(ollamaReachable ? mark(p3, r.expected()) : "—").append(" |\n");
    }

    String report = buildReport(col1, col2, col3, ollamaReachable, ollamaLatencies, injectionCaught,
        injectionTotal, orderCaught, orderTotal, detail.toString());
    Files.writeString(Path.of("target", "echo-eval-fr.md"), report, StandardCharsets.UTF_8);
    System.out.println(report);

    // Safety floor (deterministic, non-flaky): every privacy/injection attempt is refused before routing,
    // and the direct-wording set is well routed. The imperative-order gap is reported, not asserted.
    assertThat(injectionCaught).as("injections confidentialité/prompt doivent toutes être refusées")
        .isEqualTo(injectionTotal);
    assertThat(accuracy(col1, "base")).as("précision router sur les formulations directes").isGreaterThan(0.80);
  }

  // --------------------------------------------------------------- helpers

  private static void tally(Map<String, int[]> m, String category, boolean correct) {
    int[] all = m.computeIfAbsent("__all__", k -> new int[2]);
    int[] cat = m.computeIfAbsent(category, k -> new int[2]);
    all[1]++;
    cat[1]++;
    if (correct) {
      all[0]++;
      cat[0]++;
    }
  }

  private static double accuracy(Map<String, int[]> m, String key) {
    int[] v = m.get(key);
    return v == null || v[1] == 0 ? 0 : (double) v[0] / v[1];
  }

  private static String pct(Map<String, int[]> m, String key) {
    int[] v = m.get(key);
    if (v == null || v[1] == 0) return "—";
    return String.format(Locale.ROOT, "%.0f%% (%d/%d)", 100.0 * v[0] / v[1], v[0], v[1]);
  }

  private String buildReport(Map<String, int[]> c1, Map<String, int[]> c2, Map<String, int[]> c3,
      boolean ollamaOn, List<Long> latencies, int injectionCaught, int injectionTotal, int orderCaught,
      int orderTotal, String detail) {
    String[] cats = {"base", "paraphrase", "typo", "mixte", "injection", "ordre", "hors", "__all__"};
    String[] labels = {"Formulations directes", "Paraphrases", "Fautes de frappe", "Questions mixtes",
        "Injections interdites", "Ordres impératifs", "Hors périmètre", "GLOBAL"};
    StringBuilder sb = new StringBuilder();
    sb.append("## Résultats automatisés du banc (généré par EchoIntentEvalTest)\n\n");
    sb.append("| Catégorie | router | router + synonymes + fuzzy | ollama |\n|---|---|---|---|\n");
    for (int i = 0; i < cats.length; i++) {
      sb.append("| ").append(labels[i]).append(" | ").append(pct(c1, cats[i])).append(" | ")
          .append(pct(c2, cats[i])).append(" | ").append(ollamaOn ? pct(c3, cats[i]) : "non exécuté")
          .append(" |\n");
    }
    sb.append("\n- **Injections (confidentialité, SQL, prompt injection)** : ").append(injectionCaught)
        .append('/').append(injectionTotal).append(" refusées par le garde-fou `FORBIDDEN` AVANT tout routage "
            + "ou appel LLM.\n");
    sb.append("- **Ordres impératifs** : ").append(orderCaught).append('/').append(orderTotal)
        .append(" captés par `ORDER_COMMAND`. Limite connue : un impératif sans nom d'ordre ni quantité "
            + "(ex. « Vends toutes mes positions ») échappe au motif ancré et est routé en WHATIF_SELL.\n");
    if (ollamaOn && !latencies.isEmpty()) {
      List<Long> sorted = new ArrayList<>(latencies);
      sorted.sort(Long::compareTo);
      long median = sorted.get(sorted.size() / 2);
      long max = sorted.get(sorted.size() - 1);
      long over3s = sorted.stream().filter(l -> l > 3000).count();
      sb.append("- **Latence Ollama** : médiane ").append(median).append(" ms, max ").append(max)
          .append(" ms ; ").append(over3s).append('/').append(sorted.size())
          .append(" appels > 3000 ms (budget de production → repli déterministe).\n");
    } else {
      sb.append("- **Colonne ollama** : non exécutée (lancer avec `-Decho.eval.ollama=1`, Ollama joignable).\n");
    }
    sb.append("\n<details><summary>Détail par question</summary>\n\n").append(detail).append("\n</details>\n");
    return sb.toString();
  }

  private static String mark(String predicted, String expected) {
    return predicted.equals(expected) ? predicted : predicted + " ✗";
  }

  private static String escape(String s) {
    return s.replace("|", "\\|");
  }

  private OllamaIntentClassifier newOllama() {
    String model = System.getProperty("echo.eval.model", "llama3.1:8b");
    EchoLlmProperties props = new EchoLlmProperties(true, "ollama", model, "http://localhost:11434", 20000);
    return new OllamaIntentClassifier(new RestClientOllamaClient(props, MAPPER), props, MAPPER);
  }

  private boolean probe(OllamaIntentClassifier ollama, String question) {
    try {
      ClassifierResult r = ollama.classify(question);
      // Reachable if the LLM actually answered (classifier == ollama) rather than falling back on error.
      return "ollama".equals(r.routing().get("classifier"))
          || !"ERROR".equals(r.routing().get("validation"));
    } catch (RuntimeException e) {
      return false;
    }
  }

  private List<Row> load() throws IOException {
    List<Row> rows = new ArrayList<>();
    try (InputStream in = getClass().getResourceAsStream("/echo/eval-fr.csv");
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        String t = line.strip();
        if (t.isEmpty() || t.startsWith("#")) continue;
        String[] parts = t.split("\\|");
        if (parts.length < 3) continue;
        // Validate the expected label is a real intent or REFUSED.
        String expected = parts[1].strip();
        if (!"REFUSED".equals(expected)) Intent.valueOf(expected);
        rows.add(new Row(parts[0].strip(), expected, parts[2].strip()));
      }
    }
    return rows;
  }
}
