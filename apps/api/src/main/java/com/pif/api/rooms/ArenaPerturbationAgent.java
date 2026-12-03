package com.pif.api.rooms;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Fiction pedagogical agent for Arena rooms — injects fake news, rumors, shocks.
 * Never claim historical truth; UI must label content as simulation.
 */
public final class ArenaPerturbationAgent {

  private ArenaPerturbationAgent() {}

  public record Template(
      String id,
      String type,
      String headlineFr,
      String bodyFr,
      String verification,
      double weight,
      Double shockPct,
      List<String> symbols) {}

  private static final List<String> RISK = List.of("CTB", "TEK", "SFX", "MDX");
  private static final List<String> DEFENSIVE = List.of("OLV", "ATL", "GOV");

  private static final List<Template> TEMPLATES = List.of(
      new Template("fn-merger", "FAKE_NEWS", "Rumeur de fusion hostile sur CTB",
          "Un compte anonyme affirme qu'une OPA arrive « dans les 48 h ». Aucune confirmation officielle.",
          "UNVERIFIED", 1.2, 1.4, List.of("CTB")),
      new Template("fn-oil", "FAKE_NEWS", "Fausse alerte sur un choc pétrolier",
          "Chaîne Telegram : « oléoduc majeur coupé ». Agences de presse silencieuses.",
          "UNVERIFIED", 1.0, -1.6, List.of("OILX", "SFX")),
      new Template("fn-ceo", "FAKE_NEWS", "Démission inventée d'un CEO tech",
          "Capture d'écran circulant sans source primaire. Le titre TEK réagit avant vérification.",
          "UNVERIFIED", 1.1, -1.8, List.of("TEK")),
      new Template("fn-rate", "FAKE_NEWS", "« La banque centrale coupe de 100 pb ce soir »",
          "Leak fake daté d'un compte parodique. Les traders impulsifs se précipitent.",
          "FALSE", 1.0, 0.8, List.of("CTB", "GOV", "ATL")),
      new Template("fn-dividend", "FAKE_NEWS", "Dividende exceptionnel inventé sur OLV",
          "Un visuel « +12 % de coupon » circule. Le communiqué officiel n'existe pas.",
          "FALSE", 0.8, 1.1, List.of("OLV")),
      new Template("fn-hack", "FAKE_NEWS", "Cyberattaque inventée chez MDX",
          "Un fil affirme que le réseau clients est tombé. Aucun régulateur ne le confirme.",
          "UNVERIFIED", 0.9, -2.1, List.of("MDX")),
      new Template("fn-license", "FAKE_NEWS", "Licence perdue, selon un blog",
          "Une licence d'exploitation « retirée ». La source est un blog anonyme.",
          "FALSE", 0.7, -1.5, List.of("ATL")),
      new Template("fn-fx", "FAKE_NEWS", "Dévaluation surprise du dinar fictif",
          "Un montage annonce −5 % sur EURT avant l'ouverture. C'est un faux.",
          "FALSE", 0.8, -1.2, List.of("EURT", "CTB")),
      new Template("rumor-liquidity", "RUMOR", "Bruit de stress de liquidité sur un fonds",
          "On murmure qu'un fonds réduit des lignes. Peut être vrai, exagéré, ou planté.",
          "UNVERIFIED", 1.3, -0.9, List.of("CTB", "TEK", "MDX")),
      new Template("rumor-insider", "RUMOR", "« Gros ticket vendeur avant l'open »",
          "Aucun carnet public ne le confirme. Piège classique de biais de confirmation.",
          "UNVERIFIED", 1.0, -0.7, List.of("TEK", "SFX")),
      new Template("rumor-audit", "RUMOR", "Audit comptable « raté » sur MDX",
          "Source unique, non nommée. Beaucoup de ces rumeurs meurent en une séance.",
          "UNVERIFIED", 0.9, -1.3, List.of("MDX")),
      new Template("rumor-bid", "RUMOR", "Intérêt d'achat étranger sur SFX",
          "Un desk aurait reçu un ordre large. Personne ne signe le bruit.",
          "UNVERIFIED", 0.8, 1.0, List.of("SFX")),
      new Template("rumor-strike", "RUMOR", "Grève annoncée sur un site OLV",
          "Un message interne circule. La direction n'a rien publié.",
          "UNVERIFIED", 0.7, -0.8, List.of("OLV")),
      new Template("ambig-data", "RUMOR", "Chiffre macro « en avance » non officiel",
          "Un chiffre d'emploi circule avant l'heure. Fuite, ou piège.",
          "UNVERIFIED", 1.0, -0.6, List.of("CTB", "GOV")),
      new Template("ambig-rating", "FAKE_NEWS", "Downgrade sectoriel inventé",
          "Une « note » sans signature d'agence. Vérifiez toujours l'émetteur.",
          "FALSE", 0.9, -1.4, List.of("CTB", "MDX")),
      new Template("ambig-guidance", "RUMOR", "Guidance TEK « relevée » par un inconnu",
          "Le chiffre est trop rond pour être un vrai communiqué.",
          "UNVERIFIED", 0.8, 1.2, List.of("TEK")),
      new Template("shock-gap", "SHOCK", "Gap baissier simulé −4 % panier risqué",
          "Le simulateur de la salle décote les lignes cycliques. Ce n'est pas un tick réel.",
          "SIMULATED", 0.8, -4.0, RISK),
      new Template("shock-rally", "SHOCK", "Squeeze haussier +3 % short covering",
          "Couverture forcée simulée. Utile pour tester la discipline, pas pour courir la news.",
          "SIMULATED", 0.7, 3.0, List.of("TEK", "CTB", "MDX")),
      new Template("shock-vol", "SHOCK", "Pic de volatilité simulé",
          "Le panier risqué lâche 2,5 %. Exercice de taille de position sous stress.",
          "SIMULATED", 0.9, -2.5, RISK),
      new Template("shock-rates", "SHOCK", "Stress de taux simulé",
          "Les duration-sensibles baissent. Le cash fictif GOV résiste mieux.",
          "SIMULATED", 0.7, -1.8, List.of("GOV", "CTB", "ATL")),
      new Template("shock-oil", "SHOCK", "Spike pétrole fictif +6 %",
          "OILX et SFX s'écartent. Les défensives ne suivent pas.",
          "SIMULATED", 0.6, 6.0, List.of("OILX", "SFX")),
      new Template("shock-fx", "SHOCK", "Gap de change EURT",
          "Le cross synthétique saute. Les banques fictives suivent à moitié.",
          "SIMULATED", 0.6, -2.2, List.of("EURT", "CTB")),
      new Template("shock-defense", "SHOCK", "Fuite vers la qualité simulée",
          "Le risqué baisse, OLV et ATL prennent le flux.",
          "SIMULATED", 0.5, 1.5, DEFENSIVE),
      new Template("circuit", "CIRCUIT_HINT", "Alerte coupe-circuit pédagogique",
          "Le panier fictif décroche encore un cran. Les achats impulsifs se paient.",
          "SIMULATED", 0.6, -3.2, RISK),
      new Template("circuit-soft", "CIRCUIT_HINT", "Seuil de stress approché",
          "Pas de suspension, mais le carnet s'écarte. Réduisez avant le prochain choc.",
          "SIMULATED", 0.5, -1.1, List.of("TEK", "SFX")),
      new Template("quiet-1", "QUIET", "Fil calme — aucune alerte crédible",
          "Le marché est bruyant parce que vous lisez trop. Aucun choc de prix.",
          "NONE", 1.5, null, List.of()),
      new Template("quiet-2", "QUIET", "Session ordinaire",
          "Pas de scoop. Observez vos règles de risque plutôt que le flux.",
          "NONE", 1.4, null, List.of()),
      new Template("quiet-3", "QUIET", "Carnet stable",
          "Les cotations fictives ne reçoivent pas de choc cette fois.",
          "NONE", 1.2, null, List.of()),
      new Template("fn-buyback", "FAKE_NEWS", "Rachat d'actions « confirmé » sur ATL",
          "Un slide sans en-tête. Le titre bouge avant que quelqu'un ne vérifie.",
          "FALSE", 0.7, 0.9, List.of("ATL")),
      new Template("rumor-index", "RUMOR", "Rééquilibrage d'indice ce soir",
          "Des noms sortiraient du panier. La liste n'est pas publiée.",
          "UNVERIFIED", 0.6, -0.5, List.of("MDX", "OLV", "TEK")));

