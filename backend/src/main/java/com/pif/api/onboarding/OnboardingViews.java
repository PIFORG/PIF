package com.pif.api.onboarding;

import com.pif.api.finance.Money;
import com.pif.api.onboarding.PracticeScenario.Asset;
import com.pif.api.onboarding.PracticeScenario.Fill;
import com.pif.api.onboarding.PracticeScenario.State;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ce que l'écran reçoit : l'étape en cours (sans la bonne réponse), puis le résultat. Montants en DT. */
final class OnboardingViews {

  private OnboardingViews() {}

  static double dt(double millimes) {
    return Math.round(Money.fromAmount(millimes) * 1000) / 1000.0;
  }

  static double pct(double fraction) {
    return PracticeScenario.round1(fraction * 100);
  }

  // ---------- quiz ----------

  static Map<String, Object> quizStep(int index) {
    QuizBank.Question q = QuizBank.QUESTIONS.get(index);
    QuizBank.Lesson lesson = QuizBank.lesson(q.theme());
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("kind", "QUESTION");
    m.put("key", q.key());
    m.put("theme", lesson.title());
    m.put("themeIndex", QuizBank.LESSONS.indexOf(lesson) + 1);
    m.put("themeCount", QuizBank.LESSONS.size());
    boolean firstOfTheme = index == 0 || !QuizBank.QUESTIONS.get(index - 1).theme().equals(q.theme());
    if (firstOfTheme) {
      m.put("lesson", Map.of("title", lesson.title(), "points", lesson.points(), "linkLabel", lesson.linkLabel(),
          "link", lesson.link()));
    }
    m.put("prompt", q.prompt());
    m.put("options", q.options());
    return m;
  }

