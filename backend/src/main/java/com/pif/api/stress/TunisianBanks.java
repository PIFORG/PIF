package com.pif.api.stress;

import com.pif.api.stress.BankProfile.CreditSegment;
import com.pif.api.stress.BankProfile.Income;
import com.pif.api.stress.BankProfile.Liability;
import com.pif.api.stress.BankProfile.Participative;
import com.pif.api.stress.BankProfile.Provenance;
import com.pif.api.stress.BankProfile.Published;
import com.pif.api.stress.BankProfile.Status;
import com.pif.api.stress.BankProfile.Treasury;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Three banks listed on the Bourse de Tunis, built from their audited financial statements at 31 December 2025
 * (CMF, « États financiers des sociétés faisant appel public à l'épargne », published in March-April 2026).
 * Amounts are read in thousands of dinars in the statements and stored here in millions (M DT).
 *
 * <p>How each parameter is obtained:
 * <ul>
 *   <li>Balance sheet, income statement, classified loans and their coverage: measured in the accounts.</li>
 *   <li>Loss given default = provisions and reserved interest on classified loans / classified loans (the bank's own
 *   loss estimate under BCT circular 91-24). Default rate PD = 2025 cost of risk / (LGD × loans), so that the
 *   neutral scenario reproduces the published cost of risk.</li>
 *   <li>Risk weights, operational-risk charge, Tier 1 floor and participative alpha: BCT circular 2018-06.
 *   Run-off rates and liquid assets: BCT circular 2014-14. Loans/deposits ceiling: BCT circular 2018-10.</li>
 *   <li>Sensitivity of defaults to the economy: Beck, Jakubik & Piloiu (2013), ECB Working Paper 1515, Table 3,
 *   column 3 (75-country panel including Tunisia, Arellano-Bond). The Tunisian sector series 2010-2025 shows no
 *   measurable response (forbearance circulars 2020-06/07/08, write-offs), see docs/STRESS_TEST.md.</li>
 *   <li>What no source gives (share of floating-rate loans, bond duration, repricing of cash and securities) is a
 *   stated design choice, listed with its reason.</li>
 * </ul>
 */
public final class TunisianBanks {

  private TunisianBanks() {}

  // ------------------------------------------------------------------ shared, imposed or measured outside the banks

  /** ECB WP 1515, Table 3 col. 3: Δlog NPL = −3.661 Δlog real GDP; per percentage point of GDP shortfall. */
  static final double GDP_BETA = 3.661 / 100;
  /** ECB WP 1515, Table 3 col. 3: share prices coefficient −0.267, per unit of log fall of share prices. */
  static final double EQUITY_BETA = 0.267;
  /** Not in the ECB model: unemployment acts through GDP (Okun's law); no separate measured effect. */
  static final double UNEMPLOYMENT_BETA = 0;
  /** The ECB model has the lending rate with a one-year lag: no effect within the one-year horizon. */
  static final double RATE_BETA = 0;

  /** Circular 2018-06, art. 10: housing loans to customers 50 %, other customer loans 100 %. */
  static final double HOUSING_WEIGHT = 0.5;
  static final double LOAN_WEIGHT = 1.0;

  /** Circular 2014-14, outflow weights over 30 days. */
  static final double RUNOFF_SIGHT_INDIVIDUALS = 0.05;
  static final double RUNOFF_SIGHT_COMPANIES = 0.15;
  static final double RUNOFF_SIGHT_INSTITUTIONAL = 0.30;
  static final double RUNOFF_SAVINGS = 0.01;
  static final double RUNOFF_OTHER_SUMS = 0.40;
  static final double RUNOFF_TERM_COMPANIES = 0.50;
  static final double RUNOFF_CD = 0.75;
  static final double RUNOFF_WHOLESALE = 1.0;

  /**
   * BCT, Rapport annuel sur la supervision bancaire 2025, ch. 5: deposits of resident banks by holder in 2025 —
   * individuals 47.5 %, private companies 35.0 %, public companies and administration 12.7 %, non-residents 4.8 %.
   */
  static final double SIGHT_RUNOFF = 0.475 * RUNOFF_SIGHT_INDIVIDUALS + 0.350 * RUNOFF_SIGHT_COMPANIES
      + 0.127 * RUNOFF_SIGHT_INSTITUTIONAL + 0.048 * RUNOFF_SIGHT_COMPANIES;

  /** Savings rate (TRE) set by the BCT one point below the policy rate at every decision observed 2022-2026. */
  static final double SAVINGS_RATE_BETA = 1.0;

  /** Design: share of customer loans repricing within the year (TMM-indexed loans dominate; not published). */
  static final double FLOATING_SHARE = 0.7;
  /** Design: share of cash at the central bank that earns the policy rate. */
  static final double CASH_REPRICING = 0.5;
  /** Design: modified duration of Treasury bonds held (maturities 2 to 15 years; not published per bank). */
  static final double BOND_DURATION = 4.5;
  /** Design: share of Treasury bonds maturing or repricing within the year. */
  static final double BOND_REPRICING = 0.2;
  /** NCT 25: the investment portfolio is held at cost, so a rate rise does not pass through capital. */
  static final double BOND_FAIR_VALUE_SHARE = 0;

  public static final String ECB_SOURCE = "Beck, Jakubik & Piloiu (2013), BCE, document de travail n° 1515, "
      + "tableau 3, colonne 3 (75 pays dont la Tunisie, Arellano-Bond)";
  static final String BCT_2018_06 = "Circulaire BCT n° 2018-06 du 5 juin 2018";
  static final String BCT_2014_14 = "Circulaire BCT n° 2014-14 (ratio de liquidité)";
  static final String BCT_2018_10 = "Circulaire BCT n° 2018-10 (ratio crédits/dépôts)";

  // ------------------------------------------------------------------ helpers

  /** PD reproducing the published cost of risk: cost = PD × LGD × net loans. */
  static double impliedPd(double costOfRisk, double lgd, double netLoans) {
    return costOfRisk / (lgd * netLoans);
  }

  /** Share of a 0-3 month bucket falling due within 30 days, under a uniform spread over the quarter. */
  static double withinThirtyDays(double upToThreeMonths, double total) {
    return upToThreeMonths / 3 / total;
  }

  static String pct(double v) {
    return String.format(Locale.FRANCE, "%.2f %%", 100 * v);
  }

  static String md(double v) {
    return String.format(Locale.FRANCE, "%,.1f M DT", v).replace('\u202f', ' ').replace('\u00a0', ' ');
  }

  private static CreditSegment loans(String key, String label, double ead, double pd, double lgd, double weight,
      double floating, double collateral) {
    return new CreditSegment(key, label, ead, pd, lgd, weight, floating, collateral, 0, UNEMPLOYMENT_BETA, GDP_BETA,
        RATE_BETA, EQUITY_BETA);
  }

  /** Provenance lines common to every bank. */
  private static void shared(List<Provenance> p, String accounts) {
    p.add(new Provenance("Bilan, compte de résultat, créances classées", "comptes au 31/12/2025", Status.MEASURED,
        accounts));
    p.add(new Provenance("Sensibilité des défauts au PIB", "+" + String.format(Locale.FRANCE, "%.4f", GDP_BETA)
        + " logit par point de PIB en moins", Status.PANEL, ECB_SOURCE));
    p.add(new Provenance("Sensibilité des défauts aux actions", "+" + String.format(Locale.FRANCE, "%.3f",
        EQUITY_BETA) + " logit par unité de baisse logarithmique", Status.PANEL, ECB_SOURCE));
    p.add(new Provenance("Sensibilité des défauts au chômage", "0 (effet porté par le PIB)", Status.PANEL,
        ECB_SOURCE + " : le chômage n'est pas une variable du modèle"));
    p.add(new Provenance("Sensibilité des défauts aux taux", "0 dans l'année", Status.PANEL,
        ECB_SOURCE + " : le taux débiteur agit avec un an de retard"));
    p.add(new Provenance("Pondérations des risques", "État et BCT 0 %, banques 20 %, habitat 50 %, autres crédits "
        + "et titres 100 %", Status.IMPOSED, BCT_2018_06 + ", art. 10"));
    p.add(new Provenance("Risque opérationnel", "15 % du PNB moyen", Status.IMPOSED, BCT_2018_06 + ", art. 17"));
    p.add(new Provenance("Seuil Tier 1", "7 %", Status.IMPOSED, BCT_2018_06 + ", art. 9"));
    p.add(new Provenance("Retraits des dépôts à vue (30 jours)", pct(SIGHT_RUNOFF), Status.MEASURED,
        BCT_2014_14 + " (particuliers 5 %, sociétés 15 %, institutionnels 30 %) pondéré par la structure des dépôts "
            + "2025 (BCT, rapport sur la supervision bancaire 2025)"));
    p.add(new Provenance("Retraits de l'épargne, autres sommes dues, certificats de dépôt", "1 %, 40 %, 75 % de la "
        + "part à moins de 30 jours", Status.IMPOSED, BCT_2014_14));
    p.add(new Provenance("Échéance à 30 jours des dépôts à terme", "un tiers de la tranche « jusqu'à 3 mois »",
        Status.DESIGN, "Échéancier publié par tranches ; répartition uniforme dans le trimestre"));
    p.add(new Provenance("Rémunération de l'épargne", "suit le taux directeur", Status.MEASURED,
        "TRE fixé par la BCT à 1 point sous le taux directeur à chaque décision 2022-2026"));
    p.add(new Provenance("Crédits à taux variable", pct(FLOATING_SHARE), Status.DESIGN,
        "Les crédits indexés sur le TMM dominent ; la part n'est pas publiée"));
    p.add(new Provenance("Titres d'investissement", "au coût, sans réévaluation des fonds propres",
        Status.IMPOSED, "Norme comptable tunisienne NCT 25 (portefeuille d'investissement)"));
    p.add(new Provenance("Duration des bons du Trésor", String.format(Locale.FRANCE, "%.1f ans", BOND_DURATION),
        Status.DESIGN, "Non publiée par banque ; sert à la valeur de marché des actifs liquides (circulaire 2014-14)"));
    p.add(new Provenance("Fonds propres de base", "capitaux propres moins immobilisations incorporelles",
        Status.DESIGN, "Approximation du Tier 1 de l'art. 3 de la circulaire 2018-06 (déductions de l'art. 7 non "
            + "publiées)"));
  }

  // ------------------------------------------------------------------ BIAT

  static final String BIAT_SOURCE = "BIAT, états financiers au 31/12/2025 (CMF, biat_efd311225.pdf)";

  static BankProfile biat() {
    // Assets (k DT / 1000). Customer loans, note III-3.
    double grossLoans = 14_380.757;
    double netLoans = 13_045.363;
    double housing = 3_633.360; // crédits immobiliers, acquéreurs
    double classified = 1_126.644;
    double coverageAmount = 690.055 + 235.486; // provisions and reserved interest on classified loans
    double lgd = coverageAmount / classified;
    double costOfRisk = 210.503;
    double pd = impliedPd(costOfRisk, lgd, netLoans);
    double housingNet = netLoans * housing / grossLoans;
    double intangibles = 103.046 - 91.510;

    Treasury t = new Treasury(386.038, CASH_REPRICING, 4_978.550, 5_683.506,
        "Bons du Trésor, emprunt national et obligations", BOND_DURATION, BOND_FAIR_VALUE_SHARE, BOND_REPRICING,
        547.623 + 848.127 + 4.304, 486.384 + 626.278 + 0.815 - intangibles);
    List<CreditSegment> credit = List.of(
        loans("housing", "Crédits à l'habitat (acquéreurs)", housingNet, pd, lgd, HOUSING_WEIGHT, FLOATING_SHARE,
            1 - lgd),
        loans("business", "Crédits aux entreprises et autres crédits", netLoans - housingNet, pd, lgd, LOAN_WEIGHT,
            FLOATING_SHARE, 0));

    // Deposits, note IV-3, with the maturity table.
    double term = 3_785.408 + 336.385;
    double termUpTo3m = 1_269.643 + 158.610;
    double termWithinYear = termUpTo3m + 1_290.934 + 151.253;
    List<Liability> liabilities = List.of(
        new Liability("sight", "Dépôts à vue", "DEPOSIT", 10_674.008, 0, SIGHT_RUNOFF),
        new Liability("savings", "Dépôts d'épargne", "DEPOSIT", 5_742.181, SAVINGS_RATE_BETA, RUNOFF_SAVINGS),
        new Liability("term", "Comptes et bons à échéance", "DEPOSIT", term, termWithinYear / term,
            withinThirtyDays(termUpTo3m, term) * RUNOFF_TERM_COMPANIES),
        new Liability("cd", "Certificats de dépôt", "DEPOSIT", 1_097.000, 1.0,
            withinThirtyDays(1_081.000, 1_097.000) * RUNOFF_CD),
        new Liability("otherSums", "Autres sommes dues et dettes rattachées", "DEPOSIT", 533.225 + 122.811, 0,
            RUNOFF_OTHER_SUMS),
        new Liability("interbank", "Banque centrale et dépôts des banques", "WHOLESALE", 0.550 + 269.137, 1.0,
            RUNOFF_WHOLESALE),
        new Liability("borrowings", "Emprunts et ressources spéciales", "WHOLESALE", 958.086, 0, 0),
        new Liability("other", "Autres passifs", "OTHER", 720.379, 0, 0));

    // Income statement 2025.
    double margin = 1_501.614 - 935.258 + 535.613;
    double fees = 289.970 - 2.972;
    double other = 205.832 + 12.540 - 25.421 - 1.332;
    double costs = 400.998 + 259.598 + 50.506;
    double preTax = 660.313 - 1.332;
    Income income = new Income(margin, fees, other, costs, 273.717 / preTax, (1_594.799 + 1_479.714) / 2);

    List<Provenance> p = new ArrayList<>();
    shared(p, BIAT_SOURCE);
    p.add(new Provenance("Perte en cas de défaut (LGD)", pct(lgd), Status.MEASURED,
        "(690,1 + 235,5) / 1 126,6 M DT : provisions et agios réservés sur créances classées, note III-3"));
    p.add(new Provenance("Probabilité de défaut (PD)", pct(pd), Status.MEASURED,
        "Coût du risque 2025 (210,5 M DT) / (LGD × créances nettes)"));
    p.add(new Provenance("Part de l'habitat", md(housingNet), Status.MEASURED,
        "Crédits immobiliers acquéreurs 3 633,4 M DT bruts, provisions réparties au prorata (Conception)"));
    p.add(new Provenance("Garanties immobilières", "LGD de l'habitat + (1 − LGD) × baisse des prix",
        Status.DESIGN, "Formule du modèle, fondée sur la circulaire BCT 91-24 (provision sur le risque net des "
            + "garanties) : la garantie perd la baisse des prix"));

    return new BankProfile("BIAT", "Banque Internationale Arabe de Tunisie", "BIAT", "CONVENTIONAL",
        "Première banque privée tunisienne par le total du bilan (26,6 milliards de dinars fin 2025). Banque "
            + "universelle financée surtout par des dépôts à vue.",
        List.of(
            "Dépôts à vue : 48 % des dépôts de la clientèle, non rémunérés, qui protègent la marge quand les taux "
                + "montent.",
            "Portefeuille d'investissement de 7,1 milliards de dinars, dont 5,7 en titres de l'État : un gros "
                + "réservoir d'actifs liquides.",
            "Créances classées : 7,8 % des crédits, couvertes à 82 % par les provisions et agios réservés.",
            "Coût du risque 2025 : 210,5 M DT, soit 1,5 % des crédits bruts."),
        t, credit, List.of(), liabilities, 2_367.818 - intangibles, income, null,
        new Published(385.264, grossLoans, classified, lgd, costOfRisk, null, null,
            grossLoans / (10_674.008 + 5_742.181 + term + 1_097.000 + 122.811)),
        BIAT_SOURCE, List.copyOf(p));
  }

  // ------------------------------------------------------------------ Attijari bank

  static final String ATTIJARI_SOURCE = "Attijari bank, états financiers au 31/12/2025 (CMF, "
      + "attijari_bank_efd311225.pdf)";

  static BankProfile attijari() {
    double netLoans = 7_136.251;
    double grossLoans = netLoans + 272.891 + 29.630 + 54.038;
    double classified = 493.895;
    double collective = 83.636 + 11.221;
    double coverageAmount = 272.891 - collective + 29.630 + 54.038;
    double lgd = coverageAmount / classified;
    double costOfRisk = 24.442;
    double pd = impliedPd(costOfRisk, lgd, netLoans);

    // Investment portfolio, note 1.5: Treasury bonds (BTA, BTC, national loan), managed funds, participations.
    double sovereign = 2_141.584 + 115.621 + 127.000 + 539.000 + 19.864 - 2.956;
    double corporateBonds = 6.000 + 0.342;
    double managedFunds = 312.574 + 4.246 - 2.989;
    double participations = 3_373.722 - sovereign - corporateBonds - managedFunds;
    Treasury t = new Treasury(1_921.877, CASH_REPRICING, 474.274, sovereign,
        "Bons du Trésor et emprunt national", BOND_DURATION, BOND_FAIR_VALUE_SHARE, BOND_REPRICING,
        managedFunds + participations + 25.630, 149.878 + 680.960 + corporateBonds);
    List<CreditSegment> credit = List.of(
        loans("loans", "Crédits à la clientèle", netLoans, pd, lgd, LOAN_WEIGHT, FLOATING_SHARE, 0));

    // Deposits, note 2.3, with the residual-maturity table.
    double term = 610.476 + 581.494 + 208.429 + 98.170;
    double termUpTo3m = 306.898 + 402.187 + 174.201 + 91.870;
    double termWithinYear = termUpTo3m + 255.828 + 157.173 + 30.618 + 6.300;
    List<Liability> liabilities = List.of(
        new Liability("sight", "Dépôts à vue", "DEPOSIT", 5_385.219, 0, SIGHT_RUNOFF),
        new Liability("savings", "Comptes d'épargne", "DEPOSIT", 3_903.475, SAVINGS_RATE_BETA, RUNOFF_SAVINGS),
        new Liability("term", "Bons de caisse, comptes et placements à terme", "DEPOSIT", term,
            termWithinYear / term, withinThirtyDays(termUpTo3m, term) * RUNOFF_TERM_COMPANIES),
        new Liability("cd", "Certificats de dépôt", "DEPOSIT", 171.500, 1.0,
            withinThirtyDays(171.000, 171.500) * RUNOFF_CD),
        new Liability("otherSums", "Autres sommes dues et dettes rattachées", "DEPOSIT", 422.070 + 54.184, 0,
            RUNOFF_OTHER_SUMS),
        new Liability("interbank", "Banque centrale et dépôts des banques", "WHOLESALE", 541.276 + 118.236, 1.0,
            RUNOFF_WHOLESALE),
        new Liability("borrowings", "Emprunts et ressources spéciales", "WHOLESALE", 141.315, 0, 0),
        new Liability("other", "Autres passifs", "OTHER", 396.745, 0, 0));

    double gains = 1_170.894 - 753.340 - 152.998 - 192.545;
    double margin = 753.340 - 441.618 + 192.545;
    double fees = 152.998 - 19.644;
    double other = gains + 15.080 + 6.555 + 0.024;
    double costs = 259.222 + 87.947 + 19.697;
    double preTax = 339.959 + 0.024;
    Income income = new Income(margin, fees, other, costs, 107.882 / preTax, (709.632 + 707.895) / 2);

    List<Provenance> p = new ArrayList<>();
    shared(p, ATTIJARI_SOURCE);
    p.add(new Provenance("Perte en cas de défaut (LGD)", pct(lgd), Status.MEASURED,
        "(272,9 − 94,9 de provisions collectives + 83,7 d'agios réservés) / 493,9 M DT de créances classées"));
    p.add(new Provenance("Probabilité de défaut (PD)", pct(pd), Status.MEASURED,
        "Coût du risque 2025 (24,4 M DT, après reprises sur cessions) / (LGD × créances nettes)"));
    p.add(new Provenance("Pondération des crédits", "100 %", Status.DESIGN,
        "La part de l'habitat n'est pas publiée : on applique la pondération la plus prudente"));
    p.add(new Provenance("Tier 1 publié", "11,26 %", Status.MEASURED, "Note sur les ratios prudentiels"));
    p.add(new Provenance("Ratio de liquidité publié", "468,94 %", Status.MEASURED,
        "Note sur le ratio de liquidité (" + BCT_2014_14 + ")"));

    return new BankProfile("ATTIJARI", "Attijari bank", "Attijari", "CONVENTIONAL",
        "Filiale tunisienne du groupe marocain Attijariwafa bank (13,8 milliards de dinars de bilan fin 2025). "
            + "Banque de détail très liquide.",
        List.of(
            "Liquidités et avoirs auprès de la BCT : 1,9 milliard de dinars, 14 % du bilan.",
            "Bons du Trésor portés de 0,7 à 2,1 milliards de dinars en 2025.",
            "Créances classées : 6,6 % des crédits ; une partie a été cédée en 2025, d'où un coût du risque bas "
                + "(0,3 % des crédits).",
            "Ratios publiés : Tier 1 11,26 % (minimum 7 %), solvabilité 13,79 % (minimum 10 %), liquidité 469 %."),
        t, credit, List.of(), liabilities, 1_130.003, income, null,
        new Published(232.101, grossLoans, classified, lgd, costOfRisk, 0.1126, 4.6894,
            grossLoans / (5_385.219 + 3_903.475 + term + 171.500 + 54.184)),
        ATTIJARI_SOURCE, List.copyOf(p));
  }

  // ------------------------------------------------------------------ Wifak International Bank

  static final String WIFAK_SOURCE = "Wifak International Bank, états financiers au 31/12/2025 (CMF, "
      + "wifak_bank_efd311225.pdf)";

  static BankProfile wifak() {
    // Financing, note on AC03 (DT / 1 000 000).
    double murabaha = 891.442300;
    double ijara = 540.897971;
    double otherFinancing = 63.734387 + 9.150341 + 38.778721; // wakala bil istithmar, kardh hassan, foreign currency
    double gross = murabaha + ijara + otherFinancing;
    double net = 1_449.344249;
    double classified = 138.513532;
    double lgd = 0.4592; // published coverage of classified assets by provisions and reserved profits
    double costOfRisk = 18.610447;
    double pd = impliedPd(costOfRisk, lgd, net);
    double k = net / gross;

    Treasury t = new Treasury(98.794879, CASH_REPRICING, 146.489330, 0, "Sukuk souverains", BOND_DURATION,
        BOND_FAIR_VALUE_SHARE, BOND_REPRICING, 54.205339 + 0.214303, 64.696453 + 231.832171);
    List<CreditSegment> credit = List.of(
        new CreditSegment("murabaha", "Mourabaha (vente à marge fixe)", murabaha * k, pd, lgd, LOAN_WEIGHT, 0, 0, 0,
            UNEMPLOYMENT_BETA, GDP_BETA, RATE_BETA, EQUITY_BETA),
        new CreditSegment("ijara", "Ijara (location avec option d'achat)", ijara * k, pd, lgd, LOAN_WEIGHT, 0,
            1 - lgd, 0, UNEMPLOYMENT_BETA, GDP_BETA, RATE_BETA, EQUITY_BETA),
        new CreditSegment("other", "Wakala bel istithmar, kardh hassan et financements en devises",
            otherFinancing * k, pd, lgd, LOAN_WEIGHT, 0, 0, 0, UNEMPLOYMENT_BETA, GDP_BETA, RATE_BETA, EQUITY_BETA));

    // Deposits, note PA03, with the residual-maturity table.
    double istithmar = 431.331611;
    double istithmarPrincipal = 419.671314;
    double istithmarWithinYear = 2.892808 + 234.616047;
    List<Liability> liabilities = List.of(
        new Liability("sight", "Dépôts à vue", "DEPOSIT", 466.784476, 0, SIGHT_RUNOFF),
        new Liability("tawfir", "Épargne Tawfir", "DEPOSIT", 457.636676, SAVINGS_RATE_BETA, RUNOFF_SAVINGS),
        new Liability("istithmar", "Comptes d'investissement Istithmar", "PSIA", istithmar, 0,
            withinThirtyDays(2.892808, istithmarPrincipal) * RUNOFF_TERM_COMPANIES),
        new Liability("otherSums", "Autres sommes dues à la clientèle", "DEPOSIT", 90.271043, 0, RUNOFF_OTHER_SUMS),
        new Liability("interbank", "Dépôts des banques", "WHOLESALE", 17.615241, 1.0, RUNOFF_WHOLESALE),
        new Liability("borrowings", "Dettes de financement et ressources spéciales", "WHOLESALE", 123.411806, 0, 0),
        new Liability("other", "Autres passifs", "OTHER", 287.860075, 0, 0));

    double margin = 149.379119 - 77.691299 + 0.784120;
    double fees = 33.984322 - 2.657639;
    double other = 2.317535 + 0.000220 + 1.063847 + 0.607606 - 0.890922;
    double costs = 51.113788 + 18.724333 + 5.674978;
    double preTax = 13.056679 + 0.607606 - 0.890922;
    Income income = new Income(margin, fees, other, costs, 4.454599 / preTax, (106.116158 + 93.282550) / 2);

    double alpha = 0.8;
    Participative participative = new Participative(alpha, istithmarWithinYear / istithmarPrincipal, 1 - alpha,
        0, 0);

    List<Provenance> p = new ArrayList<>();
    shared(p, WIFAK_SOURCE);
    p.add(new Provenance("Perte en cas de défaut (LGD)", pct(lgd), Status.MEASURED,
        "Ratio de couverture des actifs classés par les provisions et profits réservés, publié (45,92 %)"));
    p.add(new Provenance("Probabilité de défaut (PD)", pct(pd), Status.MEASURED,
        "Coût du risque 2025 (18,6 M DT) / (LGD × financements nets)"));
    p.add(new Provenance("Alpha des comptes d'investissement", "80 %", Status.IMPOSED, BCT_2018_06 + ", art. 49"));
    p.add(new Provenance("Pertes portées par les titulaires Istithmar", pct(1 - alpha), Status.DESIGN,
        "Choix du modèle : 1 − alpha, la part du risque que la BCT retire des actifs pondérés (art. 49) ; le "
            + "partage réel dépend de la politique de la banque, non publiée"));
    p.add(new Provenance("Risque commercial déplacé", pct(participative.dcrPassThrough()), Status.MEASURED,
        "Part des comptes Istithmar arrivant à échéance dans l'année (échéancier publié), reconduits au taux du "
            + "marché (Conception)"));
    p.add(new Provenance("Réserves PER et IRR", "0", Status.MEASURED, "Aucune réserve de ce type dans les comptes"));
    p.add(new Provenance("Mourabaha", "marge fixe : aucune part à taux variable", Status.IMPOSED,
        "Nature du contrat : marge fixée à la signature"));
    p.add(new Provenance("Moucharaka et moudaraba", "0", Status.MEASURED,
        "Aucun financement en partenariat dans les comptes 2025"));
    p.add(new Provenance("Titres de l'État", "0", Status.MEASURED,
        "Portefeuille d'investissement : participations et fonds gérés seulement"));

    return new BankProfile("WIFAK", "Wifak International Bank", "Wifak", "PARTICIPATIVE",
        "Banque participative cotée en Tunisie (2,0 milliards de dinars de bilan fin 2025). Elle finance "
            + "par mourabaha et ijara et collecte des comptes d'investissement Istithmar.",
        List.of(
            "Mourabaha : 891 M DT, vente avec une marge fixée au contrat ; la marge ne suit pas les taux.",
            "Ijara : 541 M DT ; la banque reste propriétaire du bien jusqu'à la levée de l'option.",
            "Comptes Istithmar : 431 M DT, rémunérés par les résultats ; la BCT retire 20 % du risque des actifs "
                + "qu'ils financent (alpha 80 %).",
            "Pas de bons du Trésor : ses actifs liquides se limitent aux avoirs en caisse et à la BCT.",
            "Créances classées : 6,6 % des engagements, couvertes à 45,9 %."),
        t, credit, List.of(), liabilities, 170.665796, income, participative,
        new Published(8.318764, gross, classified, lgd, costOfRisk, null, null,
            gross / (466.784476 + 457.636676 + istithmar)),
        WIFAK_SOURCE, List.copyOf(p));
  }

  public static final List<BankProfile> ALL = List.of(biat(), attijari(), wifak());
}
