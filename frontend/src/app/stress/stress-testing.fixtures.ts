import type { AiEstimate, BankId, BankRun, ModelCard, StressCatalog, StressFactorValues, StressRunResult } from '../core/api/stress-api';

/** Shaped like the API responses, for the tests of both fronts; the figures are illustrative, not engine output. */
export const NEUTRAL: StressFactorValues = {
  rateShockBps: 0,
  equityShockPct: 0,
  unemploymentShockPp: 0,
  gdpShockPp: 0,
  propertyShockPct: 0,
  revenueShockPct: 0,
  defaultMultiplier: 1,
  runoffMultiplier: 1,
};

export const catalog: StressCatalog = {
  modelVersion: 'pif-bank-stress-2.0.0',
  horizon: '1 an',
  unit: 'M DT',
  thresholds: {
    regulator: 'Banque Centrale de Tunisie',
    cet1Minimum: 0.07,
    cet1Source: 'BCT, circulaire 2018-06, art. 9',
    solvencyMinimum: 0.1,
    lcrMinimum: 1,
    lcrSource: 'BCT, circulaire 2014-14',
    loanToDepositMaximum: 1.2,
    loanToDepositSource: 'BCT, circulaire 2018-10',
  },
  factors: [
    { key: 'rateShockBps', label: "Choc de taux d'intérêt", unit: 'pb', neutral: 0, min: -300, max: 800, description: 'Taux.' },
    { key: 'defaultMultiplier', label: 'Hausse directe des défauts', unit: '×', neutral: 1, min: 0.5, max: 5, description: 'Défauts.' },
  ],
  presets: [
    { id: 'recession', name: 'Récession économique', description: 'PIB −4 pp.', factors: { ...NEUTRAL, gdpShockPp: -4 } },
    { id: 'rate-shock', name: 'Choc de taux', description: '+300 pb.', factors: { ...NEUTRAL, rateShockBps: 300 } },
  ],
  maxIntensity: 2,
  banks: [
    {
      id: 'BIAT',
      name: 'Banque Internationale Arabe de Tunisie',
      shortName: 'BIAT',
      kind: 'CONVENTIONAL',
      kindLabel: 'Banque conventionnelle',
      description: 'Première banque privée du pays.',
      specificities: ['Crédits à intérêt.'],
      source: 'États financiers individuels au 31/12/2025 publiés au CMF (phrase du serveur).',
      validation: {
        rows: [
          { key: 'netIncome', label: 'Résultat net 2025 (M DT)', published: 385.264, computed: 385.264, gap: 0, threshold: null },
          { key: 'tier1', label: 'Ratio Tier 1', published: null, computed: 0.1325, gap: null, threshold: 0.07 },
        ],
        classifiedLoansRatio: 0.0783,
        coverage: 0.8215,
        loanToDeposit: 0.661,
        loanToDepositOk: true,
      },
      provenance: [
        { parameter: 'LGD des créances', value: '82,2 %', status: 'MEASURED', statusLabel: 'Mesuré', source: 'Note sur les créances classées.' },
        { parameter: 'Sensibilité des défauts au PIB', value: '+3,66 % par point', status: 'PANEL', statusLabel: 'Mesuré (panel externe)', source: 'BCE, document de travail 1515.' },
        { parameter: 'Part à taux variable', value: '70 %', status: 'DESIGN', statusLabel: 'Conception', source: 'Non publiée par la banque.' },
      ],
      balanceSheet: { assets: [{ key: 'cash', label: 'Caisse', amount: 386, group: 'LIQUIDITY' }], liabilities: [], cet1: 2356, totalAssets: 26595, totalLiabilitiesAndEquity: 26595 },
      initial: { cet1: 2356, rwa: 17777, cet1Ratio: 0.1325, hqla: 6070, netOutflows: 599, lcr: 10.14 },
    },
  ],
  assumptions: ['Banques réelles.'],
  limitations: ['Aucune conformité réglementaire.'],
};

const NAMES: Record<BankId, [string, string]> = {
  BIAT: ['Banque Internationale Arabe de Tunisie', 'BIAT'],
  ATTIJARI: ['Attijari bank', 'Attijari'],
  WIFAK: ['Wifak International Bank', 'Wifak'],
};

