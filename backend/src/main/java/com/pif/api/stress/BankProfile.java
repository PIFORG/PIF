package com.pif.api.stress;

import java.util.List;

/**
 * A listed Tunisian bank, in millions of dinars (M DT), built from its audited financial statements at 31 December
 * 2025 (see {@link TunisianBanks}). Every parameter carries its provenance: measured in the accounts, imposed by a
 * Banque Centrale de Tunisie circular, measured on an external panel, or a stated design choice.
 */
public record BankProfile(String id, String name, String shortName, String kind, String description,
    List<String> specificities, Treasury treasury, List<CreditSegment> credit, List<PlsSegment> pls,
    List<Liability> liabilities, double cet1, Income income, Participative participative, Published published,
    String source, List<Provenance> provenance) {

  /**
   * Credit exposure valued by expected loss PD × LGD × EAD. {@code floatingShare}: share repricing with market
   * rates within the year (drives the repricing gap and the payment shock of floating-rate borrowers).
   * {@code collateralSensitivity}: LGD points added per unit of property-price decline. {@code residualValueShare}:
   * share of the exposure that is the lessor's own asset, revalued with property prices. Betas: change in
   * logit(PD) per percentage point of unemployment, of GDP shortfall, of rate rise on the floating part, and per
   * unit of log fall of share prices.
   */
  public record CreditSegment(String key, String label, double ead, double pd, double lgd, double riskWeight,
      double floatingShare, double collateralSensitivity, double residualValueShare, double unemploymentBeta,
      double gdpBeta, double rateBeta, double equityBeta) {}

  /**
   * Profit-and-loss sharing financing (musharaka, mudaraba): the bank is a partner, so it bears a share of the
   * venture's losses instead of a credit loss. Loss rate = base + equityBeta × equity decline + gdpBeta × GDP
   * shortfall (pp) + propertyBeta × property decline.
   */
  public record PlsSegment(String key, String label, double exposure, double baseLossRate, double equityBeta,
      double gdpBeta, double propertyBeta, double riskWeight) {}

  /**
   * Liquid assets, securities and other assets. {@code sovereignBonds}: Tunisian State securities (BTA, national
   * loan), liquid at 100 % under BCT circular 2014-14; {@code bondFairValueShare}: share revalued through capital.
   */
  public record Treasury(double cash, double cashRepricing, double interbank, double sovereignBonds,
      String bondLabel, double bondDuration, double bondFairValueShare, double bondRepricing, double equityHoldings,
      double otherAssets) {}

  /**
   * {@code rateBeta}: share of a rate change passed to the funding cost within the year. {@code runoff30d}:
   * share withdrawn over 30 days in the regulatory liquidity stress. {@code kind}: DEPOSIT, PSIA, WHOLESALE or OTHER.
   */
  public record Liability(String key, String label, String kind, double amount, double rateBeta, double runoff30d) {}

  /**
   * One-year baseline income (M DT): the 2025 income statement regrouped. {@code operationalBase}: average net
   * banking income (PNB) of the published years, the base of the operational-risk charge (circular 2018-06, art. 17).
   */
  public record Income(double netMarginIncome, double fees, double otherIncome, double operatingCosts,
      double taxRate, double operationalBase) {}

  /**
   * Participative-bank parameters. {@code alpha}: share of the risk of assets funded by unrestricted investment
   * accounts kept in the capital denominator (circular 2018-06, art. 49). {@code dcrPassThrough}: share of a
   * market-rate rise paid to investment-account holders within the year (displaced commercial risk).
   * {@code lossAbsorption}: share of losses on PSIA-funded assets borne by the holders. Reserves are those the
   * bank publishes for its holders, used before its own capital.
   */
  public record Participative(double alpha, double dcrPassThrough, double lossAbsorption,
      double profitEqualisationReserve, double investmentRiskReserve) {}

  /**
   * Figures read in the 2025 accounts that the model must reproduce or that it displays for comparison. A null
   * ratio is not published in the financial statements.
   */
  public record Published(double netIncome, double grossLoans, double classifiedLoans, double coverage,
      double costOfRisk, Double tier1Ratio, Double lcr, double loanToDeposit) {}

  /** MEASURED (comptes 2025 ou données publiées), IMPOSED (texte réglementaire), PANEL (estimation externe), DESIGN. */
  public enum Status {
    MEASURED("Mesuré"), IMPOSED("Imposé"), PANEL("Mesuré (panel externe)"), DESIGN("Conception");

    public final String label;

    Status(String label) {
      this.label = label;
    }
  }

  /** Where one parameter comes from. */
  public record Provenance(String parameter, String value, Status status, String source) {}

  public double totalAssets() {
    double sum = treasury.cash + treasury.interbank + treasury.sovereignBonds + treasury.equityHoldings
        + treasury.otherAssets;
    for (CreditSegment s : credit) sum += s.ead;
    for (PlsSegment s : pls) sum += s.exposure;
    return sum;
  }

  public double totalLiabilities() {
    double sum = 0;
    for (Liability l : liabilities) sum += l.amount;
    if (participative != null) {
      sum += participative.profitEqualisationReserve + participative.investmentRiskReserve;
    }
    return sum;
  }

  public double psia() {
    double sum = 0;
    for (Liability l : liabilities) if ("PSIA".equals(l.kind)) sum += l.amount;
    return sum;
  }

  public static final List<BankProfile> ALL = TunisianBanks.ALL;

  public static BankProfile find(String id) {
    for (BankProfile b : ALL) if (b.id.equals(id)) return b;
    return null;
  }
}
