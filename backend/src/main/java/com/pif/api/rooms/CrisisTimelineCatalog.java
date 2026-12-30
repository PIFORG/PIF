package com.pif.api.rooms;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Timelines of the Archive rooms: dated episodes replayed on the real BVMT sessions, measured in our data.
 */
public final class CrisisTimelineCatalog {

  /** The name of an episode drawn at random, until the game is over. */
  public static final String SURPRISE_TITLE = "Crise surprise";

  private CrisisTimelineCatalog() {}

  /**
   * A dated event of an episode. The title, body and lesson are written afterwards (the peak, the trough, the day's
   * close): they show once the game is over. {@code dayTitleFr} and {@code dayBodyFr} say what was known that morning;
   * without them the event exists only in hindsight and stays unknown to the players until the end.
   */
  public record Brief(String date, String phaseId, String titleFr, String bodyFr, String lessonFr, String severity,
      String dayTitleFr, String dayBodyFr) {

    public Brief(String date, String phaseId, String titleFr, String bodyFr, String lessonFr, String severity) {
      this(date, phaseId, titleFr, bodyFr, lessonFr, severity, null, null);
    }

    Brief knownThatDay(String title, String body) {
      return new Brief(date, phaseId, titleFr, bodyFr, lessonFr, severity, title, body);
    }

    /** News of its day, as opposed to a mark set afterwards on the curve. */
    public boolean isNews() {
      return dayTitleFr != null;
    }

    /** The event as the players read it while the game runs. */
    public Map<String, Object> dayJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("date", date);
      m.put("title", dayTitleFr);
      m.put("body", dayBodyFr);
      m.put("severity", severity);
      return m;
    }

