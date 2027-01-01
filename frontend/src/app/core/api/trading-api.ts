import { Injectable, inject } from '@angular/core';
import { rememberInstrumentNames } from '../../shared/instrument-label/instrument-label';
import { ApiClient } from './api-client';

/** Types and endpoints of the trading API. Every price, fill and metric is computed by the server. */

export type AssetClass = 'EQUITY' | 'FUND' | 'BOND' | 'COMMODITY' | 'FX';

/** Is the instrument in this class, by its legal form or by what it exposes to (a commodity fund is both)? */
export function inAssetClass(i: { assetClass: AssetClass; exposure?: AssetClass }, cls: AssetClass): boolean {
  return i.assetClass === cls || i.exposure === cls;
}
export type TradeSide = 'BUY' | 'SELL';
export type TradeOrderType = 'MARKET' | 'LIMIT' | 'STOP' | 'TAKE_PROFIT';
export type TradeOrderStatus = 'OPEN' | 'PARTIALLY_FILLED' | 'FILLED' | 'CANCELLED' | 'REJECTED' | 'EXPIRED';
export type HistoryRange = '1D' | '5D' | '1M' | '3M' | '6M' | 'ALL';

export interface Provenance {
  providerId: string;
  kind: 'FICTIONAL' | 'REPLAY' | 'HISTORICAL' | 'DELAYED' | 'LIVE';
  currency: string;
  description: string;
}

export interface Quote {
  mid: number;
  bid: number;
  ask: number;
  spreadBps: number;
  depth: number;
  /** Observation time (sim bucket start or historical session close). Never rewritten by the client. */
  asOf: string;
  /**
   * Preview confirmation deadline. After this instant the ticket must refresh before submit.
   * For HISTORICAL closes this is a paper-trading confirm TTL — not a claim the observation is live/fresh.
   */
  validUntil: string;
  /** Alias of validUntil for explicit confirm-window semantics. */
  confirmUntil?: string;
  dataKind?: 'FICTIONAL' | 'REPLAY' | 'HISTORICAL';
  freshness?: string;
  observationAsOf?: string;
  priceLabel?: string;
  /** BVMT session replayed at this instant (REPLAY only). */
  replayedSession?: string;
  replayLoop?: number;
  /** BVMT trading phase and thresholds (Règlement de parquet, art. 3 and 8.5); REPLAY only. */
  last?: number;
  phase?: 'CONTINUOUS' | 'AUCTION' | 'CLOSED' | 'RESERVED' | 'SUSPENDED';
  opensAt?: string;
  thresholdLow?: number;
  thresholdHigh?: number;
  staticLow?: number;
  staticHigh?: number;
  /** Order book this portfolio trades against (portfolio quotes only): offers (asks) and bids by price level. */
  book?: OrderBookView;
}

export interface BookLevel {
  price: number;
  quantity: number;
  cumulative: number;
}

export interface OrderBookView {
  /** LATENT: square-root book on the tick grid; FLAT: depth at the best price only. */
  kind: 'LATENT' | 'FLAT';
  asks: BookLevel[];
  bids: BookLevel[];
}

/**
 * Fundamental analysis. A replayed BVMT share: published accounts of the last fiscal year known on the replayed
 * session (`fiscalYear` null when none was out yet), ratios at that session's price. Amounts in dinars.
 */
export interface Fundamentals {
  symbol: string;
  company: string;
  currency: string;
  fiscalYear: number | null;
  sessionDate?: string;
  statements: Record<string, number | null>;
  ratios: Record<string, number | null>;
  priceUsed: number | null;
  history: { fiscalYear: number; revenue: number | null; earnings: number | null }[];
  provenance: { kind: string; description: string };
  limitations: string[];
}

export interface InstrumentView {
  id: string;
  symbol: string;
  name: string;
  assetClass: AssetClass;
  sector: string;
  currency: string;
  status: 'ACTIVE' | 'HALTED';
  priceDecimals: number;
  quantityDecimals: number;
  lotSize: number;
  fees: { feeBps: number; minFee: number };
  fictional: boolean;
  provenance: Provenance;
  quote: Quote | null;
  previousClose: number | null;
  /** Percent, as in the learning API: 2.11 means +2.11 %. */
  changePct: number | null;
  /**
   * What the instrument exposes to: its asset class, except a commodity fund (asset class FUND), exposed to
   * COMMODITY. Filters by exposure show it under both « Fonds » and « Matières premières ».
   */
  exposure?: AssetClass;
  /** For a commodity fund: the commodity (« Or ») and how the fund holds it (« Métal physique »). */
  commodity?: string;
  backing?: string;
  /** TN | US | UNKNOWN when provided by the warehouse-backed API. */
  market?: string;
  tradable?: boolean;
  dataKind?: 'FICTIONAL' | 'REPLAY' | 'HISTORICAL';
  freshness?: string;
  observationAsOf?: string | null;
  priceLabel?: string;
  replayedSession?: string;
  coverage?: { from?: string; to?: string; bars?: number; sourceId?: string; sourceSymbol?: string };
}

