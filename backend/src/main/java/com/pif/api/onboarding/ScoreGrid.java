package com.pif.api.onboarding;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * La grille commune aux deux méthodes du diagnostic : quatre composantes notées sur 100, pondérées, puis le niveau de
 * l'énumération réelle {@code platform.experience_level}.
 *
 * <p>Paramètres (Imposé par le cahier des charges du diagnostic, configurables par {@code pif.onboarding.*}) :
 * poids 25 / 25 / 30 / 20, BEGINNER de 0 à 39, INTERMEDIATE de 40 à 74, ADVANCED de 75 à 100, et ADVANCED seulement
 * avec au moins 60/100 en gestion des risques (sinon plafonné à INTERMEDIATE).
 *
 * <p>Arrondi (Conception) : chaque composante et le total sont arrondis à l'entier le plus proche (demi vers le haut)
 * avant la comparaison aux seuils, pour que le score affiché soit celui qui décide du niveau.
 */
public record ScoreGrid(int knowledgeWeight, int instrumentsWeight, int riskWeight, int decisionsWeight,
    int intermediateMin, int advancedMin, int advancedMinRisk) {

  public static final String KNOWLEDGE = "KNOWLEDGE";
  public static final String INSTRUMENTS = "INSTRUMENTS";
  public static final String RISK = "RISK";
  public static final String DECISIONS = "DECISIONS";
  public static final List<String> COMPONENTS = List.of(KNOWLEDGE, INSTRUMENTS, RISK, DECISIONS);

  public static final Map<String, String> LABELS = Map.of(
      KNOWLEDGE, "Connaissances financières",
      INSTRUMENTS, "Analyse des instruments",
      RISK, "Gestion des risques",
      DECISIONS, "Qualité des décisions");

  public static final ScoreGrid DEFAULT = new ScoreGrid(25, 25, 30, 20, 40, 75, 60);

  public ScoreGrid {
    for (int w : new int[] {knowledgeWeight, instrumentsWeight, riskWeight, decisionsWeight}) {
      if (w < 0 || w > 100) throw new IllegalArgumentException("pif.onboarding : un poids doit être entre 0 et 100");
    }
    if (knowledgeWeight + instrumentsWeight + riskWeight + decisionsWeight != 100) {
      throw new IllegalArgumentException("pif.onboarding : la somme des poids doit faire 100");
    }
    if (!(0 < intermediateMin && intermediateMin < advancedMin && advancedMin <= 100)) {
      throw new IllegalArgumentException("pif.onboarding : il faut 0 < seuil intermédiaire < seuil avancé <= 100");
    }
    if (advancedMinRisk < 0 || advancedMinRisk > 100) {
      throw new IllegalArgumentException("pif.onboarding : le minimum de gestion des risques doit être entre 0 et 100");
    }
  }

  public int weight(String component) {
    return switch (component) {
      case KNOWLEDGE -> knowledgeWeight;
      case INSTRUMENTS -> instrumentsWeight;
      case RISK -> riskWeight;
      case DECISIONS -> decisionsWeight;
      default -> throw new IllegalArgumentException("Composante inconnue " + component);
    };
  }

  /** Arrondi à l'entier le plus proche, demi vers le haut, borné à [0, 100]. */
  public static int round(double value) {
    if (!Double.isFinite(value)) throw new IllegalArgumentException("Score non fini");
    return (int) Math.max(0, Math.min(100, Math.floor(value + 0.5)));
  }

  public record Outcome(int score, Map<String, Integer> components, String level, boolean riskCapped) {}

  /** Composantes en fraction de [0, 1] ; toutes les quatre sont requises. */
  public Outcome apply(Map<String, Double> fractions) {
    Map<String, Integer> components = new LinkedHashMap<>();
    double total = 0;
    for (String c : COMPONENTS) {
      Double f = fractions.get(c);
      if (f == null || !Double.isFinite(f) || f < 0 || f > 1) {
        throw new IllegalArgumentException("Composante " + c + " absente ou hors de [0, 1]");
      }
      int points = round(f * 100);
      components.put(c, points);
      total += points * weight(c) / 100.0;
    }
    int score = round(total);
    String level = score >= advancedMin ? "ADVANCED" : score >= intermediateMin ? "INTERMEDIATE" : "BEGINNER";
    boolean capped = false;
    if (level.equals("ADVANCED") && components.get(RISK) < advancedMinRisk) {
      level = "INTERMEDIATE";
      capped = true;
    }
    return new Outcome(score, components, level, capped);
  }

  /** La grille telle qu'appliquée, gardée avec chaque résultat : il reste lisible si les seuils changent. */
  public Map<String, Object> toJson() {
    Map<String, Object> weights = new LinkedHashMap<>();
    for (String c : COMPONENTS) weights.put(c, weight(c));
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("weights", weights);
    out.put("levels", List.of(
        Map.of("level", "BEGINNER", "min", 0, "max", intermediateMin - 1),
        Map.of("level", "INTERMEDIATE", "min", intermediateMin, "max", advancedMin - 1),
        Map.of("level", "ADVANCED", "min", advancedMin, "max", 100)));
    out.put("advancedMinRisk", advancedMinRisk);
    return out;
  }
}
