import type {
  Assessment,
  Comparison,
  LearningSession,
  MissionBriefing,
  MissionSummary,
  SessionState,
  Timeline,
} from '../core/api/learning-api';

/* Test values only: the shapes of the learning API's answers, shared by the tests of both fronts. */

export function briefing(overrides: Partial<MissionBriefing> = {}): MissionBriefing {
  return {
    slug: 'protect-your-capital',
    version: 1,
    title: 'Protect Your Capital',
    level: 'ROOKIE',
    availability: 'IMPLEMENTED',
    summary: 'Keep losses small while the market wobbles.',
    estimatedMinutes: 12,
    competencies: [
      { competency: 'RISK_MANAGEMENT', weight: 0.6 },
      { competency: 'TRADING_EXECUTION', weight: 0.4 },
    ],
    learningOutcomes: ['Use a stop order to cap a loss.'],
    briefing: { context: 'You hold a bank stock before a volatile week.', rules: ['Prices move once per day.'], tips: ['Read the news first.'] },
    currency: 'TND',
    initialCash: 9000,
    initialPositions: [{ symbol: 'AAA', quantity: 100 }],
    steps: 10,
    stepLabel: 'day',
    assets: [
      { symbol: 'AAA', name: 'Alpha Bank', sector: 'Banking' },
      { symbol: 'BBB', name: 'Beta Telecom', sector: 'Telecom' },
    ],
    rules: { allowedOrderTypes: ['MARKET', 'LIMIT', 'STOP'], feeBps: 25, minFee: 0.5, maxPositionWeightPct: 40, allowStressTest: true },
    objectives: [
      { id: 'drawdown', kind: 'MAX_DRAWDOWN', label: 'Keep drawdown under 8 %', required: true },
      { id: 'stop', kind: 'USE_STOP', label: 'Protect a position', required: false },
    ],
    failure: [{ kind: 'MAX_LOSS', limitPct: 15 }],
    scoring: { weights: { risk: 40, decision: 25, reasoning: 20, execution: 15 }, passThreshold: 60 },
    mentorMode: 'GUIDED',
    relatedStorySlug: 'ines-premiere-semaine',
    provenance: 'Fictional deterministic scenario.',
    ...overrides,
  };
}

export function summary(overrides: Partial<MissionSummary> = {}): MissionSummary {
  return {
    slug: 'protect-your-capital',
    version: 1,
    order: 2,
    title: 'Protect Your Capital',
    level: 'ROOKIE',
    availability: 'IMPLEMENTED',
    summary: 'Keep losses small while the market wobbles.',
    estimatedMinutes: 12,
    competencies: [],
    playable: true,
    levelLocked: false,
    relatedStorySlug: null,
    progress: { attempts: 0, passed: false, bestScore: null, activeSessionId: null },
    ...overrides,
  };
}

export const metrics = {
  equity: 10000,
  cash: 9000,
  invested: 1000,
  totalReturnPct: 0,
  realizedPnl: 0,
  unrealizedPnl: -1,
  maxDrawdownPct: 1.2,
  volatilityPct: 0.85,
  var95: 41.6,
  es95: 55,
  varObservations: 20,
  hhi: 0.5,
  effectiveAssets: 2,
  maxWeightPct: 10,
  exposurePct: 10,
  feesPaid: 2.5,
  spreadCost: 1,
  turnover: 1000,
  fills: 1,
  ordersPlaced: 2,
  ordersRejected: 0,
};