export interface MarketStatus {
  provenance: Provenance;
  serverTime: string;
  dataStart: string;
  quotePeriodSeconds: number;
  currentPeriod: { start: string; end: string } | null;
  /** Where the game clock is in the BVMT replay. */
  replay?: { session: string; loop: number; position: number; sessions: number; provenance: Provenance };
  tradingHours: string;
  dataKinds?: string[];
  freshnessPolicy?: Record<string, string>;
  warehouse?: Record<string, unknown>;
  quality?: {
    missingObservationPolicy: string;
    corporateActions: string;
    adjustments: string;
  };
  assetClassConventions?: { assetClass: string; status: string; note: string }[];
}

export interface MarketSnapshot {
  provenance: Provenance;
  asOf: string;
  instruments: InstrumentView[];
  count?: number;
  marketFilter?: string | null;
  /** Replayed markets the operator has closed: no order accepted until they reopen. */
  closedMarkets?: { market: 'TN' | 'FR' | 'US'; open: false; closedAt: string; reason: string }[];
}

export interface CrisisEpisode {
  id: string;
  title: string;
  startDate: string;
  endDate: string;
  summary: string;
  instrumentsHint?: string;
  kind?: string;
  bvmtCoverage?: boolean;
  usCoverage?: boolean;
  series?: {
    sourceId: string;
    sourceSymbol: string;
    bars: number;
    from: string;
    to: string;
    rangePct?: number;
  }[];
}

export interface CrisisEpisodesResponse {
  kind: string;
  note: string;
  episodes: CrisisEpisode[];
}

export interface PriceHistoryPoint {
  at: string;
  mid: number;
  open?: number;
  high?: number;
  low?: number;
  close?: number;
  volume?: number | null;
}

export interface PriceHistory {
  symbol: string;
  range: HistoryRange;
  resolution: string;
  currency: string;
  provenance: Provenance;
  points: PriceHistoryPoint[];
}

/** Every recorded daily bar of a real instrument, oldest first. Never simulated (dataKind HISTORICAL_REPLAY). */
export interface HistoricalReplay {
  symbol: string;
  dataKind: 'HISTORICAL_REPLAY';
  resolution: string;
  currency: string;
  provenance: Provenance;
  source: string | null;
  from: string | null;
  to: string | null;
  count: number;
  /** Requested playback speed ×N (N sessions per second) and the matching delay between bars. */
  speed?: number;
  speeds?: number[];
  intervalMs?: number;
  disclaimer: string;
  points: PriceHistoryPoint[];
}

/** One American symbol at its real price: last IEX trade, the one-tick quote built on it, its age. */
export interface LiveQuote {
  symbol: string;
  last: number;
  bid: number;
  ask: number;
  previousClose: number | null;
  changePct: number | null;
  tradedAt: string;
  ageSeconds: number;
  iexVolume: number;
}

/** The « Direct » room's market: the New York clock and the 31 live quotes (GET /market/live). */
export interface LiveMarket {
  available: boolean;
  source: string;
  refreshSeconds: number;
  clock: { phase: string; open: boolean; nextOpen: string | null; nextClose: string | null } | null;
  quotes: LiveQuote[];
  readAt: string | null;
  error: string | null;
}

export type IndicatorKind = 'SMA' | 'EMA' | 'RSI' | 'MACD' | 'BB';

export interface MacdIndicatorPoint {
  macd: number | null;
  signal: number | null;
  histogram: number | null;
}

export interface BollingerIndicatorPoint {
  mid: number | null;
  upper: number | null;
  lower: number | null;
}

export interface MarketIndicators {
  symbol: string;
  range: HistoryRange | string;
  resolution: string;
  currency: string;
  provenance: Provenance;
  points: PriceHistoryPoint[];
  indicators: {
    SMA?: (number | null)[];
    EMA?: (number | null)[];
    RSI?: (number | null)[];
    MACD?: MacdIndicatorPoint[];
    BB?: BollingerIndicatorPoint[];
  };
  defaults?: Record<string, string>;
}

export interface WatchlistResponse {
  items: { addedAt: string; instrument: InstrumentView }[];
}