  public static List<Map<String, Object>> templateCatalog() {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Template t : TEMPLATES) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", t.id());
      m.put("type", t.type());
      m.put("verification", t.verification());
      m.put("fiction", true);
      out.add(m);
    }
    return out;
  }

  /** Deterministic pick from session salt + tick index. */
  public static Map<String, Object> pick(String sessionSalt, int tickIndex) {
    long seed = (sessionSalt == null ? "arena" : sessionSalt).hashCode() * 31L + tickIndex * 9973L;
    Random rng = new Random(seed);
    double total = 0;
    for (Template t : TEMPLATES) total += t.weight();
    double r = rng.nextDouble() * total;
    Template chosen = TEMPLATES.get(0);
    for (Template t : TEMPLATES) {
      r -= t.weight();
      if (r <= 0) {
        chosen = t;
        break;
      }
    }
    return toEvent(chosen, tickIndex, sessionSalt);
  }

  /** Gap until the next auto shock, in seconds. Varies with the session so the rhythm is not memorisable. */
  public static int nextDelaySeconds(String sessionSalt, int tickIndex) {
    long seed = (sessionSalt == null ? "arena" : sessionSalt).hashCode() * 17L + tickIndex * 7919L;
    Random rng = new Random(seed);
    return 12 + rng.nextInt(29);
  }

  /** On member join — slight bias away from QUIET so newcomers feel the agent. */
  public static Map<String, Object> onJoin(String sessionSalt, String displayName) {
    Map<String, Object> ev = pick(sessionSalt + ":join:" + displayName, displayName == null ? 1 : displayName.hashCode());
    ev.put("trigger", "MEMBER_JOIN");
    return ev;
  }

  private static Map<String, Object> toEvent(Template t, int tickIndex, String salt) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("perturbationId", t.id() + "#" + tickIndex);
    m.put("templateId", t.id());
    m.put("type", t.type());
    m.put("headline", t.headlineFr());
    m.put("body", t.bodyFr());
    m.put("verification", t.verification());
    m.put("fiction", true);
    m.put("disclaimer",
        "Fiction pédagogique Arena — ce n'est pas une information de marché réelle ni un conseil.");
    m.put("tickIndex", tickIndex);
    m.put("sessionSalt", salt);
    if (t.shockPct() != null && t.symbols() != null && !t.symbols().isEmpty()) {
      m.put("shockPct", t.shockPct());
      List<Map<String, Object>> moves = new ArrayList<>();
      for (String symbol : t.symbols()) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("symbol", symbol);
        row.put("shockPct", t.shockPct());
        moves.add(row);
      }
      m.put("moves", moves);
      m.put("symbols", t.symbols());
    }
    return m;
  }
}
