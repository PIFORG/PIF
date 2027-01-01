import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';

export type AiMarketCode = 'TN' | 'FR' | 'US';

/** Where a market stands in the game: the session played now, the last close known, the model in use. */
export interface AiGameContext {
  market: AiMarketCode;
  marketLabel: string;
  gameDate: string | null;
  lastClose: string | null;
  modelYear: number | null;
  available: boolean;
  reason: string | null;
}

export interface AiOverview extends AiGameContext {
  title: string;
  disclaimer: string;
  models: { id: string; title: string; testR2: number | null }[];
  markets: { id: AiMarketCode; label: string; currency: string }[];
  capabilities: string[];
}

/** Scores of a model on samples it never learned from. */
export interface AiScores {
  n: number;
  rmse?: number;
  mae?: number;
  r2?: number;
  r2OutOfSample?: number | null;
  hitRate?: number | null;
  upShare?: number | null;
  majorityHitRate?: number | null;
  ic?: number | null;
  icT?: number | null;
  icSessions?: number;
}

export interface AiWalkForwardRow extends AiScores {
  year: number;
  trainFrom: string;
  trainTo: string;
}

export interface AiPrediction {
  symbol: string;
  ticker: string;
  name: string;
  predictionGbm: number;
  predictionLinear: number;
  /** Tone of the share's real news known at the last close (New York only), with their count. */
  newsTone?: number;
  newsCount?: number;
}

export interface AiPredictions extends AiGameContext {
  predictions: AiPrediction[];
  note: string;
}

export interface AiInsight {
  id: string;
  kind: string;
  title: string;
  detail: string;
  confidence: number;
  modelId: string | null;
  hasExplanation: boolean;
  day?: string;
}

/** A real headline and its Loughran-McDonald tone. */
export interface AiHeadline {
  headline: string;
  tickers?: string[];
  publishedAt?: string;
  url?: string | null;
  score: number;
  label: 'POSITIF' | 'NEGATIF' | 'NEUTRE';
  tokens: string[];
  source: string;
  note: string;
}

export interface AiSentimentScores {
  sessions: number;
  ic: number | null;
  icT: number | null;
}

/** The real news known at the last close of the game, and what their tone was measured to be worth. */
export interface AiSentiment extends AiGameContext {
  available: boolean;
  summary: string;
  method: string;
  coverage?: { from: string; to: string };
  headlines?: AiHeadline[];
  lastSession?: { ticker: string; tone: number; count: number }[];
  measure?: {
    observations: number;
    sameSession: AiSentimentScores;
    nextSession: AiSentimentScores;
  };
  predictsNextSession?: boolean;
  verdict?: string;
}

export interface AiInsightsResponse {
  insights: AiInsight[];
  sentimentFeed: AiHeadline[];
  agent: { action: string; confidence: number; predictedReturn: number; rationale: string; humanInTheLoop: boolean };
  disclaimer: string;
}

export interface AiExplanation {
  insightId: string;
  symbol?: string;
  modelId: string;
  method: string;
  prediction: number;
  baseline: number;
  sumContributions: number;
  identityCheck: boolean;
  contributions: { feature: string; value: number; contribution: number; direction: string }[];
  summary: string;
  limitations: string[];
}

export interface AiModelCard extends AiGameContext {
  id: string;
  title: string;
  method: string;
  dataProvenance: string;
  split: { train: number; validation: number; test: number; protocol: string };
  metrics: {
    train: AiScores;
    validation: AiScores;
    test: AiScores;
    baselineMeanTest: AiScores;
  };
  walkForward: AiWalkForwardRow[];
  globalImportance: { feature: string; importanceMean: number; importanceStd: number }[];
  limitations: string[];
}

export type AiModelId = 'market-return-gbm' | 'market-return-linear';

/** One of the six variables of a share: its value, its Shapley contribution, and the model's answer along its range. */
export interface AiVariable {
  feature: string;
  value: number;
  actual: number;
  average: number;
  contribution: number;
  min: number;
  max: number;
  curve: number[];
}

/** Why a model expects this return of a share; `prediction` follows the values asked, `actualPrediction` the real ones. */
export interface AiShareExplanation extends AiGameContext {
  modelId: AiModelId;
  symbol: string;
  ticker: string;
  name: string;
  prediction: number;
  actualPrediction: number;
  baseline: number;
  variables: AiVariable[];
}

/** One strategy's year in the replay: the agent or a reference, with the same prices and costs. */
export interface AgentStrategyResult {
  id: 'agent' | 'buy-and-hold' | 'moving-average';
  label: string;
  sessions: number;
  finalEquity: number;
  totalReturn: number;
  volatility: number;
  sharpe: number | null;
  maxDrawdown: number;
  trades: number;
  turnover: number;
  fees: number;
  impact: number;
  dividends: number;
  curve: { date: string; equity: number }[];
}