export interface PositionView {
  symbol: string;
  name: string;
  assetClass: AssetClass;
  sector: string;
  quantity: number;
  averageCost: number;
  costBasis: number;
  price: number;
  bid: number;
  ask: number;
  marketValue: number;
  unrealizedPnl: number;
  /** Ratio: 0.05 means +5 %. */
  unrealizedPct: number | null;
  /** Ratio of equity. */
  weight: number | null;
  quoteAsOf: string;
}

/** French taxation of a euro account as it stands (absent for a dinar account). */
export interface FrenchTax {
  account: 'PEA' | 'CTO';
  ratePct: number;
  base: number;
  tax: number;
  sessionsHeld?: number;
  sessionsForExemption?: number;
  label: string;
}

export interface PortfolioSummary {
  id: string;
  name: string;
  baseCurrency: string;
  /** CTO: compte-titres; PEA: plan d'épargne en actions (euros only). */
  accountType?: 'CTO' | 'PEA';
  /** The market the account trades: TN (dinars, BVMT), FR (euros, Euronext Paris) or US (dollars, New York). */
  market?: 'TN' | 'FR' | 'US';
  frenchTax?: FrenchTax;
  status: 'ACTIVE' | 'CLOSED';
  version: number;
  createdAt: string;
  asOf: string;
  valuationConvention: string;
  initialCapital: number;
  netContributions: number;
  cash: number;
  reservedCash: number;
  availableCash: number;
  positionsValue: number;
  equity: number;
  profit: number;
  realizedPnl: number;
  unrealizedPnl: number;
  feesPaid: number;
  spreadCost: number;
  maxPositionWeightPct: number;
  openOrders: number;
  positions: PositionView[];
}

export interface Rejection {
  code: string;
  message: string;
}

export interface OrderEvaluation {
  accepted: boolean;
  rejection: Rejection | null;
  referencePrice: number;
  /** {@code fee} includes, on a Paris purchase, the transaction tax (taxe sur les transactions financières). */
  estimate: {
    notional: number;
    fee: number;
    total: number;
    commission?: number;
    transactionTax?: number;
    transactionTaxPct?: number;
    /** Sale of an American share: the SEC's Section 31 fee, and its rate in dollars per million sold. */
    secFee?: number;
    secFeePerMillion?: number;
  };
  executesNow: boolean;
  fillableNow: number;
  availableCash: number;
  held: number;
  equity: number;
  warnings: string[];
}

export interface OrderPreviewResult extends OrderEvaluation {
  portfolioVersion: number;
  quote: Quote & { symbol: string };
  provenance: Provenance;
}

export interface OrderView {
  id: string;
  clientOrderId: string;
  symbol: string | null;
  side: TradeSide;
  type: TradeOrderType;
  quantity: number;
  filledQuantity: number;
  remainingQuantity: number;
  limitPrice: number | null;
  stopPrice: number | null;
  triggered: boolean;
  status: TradeOrderStatus;
  averagePrice: number | null;
  rejectionCode: string | null;
  statusReason: string | null;
  quoteAtSubmission: { mid: number; bid: number; ask: number; asOf: string };
  providerId: string;
  submittedAt: string;
  expiresAt: string | null;
  closedAt: string | null;
}

export interface ExecutionView {
  id: string;
  orderId: string;
  symbol: string | null;
  side: TradeSide;
  quantity: number;
  price: number;
  notional: number;
  fee: number;
  spreadCost: number;
  realizedPnl: number | null;
  cashImpact: number;
  quote: { mid: number; bid: number; ask: number };
  providerId: string;
  executedAt: string;
  recordedAt: string;
}

export interface SubmitOrderResult {
  replayed: boolean;
  order: OrderView;
  executions: ExecutionView[];
  evaluation: OrderEvaluation | null;
  portfolio: PortfolioSummary;
}

export interface OrderTerms {
  symbol: string;
  side: TradeSide;
  type: TradeOrderType;
  quantity: number;
  limitPrice?: number;
  stopPrice?: number;
}

export interface Metric {
  value: number | null;
  unavailableReason: string | null;
  requirement: string;
}

export interface AllocationLine {
  name: string;
  label?: string;
  value: number;
  weight: number | null;
}

/** Where a line's move comes from: its own past, its market (not listed then), a rule, no effect, or nothing known. */
export type ShockBasis = 'OWN' | 'MARKET' | 'RULE' | 'NONE' | 'UNKNOWN';

