package com.pif.api.stress;

import com.pif.api.admin.PlatformAdminStore;
import com.pif.api.stress.BankProfile.CreditSegment;
import com.pif.api.stress.BankProfile.Liability;
import com.pif.api.stress.BankProfile.PlsSegment;
import com.pif.api.stress.BankProfile.Treasury;
import com.pif.api.stress.StressEngine.Impact;
import com.pif.api.stress.StressEngine.Outcome;
import com.pif.api.stress.StressEngine.Ratios;
import com.pif.api.stress.ml.ScenarioDataset;
import com.pif.api.web.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToDoubleFunction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Bank stress-testing views. Every figure is computed by {@link StressEngine} on request; nothing is stored or
 * hard-coded. Amounts are in millions of dinars (M DT), ratios as fractions.
 */
@Service
public class StressService {

  private final StressModelService models;
  private final PlatformAdminStore platformFlags;

  @Autowired
  public StressService(StressModelService models,
      @Autowired(required = false) PlatformAdminStore platformFlags) {
    this.models = models;
    this.platformFlags = platformFlags;
  }

  /** Test constructor. */
  StressService(StressModelService models) {
    this(models, null);
  }

  static final double[] SENSITIVITY_INTENSITIES = {0, 0.25, 0.5, 0.75, 1, 1.25, 1.5, 1.75, 2};

  static final List<String> ASSUMPTIONS = List.of(
      "Trois banques cotées en Tunisie, BIAT, Attijari bank et Wifak International Bank, reconstituées "
          + "à partir de leurs états financiers audités au 31 décembre 2025 (CMF).",
      "Horizon d'un an, bilan statique : pas de croissance, pas de dividende, pas de réaction de la direction. Sans "
          + "choc, la projection reproduit le résultat net publié de 2025.",
      "Pertes de crédit = PD × LGD × encours. La LGD est la couverture des créances classées par les provisions et "
          + "agios réservés publiée par chaque banque ; la PD est telle que le scénario central redonne le coût du "
          + "risque publié de 2025.",
      "Sensibilité des défauts : étude de la BCE sur 75 pays dont la Tunisie (Beck, Jakubik et Piloiu, 2013). Un "
          + "point de PIB en moins accroît les défauts de 3,7 % environ, une baisse des cours boursiers les accroît "
          + "aussi ; le taux débiteur n'agit qu'avec un an de retard, hors horizon.",
      "Garanties immobilières : la provision porte sur le risque net des garanties (circulaire 91-24), donc une "
          + "baisse des prix immobiliers relève la LGD des crédits à l'habitat et de l'ijara.",
      "Titres d'investissement au coût (NCT 25) : une hausse des taux ne réduit pas les fonds propres, mais elle "
          + "réduit la valeur de marché des bons du Trésor comptés dans les actifs liquides.",
      "Marge : impasse de taux (actifs moins passifs révisés dans l'année × Δtaux). L'épargne suit le taux directeur "
          + "(TRE), les dépôts à vue ne sont pas rémunérés, les dépôts à terme sont révisés à leur échéance publiée.",
      "Actifs pondérés selon la circulaire BCT 2018-06 : État et BCT 0 %, banques 20 %, habitat 50 %, autres "
          + "crédits et titres 100 %, risque opérationnel 15 % du PNB moyen ; alpha de 80 % pour les comptes "
          + "d'investissement de la banque participative.",
      "Liquidité à 30 jours selon la circulaire BCT 2014-14 : actifs liquides (caisse, BCT, titres de l'État) sur "
          + "sorties nettes, entrées plafonnées à 75 % des sorties ; taux de retrait réglementaires.");

  static final List<String> LIMITATIONS = List.of(
      "Seuils de la BCT seulement : Tier 1 ≥ 7 % et liquidité ≥ 100 %. Le ratio de solvabilité (≥ 10 %) exige les "
          + "fonds propres complémentaires (Tier 2), que les états financiers ne détaillent pas : il n'est pas "
          + "calculé. La BCT n'impose ni coussin de conservation ni ratio de levier.",
      "Les fonds propres de base sont approchés par les capitaux propres moins les immobilisations incorporelles ; "
          + "les engagements hors bilan ne sont pas pondérés. Pour Attijari, seule banque qui publie son Tier 1, "
          + "l'écart entre le ratio calculé et le ratio publié est affiché.",
      "Sur 2010-2025, le taux de créances classées du secteur tunisien ne réagit pas au PIB (reports d'échéances "
          + "non comptés comme impayés en 2020, radiations) : la sensibilité vient d'un panel international, pas "
          + "de données tunisiennes.",
      "Quelques paramètres ne sont publiés par aucune source (part des crédits à taux variable, duration des bons "
          + "du Trésor) : ce sont des choix de conception, signalés comme tels dans la provenance de chaque banque.",
      "La décomposition de Shapley explique l'arithmétique de ce modèle déterministe ; elle ne constitue pas une "
          + "preuve causale. Les effets d'interaction sont répartis à parts égales entre les facteurs concernés.",
      "Le volet IA est un émulateur appris sur des scénarios synthétiques calculés par ce moteur : il en reproduit "
          + "les résultats sans rien apprendre de plus sur les banques. Le résultat du moteur reste la référence.",
      "Les exécutions ne sont pas enregistrées : un résultat se reproduit à l'identique à partir du scénario.");