export function state(overrides: Partial<SessionState> = {}): SessionState {
  return {
    step: 2,
    steps: 10,
    stepLabel: 'day',
    marketClosed: false,
    status: 'ACTIVE',
    failureReason: null,
    quotes: [
      { symbol: 'AAA', name: 'Alpha Bank', sector: 'Banking', bid: 9.99, ask: 10.01, mid: 10, depth: 1200, spreadBps: 20, changePct: 1.5 },
      { symbol: 'BBB', name: 'Beta Telecom', sector: 'Telecom', bid: 19.98, ask: 20.02, mid: 20, depth: 800, spreadBps: 20, changePct: -0.5 },
    ],
    priceHistory: {
      AAA: [
        { step: -2, mid: 9.5 },
        { step: -1, mid: 9.8 },
        { step: 0, mid: 9.9 },
        { step: 1, mid: 9.85 },
        { step: 2, mid: 10 },
      ],
      BBB: [
        { step: -2, mid: 20.5 },
        { step: 2, mid: 20 },
      ],
    },
    portfolio: {
      cash: 9000,
      reservedCash: 195,
      availableCash: 8805,
      equity: 10000,
      initialEquity: 10000,
      realizedPnl: 0,
      feesPaid: 2.5,
      positions: [{ symbol: 'AAA', quantity: 100, averageCost: 10.01, costBasis: 1001, marketValue: 1000, unrealizedPnl: -1, weightPct: 10 }],
    },
    orders: [
      {
        id: 'o-2',
        seq: 2,
        symbol: 'BBB',
        side: 'BUY',
        type: 'LIMIT',
        quantity: 10,
        filledQuantity: 0,
        averageFillPrice: null,
        limitPrice: 19.5,
        stopPrice: null,
        triggered: false,
        status: 'OPEN',
        statusReason: null,
        createdStep: 2,
        rationale: 'DIVERSIFY',
        confidence: null,
        fees: 0,
      },
      {
        id: 'o-1',
        seq: 1,
        symbol: 'AAA',
        side: 'BUY',
        type: 'MARKET',
        quantity: 100,
        filledQuantity: 100,
        averageFillPrice: 10.01,
        limitPrice: null,
        stopPrice: null,
        triggered: false,
        status: 'FILLED',
        statusReason: null,
        createdStep: 1,
        rationale: 'LONG_TERM_VIEW',
        confidence: null,
        fees: 2.5,
      },
    ],
    news: [{ id: 'n-1', step: 2, kind: 'EARNINGS', sentiment: 'POSITIVE', headline: 'Alpha beats forecasts', body: 'Profit rose 12 %.' }],
    objectives: [{ id: 'drawdown', kind: 'MAX_DRAWDOWN', label: 'Keep drawdown under 8 %', required: true, status: 'ON_TRACK', detail: 'Drawdown 1.2 %' }],
    metrics,
    equityCurve: [
      { step: 0, equity: 10000, exposurePct: 0 },
      { step: 1, equity: 9998, exposurePct: 10 },
      { step: 2, equity: 10000, exposurePct: 10 },
    ],
    stressScenarios: [{ id: 'crash', name: 'Market crash', description: 'Equities fall 20 %.' }],
    stressTests: [],
    hintsUsed: 0,
    ...overrides,
  };
}

export function session(overrides: Partial<LearningSession> = {}, stateOverrides: Partial<SessionState> = {}): LearningSession {
  return {
    id: 's-1',
    kind: 'MISSION',
    status: 'ACTIVE',
    missionSlug: 'protect-your-capital',
    missionVersion: 1,
    parentSessionId: null,
    branchFromSeq: null,
    mentorMode: 'GUIDED',
    assisted: false,
    lastSeq: 2,
    startedAt: '2026-11-10T09:00:00.000Z',
    endedAt: null,
    countsTowardProfile: true,
    mission: briefing(),
    state: state(stateOverrides),
    ...overrides,
  };
}