export interface PortfolioAnalytics {
  portfolioId: string;
  asOf: string;
  currency: string;
  provenance: Provenance;
  valuation: {
    convention: string;
    equity: number;
    cash: number;
    reservedCash: number;
    availableCash: number;
    positionsValue: number;
    /** Options and turbos held, absent when there is none. */
    derivativesValue?: number;
    liquidationValue: number;
    costBasis: number;
    unrealizedPnl: number;
    realizedPnl: number;
    feesPaid: number;
    spreadCost: number;
  };
  reconciliation: {
    description: string;
    equity: number;
    netContributions: number;
    profit: number;
    realizedPnl: number;
    unrealizedPnl: number;
    /** Dividends and coupons received, net of withholding. */
    income?: number;
    difference: number;
    cashLedgerSum: number;
    cashMatchesLedger: boolean;
  };
  allocation: {
    cash: { value: number; weight: number | null };
    byInstrument: AllocationLine[];
    bySector: AllocationLine[];
    byAssetClass: AllocationLine[];
  };
  concentration: { largestWeight: Metric; exposure: Metric; hhi: Metric; effectiveHoldings: Metric };
  performance: { profit: Metric; timeWeightedReturn: Metric; moneyWeightedReturn: Metric; completeDays: number };
  risk: {
    valueAtRisk95: Metric;
    expectedShortfall95: Metric;
    holdingsVolatilityDaily: Metric;
    observations: number;
    realizedVolatilityDaily: Metric;
    realizedVolatilityAnnualized: Metric;
    maxDrawdown: Metric;
    /** What today's positions would have gained or lost on each past session, worst first. */
    simulatedPnl?: number[];
    /** The fall from the highest value so far (0.05 = 5 % below), whose maximum is maxDrawdown. */
    drawdown?: { at: string; value: number }[];
  };
  stress: {
    id: string;
    name: string;
    description: string;
    hypothetical: boolean;
    /** MEASURED: a past fall of the account's market; IMPOSED: a shock a regulation sets. */
    status?: 'MEASURED' | 'IMPOSED';
    impact: number;
    impactPct: number | null;
    equityAfter: number;
    breakdown: { symbol: string; value: number; shockPct: number; impact: number; basis?: ShockBasis }[];
  }[];
  methodology?: {
    horizon: string;
    confidenceLevel: number;
    dataPeriod: string;
    observationFrequency: string;
    currency: string;
    calculationMethod: string;
    assumptions: string[];
    limitations: string[];
    metricSource: Record<string, string>;
    minVarObservations: number;
  };
  riskContributions?: {
    available: boolean;
    basis?: string;
    unavailableReason?: string;
    tailDays?: number;
    byInstrument: {
      symbol: string;
      value: number;
      weight: number | null;
      tailLossContribution: number;
      shareOfTailLoss: number | null;
    }[];
  };
  diversification?: {
    meanPairwiseCorrelation: number | null;
    unavailableReason: string | null;
    pairs: number;
    requirement?: string;
  };
}

export interface RiskSnapshot {
  cash: number;
  positionsValue: number;
  equity: number;
  exposure: number;
  largestWeight: number;
  hhi: number | null;
  effectiveHoldings: number | null;
  maxPositionWeightPct: number | null;
  withinPositionLimit: boolean;
}

export interface PreTradeRiskResult {
  portfolioId: string;
  asOf: string;
  currency: string;
  provenance: Provenance;
  hypothetical: boolean;
  note: string;
  quote: Quote & { symbol: string };
  evaluation: OrderEvaluation;
  current: RiskSnapshot;
  proposed: RiskSnapshot | null;
  delta: {
    cash: number;
    positionsValue: number;
    equity: number;
    exposure: number;
    largestWeight: number;
  } | null;
}

export interface CashEntryView {
  id: string;
  type:
    | 'DEPOSIT'
    | 'WITHDRAWAL'
    | 'BUY'
    | 'SELL'
    | 'DIVIDEND'
    | 'TAX_REFUND'
    | 'OPTION_TRADE'
    | 'OPTION_SETTLEMENT'
    | 'TURBO_TRADE'
    | 'FX_CONVERSION';
  amount: number;
  balanceAfter: number;
  executionId: string | null;
  description: string;
  occurredAt: string;
}

/** One line of the bank statement: an advice the bank received from the courtier and booked. */
export interface BankEntryView {
  seq: number;
  adviceId: string;
  kind: string;
  amount: number;
  balanceAfter: number;
  label: string;
  valueAt: string;
  recordedAt: string;
}

/** The cash account the bank holds for one compte-titres, and the courtier's own cash to compare. */
export interface BankStatement {
  opened: boolean;
  currency?: string;
  openedAt?: string;
  balance: number;
  entries: BankEntryView[];
  portfolioCash: number;
}

/** Where a parameter of the exchange desk comes from: measured on data, imposed by a rule, or a design choice. */
export type FxRuleStatus = 'MEASURED' | 'IMPOSED' | 'DESIGN';

/** One pair of the day as the bank quotes it: the BCT average rate, the bank's bid and ask. */
export interface FxPair {
  pair: string;
  mid: number;
  bid: number;
  ask: number;
}