export function bank(id: BankId, stressedRatio: number, status: BankRun['resilience']['status']): BankRun {
  const participative = id === 'WIFAK';
  const ratios = { cet1: 900, rwa: 6675, cet1Ratio: 0.1348, hqla: 2600, netOutflows: 1560, lcr: 1.668 };
  const projection = { ...ratios, netIncome: 100, preTaxIncome: 130, creditCost: 87, marginIncome: 330, feesAndOther: 150, bondRevaluation: 0, equityRevaluation: 0 };
  return {
    id,
    name: NAMES[id][0],
    shortName: NAMES[id][1],
    kind: participative ? 'PARTICIPATIVE' : 'CONVENTIONAL',
    kindLabel: participative ? 'Banque non conventionnelle (participative)' : 'Banque conventionnelle',
    projections: { initial: ratios, baseline: { ...projection, cet1Ratio: 0.152 }, stressed: { ...projection, cet1Ratio: stressedRatio } },
    resilience: {
      status,
      statusLabel: status === 'VULNERABLE' ? 'Vulnérable : au moins un seuil de la BCT franchi' : 'Résiliente : seuils de la BCT respectés',
      checks: [{ key: 'cet1Ratio', label: 'Ratio Tier 1', value: stressedRatio, threshold: 0.07, ok: stressedRatio >= 0.07 }],
      cet1DepletionPp: (0.152 - stressedRatio) * 100,
      capitalShortfall: status === 'VULNERABLE' ? 135.2 : 0,
      liquidityShortfall: 0,
    },
    capitalBridge: { start: 900, steps: [{ key: 'creditCost', label: 'Coût du risque de crédit', amount: -282.6 }], end: 617.4 },
    lossAbsorption:
      participative
        ? {
            reference: 'Par rapport à la projection à un an du scénario central',
            total: 300,
            capitalConsumed: 200,
            sources: [{ key: 'credit', label: 'Pertes de crédit et de financement', kind: 'CREDIT', amount: 300 }],
            absorbers: [
              { key: 'psia', label: 'Titulaires des comptes participatifs', kind: 'PSIA', amount: 60 },
              { key: 'irr', label: "Réserve pour risque d'investissement (IRR)", kind: 'RESERVE', amount: 40 },
              { key: 'cet1', label: 'Fonds propres de base (Tier 1)', kind: 'CAPITAL', amount: 200 },
            ],
          }
        : {
            reference: 'Par rapport à la projection à un an du scénario central',
            total: 200,
            capitalConsumed: 200,
            sources: [{ key: 'credit', label: 'Pertes de crédit et de financement', kind: 'CREDIT', amount: 200 }],
            absorbers: [{ key: 'cet1', label: 'Fonds propres de base (Tier 1)', kind: 'CAPITAL', amount: 200 }],
          },
    credit: [
      { key: 'mortgage', label: 'Crédits immobiliers aux ménages', ead: 2200, pdBase: 0.015, pdStressed: 0.024, lgdBase: 0.2, lgdStressed: 0.26, eclBase: 6.6, eclStressed: 13.7, residualValueLoss: 0, newlyDefaulted: 19.8 },
    ],
    profitAndLossSharing: [],
    participativeMechanisms:
      participative
        ? { psia: 431, psiaShareOfAssets: 0.21, alpha: 0.8, perUsed: 0, dcrCost: 0, psiaPoolLoss: 94.3, irrUsed: 0, psiaAbsorbed: 18.9 }
        : undefined,
    attribution: {
      method: 'SHAPLEY_EXACT',
      methodLabel: 'Décomposition de Shapley exacte (256 combinaisons de facteurs)',
      reference: 'Projection à un an du scénario central (aucun choc)',
      cet1Ratio: [
        { factor: 'rateShockBps', label: "Choc de taux d'intérêt", value: 0 },
        { factor: 'defaultMultiplier', label: 'Hausse directe des défauts', value: stressedRatio - 0.152 },
      ],
      lcr: [],
      cet1RatioTotal: stressedRatio - 0.152,
      lcrTotal: 0,
      explanation: [`Explication calculée pour ${id}.`],
    },
    aiEstimate: aiEstimate(stressedRatio),
  };
}

export function aiEstimate(stressedRatio: number): AiEstimate {
  const engine = (stressedRatio - 0.152) * 100;
  const target = (value: number) => ({
    label: 'Variation du ratio Tier 1 (pp)',
    gbm: value + 0.12,
    linear: value - 1.4,
    engine: value,
    gbmError: 0.12,
    linearError: -1.4,
    modelReference: 0.01,
    contributions: [
      { factor: 'rateShockBps' as const, label: "Choc de taux d'intérêt", model: 0.02, engine: 0 },
      { factor: 'defaultMultiplier' as const, label: 'Hausse directe des défauts', model: value + 0.09, engine: value },
    ],
    explanationGap: 0.04,
    sameTopFactor: true,
  });
  return { outsideTrainingRange: ['rateShockBps'], CET1_CHANGE_PP: target(engine), LCR_CHANGE_PP: { ...target(-12.5), label: 'Variation du LCR (pp)' } };
}

