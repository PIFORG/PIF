package com.pif.api.onboarding;

import com.pif.api.learning.LearningFr;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le parcours proposé après un diagnostic : forces, points à travailler, première mission, accès au simulateur.
 *
 * <p>Conception : une composante est une force à partir de 70/100 et un point à travailler sous 60/100. La première
 * mission vise la composante la plus faible, au niveau attribué, parmi les missions déjà jouables. En cas d'égalité, la
 * gestion des risques passe d'abord (c'est elle qui conditionne le niveau avancé).
 */
public final class Recommendation {

  private Recommendation() {}

  static final int STRENGTH_MIN = 70;
  static final int IMPROVE_BELOW = 60;
  private static final List<String> PRIORITY =
      List.of(ScoreGrid.RISK, ScoreGrid.INSTRUMENTS, ScoreGrid.DECISIONS, ScoreGrid.KNOWLEDGE);

  private static final Map<String, String> FOCUS = Map.of(
      ScoreGrid.KNOWLEDGE, "les connaissances financières",
      ScoreGrid.INSTRUMENTS, "l'analyse des instruments",
      ScoreGrid.RISK, "la gestion des risques",
      ScoreGrid.DECISIONS, "la qualité de vos décisions");

  public static final Map<String, String> LEVEL_LABELS =
      Map.of("BEGINNER", "Débutant", "INTERMEDIATE", "Intermédiaire", "ADVANCED", "Avancé");

  public static String weakest(Map<String, Integer> components) {
    return PRIORITY.stream().min(Comparator.comparingInt(components::get)).orElseThrow();
  }

  public static String missionFor(String level, String weakest) {
    return switch (level) {
      case "BEGINNER" -> switch (weakest) {
        case ScoreGrid.RISK -> "protect-your-capital";
        case ScoreGrid.INSTRUMENTS -> "diversification-challenge";
        default -> "my-first-trade";
      };
      case "INTERMEDIATE" -> switch (weakest) {
        case ScoreGrid.INSTRUMENTS -> "diversification-challenge";
        case ScoreGrid.KNOWLEDGE -> "my-first-trade";
        default -> "market-shock";
      };
      default -> weakest.equals(ScoreGrid.RISK) || weakest.equals(ScoreGrid.INSTRUMENTS)
          ? "survive-the-market-crash" : "overconfident-trader";
    };
  }

  public static Map<String, Object> build(ScoreGrid.Outcome outcome) {
    Map<String, Integer> c = outcome.components();
    List<String> strengths = new ArrayList<>();
    List<String> improve = new ArrayList<>();
    c.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(e -> {
      if (e.getValue() >= STRENGTH_MIN) strengths.add(ScoreGrid.LABELS.get(e.getKey()));
    });
    c.entrySet().stream().sorted(Map.Entry.comparingByValue()).forEach(e -> {
      if (e.getValue() < IMPROVE_BELOW) improve.add(ScoreGrid.LABELS.get(e.getKey()));
    });
    String weakest = weakest(c);
    if (improve.isEmpty() && c.get(weakest) < 100) improve.add(ScoreGrid.LABELS.get(weakest));

    String slug = missionFor(outcome.level(), weakest);
    String mission = LearningFr.missionTitle(slug, slug);
    String focus = FOCUS.get(weakest);
    String message = switch (outcome.level()) {
      case "BEGINNER" -> "Vous posez les bases. Commencez par « " + mission + " ».";
      case "INTERMEDIATE" -> outcome.riskCapped()
          ? "Votre score atteint le niveau avancé, mais la gestion des risques reste sous 60/100. Travaillez-la d'abord."
          : "Vous maîtrisez les fondamentaux. Poursuivez avec " + focus + ".";
      default -> "Vos décisions sont structurées. Mettez-les à l'épreuve dans « " + mission + " ».";
    };

    Map<String, Object> simulator = new LinkedHashMap<>();
    if (outcome.level().equals("ADVANCED")) {
      simulator.put("label", "Salles de jeu : Arena et Forecast");
      simulator.put("link", "/rooms");
    } else {
      simulator.put("label", "Bureau de trading, marché tunisien");
      simulator.put("link", "/trading");
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("strengths", strengths);
    out.put("improve", improve);
    out.put("message", message);
    out.put("mission", Map.of("slug", slug, "title", mission, "link", "/learn/missions/" + slug));
    out.put("simulator", simulator);
    return out;
  }
}