/** One conversion between two of the holder's accounts, seen from one of them. */
export interface FxConversionView {
  id: string;
  direction: 'OUT' | 'IN';
  fromPortfolioId: string;
  toPortfolioId: string;
  from: string;
  to: string;
  debited: number;
  commission: number;
  credited: number;
  midRate: number;
  appliedRate: number;
  fixingDate: string;
  occurredAt: string;
}

/** The bank's exchange desk for one account: the day's rates, the rules behind them, its conversions. */
export interface FxDesk {
  currency: string;
  available: boolean;
  fixing?: { date: string; source: string; pairs: FxPair[] };
  conversions: FxConversionView[];
  rules: { label: string; value: string; status: FxRuleStatus; source: string }[];
}

/** What a conversion would debit and credit, at the fixing of the day. */
export interface FxQuote {
  fromPortfolioId: string;
  toPortfolioId: string;
  from: string;
  to: string;
  fixingDate: string;
  midRate: number;
  appliedRate: number;
  rateText: string;
  debited: number;
  commission: number;
  spreadCost: number;
  credited: number;
  availableCash: number;
  /** Why this conversion would be refused (a young PEA, a contribution limit, not enough cash), or null. */
  refusal?: string | null;
}

export interface EquityHistory {
  convention: string;
  points: { at: string; equity: number; netContributions: number; current: boolean }[];
}

export const ORDER_STATUS_LABEL: Record<TradeOrderStatus, string> = {
  OPEN: 'En cours',
  PARTIALLY_FILLED: 'Partiellement exécuté · en cours',
  FILLED: 'Exécuté',
  CANCELLED: 'Annulé',
  REJECTED: 'Rejeté',
  EXPIRED: 'Expiré',
};

/** How the game uses a rule: applied, applied in the rooms only, stated but not applied, or planned. */
export type RuleStatus = 'APPLIED' | 'ROOMS' | 'NOT_APPLIED' | 'PLANNED';

export interface RuleCell {
  rule: string;
  game: string;
  status: RuleStatus;
  source: string;
}

export interface RulesRow {
  id: string;
  topic: string;
  tn: RuleCell;
  fr: RuleCell;
  us: RuleCell;
}

export interface MarketRulesPanel {
  markets: { id: 'TN' | 'FR' | 'US'; name: string; currency: string; data: string }[];
  rows: RulesRow[];
}

/** A BTA line at the replayed session (GET /market/bonds). Prices per bond in DT; clean price in % of the capital owed. */
export interface BondLine {
  symbol: string;
  name: string;
  couponRatePct: number;
  maturity: string;
  accrualStart: string | null;
  tradableFrom: string;
  terms: 'OFFICIAL' | 'MEASURED' | string;
  termsSource: string;
  quoted: boolean;
  reason?: string;
  session?: string;
  settlement?: string;
  curveDate?: string;
  cleanPct?: number;
  accrued?: number;
  dirty?: number;
  bid?: number | null;
  ask?: number | null;
  yieldPct?: number;
  modifiedDuration?: number;
  convexity?: number;
  nextCoupon?: string;
  nextCouponAmount?: number;
  outstanding?: number;
}

export interface BondRule {
  label: string;
  value: string;
  status: FxRuleStatus;
  source: string;
}

export interface BondsPanel {
  session?: string;
  lines: BondLine[];
  rules: BondRule[];
}

@Injectable({ providedIn: 'root' })
export class MarketApi {
  private readonly api = inject(ApiClient);

  /** The rules of Tunis, Paris and the American markets side by side, with their sources. */
  rules(): Promise<MarketRulesPanel> {
    return this.api.request<MarketRulesPanel>('/market/rules', { method: 'GET' });
  }

  status(): Promise<MarketStatus> {
    return this.api.request<MarketStatus>('/market/status', { method: 'GET' });
  }

  /** The BTA lines priced on the official curve of the replayed session, with the model's rules. */
  bonds(): Promise<BondsPanel> {
    return this.api.request<BondsPanel>('/market/bonds', { method: 'GET' });
  }

  /** Without `fictional: 'include'`, the teaching instruments (CTB, MDX…) are left out: the desk trades the real market. */
  instruments(
    query: { q?: string; assetClass?: AssetClass; market?: string; fictional?: 'include' } = {},
  ): Promise<MarketSnapshot> {
    const params = new URLSearchParams();
    if (query.q) params.set('q', query.q);
    if (query.assetClass) params.set('assetClass', query.assetClass);
    if (query.market) params.set('market', query.market);
    if (query.fictional) params.set('fictional', query.fictional);
    const suffix = params.size ? `?${params.toString()}` : '';
    return this.api.request<MarketSnapshot>(`/market/instruments${suffix}`, { method: 'GET' }).then((snapshot) => {
      rememberInstrumentNames(snapshot.instruments);
      return snapshot;
    });
  }