  // ------------------------------------------------------------------ catalog

  public Map<String, Object> catalog() {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("modelVersion", StressEngine.MODEL_VERSION);
    out.put("horizon", "1 an");
    out.put("unit", "M DT");
    out.put("thresholds", thresholds());
    List<Object> factors = new ArrayList<>();
    for (StressFactors.Definition d : StressFactors.DEFINITIONS) {
      Map<String, Object> f = new LinkedHashMap<>();
      f.put("key", d.key());
      f.put("label", d.label());
      f.put("unit", d.unit());
      f.put("neutral", d.neutral());
      f.put("min", d.min());
      f.put("max", d.max());
      f.put("description", d.description());
      factors.add(f);
    }
    out.put("factors", factors);
    List<Object> presets = new ArrayList<>();
    for (StressFactors.Preset p : StressFactors.PRESETS) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("id", p.id());
      m.put("name", p.name());
      m.put("description", p.description());
      m.put("factors", p.factors().toJson());
      presets.add(m);
    }
    out.put("presets", presets);
    out.put("maxIntensity", StressDtos.MAX_INTENSITY);
    out.put("banks", BankProfile.ALL.stream().map(StressService::bankJson).toList());
    out.put("assumptions", ASSUMPTIONS);
    out.put("limitations", LIMITATIONS);
    return out;
  }

  static Map<String, Object> thresholds() {
    Map<String, Object> t = new LinkedHashMap<>();
    t.put("regulator", "Banque Centrale de Tunisie");
    t.put("cet1Minimum", StressEngine.TIER1_MINIMUM);
    t.put("cet1Source", TunisianBanks.BCT_2018_06 + ", art. 9");
    t.put("solvencyMinimum", StressEngine.SOLVENCY_MINIMUM);
    t.put("lcrMinimum", StressEngine.LCR_MINIMUM);
    t.put("lcrSource", TunisianBanks.BCT_2014_14);
    t.put("loanToDepositMaximum", StressEngine.LOAN_TO_DEPOSIT_MAXIMUM);
    t.put("loanToDepositSource", TunisianBanks.BCT_2018_10);
    return t;
  }

  static Map<String, Object> bankJson(BankProfile b) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", b.id());
    out.put("name", b.name());
    out.put("shortName", b.shortName());
    out.put("kind", b.kind());
    out.put("kindLabel", kindLabel(b));
    out.put("description", b.description());
    out.put("specificities", b.specificities());
    out.put("source", b.source());
    out.put("balanceSheet", balanceSheet(b));
    out.put("initial", ratiosJson(StressEngine.initial(b)));
    out.put("validation", validation(b));
    out.put("provenance", b.provenance().stream().map(StressService::provenanceJson).toList());
    if (b.participative() != null) {
      BankProfile.Participative p = b.participative();
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("alpha", p.alpha());
      m.put("dcrPassThrough", p.dcrPassThrough());
      m.put("lossAbsorption", p.lossAbsorption());
      m.put("profitEqualisationReserve", p.profitEqualisationReserve());
      m.put("investmentRiskReserve", p.investmentRiskReserve());
      out.put("participative", m);
    }
    return out;
  }

  static Map<String, Object> provenanceJson(BankProfile.Provenance p) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("parameter", p.parameter());
    m.put("value", p.value());
    m.put("status", p.status().name());
    m.put("statusLabel", p.status().label);
    m.put("source", p.source());
    return m;
  }

  /**
   * What the model reproduces from the 2025 accounts, next to the published figure. The neutral projection must
   * give back the published net income and cost of risk; the Tier 1 and liquidity ratios are compared where the
   * bank publishes them.
   */
  static Map<String, Object> validation(BankProfile b) {
    BankProfile.Published pub = b.published();
    Outcome neutral = StressEngine.run(b, StressFactors.NEUTRAL);
    Ratios initial = StressEngine.initial(b);
    List<Object> rows = new ArrayList<>();
    rows.add(validationRow("netIncome", "Résultat net 2025 (M DT)", pub.netIncome(), neutral.netIncome(), null));
    rows.add(validationRow("costOfRisk", "Coût du risque 2025 (M DT)", pub.costOfRisk(), neutral.creditCost(), null));
    rows.add(validationRow("tier1", "Ratio Tier 1", pub.tier1Ratio(), initial.cet1Ratio(), StressEngine.TIER1_MINIMUM));
    rows.add(validationRow("lcr", "Ratio de liquidité", pub.lcr(), initial.lcr(), StressEngine.LCR_MINIMUM));
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("rows", rows);
    out.put("classifiedLoansRatio", round(pub.classifiedLoans() / pub.grossLoans(), 6));
    out.put("coverage", round(pub.coverage(), 6));
    out.put("loanToDeposit", round(pub.loanToDeposit(), 6));
    out.put("loanToDepositOk", pub.loanToDeposit() <= StressEngine.LOAN_TO_DEPOSIT_MAXIMUM);
    return out;
  }

  private static Map<String, Object> validationRow(String key, String label, Double published, double computed,
      Double threshold) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", key);
    m.put("label", label);
    m.put("published", published == null ? null : round(published, 6));
    m.put("computed", round(computed, 6));
    m.put("gap", published == null ? null : round(computed - published, 6));
    m.put("threshold", threshold);
    return m;
  }

  static String kindLabel(BankProfile b) {
    return b.participative() == null ? "Banque conventionnelle" : "Banque non conventionnelle (participative)";
  }

  static Map<String, Object> balanceSheet(BankProfile b) {
    Treasury t = b.treasury();
    List<Object> assets = new ArrayList<>();
    assets.add(line("cash", "Caisse et banque centrale", t.cash(), "LIQUIDITY"));
    assets.add(line("interbank", "Placements interbancaires", t.interbank(), "LIQUIDITY"));
    assets.add(line("bonds", t.bondLabel(), t.sovereignBonds(), "SECURITIES"));
    assets.add(line("equities", "Actions détenues", t.equityHoldings(), "SECURITIES"));
    for (CreditSegment s : b.credit()) assets.add(line(s.key(), s.label(), s.ead(), "FINANCING"));
    for (PlsSegment s : b.pls()) assets.add(line(s.key(), s.label(), s.exposure(), "FINANCING"));
    assets.add(line("other", "Autres actifs", t.otherAssets(), "OTHER"));
    List<Object> liabilities = new ArrayList<>();
    for (Liability l : b.liabilities()) liabilities.add(line(l.key(), l.label(), l.amount(), l.kind()));
    if (b.participative() != null) {
      liabilities.add(line("per", "Réserve d'égalisation des profits (PER)",
          b.participative().profitEqualisationReserve(), "PSIA_RESERVE"));
      liabilities.add(line("irr", "Réserve pour risque d'investissement (IRR)",
          b.participative().investmentRiskReserve(), "PSIA_RESERVE"));
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("assets", assets);
    out.put("liabilities", liabilities);
    out.put("cet1", b.cet1());
    out.put("totalAssets", b.totalAssets());
    out.put("totalLiabilitiesAndEquity", b.totalLiabilities() + b.cet1());
    return out;
  }

  private static Map<String, Object> line(String key, String label, double amount, String group) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", key);
    m.put("label", label);
    m.put("amount", amount);
    m.put("group", group);
    return m;
  }

  // ------------------------------------------------------------------ run

  public Map<String, Object> run(StressDtos.RunRequest request) {
    StressFactors factors = request.factors().scaled(request.intensity());
    StressFactors.Preset preset = request.presetId() == null ? null : StressFactors.preset(request.presetId());
    if (preset != null && platformFlags != null
        && platformFlags.isDisabled(PlatformAdminStore.FLAG_STRESS_PREFIX + preset.id())) {
      throw new ApiException(HttpStatus.FORBIDDEN, "SCENARIO_DISABLED",
          "Ce scénario a été désactivé par un administrateur.");
    }

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("modelVersion", StressEngine.MODEL_VERSION);
    out.put("method", "Moteur déterministe de tests de résistance à un an ; estimation par un émulateur appris "
        + "(gradient boosting) affichée à côté du résultat exact");
    Map<String, Object> scenario = new LinkedHashMap<>();
    scenario.put("presetId", preset == null ? null : preset.id());
    scenario.put("name", preset == null ? "Scénario personnalisé" : preset.name());
    scenario.put("description", preset == null ? "Chocs définis facteur par facteur." : preset.description());
    scenario.put("intensity", request.intensity());
    scenario.put("factors", factors.toJson());
    scenario.put("activeFactors", activeFactors(factors));
    out.put("scenario", scenario);

    Map<String, BankRun> runs = new LinkedHashMap<>();
    for (BankProfile b : BankProfile.ALL) runs.put(b.id(), bankRun(b, factors, models));
    out.put("banks", runs.values().stream().map(BankRun::json).toList());
    BankRun participative = runs.values().stream().filter(r -> r.bank().participative() != null).findFirst()
        .orElseThrow();
    out.put("comparisons", runs.values().stream().filter(r -> r.bank().participative() == null)
        .map(r -> comparison(r, participative)).toList());
    out.put("sensitivity", sensitivity(request.factors()));
    out.put("thresholds", thresholds());
    out.put("assumptions", ASSUMPTIONS);
    out.put("limitations", LIMITATIONS);
    return out;
  }

  private static List<Object> activeFactors(StressFactors f) {
    List<Object> out = new ArrayList<>();
    for (int i = 0; i < StressFactors.DEFINITIONS.size(); i++) {
      StressFactors.Definition d = StressFactors.DEFINITIONS.get(i);
      if (f.get(i) != d.neutral()) out.add(d.key());
    }
    return out;
  }

  /** Everything computed for one bank under one scenario. */
  record BankRun(BankProfile bank, Outcome baseline, Outcome stressed, Ratios initial, double[] cet1Shapley,
      double[] lcrShapley, Map<String, Object> json) {}

  static BankRun bankRun(BankProfile b, StressFactors f, StressModelService models) {
    Outcome baseline = StressEngine.run(b, StressFactors.NEUTRAL);
    Outcome stressed = StressEngine.run(b, f);
    Ratios initial = StressEngine.initial(b);
    ToDoubleFunction<Outcome> cet1 = o -> o.ratios().cet1Ratio();
    ToDoubleFunction<Outcome> lcr = o -> o.ratios().lcr();
    double[] cet1Phi = StressAttribution.shapley(b, f, cet1);
    double[] lcrPhi = StressAttribution.shapley(b, f, lcr);

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("id", b.id());
    out.put("name", b.name());
    out.put("shortName", b.shortName());
    out.put("kind", b.kind());
    out.put("kindLabel", kindLabel(b));
    Map<String, Object> projections = new LinkedHashMap<>();
    projections.put("initial", ratiosJson(initial));
    projections.put("baseline", projectionJson(baseline));
    projections.put("stressed", projectionJson(stressed));
    out.put("projections", projections);
    out.put("resilience", resilience(baseline, stressed));
    out.put("capitalBridge", capitalBridge(b, stressed));
    out.put("lossAbsorption", lossAbsorption(baseline, stressed));
    out.put("credit", stressed.credit().stream().map(StressService::segmentJson).toList());
    out.put("profitAndLossSharing", stressed.pls().stream().map(StressService::plsJson).toList());
    if (b.participative() != null) out.put("participativeMechanisms", mechanisms(b, stressed));
    Map<String, Object> attribution = new LinkedHashMap<>();
    attribution.put("method", "SHAPLEY_EXACT");
    attribution.put("methodLabel", "Décomposition de Shapley exacte (256 combinaisons de facteurs)");
    attribution.put("reference", "Projection à un an du scénario central (aucun choc)");
    attribution.put("cet1Ratio", contributions(cet1Phi));
    attribution.put("lcr", contributions(lcrPhi));
    attribution.put("cet1RatioTotal", stressed.ratios().cet1Ratio() - baseline.ratios().cet1Ratio());
    attribution.put("lcrTotal", stressed.ratios().lcr() - baseline.ratios().lcr());
    attribution.put("explanation", explainAttribution(cet1Phi, stressed.ratios().cet1Ratio()
        - baseline.ratios().cet1Ratio()));
    out.put("attribution", attribution);
    if (models != null) {
      Map<ScenarioDataset.Target, Double> exact = Map.of(
          ScenarioDataset.Target.CET1_CHANGE_PP, 100 * (stressed.ratios().cet1Ratio() - baseline.ratios().cet1Ratio()),
          ScenarioDataset.Target.LCR_CHANGE_PP, 100 * (stressed.ratios().lcr() - baseline.ratios().lcr()));
      Map<ScenarioDataset.Target, double[]> exactPhi = Map.of(
          ScenarioDataset.Target.CET1_CHANGE_PP, scaled(cet1Phi, 100),
          ScenarioDataset.Target.LCR_CHANGE_PP, scaled(lcrPhi, 100));
      out.put("aiEstimate", models.estimate(b, f, exact, exactPhi));
    }
    return new BankRun(b, baseline, stressed, initial, cet1Phi, lcrPhi, out);
  }

  private static double[] scaled(double[] v, double k) {
    double[] out = new double[v.length];
    for (int i = 0; i < v.length; i++) out[i] = v[i] * k;
    return out;
  }

  static Map<String, Object> ratiosJson(Ratios r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("cet1", round(r.cet1(), 3));
    m.put("rwa", round(r.rwa(), 3));
    m.put("cet1Ratio", round(r.cet1Ratio(), 6));
    m.put("hqla", round(r.hqla(), 3));
    m.put("netOutflows", round(r.netOutflows(), 3));
    m.put("lcr", round(r.lcr(), 6));
    return m;
  }

  static Map<String, Object> projectionJson(Outcome o) {
    Map<String, Object> m = ratiosJson(o.ratios());
    m.put("netIncome", round(o.netIncome(), 3));
    m.put("preTaxIncome", round(o.preTaxIncome(), 3));
    m.put("creditCost", round(o.creditCost(), 3));
    m.put("marginIncome", round(o.marginIncome(), 3));
    m.put("feesAndOther", round(o.feesAndOther(), 3));
    m.put("bondRevaluation", round(o.bondRevaluation(), 3));
    m.put("equityRevaluation", round(o.equityRevaluation(), 3));
    return m;
  }

  static Map<String, Object> resilience(Outcome baseline, Outcome stressed) {
    Ratios r = stressed.ratios();
    List<Object> checks = new ArrayList<>();
    checks.add(check("cet1Ratio", "Ratio Tier 1 (BCT ≥ 7 %)", r.cet1Ratio(), StressEngine.TIER1_MINIMUM));
    checks.add(check("lcr", "Ratio de liquidité à 30 jours (BCT ≥ 100 %)", r.lcr(), StressEngine.LCR_MINIMUM));
    boolean breached = r.cet1Ratio() < StressEngine.TIER1_MINIMUM || r.lcr() < StressEngine.LCR_MINIMUM;
    String status = breached ? "VULNERABLE" : "RESILIENT";
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("status", status);
    m.put("statusLabel", breached ? "Vulnérable : au moins un seuil de la BCT franchi"
        : "Résiliente : seuils de la BCT respectés");
    m.put("checks", checks);
    m.put("cet1DepletionPp", round(100 * (baseline.ratios().cet1Ratio() - r.cet1Ratio()), 6));
    m.put("capitalShortfall", round(Math.max(0, StressEngine.TIER1_MINIMUM * r.rwa() - r.cet1()), 3));
    m.put("liquidityShortfall", round(Math.max(0, StressEngine.LCR_MINIMUM * r.netOutflows() - r.hqla()), 3));
    return m;
  }

  private static Map<String, Object> check(String key, String label, double value, double threshold) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", key);
    m.put("label", label);
    m.put("value", round(value, 6));
    m.put("threshold", threshold);
    m.put("ok", value >= threshold);
    return m;
  }

  /** From capital at the start to stressed capital at one year; the steps add up exactly. */
  static Map<String, Object> capitalBridge(BankProfile b, Outcome o) {
    List<Object> steps = new ArrayList<>();
    double sum = 0;
    for (Impact i : o.impacts()) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("key", i.key());
      m.put("label", i.label());
      m.put("amount", round(i.amount(), 3));
      steps.add(m);
      sum += i.amount();
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("start", b.cet1());
    out.put("steps", steps);
    out.put("end", round(b.cet1() + sum, 3));
    return out;
  }

  /**
   * Where the shock comes from and who bears it, against the one-year baseline (M DT). Each item is its signed
   * contribution to the capital consumed, from the engine identity
   * ΔTier 1 = Δmarge + Δcommissions − Δcoût du risque − risque commercial déplacé + IRR + PSIA − Δimpôt + réévaluations.
   * Positive items are sources of loss, negative ones absorb it; the capital consumed closes the balance, so both
   * columns always add up to the same total.
   */
  static Map<String, Object> lossAbsorption(Outcome baseline, Outcome stressed) {
    record Item(String key, String label, String kind, double value) {}
    double marginChange = stressed.marginIncome() - baseline.marginIncome();
    double feesChange = stressed.feesAndOther() - baseline.feesAndOther();
    double revaluation = stressed.bondRevaluation() + stressed.equityRevaluation()
        - baseline.bondRevaluation() - baseline.equityRevaluation();
    List<Item> items = List.of(
        new Item("credit", stressed.creditCost() >= baseline.creditCost() ? "Pertes de crédit et de financement"
            : "Baisse du coût du risque", "CREDIT", stressed.creditCost() - baseline.creditCost()),
        new Item("securities", revaluation <= 0 ? "Pertes de valeur des titres" : "Hausse de valeur des titres",
            "SECURITIES", -revaluation),
        new Item("margin", marginChange <= 0 ? "Baisse de la marge" : "Hausse de la marge", "MARGIN", -marginChange),
        new Item("fees", feesChange <= 0 ? "Baisse des commissions" : "Hausse des commissions", "FEES", -feesChange),
        new Item("dcr", "Risque commercial déplacé", "DCR", stressed.dcrCost() + stressed.perUsed()),
        new Item("per", "Réserve d'égalisation des profits (PER)", "RESERVE", -stressed.perUsed()),
        new Item("irr", "Réserve pour risque d'investissement (IRR)", "RESERVE", -stressed.irrUsed()),
        new Item("psia", "Titulaires des comptes participatifs", "PSIA", -stressed.psiaAbsorbed()),
        new Item("tax", stressed.tax() <= baseline.tax() ? "Moindre impôt" : "Impôt supplémentaire", "TAX",
            stressed.tax() - baseline.tax()));
    double consumed = baseline.ratios().cet1() - stressed.ratios().cet1();

    List<Object> sources = new ArrayList<>();
    List<Object> absorbers = new ArrayList<>();
    double total = 0;
    for (Item i : items) {
      if (Math.abs(i.value()) < 1e-9) continue;
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("key", i.key());
      m.put("label", i.label());
      m.put("kind", i.kind());
      m.put("amount", round(Math.abs(i.value()), 3));
      if (i.value() > 0) {
        sources.add(m);
        total += i.value();
      } else {
        absorbers.add(m);
      }
    }
    Map<String, Object> capital = new LinkedHashMap<>();
    capital.put("key", "cet1");
    capital.put("label", consumed >= 0 ? "Fonds propres de base (Tier 1)" : "Renforcement des fonds propres");
    capital.put("kind", "CAPITAL");
    capital.put("amount", round(Math.abs(consumed), 3));
    if (consumed >= 0) {
      absorbers.add(capital);
    } else {
      sources.add(capital);
      total += -consumed;
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("reference", "Par rapport à la projection à un an du scénario central");
    out.put("total", round(total, 3));
    out.put("capitalConsumed", round(consumed, 3));
    out.put("sources", sources);
    out.put("absorbers", absorbers);
    return out;
  }

  static Map<String, Object> segmentJson(StressEngine.SegmentResult s) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", s.key());
    m.put("label", s.label());
    m.put("ead", s.ead());
    m.put("pdBase", round(s.pdBase(), 8));
    m.put("pdStressed", round(s.pdStressed(), 8));
    m.put("lgdBase", round(s.lgdBase(), 8));
    m.put("lgdStressed", round(s.lgdStressed(), 8));
    m.put("eclBase", round(s.eclBase(), 3));
    m.put("eclStressed", round(s.eclStressed(), 3));
    m.put("residualValueLoss", round(s.residualValueLoss(), 3));
    m.put("newlyDefaulted", round(s.newlyDefaulted(), 3));
    return m;
  }

  static Map<String, Object> plsJson(StressEngine.PlsResult s) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("key", s.key());
    m.put("label", s.label());
    m.put("exposure", s.exposure());
    m.put("lossRateBase", round(s.lossRateBase(), 8));
    m.put("lossRateStressed", round(s.lossRateStressed(), 8));
    m.put("lossBase", round(s.lossBase(), 3));
    m.put("lossStressed", round(s.lossStressed(), 3));
    return m;
  }

  static Map<String, Object> mechanisms(BankProfile b, Outcome o) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("psia", b.psia());
    m.put("psiaShareOfAssets", round(b.psia() / b.totalAssets(), 6));
    m.put("alpha", b.participative().alpha());
    m.put("perUsed", round(o.perUsed(), 3));
    m.put("dcrCost", round(o.dcrCost(), 3));
    m.put("psiaPoolLoss", round(o.psiaPoolLoss(), 3));
    m.put("irrUsed", round(o.irrUsed(), 3));
    m.put("psiaAbsorbed", round(o.psiaAbsorbed(), 3));
    return m;
  }

  static List<Object> contributions(double[] phi) {
    List<Object> out = new ArrayList<>();
    for (int i = 0; i < phi.length; i++) {
      StressFactors.Definition d = StressFactors.DEFINITIONS.get(i);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("factor", d.key());
      m.put("label", d.label());
      m.put("value", round(phi[i], 9));
      out.add(m);
    }
    return out;
  }

  /** Plain-French reading of the Tier 1 contributions, from the computed values only. */
  static List<String> explainAttribution(double[] phi, double total) {
    List<String> out = new ArrayList<>();
    if (Math.abs(total) < 1e-9) {
      out.add("Aucun choc actif : le ratio Tier 1 projeté est celui du scénario central.");
      return out;
    }
    out.add("Le ratio Tier 1 projeté varie de " + pp(total) + " par rapport au scénario central.");
    List<Integer> order = new ArrayList<>();
    for (int i = 0; i < phi.length; i++) if (Math.abs(phi[i]) >= 1e-6) order.add(i);
    order.sort(Comparator.comparingDouble(i -> phi[i]));
    int shown = 0;
    for (int i : order) {
      if (phi[i] >= 0 || shown == 3) break;
      out.add("« " + StressFactors.DEFINITIONS.get(i).label() + " » explique " + pp(phi[i]) + " ("
          + fr(100 * phi[i] / total, 0) + " % de la variation).");
      shown++;
    }
    for (int i : order) {
      if (phi[i] > 0) {
        out.add("« " + StressFactors.DEFINITIONS.get(i).label() + " » joue en sens inverse : " + pp(phi[i]) + ".");
      }
    }
    return out;
  }

  // ------------------------------------------------------------------ comparison

  static Map<String, Object> comparison(BankRun conv, BankRun part) {
    Ratios c = conv.stressed().ratios();
    Ratios p = part.stressed().ratios();
    double convDepletion = conv.baseline().ratios().cet1Ratio() - c.cet1Ratio();
    double partDepletion = part.baseline().ratios().cet1Ratio() - p.cet1Ratio();

    String cn = conv.bank().shortName();
    String pn = part.bank().shortName();
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("conventionalId", conv.bank().id());
    out.put("participativeId", part.bank().id());
    Map<String, Object> metrics = new LinkedHashMap<>();
    metrics.put("cet1Ratio", diff(c.cet1Ratio(), p.cet1Ratio()));
    metrics.put("cet1DepletionPp", diff(100 * convDepletion, 100 * partDepletion));
    metrics.put("lcr", diff(c.lcr(), p.lcr()));
    metrics.put("netIncome", diff(conv.stressed().netIncome(), part.stressed().netIncome()));
    metrics.put("creditCost", diff(conv.stressed().creditCost(), part.stressed().creditCost()));
    out.put("metrics", metrics);

    List<Object> gaps = new ArrayList<>();
    List<Integer> order = new ArrayList<>();
    for (int i = 0; i < StressAttribution.FACTORS; i++) {
      double gap = part.cet1Shapley()[i] - conv.cet1Shapley()[i];
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("factor", StressFactors.DEFINITIONS.get(i).key());
      m.put("label", StressFactors.DEFINITIONS.get(i).label());
      m.put("conventional", round(conv.cet1Shapley()[i], 9));
      m.put("participative", round(part.cet1Shapley()[i], 9));
      m.put("gap", round(gap, 9));
      gaps.add(m);
      order.add(i);
    }
    out.put("factorGaps", gaps);

    List<String> explanation = new ArrayList<>();
    if (Math.abs(convDepletion) < 1e-9 && Math.abs(partDepletion) < 1e-9) {
      explanation.add("Aucun choc actif : les deux banques suivent leur scénario central.");
    } else {
      String more = partDepletion > convDepletion ? pn : cn;
      explanation.add("Sous ce scénario, le ratio Tier 1 baisse de " + fr(100 * convDepletion, 2) + " pp pour " + cn
          + " et de " + fr(100 * partDepletion, 2) + " pp pour " + pn + " : " + more + " est la plus touchée.");
      order.sort(Comparator.comparingDouble(i -> -Math.abs(part.cet1Shapley()[i] - conv.cet1Shapley()[i])));
      int shown = 0;
      java.util.Set<String> hinted = new java.util.HashSet<>();
      for (int i : order) {
        double gap = part.cet1Shapley()[i] - conv.cet1Shapley()[i];
        if (Math.abs(gap) < 1e-5 || shown == 3) break;
        String kind = hintKind(i, part);
        explanation.add("« " + StressFactors.DEFINITIONS.get(i).label() + " » pèse " + pp(conv.cet1Shapley()[i])
            + " sur " + cn + " contre " + pp(part.cet1Shapley()[i]) + " sur " + pn + "."
            + (hinted.add(kind) ? mechanismHint(kind, conv, part) : ""));
        shown++;
      }
    }
    Outcome po = part.stressed();
    if (po.psiaAbsorbed() + po.irrUsed() > 1e-6) {
      explanation.add("Les comptes d'investissement et la réserve IRR ont absorbé " + fr(po.psiaAbsorbed()
          + po.irrUsed(), 1) + " M DT de pertes, qu'une banque conventionnelle supporte seule.");
    }
    if (po.dcrCost() + po.perUsed() > 1e-6) {
      explanation.add("Le risque commercial déplacé coûte " + fr(po.dcrCost() + po.perUsed(), 1)
          + " M DT, dont " + fr(po.perUsed(), 1) + " M DT couverts par la réserve PER.");
    }
    out.put("explanation", explanation);
    return out;
  }

  /** Which mechanism note a factor calls for; each note is stated once per comparison. */
  private static String hintKind(int factor, BankRun part) {
    return switch (StressFactors.DEFINITIONS.get(factor).key()) {
      case "rateShockBps" -> "margin";
      case "runoffMultiplier" -> "liquidity";
      case "revenueShockPct" -> "none";
      case "equityShockPct" -> part.stressed().pls().isEmpty() ? "credit" : "pls";
      default -> "credit";
    };
  }

  /**
   * A one-sentence mechanism note, stated only when the computed numbers show it. Amounts are scaled (by the loans,
   * by the central-scenario margin) so that banks of very different sizes compare.
   */
  private static String mechanismHint(String kind, BankRun conv, BankRun part) {
    Outcome c = conv.stressed();
    Outcome p = part.stressed();
    return switch (kind) {
      case "margin" -> " Marge d'intérêt : " + signedPct(c.marginIncome() / conv.baseline().marginIncome() - 1)
          + " contre " + signedPct(p.marginIncome() / part.baseline().marginIncome() - 1)
          + " par rapport au scénario central ; risque commercial déplacé côté participatif : "
          + fr(p.dcrCost(), 1) + " M DT.";
      case "pls" -> " Le financement en partenariat (moucharaka) partage les pertes comme une participation : coût "
          + fr(p.pls().stream().mapToDouble(s -> s.lossStressed() - s.lossBase()).sum(), 1) + " M DT.";
      case "liquidity" -> " LCR : " + fr(100 * c.ratios().lcr(), 1) + " % contre "
          + fr(100 * p.ratios().lcr(), 1) + " %.";
      case "credit" -> " Coût du risque : " + fr(100 * c.creditCost() / loans(conv.bank()), 2) + " % des crédits contre "
          + fr(100 * p.creditCost() / loans(part.bank()), 2) + " %.";
      default -> "";
    };
  }

  private static double loans(BankProfile b) {
    return b.credit().stream().mapToDouble(BankProfile.CreditSegment::ead).sum()
        + b.pls().stream().mapToDouble(BankProfile.PlsSegment::exposure).sum();
  }

  private static String signedPct(double v) {
    String text = fr(100 * Math.abs(v), 1) + " %";
    return v < -5e-4 ? "−" + text : v > 5e-4 ? "+" + text : text;
  }

  private static Map<String, Object> diff(double conventional, double participative) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("conventional", round(conventional, 6));
    m.put("participative", round(participative, 6));
    m.put("difference", round(participative - conventional, 6));
    return m;
  }

  /** Tier 1 ratio and LCR of every bank as the shock intensity grows. */
  static List<Object> sensitivity(StressFactors factors) {
    List<Object> out = new ArrayList<>();
    for (double k : SENSITIVITY_INTENSITIES) {
      StressFactors f = factors.scaled(k);
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("intensity", k);
      for (BankProfile b : BankProfile.ALL) {
        Ratios r = StressEngine.run(b, f).ratios();
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("cet1Ratio", round(r.cet1Ratio(), 6));
        v.put("lcr", round(r.lcr(), 6));
        m.put(b.id(), v);
      }
      out.add(m);
    }
    return out;
  }

  // ------------------------------------------------------------------ formatting

  static double round(double v, int digits) {
    if (Double.isNaN(v) || Double.isInfinite(v)) return v;
    double r = BigDecimal.valueOf(v).setScale(digits, RoundingMode.HALF_UP).doubleValue();
    return r == 0 ? 0 : r;
  }

  /** French number: non-breaking thousands space, decimal comma. */
  static String fr(double v, int digits) {
    DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRENCH);
    symbols.setGroupingSeparator(' ');
    symbols.setDecimalSeparator(',');
    symbols.setMinusSign('−');
    DecimalFormat f = new DecimalFormat(digits == 0 ? "#,##0" : "#,##0." + "0".repeat(digits), symbols);
    f.setRoundingMode(RoundingMode.HALF_UP);
    String s = f.format(v);
    return s.equals("−0") || s.matches("−0,0+") ? s.substring(1) : s;
  }

  /** A ratio change as signed percentage points. */
  static String pp(double ratioChange) {
    String s = fr(100 * ratioChange, 2);
    return (ratioChange > 0 ? "+" : "") + s + " pp";
  }
}
