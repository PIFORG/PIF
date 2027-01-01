package com.pif.api.onboarding;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Méthode « Évaluer mes connaissances » : cinq thèmes, chacun ouvert par un micro-cours (non noté) puis trois
 * questions notées, du plus simple au plus exigeant. Chaque question mesure une des quatre composantes de
 * {@link ScoreGrid} : 4 en connaissances, 4 en analyse des instruments, 4 en gestion des risques, 3 en décisions.
 *
 * <p>La bonne réponse ne quitte jamais le serveur avant la fin : la vue d'une question ne contient que l'énoncé et les
 * choix ; la correction n'apparaît que dans le résultat.
 */
public final class QuizBank {

  private QuizBank() {}

  public static final int VERSION = 1;

  public record Lesson(String theme, String title, List<String> points, String linkLabel, String link) {}

  public record Question(String key, String theme, String component, String prompt, List<String> options,
      int correct, String explanation) {
    public Question {
      if (correct < 0 || correct >= options.size()) throw new IllegalArgumentException("Bonne réponse hors des choix");
    }
  }

  public static final List<Lesson> LESSONS = List.of(
      new Lesson("MARKETS", "Marchés et instruments", List.of(
          "Une action est une part du capital d'une entreprise ; une obligation est un prêt remboursé à échéance.",
          "Le TUNINDEX suit les actions de la Bourse de Tunis, pondérées par leur capitalisation flottante."),
          "Voir une FinStory", "/stories"),
      new Lesson("RETURN", "Le rendement", List.of(
          "Rendement total = variation du cours + revenus perçus (dividendes), rapportés au prix payé.",
          "Une perte se rattrape plus difficilement qu'elle ne se creuse : −50 % demande +100 %."),
          "Mission « Mon premier ordre »", "/learn/missions/my-first-trade"),
      new Lesson("DIVERSIFICATION", "La diversification", List.of(
          "Répartir entre secteurs différents réduit le risque propre à chaque entreprise.",
          "Deux sociétés du même secteur réagissent souvent aux mêmes nouvelles."),
          "Mission « Le défi de la diversification »", "/learn/missions/diversification-challenge"),
      new Lesson("RISK", "Les risques", List.of(
          "La volatilité mesure l'amplitude habituelle des variations d'un cours.",
          "Un ordre stop fixe à l'avance la perte acceptée sur une ligne."),
          "Mission « Protégez votre capital »", "/learn/missions/protect-your-capital"),
      new Lesson("DECISIONS", "Les décisions d'investissement", List.of(
          "Un plan écrit avant l'achat évite de décider sous le coup de l'émotion.",
          "Une information se vérifie à sa source officielle (communiqués BVMT, CMF) avant d'agir."),
          "Mission « Le choc de marché »", "/learn/missions/market-shock"));

