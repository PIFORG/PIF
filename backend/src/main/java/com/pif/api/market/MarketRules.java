package com.pif.api.market;

import com.pif.api.rooms.CircuitBreaker;
import com.pif.api.trading.Accounts;
import com.pif.api.trading.TradingRules;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The rules of the three markets side by side, each with its source and what the game does with it. The Tunisian and
 * French figures are read from the code that applies them (market profiles, circuit breaker, accounts, broker terms),
 * so the panel cannot drift from the simulator. The American market is not simulated yet (checklist, section 5): its
 * rules are given as the texts state them, read on the regulators' own sites on 23/12/2026, and shown as planned.
 */
public final class MarketRules {

  private MarketRules() {}

  /** How the game uses a rule: applied, applied in the rooms only, stated but not applied, or planned. */
  public enum Status { APPLIED, ROOMS, NOT_APPLIED, PLANNED }

  /** One market's rule: what the text says, what the game does, its status and its source. */
  public record Cell(String rule, String game, Status status, String source) {}

  public record Row(String id, String topic, Cell tn, Cell fr, Cell us) {}

  public record Market(String id, String name, String currency, String data) {}

  public record Panel(List<Market> markets, List<Row> rows) {}

  /** LULD Plan, Tier 1 (S&P 500, Russell 1000) above 3 $: the band the replay applies. */
  static final double US_LULD_TIER1 = UsReplay.LULD;
  /** LULD Plan, Tier 2 above 3 $: no replayed share is in it. */
  static final double US_LULD_TIER2 = 0.10;
  /** Market-wide circuit breaker levels on the S&P 500 (investor.gov, « Stock Market Circuit Breakers »). */
  static final double[] US_MWCB = UsReplay.MWCB;
  /** Half-penny tick of the 2024 Rule 612 amendment: compliance deferred to the first business day of Nov. 2027. */
  static final String US_HALF_PENNY_DEFERRED_TO = "novembre 2027";

  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  /** {@code 0.045} → « 4,5 % », {@code 0.0025} → « 0,25 % ». */
  static String pct(double fraction) {
    java.math.BigDecimal v = java.math.BigDecimal.valueOf(Math.round(fraction * 10_000), 2).stripTrailingZeros();
    return v.toPlainString().replace('.', ',') + " %";
  }

  private static String minutes(long ms) {
    return (ms / 60_000) + " min";
  }

  private static String sessions(List<LocalDate> calendar) {
    if (calendar.isEmpty()) return "aucune séance chargée";
    return String.format(Locale.FRANCE, "%d séances, du %s au %s", calendar.size(),
        calendar.get(0).format(DATE), calendar.get(calendar.size() - 1).format(DATE));
  }