export function assessment(overrides: Partial<Assessment> = {}): Assessment {
  return {
    engineVersion: 'assessment-1.1',
    missionSlug: 'protect-your-capital',
    total: 72,
    passed: true,
    passThreshold: 60,
    failedByRule: false,
    failureReason: null,
    requiredObjectivesMet: true,
    objectives: [{ id: 'drawdown', kind: 'MAX_DRAWDOWN', label: 'Keep drawdown under 8 %', required: true, status: 'MET', detail: 'Drawdown 3.1 %' }],
    components: [
      { key: 'risk', score: 80, configuredWeight: 40, appliedWeight: 50, evidence: [{ label: 'Drawdown', score: 82.4, detail: 'Max drawdown 3.1 %.' }] },
      { key: 'reasoning', score: null, configuredWeight: 20, appliedWeight: 0, evidence: [{ label: 'Rationales', score: null, detail: 'Not enough orders.' }] },
    ],
    competencyScores: {
      MARKET_UNDERSTANDING: null,
      TRADING_EXECUTION: 64.6,
      RISK_MANAGEMENT: 80,
      DIVERSIFICATION: null,
      STRATEGIC_REASONING: null,
    },
    assisted: true,
    hintsUsed: 2,
    metrics: { ...metrics, equity: 10250, totalReturnPct: 2.5, maxDrawdownPct: 3.1, maxWeightPct: 35 },
    strengths: ['You protected your largest position.'],
    improvements: [],
    calibration: {
      method: 'MARKET_ADJUSTED',
      orders: 3,
      observations: 3,
      minimumOrders: 10,
      interpretable: false,
      meanConfidence: 70,
      hitRate: 66.7,
      brierScore: 0.21,
      signals: [{ id: 'overconfident', orders: 2, detail: 'You rated two orders 90 % sure.' }],
    },
    countsTowardProfile: true,
    ...overrides,
  };
}

export function timeline(overrides: Partial<Timeline> = {}): Timeline {
  return {
    sessionId: 's-1',
    kind: 'MISSION',
    status: 'COMPLETED',
    missionSlug: 'protect-your-capital',
    missionTitle: 'Protect Your Capital',
    canBranch: true,
    decisions: [
      { seq: 1, step: 0, type: 'PLACE_ORDER', summary: 'Achat 100 AAA au marché', rationale: 'LONG_TERM_VIEW', outcome: 'ACCEPTED', at: '2026-11-10T09:01:00.000Z' },
      { seq: 2, step: 1, type: 'REQUEST_HINT', summary: 'Asked the mentor', rationale: null, outcome: 'ACCEPTED', at: '2026-11-10T09:02:00.000Z' },
      { seq: 3, step: 1, type: 'PLACE_ORDER', summary: 'Vente 500 AAA au marché', rationale: 'TAKE_PROFIT', outcome: 'REJECTED', at: '2026-11-10T09:03:00.000Z' },
      { seq: 4, step: 1, type: 'ADVANCE', summary: 'Advance', rationale: null, outcome: 'ACCEPTED', at: '2026-11-10T09:04:00.000Z' },
    ],
    equityCurve: [
      { step: 0, equity: 10000 },
      { step: 10, equity: 10250 },
    ],
    news: [{ id: 'n-1', step: 2, headline: 'Alpha beats forecasts', sentiment: 'POSITIVE' }],
    branches: [
      { id: 'r-1', status: 'ACTIVE', branchFromSeq: 1, startedAt: '2026-11-10T10:00:00.000Z', assessment: null },
      { id: 'r-2', status: 'COMPLETED', branchFromSeq: 3, startedAt: '2026-11-10T11:00:00.000Z', assessment: { total: 65, passed: true } },
    ],
    ...overrides,
  };
}

export function comparison(): Comparison {
  const compared = (id: string, kind: 'MISSION' | 'REPLAY', branchFromSeq: number | null, equity: number) => ({
    id,
    kind,
    status: 'COMPLETED' as const,
    branchFromSeq,
    countsTowardProfile: kind === 'MISSION',
    step: 10,
    decisions: kind === 'MISSION' ? 3 : 1,
    metrics: { ...metrics, equity, totalReturnPct: (equity / 10000 - 1) * 100 },
    assessment: kind === 'MISSION' ? { total: 72, passed: true, components: [] } : null,
    equityCurve: [
      { step: 0, equity: 10000 },
      { step: 10, equity },
    ],
  });
  return {
    missionSlug: 'protect-your-capital',
    missionTitle: 'Protect Your Capital',
    divergenceSeq: 3,
    note: 'Replays use exactly the same market path.',
    sessions: [compared('s-1', 'MISSION', null, 10250), compared('r-3', 'REPLAY', 3, 9800)],
  };
}