const scores = (r2: number) => ({ mae: 0.25, rmse: 0.4, r2 });
const breach = { rows: 3000, actualBreaches: 1090, truePositive: 1069, falsePositive: 9, falseNegative: 21, trueNegative: 1901, precision: 0.9917, recall: 0.9807, accuracy: 0.99 };
export const modelCard: ModelCard = {
  modelVersion: 'pif-stress-emulator-1.0.0',
  engineVersion: 'pif-bank-stress-2.0.0',
  purpose: 'Émulateur du moteur.',
  nature: "Il apprend le moteur, pas l'histoire des banques.",
  protocol: {
    features: ['rateShockBps'],
    rowsPerScenario: 3,
    trainingRows: 9000,
    validationRows: 1600,
    testRows: 3000,
    extrapolationRows: 1600,
    seeds: { train: 101 },
    neutralProbability: 0.4,
    samplingRanges: [],
    description: ['Quatre jeux disjoints (phrase du serveur).'],
  },
  models: [
    { id: 'MEAN', label: "Moyenne d'entraînement", description: 'Plancher.' },
    { id: 'LINEAR', label: 'Régression linéaire', description: 'Référence transparente.' },
    { id: 'GBM', label: 'Arbres de régression avec gradient boosting', description: 'Boosting.' },
  ],
  targets: {
    CET1_CHANGE_PP: {
      target: 'CET1_CHANGE_PP',
      label: 'Variation du ratio Tier 1 (pp)',
      metrics: {
        validation: { MEAN: scores(0), LINEAR: scores(0.786), GBM: scores(0.989) },
        test: { MEAN: scores(0), LINEAR: scores(0.783), GBM: scores(0.983) },
        extrapolation: { MEAN: scores(-0.35), LINEAR: scores(0.652), GBM: scores(0.612) },
      },
      permutationImportance: [
        { feature: 'defaultMultiplier', label: 'Hausse directe des défauts', gbm: 1.99, gbmStd: 0.02, linear: 0.93 },
        { feature: 'runoffMultiplier', label: 'Intensité du choc de liquidité', gbm: 0, gbmStd: 0, linear: 0 },
      ],
      linearCoefficients: [],
      boostingRounds: 400,
      validationCurve: [[1, 2.5], [400, 0.32]],
    },
    LCR_CHANGE_PP: {
      target: 'LCR_CHANGE_PP',
      label: 'Variation du LCR (pp)',
      metrics: {
        validation: { MEAN: scores(0), LINEAR: scores(0.876), GBM: scores(0.9998) },
        test: { MEAN: scores(0), LINEAR: scores(0.879), GBM: scores(0.9998) },
        extrapolation: { MEAN: scores(0), LINEAR: scores(0.326), GBM: scores(0.838) },
      },
      permutationImportance: [{ feature: 'runoffMultiplier', label: 'Intensité du choc de liquidité', gbm: 70.3, gbmStd: 1.2, linear: 50.9 }],
      linearCoefficients: [],
      boostingRounds: 400,
      validationCurve: [[1, 40], [400, 0.64]],
    },
  },
  breachDetection: { definition: 'Ratio Tier 1 sous 7 % ou LCR sous 100 %.', test: { LINEAR: { ...breach, recall: 0.756 }, GBM: breach }, extrapolation: { LINEAR: breach, GBM: breach } },
  limitations: ["Les arbres de décision n'extrapolent pas (phrase du serveur)."],
};

export function result(name = 'Récession économique'): StressRunResult {
  return {
    modelVersion: 'pif-bank-stress-2.0.0',
    method: 'Moteur déterministe',
    scenario: { presetId: 'recession', name, description: '', intensity: 1, factors: NEUTRAL, activeFactors: ['gdpShockPp'] },
    banks: [bank('BIAT', 0.1223, 'RESILIENT'), bank('ATTIJARI', 0.118, 'RESILIENT'), bank('WIFAK', 0.049, 'VULNERABLE')],
    comparisons: (['BIAT', 'ATTIJARI'] as const).map((conv) => ({
      conventionalId: conv,
      participativeId: 'WIFAK' as const,
      metrics: {
        cet1Ratio: { conventional: 0.1223, participative: 0.049, difference: -0.0733 },
        cet1DepletionPp: { conventional: 2.97, participative: 10.3, difference: 7.33 },
        lcr: { conventional: 1.668, participative: 2.13, difference: 0.46 },
        netIncome: { conventional: -65, participative: -90, difference: -25 },
        creditCost: { conventional: 282.6, participative: 366.3, difference: 83.7 },
      },
      factorGaps: [],
      explanation: [`Wifak est plus touchée que ${conv} (phrase calculée par le serveur).`],
    })),
    sensitivity: [0, 1, 2].map((k) => ({
      intensity: k,
      BIAT: { cet1Ratio: 0.152 - k * 0.03, lcr: 1.6 },
      ATTIJARI: { cet1Ratio: 0.14 - k * 0.02, lcr: 1.9 },
      WIFAK: { cet1Ratio: 0.155 - k * 0.05, lcr: 2.1 },
    })),
    thresholds: catalog.thresholds,
    assumptions: ['Hypothèse renvoyée par le serveur.'],
    limitations: ['Limite renvoyée par le serveur.'],
  };
}