  static List<Map<String, Object>> quizCorrections(List<Integer> choices) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (int i = 0; i < QuizBank.QUESTIONS.size(); i++) {
      QuizBank.Question q = QuizBank.QUESTIONS.get(i);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("prompt", q.prompt());
      m.put("component", ScoreGrid.LABELS.get(q.component()));
      m.put("answer", q.options().get(choices.get(i)));
      m.put("expected", q.options().get(q.correct()));
      m.put("correct", choices.get(i) == q.correct());
      m.put("explanation", q.explanation());
      out.add(m);
    }
    return out;
  }

  // ---------- pratique ----------

  static Map<String, Object> practiceStep(State s) {
    String key = PracticeScenario.STEPS.get(s.answered);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("kind", key);
    m.put("date", s.date().toString());
    switch (key) {
      case "SELECT" -> {
        m.put("capital", dt(PracticeScenario.CAPITAL));
        m.put("assets", s.market.assets().stream().map(OnboardingViews::asset).toList());
        m.put("min", 3);
        m.put("max", 5);
      }
      case "ALLOCATE" -> m.put("assets", s.selected.stream().map(c -> asset(s.market.asset(c))).toList());
      case "BUY" -> {
        var orders = PracticeScenario.plannedOrders(s);
        m.put("orders", orders.stream().map(o -> {
          Map<String, Object> row = new LinkedHashMap<>();
          row.put("code", o.code());
          row.put("name", s.market.asset(o.code()).name());
          row.put("quantity", (long) o.quantity());
          row.put("price", dt(o.price()));
          row.put("notional", dt(o.notional()));
          return row;
        }).toList());
        var largest = orders.stream().max(java.util.Comparator.comparingDouble(o -> o.total())).orElseThrow();
        m.put("feeRule", feeRule());
        m.put("stops", PracticeScenario.STOP_CHOICES);
        m.put("costQuestion", Map.of(
            "prompt", "Coût total de la ligne " + s.market.asset(largest.code()).name() + ", frais compris ?",
            "choices", s.choiceValues.stream().map(OnboardingViews::dt).toList()));
      }
      case "DIVERSIFY" -> {
        m.put("portfolio", portfolio(s));
        m.put("actions", labelled(PracticeScenario.DIVERSIFY_ACTIONS.stream()
            .filter(a -> !a.equals("ADD_LINE") || s.book.cash > 0).toList()));
        m.put("addable", s.market.assets().stream().filter(a -> !s.book.held().contains(a.code()))
            .map(OnboardingViews::asset).toList());
      }
      case "REACT" -> {
        m.put("portfolio", portfolio(s));
        m.put("stopFills", s.stopFills.stream().map(f -> fill(s, f)).toList());
        m.put("moves", s.selected.stream().map(c -> {
          Asset a = s.market.asset(c);
          return Map.of("name", a.name(), "entry", dt(a.entry()), "shock", dt(a.shock()),
              "changePct", pct(a.shock() / a.entry() - 1));
        }).toList());
        m.put("lossQuestion", Map.of(
            "prompt", "De combien votre portefeuille a-t-il varié depuis l'achat ?",
            "choices", s.choiceValues));
        m.put("actions", labelled(PracticeScenario.reactActions(s)));
      }
      case "ADJUST" -> {
        m.put("portfolio", portfolio(s));
        m.put("actions", labelled(PracticeScenario.adjustActions(s)));
        m.put("addable", PracticeScenario.newSectorCodes(s).stream().map(c -> asset(s.market.asset(c))).toList());
        m.put("reasons", PracticeScenario.REASONS.stream()
            .map(r -> Map.of("key", r, "label", PracticeScenario.reasonLabel(r))).toList());
      }
      default -> throw new IllegalStateException();
    }
    return m;
  }

  static String feeRule() {
    var f = PracticeScenario.FEES;
    return String.format(java.util.Locale.FRANCE, "Commission : %s %% du montant, minimum %.3f DT",
        String.valueOf(f.feeBps() / 100).replace('.', ','), Money.fromAmount(f.minFee()));
  }

  private static List<Map<String, Object>> labelled(List<String> actions) {
    return actions.stream().map(a -> Map.<String, Object>of("key", a, "label", PracticeScenario.actionLabel(a))).toList();
  }

  static Map<String, Object> asset(Asset a) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("code", a.code());
    m.put("name", a.name());
    m.put("sector", a.sector());
    m.put("price", dt(a.entry()));
    m.put("volatilityPct", pct(a.vol2019()));
    m.put("turnover", Math.round(a.turnover2019()));
    return m;
  }

  private static Map<String, Object> fill(State s, Fill f) {
    return Map.of("name", s.market.asset(f.code()).name(), "date", f.date().toString(),
        "quantity", (long) f.quantity(), "price", dt(f.price()));
  }

  static Map<String, Object> portfolio(State s) {
    Map<String, Double> prices = s.prices();
    double value = s.value();
    List<Map<String, Object>> lines = new ArrayList<>();
    Map<String, Double> sectors = new LinkedHashMap<>();
    for (String code : s.book.held()) {
      Asset a = s.market.asset(code);
      double qty = s.book.quantity.get(code);
      double lineValue = qty * prices.get(code);
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("code", code);
      row.put("name", a.name());
      row.put("sector", a.sector());
      row.put("quantity", (long) qty);
      row.put("price", dt(prices.get(code)));
      row.put("value", dt(lineValue));
      row.put("weightPct", pct(lineValue / value));
      Double stop = s.book.stopPrice.get(code);
      row.put("stop", stop == null ? null : dt(stop));
      lines.add(row);
      sectors.merge(a.sector(), lineValue / value, Double::sum);
    }
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("date", s.date().toString());
    m.put("value", dt(value));
    m.put("cash", dt(s.book.cash));
    m.put("cashPct", pct(s.book.cash / value));
    m.put("changePct", pct(value / PracticeScenario.CAPITAL - 1));
    m.put("fees", dt(s.book.fees));
    m.put("lines", lines);
    m.put("sectors", sectors.entrySet().stream()
        .map(e -> Map.<String, Object>of("sector", e.getKey(), "weightPct", pct(e.getValue()))).toList());
    m.put("effectiveLines", PracticeScenario.round1(PracticeScenario.effectiveLines(s)));
    m.put("sectorCount", PracticeScenario.sectorCount(s));
    return m;
  }

  /** Pour information : le rendement du portefeuille et celui des huit valeurs à parts égales sur le même mois. */
  static Map<String, Object> practiceOutcome(State s) {
    double equalWeight = s.market.assets().stream().mapToDouble(a -> a.shock() / a.entry() - 1).average().orElse(0);
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("portfolio", portfolio(s));
    m.put("equalWeightChangePct", pct(equalWeight));
    m.put("period", PracticeScenario.ENTRY_DATE + "/" + PracticeScenario.SHOCK_DATE);
    m.put("note", "Le rendement est affiché pour information : il n'entre pas dans le score.");
    return m;
  }

  static List<Map<String, Object>> practiceEvidence(State s) {
    return s.evidence.stream().map(e -> {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("step", PracticeScenario.STEPS.indexOf(e.step()) + 1);
      m.put("component", ScoreGrid.LABELS.get(e.component()));
      m.put("score", ScoreGrid.round(e.score() * 100));
      m.put("detail", e.detail());
      return m;
    }).toList();
  }
}