  crises(): Promise<CrisisEpisodesResponse> {
    return this.api.request<CrisisEpisodesResponse>('/market/crises', { method: 'GET' });
  }

  instrument(symbol: string): Promise<InstrumentView> {
    return this.api.request<InstrumentView>(`/market/instruments/${encodeURIComponent(symbol)}`, { method: 'GET' }).then(
      (view) => {
        rememberInstrumentNames([view]);
        return view;
      },
    );
  }

  /** Real recorded sessions for an accelerated replay (refused with 422 for fictional instruments). */
  replay(symbol: string, from?: string): Promise<HistoricalReplay> {
    const query = from ? `?from=${encodeURIComponent(from)}` : '';
    return this.api.request<HistoricalReplay>(`/market/instruments/${encodeURIComponent(symbol)}/replay${query}`, {
      method: 'GET',
    });
  }

  /** The American shares at their real price and the New York market's clock (the « Direct » room). */
  live(): Promise<LiveMarket> {
    return this.api.request<LiveMarket>('/market/live', { method: 'GET' });
  }

  history(symbol: string, range: HistoryRange): Promise<PriceHistory> {
    return this.api.request<PriceHistory>(`/market/instruments/${encodeURIComponent(symbol)}/history?range=${range}`, {
      method: 'GET',
    });
  }

  indicators(symbol: string, range: HistoryRange, kinds: IndicatorKind[]): Promise<MarketIndicators> {
    const kindsParam = kinds.join(',');
    return this.api.request<MarketIndicators>(
      `/market/instruments/${encodeURIComponent(symbol)}/indicators?range=${range}&kinds=${encodeURIComponent(kindsParam)}`,
      { method: 'GET' },
    );
  }

  fundamentals(symbol: string): Promise<Fundamentals> {
    return this.api.request(`/market/instruments/${encodeURIComponent(symbol)}/fundamentals`, { method: 'GET' });
  }

  watchlist(): Promise<WatchlistResponse> {
    return this.api.request<WatchlistResponse>('/market/watchlist', { method: 'GET' });
  }

  watch(symbol: string): Promise<WatchlistResponse> {
    return this.api.request<WatchlistResponse>(`/market/watchlist/${encodeURIComponent(symbol)}`, { method: 'PUT' });
  }

  unwatch(symbol: string): Promise<WatchlistResponse> {
    return this.api.request<WatchlistResponse>(`/market/watchlist/${encodeURIComponent(symbol)}`, { method: 'DELETE' });
  }
}

@Injectable({ providedIn: 'root' })
export class PortfolioApi {
  private readonly api = inject(ApiClient);

  list(): Promise<{ portfolios: PortfolioSummary[] }> {
    return this.api.request('/portfolios', { method: 'GET' });
  }

  create(input: {
    name: string;
    initialCapital: number;
    maxPositionWeightPct?: number;
    currency?: 'TND' | 'EUR' | 'USD';
    accountType?: 'CTO' | 'PEA';
  }): Promise<PortfolioSummary> {
    return this.api.request('/portfolios', { method: 'POST', body: input });
  }

  get(id: string): Promise<PortfolioSummary> {
    return this.api.request(`/portfolios/${id}`, { method: 'GET' });
  }

  /** The quote this portfolio trades on: its own footprint and reservations applied (same as the order preview). */
  quote(id: string, symbol: string): Promise<Quote & { symbol: string }> {
    return this.api.request(`/portfolios/${id}/quotes/${encodeURIComponent(symbol)}`, { method: 'GET' });
  }

  preview(id: string, terms: OrderTerms): Promise<OrderPreviewResult> {
    return this.api.request(`/portfolios/${id}/orders/preview`, { method: 'POST', body: terms });
  }

  submit(
    id: string,
    input: OrderTerms & { clientOrderId: string; expectedVersion: number; quoteAsOf: string },
  ): Promise<SubmitOrderResult> {
    return this.api.request(`/portfolios/${id}/orders`, { method: 'POST', body: input });
  }

  cancel(id: string, orderId: string): Promise<{ order: OrderView; portfolio: PortfolioSummary }> {
    return this.api.request(`/portfolios/${id}/orders/${orderId}/cancel`, { method: 'POST' });
  }

  orders(id: string, status: 'open' | 'closed' | 'all' = 'all', limit = 100): Promise<{ portfolioVersion: number; orders: OrderView[] }> {
    return this.api.request(`/portfolios/${id}/orders?status=${status}&limit=${limit}`, { method: 'GET' });
  }

