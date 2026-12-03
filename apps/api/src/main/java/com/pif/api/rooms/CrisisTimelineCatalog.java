package com.pif.api.rooms;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Pedagogical timelines for historical Archive rooms.
 * Facts are sourced from public market history (COVID 2020 peak/trough/VIX, GFC, etc.).
 */
public final class CrisisTimelineCatalog {

  private CrisisTimelineCatalog() {}

  public record Brief(String date, String phaseId, String titleFr, String bodyFr, String lessonFr, String severity) {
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
  }

  private static final List<EpisodePack> PACKS = List.of(
      new EpisodePack(
          "GFC_2008",
          "Crise financière mondiale 2008–2009",
          "Effondrement Lehman, stress bancaire mondial, S&P 500 ≈ −57 % pic-creux. Reprise lente (hauts 2007 repris ~2013).",
          "2008-09-01",
          "2009-06-30",
          List.of(
              new Phase("lehman", "Chute Lehman", "2008-09-01", "2008-10-15", "Levier et contreppartie : une faillite se propage."),
              new Phase("panic", "Panique et liquidité", "2008-10-16", "2009-03-09", "Drawdown profond — survivre compte plus que timer le creux."),
              new Phase("thaw", "Dégel progressif", "2009-03-10", "2009-06-30", "Les reprises lentes ne ressemblent pas à 2020.")),
          List.of(
              new Brief("2008-09-15", "lehman", "Lehman Brothers fait faillite",
                  "Une banque d'investissement systémique disparaît. Les marchés actions plongent et le crédit se fige.",
                  "Concentration et levier transforment une baisse en perte forcée.", "HIGH"),
              new Brief("2008-09-29", "panic", "Plus grosse chute en points du Dow (alors)",
                  "Le Dow perd 777 points en séance alors que le plan de sauvetage est rejeté une première fois.",
                  "Politique et liquidité pèsent autant que les fondamentaux court terme.", "HIGH"),
              new Brief("2009-03-09", "panic", "Creux approximatif du bear market",
                  "Les indices US atteignent des plus bas de crise. La reprise nominale prendra des années.",
                  "Ne pas extrapoler la vitesse de rebond d'une crise à une autre.", "CRITICAL")),
          List.of(
              Map.of("label", "Fed History — Great Recession",
                  "url", "https://www.federalreservehistory.org/essays/great-recession-and-its-aftermath"))),
      new EpisodePack(
          "EU_DEBT_2011",
          "Crise de la dette souveraine 2011",
          "Tensions eurozone, downgrade US, corrections actions ~20 %. Stress politique et spreads souverains.",
          "2011-07-01",
          "2011-12-31",
          List.of(
              new Phase("spreads", "Spreads et peur souveraine", "2011-07-01", "2011-08-31", "Le risque souverain n'est pas un risque actions isolé."),
              new Phase("downgrade", "Downgrade et volatilité", "2011-08-01", "2011-10-15", "Un signal politique peut accélérer un bear court."),
              new Phase("stabilize", "Stabilisation relative", "2011-10-16", "2011-12-31", "Les bear courts ne valident pas le buy-the-dip systématique.")),
          List.of(
              new Brief("2011-08-05", "downgrade", "S&P retire le AAA aux États-Unis",
                  "Première perte de AAA US. Les marchés mondiaux corrigent malgré l'accord sur le plafond de dette.",
                  "La notation et la confiance institutionnelle influencent le prix du risque.", "HIGH"),
              new Brief("2011-08-08", "downgrade", "Lundi noir de l'été 2011",
                  "Chute marquée des indices après le downgrade et les craintes eurozone.",
                  "Corrélation : quand la peur monte, la diversification locale aide moins.", "HIGH")),
          List.of()),
      new EpisodePack(
          "CORR_2018",
          "Corrections de marché 2018",
          "Volatilité de février (unwind de positions levéragées) puis bear de fin d'année (~−20 %).",
          "2018-02-01",
          "2018-12-31",
          List.of(
              new Phase("volmageddon", "Choc de volatilité", "2018-02-01", "2018-02-28", "Les produits court-vol peuvent amplifier un mouvement."),
              new Phase("grind", "Reprise puis doute", "2018-03-01", "2018-09-30", "Un rebond ne clôt pas le risque de fin de cycle."),
              new Phase("q4", "Bear de fin d'année", "2018-10-01", "2018-12-31", "Hausse de taux + stress de liquidité = drawdown rapide.")),
          List.of(
              new Brief("2018-02-05", "volmageddon", "Explosion de la volatilité",
                  "Le VIX s'envole ; des stratégies anti-volatilité détonnent. Correction brutale en quelques séances.",
                  "Comprendre l'exposition cachée à la volatilité.", "HIGH"),
              new Brief("2018-12-24", "q4", "Creux de Noël 2018",
                  "Le S&P approche −20 % depuis les hauts. La Fed et le ton accommodant aident ensuite le rebond.",
                  "Les calendriers de politique monétaire comptent dans les baisses de taux.", "MEDIUM")),
          List.of()),
      new EpisodePack(
          "COVID_2020",
          "Krach COVID-19 2020",
          "Du pic du 19 février au creux du 23 mars : ≈ −34 % sur le S&P 500 en ~33 jours. VIX close record 82,69 (16 mars). Rebond rapide ensuite.",
          "2020-02-19",
          "2020-04-30",
          List.of(
              new Phase("peak", "Pic et déni", "2020-02-19", "2020-02-23",
                  "Surconfiance en fin de bull : un ATH n'est pas une assurance."),
              new Phase("freefall", "Chute et circuit breakers", "2020-02-24", "2020-03-16",
                  "Vitesse + liquidité : la panique peut dominer les fondamentaux courts."),
              new Phase("trough", "Creux", "2020-03-17", "2020-03-23",
                  "Survivre au drawdown (taille de position, levier) prime sur prédire le jour exact."),
              new Phase("bounce", "Rebond et stimulus", "2020-03-24", "2020-04-30",
                  "Un rebond rapide n'implique pas que chaque crise se répare aussi vite.")),
          List.of(
              new Brief("2020-02-19", "peak", "Plus haut historique du S&P 500",
                  "Clôture autour de 3 386. La pandémie mondiale n'est pas encore pleinement pricée.",
                  "Les records ne signalent pas la fin du risque.", "LOW"),
              new Brief("2020-02-24", "freefall", "Début de la chute accélérée",
                  "Les marchés US plongent alors que le COVID se propage hors de Chine. Volumes records.",
                  "Les chocs non économiques peuvent être les plus rapides.", "MEDIUM"),
              new Brief("2020-03-09", "freefall", "Premier circuit breaker Level 1",
                  "Suspension de trading après une ouverture en chute libre. Trois autres suivront en moins de huit séances.",
                  "Les coupe-circuits freinent la spirale, ils ne la « corrigent » pas.", "HIGH"),
              new Brief("2020-03-16", "freefall", "VIX close 82,69 — record",
                  "La peur implicite atteint un sommet historique (close). La volatilité réalisée de mars est extrême.",
                  "Quand le VIX explose, 5 % de variation journalière devient « normal ».", "CRITICAL"),
              new Brief("2020-03-23", "trough", "Creux du bear COVID",
                  "S&P autour de 2 237 : environ −34 % depuis le pic. Puis rebond violent aidé par Fed et stimulus.",
                  "Levier et margin calls forcent souvent la vente au pire moment.", "CRITICAL"),
              new Brief("2020-03-27", "bounce", "Stimulus CARES Act",
                  "Paquet fiscal massif aux US. Les marchés ont déjà commencé à remonter depuis le 23 mars.",
                  "Politique + liquidité peuvent inverser un crash sanitaire plus vite qu'une crise bancaire.", "MEDIUM")),
          List.of(
              Map.of("label", "S&P Global — 29 Days Later",
                  "url", "https://www.spglobal.com/en/research-insights/market-insights/29-days-later"),
              Map.of("label", "Coalition Greenwich — US markets during COVID",
                  "url", "https://www.greenwich.com/equities/us-capital-markets-performance-during-covid"))),
      new EpisodePack(
          "BEAR_2022",
          "Marché baissier et resserrement 2022",
          "Inflation + hausses de taux : S&P ≈ −25 % (janv. → oct.). Actions et obligations baissent ensemble.",
          "2022-01-01",
          "2022-12-31",
          List.of(
              new Phase("inflation", "Choc d'inflation", "2022-01-01", "2022-06-30", "Quand les taux montent, la duration fait mal."),
              new Phase("deep", "Creux d'octobre", "2022-07-01", "2022-10-12", "Diversification 60/40 souffre si bonds et equities chutent."),
              new Phase("hope", "Stabilisation", "2022-10-13", "2022-12-31", "Un bear de taux n'est pas un crash sanitaire.")),
          List.of(
              new Brief("2022-01-03", "inflation", "Pic de début d'année",
                  "Le S&P clôture près de ses records avant la séquence de hausses Fed.",
                  "Le régime monétaire change le prix de tous les actifs risqués.", "LOW"),
              new Brief("2022-10-12", "deep", "Creux approximatif 2022",
                  "Environ −25 % depuis janvier. Les obligations n'ont pas joué leur rôle de coussin.",
                  "Tester des portefeuilles sous choc de taux, pas seulement sous choc actions.", "HIGH")),
          List.of(
              Map.of("label", "FOMC calendars",
                  "url", "https://www.federalreserve.gov/monetarypolicy/fomccalendars.htm"))),
      new EpisodePack(
          "BANK_2023",
          "Turbulences bancaires 2023",
          "SVB et banques régionales US : stress de liquidité / duration, contagion limitée mais brutale sur le secteur.",
          "2023-03-01",
          "2023-05-31",
          List.of(
              new Phase("svb", "Choc SVB", "2023-03-01", "2023-03-15", "Duration + dépôts non assurés = run possible."),
              new Phase("contagion", "Contagion sectorielle", "2023-03-16", "2023-04-15", "Le risque idiosyncratique peut devenir systémique perçu."),
              new Phase("calm", "Retour relatif au calme", "2023-04-16", "2023-05-31", "Intervention publique change la queue de distribution.")),
          List.of(
              new Brief("2023-03-10", "svb", "Faillite de Silicon Valley Bank",
                  "Pertes sur portefeuille obligataire + fuite des dépôts. Choc sectoriel immédiat.",
                  "Lire le bilan (duration, concentration des dépôts) avant le récit médiatique.", "CRITICAL"),
              new Brief("2023-03-12", "contagion", "Mesures d'urgence",
                  "Garanties et facilités pour freiner la contagion. Les actions bancaires restent volatiles.",
                  "Distinguer solvabilité, liquidité et panique de marché.", "HIGH")),
          List.of()));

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
    String raw = id.trim().replace('-', '_').toUpperCase(Locale.ROOT);
    if (BY_ID.containsKey(raw)) return raw;
    // tolerate covid-2020 / Covid_2020
    if (raw.contains("COVID")) return "COVID_2020";
    return raw;
  }

  public static String randomEpisodeId(String excludeId) {
    List<String> ids = new ArrayList<>(BY_ID.keySet());
    if (excludeId != null) ids.remove(excludeId);
    if (ids.isEmpty()) return "COVID_2020";
    return ids.get(ThreadLocalRandom.current().nextInt(ids.size()));
  }

  public static List<Brief> briefsOnOrBefore(String episodeId, String isoDate) {
    EpisodePack pack = get(normalizeId(episodeId));
    if (pack == null || isoDate == null) return List.of();
    List<Brief> out = new ArrayList<>();
    for (Brief b : pack.briefs()) {
      if (b.date().compareTo(isoDate) <= 0) out.add(b);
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

  public static Phase phaseForDate(String episodeId, String isoDate) {
    EpisodePack pack = get(normalizeId(episodeId));
    if (pack == null || isoDate == null) return null;
    for (Phase p : pack.phases()) {
      if (isoDate.compareTo(p.from()) >= 0 && isoDate.compareTo(p.to()) <= 0) return p;
    }
    return pack.phases().isEmpty() ? null : pack.phases().get(pack.phases().size() - 1);
  }

  public static List<Map<String, Object>> catalogJson() {
    return PACKS.stream().map(EpisodePack::toJson).toList();
  }
}