export interface AgentDecision {
  ticker: string;
  name: string;
  action: 'ACHETER' | 'VENDRE' | 'CONSERVER' | 'ATTENDRE';
  expected: number;
  threshold: number;
  reason: string;
  contributions?: { feature: string; contribution: number }[];
  news?: { tone: number; count: number; latest: string };
}

export interface AgentReport {
  market: AiMarketCode;
  marketLabel: string;
  currency: string;
  gameDate: string;
  lastClose: string;
  capital: number;
  rules: { maxLines: number; entry: string; exit: string; execution: string; references: string[] };
  decisions: AgentDecision[];
  yearToDate: {
    year: number;
    from?: string;
    to?: string;
    strategies: AgentStrategyResult[];
    positions?: { ticker: string; quantity: number; value: number }[];
    journal?: {
      date: string;
      ticker: string;
      side: 'BUY' | 'SELL';
      quantity: number;
      price: number;
      fees: number;
      impact: number;
      reason: string;
    }[];
  };
  pastYears: { year: number; strategies: AgentStrategyResult[] }[];
  note: string;
}

/** Une fenêtre de l'étude d'événement autour des nouvelles (rendements anormaux, en fraction). */
export interface NewsWindowStat {
  label: string;
  mean: number;
  t: number | null;
  p: number | null;
  sessions: number;
  shareAbove: number;
  shareAboveInterval: { lower: number; upper: number };
}

export type NewsWindowKey = 'BEFORE' | 'SESSION' | 'NEXT' | 'AFTER';
export type NewsToneKey = 'POSITIVE' | 'NEGATIVE' | 'NEUTRAL';

export interface NewsToneGroup {
  events: number;
  windows?: Record<NewsWindowKey, NewsWindowStat>;
  /** Rendement anormal cumulé moyen de la séance −5 à chaque séance jusqu'à +5 (11 points). */
  path?: number[];
}

export type NewsGap = { events: number } & Partial<Record<NewsWindowKey, { label: string; gap: number; p: number }>>;

export interface NewsReaction {
  market: AiMarketCode;
  marketLabel: string;
  method: string;
  scope: string;
  available: boolean;
  summary?: string;
  lastSession?: string;
  events?: number;
  sessions?: number;
  from?: string;
  to?: string;
  byTone?: Record<NewsToneKey, NewsToneGroup>;
  gap?: NewsGap;
  gapOutsideSession?: NewsGap;
  eventsOutsideSession?: number;
  extreme?: { withNews: number | null; withNewsCount: number; withoutNews: number | null; withoutNewsCount: number; z?: number | null; p?: number | null };
  neutralShare?: number | null;
}

@Injectable({ providedIn: 'root' })
export class AiApi {
  private readonly api = inject(ApiClient);

  overview(market: AiMarketCode = 'TN'): Promise<AiOverview> {
    return this.api.request(`/ai?market=${market}`, { method: 'GET' });
  }

  insights(market: AiMarketCode = 'TN'): Promise<AiInsightsResponse> {
    return this.api.request(`/ai/insights?market=${market}`, { method: 'GET' });
  }

  explanation(id: string, market: AiMarketCode = 'TN'): Promise<AiExplanation> {
    return this.api.request(`/ai/insights/${encodeURIComponent(id)}/explanation?market=${market}`, { method: 'GET' });
  }

  model(id: string, market: AiMarketCode = 'TN'): Promise<AiModelCard> {
    return this.api.request(`/ai/models/${encodeURIComponent(id)}?market=${market}`, { method: 'GET' });
  }

  importance(
    id: string,
    market: AiMarketCode = 'TN',
  ): Promise<{ modelId: string; features: AiModelCard['globalImportance']; note: string }> {
    return this.api.request(`/ai/models/${encodeURIComponent(id)}/importance?market=${market}`, { method: 'GET' });
  }

  sentiment(market: AiMarketCode = 'TN'): Promise<AiSentiment> {
    return this.api.request(`/ai/sentiment?market=${market}`, { method: 'GET' });
  }

  newsReaction(market: AiMarketCode = 'US'): Promise<NewsReaction> {
    return this.api.request(`/ai/news-reaction?market=${market}`, { method: 'GET' });
  }

  /** Read-only: `x` asks "what if the variables were these", in the order of the answer's variables. */
  explainShare(symbol: string, market: AiMarketCode, model: AiModelId, x?: number[]): Promise<AiShareExplanation> {
    const moved = x ? `&x=${x.join(',')}` : '';
    return this.api.request(`/ai/predictions/${encodeURIComponent(symbol)}/explanation?market=${market}&model=${model}${moved}`, { method: 'GET' });
  }

  agent(market: AiMarketCode = 'TN'): Promise<AgentReport> {
    return this.api.request(`/ai/agent?market=${market}`, { method: 'GET' });
  }

  predictions(market: AiMarketCode = 'TN'): Promise<AiPredictions> {
    return this.api.request(`/ai/predictions/latest?market=${market}`, { method: 'GET' });
  }
}