  executions(id: string, limit = 100): Promise<{ executions: ExecutionView[] }> {
    return this.api.request(`/portfolios/${id}/executions?limit=${limit}`, { method: 'GET' });
  }

  cashEntries(id: string, limit = 100): Promise<{ entries: CashEntryView[] }> {
    return this.api.request(`/portfolios/${id}/cash-entries?limit=${limit}`, { method: 'GET' });
  }

  bank(id: string, limit = 100): Promise<BankStatement> {
    return this.api.request(`/portfolios/${id}/bank?limit=${limit}`, { method: 'GET' });
  }

  exchangeDesk(id: string): Promise<FxDesk> {
    return this.api.request(`/portfolios/${id}/fx`, { method: 'GET' });
  }

  exchangeQuote(id: string, toPortfolioId: string, amount: number): Promise<FxQuote> {
    const q = new URLSearchParams({ toPortfolioId, amount: String(amount) });
    return this.api.request(`/portfolios/${id}/fx/quote?${q.toString()}`, { method: 'GET' });
  }

  exchange(
    id: string,
    input: { toPortfolioId: string; amount: number; fixingDate: string; expectedVersion: number },
  ): Promise<FxQuote & { conversion: FxConversionView; portfolio: PortfolioSummary }> {
    return this.api.request(`/portfolios/${id}/fx`, { method: 'POST', body: input });
  }

  cashFlow(id: string, input: { type: 'DEPOSIT' | 'WITHDRAWAL'; amount: number; expectedVersion: number }): Promise<PortfolioSummary> {
    return this.api.request(`/portfolios/${id}/cash-flows`, { method: 'POST', body: input });
  }

  analytics(id: string): Promise<PortfolioAnalytics> {
    return this.api.request(`/portfolios/${id}/analytics`, { method: 'GET' });
  }

  preTradeRisk(id: string, terms: OrderTerms): Promise<PreTradeRiskResult> {
    return this.api.request(`/portfolios/${id}/risk/pretrade`, { method: 'POST', body: terms });
  }

  history(id: string): Promise<EquityHistory> {
    return this.api.request(`/portfolios/${id}/history`, { method: 'GET' });
  }
}

/** A quote of the SPY options market maker: Black-Scholes-Merton price ± measured half-spread (docs/CALIBRATION.md). */
export interface OptionQuote {
  contract: string;
  right: 'CALL' | 'PUT';
  strike: number;
  expiry: string;
  bid: number;
  ask: number;
  mid: number;
  halfSpread: number;
  delta: number;
  /** Per dollar of SPY. */
  gamma: number;
  /** Per volatility point. */
  vega: number;
  /** Per calendar day. */
  theta: number;
  /** Per rate point. */
  rho: number;
  sigma: number;
  days: number;
  tradable: boolean;
  closedReason: string | null;
  asOf: string;
}

export interface OptionInputs {
  session: string;
  eve: string;
  vix9d: number;
  vix: number;
  vix3m: number;
  ivToVix: number;
  dtb3: number;
  rate: number;
  dividends12m: number;
  eveClose: number;
  dividendYield: number;
  multiplier: number;
  commissionPerContract: number;
}

export interface OptionPosition {
  contract: string;
  right: 'CALL' | 'PUT';
  strike: number;
  expiry: string;
  quantity: number;
  averagePrice: number;
  cost: number;
  marketValue: number;
  unrealizedPnl: number;
  quote: OptionQuote | null;
  cover: string | null;
}

export interface OptionChain {
  session: string;
  spot: { symbol: string; price: number; asOf: string; phase: string | null };
  inputs: OptionInputs;
  expiries: { expiry: string; days: number; sigma: number; rows: { strike: number; call: OptionQuote; put: OptionQuote }[] }[];
  positions: OptionPosition[];
  portfolio: PortfolioSummary & {
    optionsValue?: number;
    optionCollateral?: number;
    lockedShares?: number;
  };
}

export interface OptionTradeView {
  id: string;
  kind: 'BUY' | 'SELL' | 'SETTLEMENT';
  contract: string;
  quantity: number;
  price: number;
  premium: number;
  fee: number;
  secFee: number;
  realizedPnl: number;
  spot: number;
  modelPrice: number | null;
  sigma: number | null;
  rate: number | null;
  dividendYield: number | null;
  days: number | null;
  executedAt: string;
}

@Injectable({ providedIn: 'root' })
export class OptionsApi {
  private readonly api = inject(ApiClient);

  chain(portfolioId: string): Promise<OptionChain> {
    return this.api.request(`/portfolios/${portfolioId}/options/chain`, { method: 'GET' });
  }