  public static final List<Question> QUESTIONS = List.of(
      // Marchés et instruments
      new Question("q01", "MARKETS", ScoreGrid.KNOWLEDGE,
          "En achetant une action BIAT à la Bourse de Tunis, vous détenez…",
          List.of("une part du capital de la banque", "un prêt à la banque remboursé à date fixe",
              "un dépôt garanti par la banque", "une part d'un fonds commun de placement"),
          0, "Une action est un titre de propriété : une part du capital, sans remboursement à échéance."),
      new Question("q02", "MARKETS", ScoreGrid.KNOWLEDGE,
          "Que mesure le TUNINDEX ?",
          List.of("le taux directeur de la Banque centrale de Tunisie",
              "l'évolution des actions cotées à la BVMT, pondérées par leur capitalisation flottante",
              "le cours du dinar face à l'euro", "le nombre de titres échangés dans la journée"),
          1, "Le TUNINDEX est l'indice de référence de la BVMT, pondéré par la capitalisation flottante."),
      new Question("q03", "MARKETS", ScoreGrid.INSTRUMENTS,
          "Les taux d'intérêt du marché montent. Que devient le prix d'une obligation d'État à taux fixe déjà émise ?",
          List.of("il monte", "il baisse", "il ne change pas", "il est remboursé immédiatement"),
          1, "Son coupon fixe devient moins attractif que les nouvelles émissions : son prix baisse."),
      // Rendement
      new Question("q04", "RETURN", ScoreGrid.KNOWLEDGE,
          "Vous achetez une action 20 DT. Elle verse 1 DT de dividende et vaut 21 DT un an plus tard. "
              + "Quel est son rendement total ?",
          List.of("5 %", "10 %", "15 %", "1 %"),
          1, "(21 − 20 + 1) / 20 = 10 % : la hausse du cours plus le dividende."),
      new Question("q05", "RETURN", ScoreGrid.INSTRUMENTS,
          "Deux actions ont gagné 12 % sur un an. La première a une volatilité de 15 %, la seconde de 35 %. "
              + "Laquelle a le meilleur rendement rapporté à son risque ?",
          List.of("la première", "la seconde", "les deux se valent", "on ne peut pas comparer des actions"),
          0, "Même rendement pour un risque plus faible : 12/15 contre 12/35."),
      new Question("q06", "RETURN", ScoreGrid.KNOWLEDGE,
          "Un portefeuille perd 50 %, puis gagne 50 %. Où en est-il par rapport au départ ?",
          List.of("à l'équilibre", "−25 %", "+25 %", "−50 %"),
          1, "100 → 50 → 75 : il reste à −25 %."),
      // Diversification
      new Question("q07", "DIVERSIFICATION", ScoreGrid.INSTRUMENTS,
          "Lequel de ces portefeuilles est le plus diversifié ?",
          List.of("cinq banques à parts égales", "une seule action solide",
              "quatre actions de quatre secteurs différents, à parts égales",
              "trois actions, dont une à 80 % du portefeuille"),
          2, "Des secteurs différents à parts proches : aucune ligne ni aucun secteur ne domine."),
      new Question("q08", "DIVERSIFICATION", ScoreGrid.INSTRUMENTS,
          "Pourquoi détenir SFBT et Délice Holding ne diversifie-t-il qu'en partie ?",
          List.of("parce qu'elles sont cotées au même marché",
              "parce qu'elles appartiennent au même secteur, l'agroalimentaire et les boissons",
              "parce qu'elles versent toutes deux un dividende", "parce que leurs cours sont différents"),
          1, "Même secteur, mêmes facteurs (consommation, matières premières agricoles) : elles baissent souvent ensemble."),
      new Question("q09", "DIVERSIFICATION", ScoreGrid.RISK,
          "Quel risque la diversification réduit-elle surtout ?",
          List.of("le risque de marché, commun à toutes les actions", "le risque propre à chaque entreprise",
              "tous les risques", "aucun risque"),
          1, "Elle dilue le risque spécifique ; une baisse générale du marché touche tout le portefeuille."),
      // Risques
      new Question("q10", "RISK", ScoreGrid.RISK,
          "Une action a une volatilité annuelle de 20 %. Qu'est-ce que cela signifie ?",
          List.of("elle gagnera 20 % par an",
              "environ deux années sur trois, son rendement s'écarte de moins de 20 points de sa moyenne",
              "elle ne peut pas perdre plus de 20 %", "ses frais s'élèvent à 20 %"),
          1, "La volatilité est un écart type : environ 68 % des années tombent à moins d'un écart type de la moyenne."),
      new Question("q11", "RISK", ScoreGrid.RISK,
          "Vous voulez limiter la perte d'une ligne à 10 %. Quel ordre l'applique automatiquement ?",
          List.of("un ordre limité d'achat", "un ordre au marché", "un ordre stop de vente", "aucun ordre ne le permet"),
          2, "L'ordre stop se déclenche quand le cours franchit le seuil fixé."),
      new Question("q12", "RISK", ScoreGrid.RISK,
          "Avec 10 000 DT, vous placez 2 000 DT sur une action et fixez un stop à −10 %. "
              + "Quelle perte maximale prévoyez-vous sur cette ligne, hors frais et écart d'exécution ?",
          List.of("100 DT", "200 DT", "1 000 DT", "2 000 DT"),
          1, "10 % de 2 000 DT = 200 DT, soit 2 % du capital total."),
      // Décisions
      new Question("q13", "DECISIONS", ScoreGrid.DECISIONS,
          "Une action que vous détenez baisse de 20 % sans aucune nouvelle sur l'entreprise. "
              + "Quelle démarche est la plus rigoureuse ?",
          List.of("racheter tout de suite, elle va remonter", "tout vendre immédiatement",
              "revoir la raison de l'achat et votre plan avant d'agir", "ne plus regarder le portefeuille"),
          2, "Une décision s'appuie sur le plan et les faits, pas sur la seule variation du cours."),
      new Question("q14", "DECISIONS", ScoreGrid.DECISIONS,
          "Un message sur un réseau social annonce une hausse « certaine » d'une petite valeur. Que faites-vous ?",
          List.of("j'achète avant les autres", "je vérifie l'information auprès des sources officielles avant toute décision",
              "je vends mes autres titres pour acheter celui-ci", "je partage le message"),
          1, "Une hausse « certaine » n'existe pas ; les informations réglementées sont publiées par la BVMT et le CMF."),
      new Question("q15", "DECISIONS", ScoreGrid.DECISIONS,
          "Quel est le principal intérêt d'un plan d'investissement écrit avant d'acheter ?",
          List.of("garantir un gain", "éviter de payer des frais",
              "limiter les décisions impulsives quand les cours varient fortement", "pouvoir acheter à crédit"),
          2, "Le plan fixe à l'avance objectifs, montants et pertes acceptées."));

  public static Lesson lesson(String theme) {
    return LESSONS.stream().filter(l -> l.theme().equals(theme)).findFirst().orElseThrow();
  }

  /** Une note par réponse (1 juste, 0 fausse), regroupée en fractions de [0, 1] par composante. */
  public static Map<String, Double> fractions(List<Integer> choices) {
    if (choices.size() != QUESTIONS.size()) throw new IllegalArgumentException("Réponses incomplètes");
    Map<String, int[]> tally = new LinkedHashMap<>();
    for (String c : ScoreGrid.COMPONENTS) tally.put(c, new int[2]);
    for (int i = 0; i < QUESTIONS.size(); i++) {
      Question q = QUESTIONS.get(i);
      int[] t = tally.get(q.component());
      if (choices.get(i) == q.correct()) t[0]++;
      t[1]++;
    }
    Map<String, Double> out = new LinkedHashMap<>();
    tally.forEach((c, t) -> out.put(c, (double) t[0] / t[1]));
    return out;
  }
}