    public Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("date", date);
      m.put("phaseId", phaseId);
      m.put("title", titleFr);
      m.put("body", bodyFr);
      m.put("lesson", lessonFr);
      m.put("severity", severity);
      return m;
    }
  }

  public record Phase(String id, String titleFr, String from, String to, String lessonFr) {
    public Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", id);
      m.put("title", titleFr);
      m.put("from", from);
      m.put("to", to);
      m.put("lesson", lessonFr);
      return m;
    }
  }

  public record EpisodePack(
      String id,
      String titleFr,
      String summaryFr,
      String start,
      String end,
      List<Phase> phases,
      List<Brief> briefs,
      List<Map<String, String>> references) {

    public Map<String, Object> toJson() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", id);
      m.put("title", titleFr);
      m.put("summary", summaryFr);
      m.put("startDate", start);
      m.put("endDate", end);
      m.put("phases", phases.stream().map(Phase::toJson).toList());
      m.put("briefs", briefs.stream().map(Brief::toJson).toList());
      m.put("references", references);
      m.put("kind", "HISTORICAL_EPISODE");
      return m;
    }

    /**
     * The episode as the players see it on {@code clock}: the news of the days gone by. The phases (cut afterwards at
     * the peak and the trough), the summary, the last day and the sources show only once the game is over. A surprise
     * episode ({@code hidden}) keeps its name until then.
     */
    public Map<String, Object> revealed(String clock, boolean over, boolean hidden) {
      if (over) return toJson();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", hidden ? null : id);
      m.put("title", hidden ? SURPRISE_TITLE : titleFr);
      m.put("startDate", start);
      m.put("phases", List.of());
      m.put("briefs", briefsSeen(clock, false));
      m.put("kind", "HISTORICAL_EPISODE");
      return m;
    }

    /** The events told on {@code clock}: the news of its day while the game runs, every mark once it is over. */
    public List<Map<String, Object>> briefsSeen(String clock, boolean over) {
      return briefs.stream().filter(b -> b.date().compareTo(clock) <= 0).filter(b -> over || b.isNews())
          .map(b -> over ? b.toJson() : b.dayJson()).toList();
    }

    /** What the lobby shows to choose an episode: its name and its dates, not its story. */
    public Map<String, Object> choice() {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", id);
      m.put("title", titleFr);
      m.put("startDate", start);
      m.put("endDate", end);
      m.put("kind", "HISTORICAL_EPISODE");
      return m;
    }
  }

  /**
   * Episodes replayed on the BVMT sessions in base, on the same engine and rules as the desk. They are measured, not
   * chosen: the four largest falls of the equal-weight index of group 11 (the TUNINDEX proxy of the calibration) in
   * 2022-2026 and the market around a world shock (Ukraine 2022 coincides with one of them; SVB 2023); in the history
   * replayed before the loop (2018-2021, BvmtReplay), its largest fall measured outside the season of the dividends the
   * base lacks for those years: the COVID crash of 2020. Window: five sessions before the peak, to the return to the
   * peak or at most one quarter (63 sessions) after the trough; around a world shock, five sessions before it to one
   * month (21 sessions) after. Every figure comes from market-data/crises/measure-episodes.py (--history for 2020); the
   * texts state what the prices did, and the dated facts they quote come with their source, never an invented cause.
   */
  private static final List<EpisodePack> PACKS = List.of(
      new EpisodePack(
          "COVID_2020",
          "Krach du COVID-19 à Tunis (2020)",
          "Du 20 février au 23 mars 2020, l'indice perd 14,5 % en 21 séances, le plus fort krach des données : −9 % "
              + "du 13 au 17 mars, dont la pire séance mesurée (−3,5 % le 16 mars). Le 18 mars, la BVMT divise ses "
              + "seuils par deux (± 3 %) et raccourcit la séance, jusqu'au 5 juin. Un trimestre après le creux, "
              + "l'indice a repris 8,9 % mais reste 7 % sous son pic, qu'il ne retrouve que le 21 mai 2021. Les "
              + "dividendes de 2020 ne sont pas en base : un détachement apparaît comme une baisse du cours, sans "
              + "versement.",
          "2020-02-13",
          "2020-06-24",
          List.of(
              new Phase("before", "Avant le choc", "2020-02-13", "2020-03-02",
                  "Le marché ne bouge pas encore : la pandémie est une nouvelle lointaine jusqu'au premier cas local."),
              new Phase("crash", "Krach", "2020-03-03", "2020-03-23",
                  "En trois séances, −9 % : la taille des positions décide de qui reste dans la partie."),
              new Phase("limits", "Seuils réduits, puis reprise", "2020-03-24", "2020-06-24",
                  "Avec des seuils à ± 3 %, une baisse se fait en plusieurs séances : vendre est possible, mais pas "
                      + "d'un coup.")),
          List.of(
              new Brief("2020-02-20", "before", "Pic de l'indice",
                  "Dernier plus haut avant le krach.", "Un plus haut ne prévient de rien.", "LOW"),
              new Brief("2020-03-02", "before", "Premier cas de COVID-19 en Tunisie",
                  "Le ministère de la Santé annonce le premier cas confirmé dans le pays. L'indice n'est que 0,6 % "
                      + "sous son pic.",
                  "Une nouvelle grave n'est pas encore une baisse : regarder ce que fait le prix.", "MEDIUM")
                  .knownThatDay("Premier cas de COVID-19 en Tunisie",
                      "Le ministère de la Santé annonce le premier cas confirmé dans le pays."),
              new Brief("2020-03-11", "crash", "L'OMS qualifie le COVID-19 de pandémie",
                  "L'indice est 4,6 % sous son pic du 20 février.",
                  "Le choc mondial arrive sur un marché local peu relié aux autres : il arrive quand même.", "HIGH")
                  .knownThatDay("L'OMS qualifie le COVID-19 de pandémie",
                      "L'Organisation mondiale de la santé estime que l'épidémie est devenue une pandémie."),
              new Brief("2020-03-16", "crash", "Pire séance mesurée",
                  "L'indice perd 3,5 % dans la séance, après −2,5 % le 13 mars ; −3,1 % suivront le 17 mars.",
                  "Trois séances noires de suite : ne pas augmenter son exposition pour se refaire.", "CRITICAL"),
              new Brief("2020-03-18", "crash", "La BVMT ramène ses seuils à ± 3 %",
                  "Avis de la Bourse : seuils statiques de 3 % pour toutes les actions et séance raccourcie "
                      + "(clôture à 12 h 10). L'indice est 14,3 % sous son pic.",
                  "Une règle qui change change aussi le risque : un titre bloqué à − 3 % ne se vend pas.", "HIGH")
                  .knownThatDay("La BVMT ramène ses seuils à ± 3 %",
                      "Avis de la Bourse : seuils statiques de 3 % pour toutes les actions et séance raccourcie "
                          + "(clôture à 12 h 10)."),
              new Brief("2020-03-23", "crash", "Creux de l'épisode, confinement général",
                  "Le confinement général a commencé la veille. L'indice est 14,5 % sous son pic, après 21 séances.",
                  "Le creux se reconnaît après coup ; survivre au krach prime sur le deviner.", "CRITICAL")
                  .knownThatDay("Confinement général en Tunisie", "Il a commencé la veille, le 22 mars."),
              new Brief("2020-06-08", "limits", "Retour aux règles habituelles",
                  "La BVMT reprend ses seuils et ses horaires habituels. L'indice est 9,2 % sous son pic.",
                  "La reprise n'efface pas la baisse : il manque encore 9 %.", "MEDIUM")
                  .knownThatDay("Retour aux règles habituelles",
                      "La BVMT reprend ses seuils et ses horaires habituels."),
              new Brief("2020-06-24", "limits", "Un trimestre après le creux",
                  "L'indice a repris 8,9 % depuis le creux mais reste 7 % sous son pic ; il ne le retrouvera que le "
                      + "21 mai 2021.",
                  "Le temps de reprise fait partie du risque.", "MEDIUM")),
          List.of(
              Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11, histoire 2018-2021 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""),
              Map.of("label", "BVMT, avis du 18/03/2020 : règles de cotation exceptionnelles (seuils statiques 3 %, horaires)", "url",
                  "https://tunis-stockexchange.com/sites/default/files/avis-decisions/qwd-tdwl-stthnyy-bdy-mn-ywm-18-mrs-2020.pdf"),
              Map.of("label", "BVMT : la cotation reprend selon les règles habituelles le 08/06/2020 (African Manager)", "url",
                  "https://africanmanager.com/bourse-la-cotation-se-fera-selon-les-regles-habituelles-des-le-8-juin/"),
              Map.of("label", "Premier cas confirmé en Tunisie, 02/03/2020 (Observ'Algérie)", "url",
                  "https://observalgerie.com/coronavirus-la-tunisie-enregistre-son-premier-cas-confirme/2020/"),
              Map.of("label", "Confinement général à partir du 22/03/2020 (Le Petit Journal Tunis)", "url",
                  "https://lepetitjournal.com/tunis/actualites/coronavirus-21-mars-renforcement-des-mesures-sanitaires-276461"),
              Map.of("label", "OMS, conférence de presse du 11/03/2020 : le COVID-19 qualifié de pandémie", "url",
                  "https://www.who.int/director-general/speeches/detail/who-director-general-s-opening-remarks-at-the-media-briefing-on-covid-19---11-march-2020"))),
      new EpisodePack(
          "UKRAINE_2022",
          "Invasion de l'Ukraine vue de Tunis (2022)",
          "Le 24 février 2022, la Russie envahit l'Ukraine. À Tunis, l'indice perd 2,4 % du 21 février au 9 mars "
              + "(12 séances), sa pire séance étant le 24 février (−0,7 %), puis retrouve son pic le 25 mai. "
              + "Un choc mondial majeur, une réaction locale modérée.",
          "2022-02-14",
          "2022-05-25",
          List.of(
              new Phase("before", "Avant le choc", "2022-02-14", "2022-02-23",
                  "Le marché tunisien est peu relié aux places mondiales : ce qui fait la une n'est pas forcément ce qui fait le prix."),
              new Phase("shock", "Choc et repli", "2022-02-24", "2022-03-09",
                  "Mesurer la réaction réelle avant de vendre : ici, −2,4 % au pire."),
              new Phase("recovery", "Reprise", "2022-03-10", "2022-05-25",
                  "Vendre au creux d'un choc lointain a coûté la reprise.")),
          List.of(
              new Brief("2022-02-21", "before", "Pic de l'indice avant le choc",
                  "Dernier plus haut de l'indice tunisien avant le repli.",
                  "Un plus haut ne prévient de rien.", "LOW"),
              new Brief("2022-02-24", "shock", "La Russie envahit l'Ukraine",
                  "Choc géopolitique mondial. À Tunis, c'est la pire séance de l'épisode : −0,7 % pour l'indice.",
                  "Comparer l'ampleur du choc mondial et la réaction locale.", "HIGH")
                  .knownThatDay("La Russie envahit l'Ukraine", "Un choc géopolitique mondial, à l'ouverture de Tunis."),
              new Brief("2022-03-09", "shock", "Creux de l'épisode",
                  "L'indice est 2,4 % sous son pic du 21 février.",
                  "La taille de position compte plus que deviner le jour du creux.", "CRITICAL"),
              new Brief("2022-05-25", "recovery", "Retour au pic",
                  "L'indice retrouve son niveau du 21 février, 64 séances après le creux.",
                  "Une baisse de 2,4 % se rattrape vite ; la panique coûte plus que la baisse.", "MEDIUM")),
          List.of(Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""))),
      new EpisodePack(
          "BVMT_2022_Q4",
          "Repli du marché tunisien (automne 2022)",
          "Du 27 septembre 2022 au 18 janvier 2023, l'indice perd 4,6 % en 81 séances : une baisse lente, sans séance "
              + "violente (la pire : −0,6 %). Trois mois après le creux, il reste 1,4 % sous son pic.",
          "2022-09-20",
          "2023-04-18",
          List.of(
              new Phase("before", "Avant le repli", "2022-09-20", "2022-09-27",
                  "Les replis lents ne s'annoncent pas par une séance noire."),
              new Phase("decline", "Baisse lente", "2022-09-28", "2023-01-18",
                  "Une érosion de quatre mois use la patience plus que le capital."),
              new Phase("after", "Après le creux", "2023-01-19", "2023-04-18",
                  "Une reprise partielle n'efface pas la baisse : suivre la performance depuis le pic.")),
          List.of(
              new Brief("2022-09-27", "before", "Pic de l'indice",
                  "Plus haut avant quatre mois de repli.", "Un plus haut ne prévient de rien.", "LOW"),
              new Brief("2023-01-18", "decline", "Creux de l'épisode",
                  "L'indice est 4,6 % sous son pic du 27 septembre, après 81 séances.",
                  "Les petites baisses répétées font un vrai repli.", "CRITICAL"),
              new Brief("2023-04-18", "after", "Un trimestre après le creux",
                  "L'indice reste 1,4 % sous son pic.", "Le temps de reprise fait partie du risque.", "MEDIUM")),
          List.of(Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""))),
      new EpisodePack(
          "SVB_2023",
          "Faillite de SVB vue de Tunis (2023)",
          "Le 10 mars 2023, la Silicon Valley Bank est fermée par les autorités américaines et les banques "
              + "régionales américaines chutent. À Tunis, l'indice monte de 2,9 % du 3 mars au 11 avril : aucune "
              + "contagion mesurée.",
          "2023-03-03",
          "2023-04-11",
          List.of(
              new Phase("before", "Avant la faillite", "2023-03-03", "2023-03-09",
                  "Une crise bancaire ailleurs n'est pas une crise bancaire ici."),
              new Phase("shock", "Faillite et contagion aux États-Unis", "2023-03-10", "2023-04-11",
                  "Vérifier l'exposition réelle avant de vendre ses banques.")),
          List.of(
              new Brief("2023-03-10", "shock", "Fermeture de la Silicon Valley Bank",
                  "Plus grande faillite bancaire américaine depuis 2008. Les banques tunisiennes n'y sont pas exposées.",
                  "Relier un choc à son canal de transmission avant d'agir.", "HIGH")
                  .knownThatDay("Fermeture de la Silicon Valley Bank",
                      "C'est la plus grande faillite bancaire américaine depuis 2008."),
              new Brief("2023-04-11", "shock", "Un mois après",
                  "L'indice tunisien est 2,9 % au-dessus de son niveau du 3 mars.",
                  "Ne pas confondre bruit mondial et risque local.", "MEDIUM")),
          List.of(Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""))),
      new EpisodePack(
          "BVMT_2023_H2",
          "Repli du marché tunisien (second semestre 2023)",
          "Du 28 juillet au 2 novembre 2023, l'indice perd 5,7 % en 68 séances ; un trimestre après le creux, il "
              + "reste 4,2 % sous son pic (il ne le retrouve que le 12 avril 2024).",
          "2023-07-20",
          "2024-01-31",
          List.of(
              new Phase("before", "Avant le repli", "2023-07-20", "2023-07-28",
                  "Les replis lents ne s'annoncent pas par une séance noire."),
              new Phase("decline", "Baisse", "2023-07-31", "2023-11-02",
                  "Diversifier entre secteurs réduit la baisse, pas la supprime."),
              new Phase("after", "Après le creux", "2023-11-03", "2024-01-31",
                  "Après un creux, le marché peut rester bas longtemps.")),
          List.of(
              new Brief("2023-07-28", "before", "Pic de l'indice",
                  "Plus haut avant le repli.", "Un plus haut ne prévient de rien.", "LOW"),
              new Brief("2023-11-02", "decline", "Creux de l'épisode",
                  "L'indice est 5,7 % sous son pic du 28 juillet, après 68 séances.",
                  "La taille de position compte plus que deviner le creux.", "CRITICAL"),
              new Brief("2024-01-31", "after", "Un trimestre après le creux",
                  "L'indice reste 4,2 % sous son pic.", "Le temps de reprise fait partie du risque.", "MEDIUM")),
          List.of(Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""))),
      new EpisodePack(
          "BVMT_2026",
          "Repli du marché tunisien (été-automne 2026)",
          "Le plus fort repli de 2022-2026 : du 17 juillet au 27 octobre 2026, l'indice perd 11,8 % en 69 séances, "
              + "avec la pire séance mesurée depuis 2022 (−1,9 % le 28 juillet). À la dernière séance en base, le "
              + "30 octobre, il est encore 10,7 % sous son pic.",
          "2026-07-10",
          "2026-10-30",
          List.of(
              new Phase("before", "Avant le repli", "2026-07-10", "2026-07-17",
                  "Le plus fort repli de 2022-2026 commence comme une semaine ordinaire."),
              new Phase("decline", "Baisse", "2026-07-20", "2026-10-27",
                  "Une baisse de 12 % sur le marché tunisien est un choc rare : gérer l'exposition, pas le pronostic."),
              new Phase("after", "Fin des données", "2026-10-28", "2026-10-30",
                  "Personne ne sait encore la suite : c'est la vraie condition du trader.")),
          List.of(
              new Brief("2026-07-17", "before", "Pic de l'indice",
                  "Plus haut avant le plus fort repli de 2022-2026.", "Un plus haut ne prévient de rien.", "LOW"),
              new Brief("2026-07-28", "decline", "Pire séance mesurée depuis 2022",
                  "L'indice perd 1,9 % dans la séance.", "Une séance noire n'est pas encore un creux.", "HIGH"),
              new Brief("2026-10-27", "decline", "Creux de l'épisode",
                  "L'indice est 11,8 % sous son pic du 17 juillet, après 69 séances.",
                  "Survivre au repli prime sur deviner le creux.", "CRITICAL")),
          List.of(Map.of("label", "Mesure : séances BVMT en base, indice équipondéré du groupe 11 (docs/CALIBRATION.md, « Épisodes de crise »)", "url", ""))));

  /** The episode an Archive room opens on when none is chosen: the world shock that hit the market in base. */
  public static final String DEFAULT_EPISODE = "UKRAINE_2022";

  private static final Map<String, EpisodePack> BY_ID = new LinkedHashMap<>();

  static {
    for (EpisodePack p : PACKS) BY_ID.put(p.id(), p);
  }

  public static List<EpisodePack> all() {
    return PACKS;
  }

  public static EpisodePack get(String id) {
    if (id == null) return null;
    return BY_ID.get(id.trim().toUpperCase(Locale.ROOT));
  }

  public static String normalizeId(String id) {
    if (id == null || id.isBlank()) return null;
    return id.trim().replace('-', '_').toUpperCase(Locale.ROOT);
  }

  /**
   * An episode drawn from the catalogue with a generator seeded by {@code seed} (the room's session salt, stored in
   * its rules): the same room always draws the same episode, so a session can be replayed identically.
   */
  public static String randomEpisodeId(String excludeId, String seed) {
    List<String> ids = new ArrayList<>(BY_ID.keySet());
    if (excludeId != null) ids.remove(excludeId);
    if (ids.isEmpty()) return DEFAULT_EPISODE;
    return ids.get(new java.util.Random(seed == null ? 0 : seed.hashCode()).nextInt(ids.size()));
  }

  /** The news of the days up to {@code isoDate}, what the players may be told while the game runs. */
  public static List<Brief> newsOnOrBefore(String episodeId, String isoDate) {
    EpisodePack pack = get(normalizeId(episodeId));
    if (pack == null || isoDate == null) return List.of();
    List<Brief> out = new ArrayList<>();
    for (Brief b : pack.briefs()) {
      if (b.isNews() && b.date().compareTo(isoDate) <= 0) out.add(b);
    }
    return out;
  }

  public static Brief briefExactlyOn(String episodeId, String isoDate) {
    EpisodePack pack = get(normalizeId(episodeId));
    if (pack == null || isoDate == null) return null;
    for (Brief b : pack.briefs()) {
      if (b.date().equals(isoDate)) return b;
    }
    return null;
  }

  public static List<Map<String, Object>> catalogJson() {
    return PACKS.stream().map(EpisodePack::choice).toList();
  }
}