  book(portfolioId: string): Promise<{ positions: OptionPosition[]; trades: OptionTradeView[] }> {
    return this.api.request(`/portfolios/${portfolioId}/options`, { method: 'GET' });
  }

  trade(
    portfolioId: string,
    input: {
      contract: string;
      side: 'BUY' | 'SELL';
      quantity: number;
      clientOrderId: string;
      expectedVersion: number;
      quoteAsOf: string;
    },
  ): Promise<{ replayed: boolean; trade: OptionTradeView; positions?: OptionPosition[]; portfolio: PortfolioSummary }> {
    return this.api.request(`/portfolios/${portfolioId}/options/trades`, { method: 'POST', body: input });
  }
}

/**
 * A quote of the simulated turbo issuer (docs/CALIBRATION.md, « Turbos sur le CAC 40 »): (S − K)/100 + gap premium,
 * spread 0,01 €. Index levels and strikes in points, prices in euros.
 */
export interface TurboQuote {
  product: string;
  side: 'CALL' | 'PUT';
  issueDate: string;
  initialStrike: number;
  strike: number;
  index: number;
  distance: number;
  intrinsic: number;
  gap: number;
  mid: number;
  bid: number;
  ask: number;
  leverage: number;
  financingRate: number;
  tradable: boolean;
  closedReason: string | null;
  knockedOutAt: string | null;
  asOf: string;
}

export interface TurboPosition {
  product: string;
  side: 'CALL' | 'PUT';
  quantity: number;
  averagePrice: number;
  cost: number;
  marketValue: number;
  unrealizedPnl: number;
  change: number | null;
  alertedThreshold: number;
  openedAt: string;
  quote: TurboQuote | null;
}

export interface TurboRange {
  session: string;
  side: 'CALL' | 'PUT';
  index: number;
  open: number;
  asOf: string;
  rules: {
    parity: number;
    spread: number;
    grid: number;
    minDistance: number;
    maxDistance: number;
    margin: number;
    estr: number;
    feeBps: number;
    minFee: number;
  };
  products: TurboQuote[];
  positions: TurboPosition[];
  portfolio: PortfolioSummary & { turbosValue?: number; turboPositions?: number };
}

export interface TurboTradeView {
  id: string;
  kind: 'BUY' | 'SELL' | 'KNOCK_OUT';
  product: string;
  side: 'CALL' | 'PUT';
  quantity: number;
  price: number;
  amount: number;
  fee: number;
  realizedPnl: number;
  index: number;
  strike: number;
  gap: number | null;
  financingRate: number | null;
  executedAt: string;
}

/** A notice of article 62 § 2 of Regulation (EU) 2017/565: a position lost a multiple of 10 % of its initial value. */
export interface TurboAlert {
  id: string;
  product: string;
  threshold: number;
  lossPct: number;
  initial: number;
  value: number;
  index: number;
  crossedAt: string;
}

@Injectable({ providedIn: 'root' })
export class TurbosApi {
  private readonly api = inject(ApiClient);

  range(portfolioId: string, side: 'CALL' | 'PUT'): Promise<TurboRange> {
    return this.api.request(`/portfolios/${portfolioId}/turbos/range?side=${side}`, { method: 'GET' });
  }

  book(
    portfolioId: string,
  ): Promise<{ positions: TurboPosition[]; trades: TurboTradeView[]; alerts: TurboAlert[]; portfolio: PortfolioSummary }> {
    return this.api.request(`/portfolios/${portfolioId}/turbos`, { method: 'GET' });
  }

  trade(
    portfolioId: string,
    input: {
      product: string;
      side: 'BUY' | 'SELL';
      quantity: number;
      clientOrderId: string;
      expectedVersion: number;
      quoteAsOf: string;
    },
  ): Promise<{ replayed: boolean; trade: TurboTradeView; positions?: TurboPosition[]; portfolio: PortfolioSummary }> {
    return this.api.request(`/portfolios/${portfolioId}/turbos/trades`, { method: 'POST', body: input });
  }
}

const ACTIVE_PORTFOLIO_KEY = 'pif.activePortfolioId';

/** Remembers which portfolio the desk shows. Only an id, never balances or credentials. */
export function rememberPortfolio(id: string | null): void {
  try {
    if (id) window.localStorage.setItem(ACTIVE_PORTFOLIO_KEY, id);
    else window.localStorage.removeItem(ACTIVE_PORTFOLIO_KEY);
  } catch {
    /* storage unavailable: the desk falls back to the first portfolio */
  }
}

export function rememberedPortfolio(): string | null {
  try {
    return window.localStorage.getItem(ACTIVE_PORTFOLIO_KEY);
  } catch {
    return null;
  }
}