  /** The panel, with the replayed calendars of Tunis, Paris and New York. */
  public static Panel panel(List<LocalDate> tunis, List<LocalDate> paris, List<LocalDate> newYork) {
    var secFee = Accounts.SEC_FEE_PER_MILLION.lastEntry();
    MarketProfile tn = MarketProfile.TUNISIA;
    MarketProfile fr = MarketProfile.FRANCE_CAC40;
    MarketProfile frOther = MarketProfile.FRANCE;
    MarketProfile.Timetable t = fr.timetable();
    var fee = TradingRules.FEE_SCHEDULES.get("EQUITY");
    String brokerage = String.format(Locale.FRANCE, "%s du montant, au moins %s de la devise",
        pct(fee.feeBps() / 10_000), "0,5");
    String tnRulebook = "Règlement de parquet de la BVMT, applicable au 02/10/2023";
    String euronext = "Euronext, Trading Manual, appendix 4-01 ; Trading safeguards";
    String luld = "Plan LULD (luldplan.com), approuvé à titre permanent par la SEC le 11/04/2019";

    List<Market> markets = List.of(
        new Market("TN", tn.name(), tn.currency(), "Séances tunisiennes rejouées : " + sessions(tunis)),
        new Market("FR", "France", fr.currency(), "Séances françaises rejouées : " + sessions(paris)),
        new Market("US", MarketProfile.UNITED_STATES.name(), "USD",
            "Séances américaines rejouées (30 grandes valeurs, SPY et six fonds de matières premières) : " + sessions(newYork)));

    List<Row> rows = List.of(
        new Row("session", "Déroulé de la séance",
            new Cell("Fixing d'ouverture, cotation en continu, fixing de clôture ; les titres peu échangés cotent par "
                + "un ou deux fixings.",
                "Une séance réelle par jour de jeu, 288 périodes de 5 minutes ; mode de cotation de chaque titre lu "
                    + "dans ses cours, année par année.", Status.APPLIED, tnRulebook),
            new Cell("Pré-ouverture " + t.preOpening() + ", fixing d'ouverture " + t.openingAuction() + ", continu "
                + "jusqu'à " + t.continuousEnd() + ", fixing de clôture " + t.closingAuction() + ", cours de clôture "
                + "jusqu'à " + t.tradingAtLastEnd() + " (heure de Paris).",
                "Fixings au vrai cours d'ouverture et de clôture, continu entre les deux.", Status.APPLIED, euronext),
            new Cell("Séance régulière de 9 h 30 à 16 h (heure de New York), fixings d'ouverture et de clôture du "
                + "marché de cotation.", "Fixings au vrai cours d'ouverture et de clôture, continu entre les deux.",
                Status.APPLIED, "NYSE, Nasdaq")),
        new Row("tick", "Pas de cotation",
            new Cell(String.format(Locale.FRANCE, "%,.3f DT à tout prix.", tn.tick() / (double) tn.priceScale()),
                "À chaque ordre.", Status.APPLIED, tnRulebook),
            new Cell("Grille MiFID II : le pas dépend du prix et de la bande de liquidité du titre (de 0,001 € à "
                + "plusieurs euros).", "Au prix de chaque ordre.", Status.APPLIED,
                "Règlement délégué (UE) 2017/588"),
            new Cell("0,01 $ à partir de 1 $, 0,0001 $ en dessous. Le demi-centime voté en 2024 est reporté à "
                + US_HALF_PENNY_DEFERRED_TO + ".", "0,01 $ : aucune valeur rejouée n'a coté sous 3 $.", Status.APPLIED,
                "SEC, Regulation NMS, Rule 612 ; ordonnance SEC du 11/06/2026 (Federal Register 2026-11997)")),
        new Row("static", "Seuil statique (autour du cours de référence)",
            new Cell("±" + pct(tn.staticContinuous()) + " en continu, ±" + pct(tn.staticFixing()) + " au fixing, ±"
                + pct(tn.staticOffList()) + " hors cote.", "Vérifié au millime sur nos séances.",
                Status.APPLIED, tnRulebook),
            new Cell("±" + pct(fr.staticContinuous()) + " pour le CAC 40, ±" + pct(frOther.staticContinuous())
                + " pour les autres actions.", "Un franchissement réserve le titre, puis un fixing le "
                    + "rouvre avec un nouveau seuil.", Status.APPLIED, euronext),
            new Cell("Bandes LULD autour du prix moyen des 5 dernières minutes : ±" + pct(US_LULD_TIER1)
                + " (S&P 500 et Russell 1000 au-dessus de 3 $), ±" + pct(US_LULD_TIER2) + " pour les autres ; "
                + "doublées pendant les 25 dernières minutes pour les premières.",
                "±" + pct(US_LULD_TIER1) + " autour du cours de la période précédente (5 minutes de jeu), ±"
                    + pct(2 * US_LULD_TIER1) + " pendant les " + UsReplay.LULD_DOUBLED_PERIODS
                    + " dernières périodes.", Status.APPLIED, luld)),
        new Row("dynamic", "Seuil dynamique (autour du dernier cours)",
            new Cell("±" + pct(tn.dynamicContinuous()) + " en continu, ±" + pct(tn.dynamicAuction()) + " au fixing.",
                "", Status.APPLIED, tnRulebook),
            new Cell("±" + pct(fr.dynamicContinuous()) + " pour le CAC 40 (±" + pct(frOther.dynamicContinuous())
                + " pour les autres), ±" + pct(fr.dynamicAuction()) + " aux fixings.", "", Status.APPLIED,
                euronext),
            new Cell("Pas de seuil distinct : la bande LULD suit déjà le prix moyen glissant.", "Rien à appliquer.",
                Status.APPLIED, luld)),
        new Row("breach", "Quand un seuil est franchi",
            new Cell("Réservation de " + minutes(tn.reservationMs()) + ", puis fixing de réouverture.", "",
                Status.APPLIED, tnRulebook),
            new Cell("Réservation de " + minutes(fr.reservationMs()) + " au moins, puis fixing de réouverture.",
                "", Status.APPLIED, euronext),
            new Cell("État limite de 15 secondes, puis pause de 5 minutes et fixing de réouverture.",
                "La période qui franchit la bande devient la pause (une période de 5 minutes), close par le fixing "
                    + "de réouverture. Les 15 secondes sont plus courtes qu'une période de jeu.", Status.APPLIED,
                luld)),
        new Row("halt", "Coupe-circuit de tout le marché",
            new Cell("Indice −" + pct(CircuitBreaker.LEVEL_1) + " : cotation suspendue 1 h ; −"
                + pct(CircuitBreaker.LEVEL_2) + " : fin de séance. En vigueur depuis le "
                + CircuitBreaker.IN_FORCE_FROM.format(DATE) + ".",
                "Dans les salles (crash, chocs, épisodes rejoués). Les séances réelles rejouées en tiennent déjà "
                    + "compte.", Status.ROOMS, "Règlement de parquet, art. 3.7 ; communiqué du CMF du 25/03/2021"),
            new Cell("Aucun : la Bourse protège chaque valeur par ses seuils.", "Rien à appliquer.", Status.APPLIED,
                euronext),
            new Cell("S&P 500 −" + pct(US_MWCB[0]) + " ou −" + pct(US_MWCB[1]) + " : arrêt de 15 minutes (avant "
                + "15 h 25) ; −" + pct(US_MWCB[2]) + " : fin de séance.",
                "Mesuré sur SPY rejoué contre la clôture de la veille : arrêt de toutes les valeurs pendant "
                    + UsReplay.MWCB_HALT_PERIODS + " périodes puis fixing, ou jusqu'à la clôture. Une fois par "
                    + "niveau et par séance, et seulement si la vraie séance a atteint ce niveau : les 9, 12, 16 et "
                    + "18 mars 2020.", Status.APPLIED,
                "investor.gov, « Stock Market Circuit Breakers » ; NYSE, MWCB FAQ")),
        new Row("settlement", "Règlement-livraison",
            new Cell("J+2 depuis le 02/10/2023 (J+3 avant).",
                "Non simulé : le jeu règle chaque exécution aussitôt.", Status.NOT_APPLIED,
                "BVMT et Tunisie Clearing, communiqué du 27/06/2023"),
            new Cell("J+2.", "Non simulé : le jeu règle chaque exécution aussitôt.", Status.NOT_APPLIED,
                "Règlement (UE) n° 909/2014 (CSDR), art. 5"),
            new Cell("J+1 depuis le 28/05/2024.", "Non simulé : le jeu règle chaque exécution aussitôt.",
                Status.NOT_APPLIED, "SEC, Rule 15c6-1")),
        new Row("tax", "Taxe ou frais réglementaires sur les échanges",
            new Cell("Pas encore étudiée pour la Tunisie.", "Le jeu ne prélève que le courtage.",
                Status.NOT_APPLIED, "À rechercher (CMF, BVMT)"),
            new Cell("Taxe sur les transactions financières de " + pct(Accounts.TTF_BPS / 10_000) + " ("
                + pct(Accounts.TTF_BPS_BEFORE / 10_000) + " avant le " + Accounts.TTF_RATE_CHANGE.format(DATE)
                + ") sur la position nette acheteuse du jour, pour les sociétés françaises de plus d'un milliard "
                + "d'euros.", "34 des 40 valeurs du CAC 40 ; un achat revendu dans la séance est "
                    + "remboursé.", Status.APPLIED, "CGI art. 235 ter ZD ; BOI-TCA-FIN-10-30 ; BOI-ANNX-000467"),
            new Cell(String.format(Locale.FRANCE, "Pas de taxe sur les achats. Frais de la SEC sur les ventes : "
                + "%.2f $ par million de dollars depuis le %s.", secFee.getValue(), secFee.getKey().format(DATE)),
                "Au taux en vigueur à la date de la séance rejouée (" + Accounts.SEC_FEE_PER_MILLION.size()
                    + " taux depuis 2017, dont 0 $ du 14/05/2025 au 03/04/2026).", Status.APPLIED,
                "SEC, Section 31, avis annuels sur le taux (sec.gov)")),
        new Row("brokerage", "Courtage",
            new Cell(brokerage + ".", "Même courtier simulé sur toutes les places.", Status.APPLIED,
                "Conception : courtier simulé, pas un tarif réel"),
            new Cell(brokerage + ", sous le plafond de 0,5 % du PEA en ligne.", "", Status.APPLIED,
                "Conception ; CMF art. D221-111-1 pour le plafond"),
            new Cell(brokerage + ".", "Même courtier simulé.", Status.APPLIED,
                "Conception : courtier simulé, pas un tarif réel")),
        new Row("dividends", "Dividendes d'un particulier résident",
            new Cell("Retenue de " + pct(tn.dividendWithholding()) + ", libératoire.",
                "Dividendes réels versés, nets de la retenue.", Status.APPLIED,
                "Loi de finances 2018, art. 46"),
            new Cell("Prélèvement de " + pct(fr.dividendWithholding()) + " (12,8 % + 18,6 %).",
                "Non appliqué : les dividendes français ne sont pas encore importés.", Status.NOT_APPLIED,
                "CGI art. 117 quater ; LFSS 2026, art. 12"),
            new Cell("Non-résident : retenue de " + pct(MarketProfile.UNITED_STATES.dividendWithholding())
                + " à la source, moins si une convention fiscale le prévoit.",
                "Non appliqué : les dividendes américains ne sont pas encore importés.", Status.NOT_APPLIED,
                "Internal Revenue Code, § 1441")),
        new Row("account", "Compte et imposition des plus-values",
            new Cell("Compte en dinars ; seules les actions tunisiennes.",
                "La devise du compte fixe la place.", Status.APPLIED,
                "Réglementation des changes tunisienne"),
            new Cell("Compte-titres : " + pct(Accounts.INCOME_TAX + Accounts.SOCIAL_CONTRIBUTIONS)
                + " sur les plus-values réalisées. PEA : 150 000 € de versements au plus, retrait avant "
                + Accounts.PEA_YEARS + " ans refusé, " + pct(Accounts.SOCIAL_CONTRIBUTIONS) + " après.",
                "Impôt affiché comme si le compte était clos aujourd'hui.", Status.APPLIED,
                "CGI art. 200 A ; CMF art. L221-30 et L221-32"),
            new Cell("Compte en dollars chez un courtier américain ; un non-résident ne paie pas d'impôt américain "
                + "sur ses plus-values.", "La devise du compte fixe la place. L'impôt du pays de résidence n'est "
                    + "pas simulé.", Status.APPLIED, "Internal Revenue Code, § 871(a)(2)")));
    return new Panel(markets, rows);
  }
}
