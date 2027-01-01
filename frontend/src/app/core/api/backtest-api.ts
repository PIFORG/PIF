import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';
import type { Provenance } from './trading-api';

export type BacktestStrategyId = 'BUY_AND_HOLD' | 'MA_CROSSOVER' | 'PERIODIC_REBALANCE';
export type BacktestMarket = 'TN' | 'FR' | 'US';

export interface BacktestRunRequest {
  strategy: BacktestStrategyId;
  symbols: string[];
  start: string;
  end: string;
  /** Whole numbers of sessions. */
  params: { shortPeriod?: number; longPeriod?: number; rebalanceEvery?: number };
  initialCash: number;
}

/** The sessions a backtest may use on a market: from the first usable one to the last close already shown. */
export interface BacktestPeriod {
  market: BacktestMarket;
  from: string;
  to: string;
  sessions: number;
}

/** Fractions (0.05 is 5 %); null when the period is too short for the measure. */
export interface BacktestMetrics {
  sessions: number;
  totalReturn: number;
  annualizedReturn: number | null;
  volatility: number | null;
  sharpe: number | null;
  sharpeStandardError: number | null;
  maxDrawdown: number;
  sales: number;
  winningSales: number;
}

export interface BacktestTrade {
  date: string;
  symbol: string;
  side: 'BUY' | 'SELL';
  quantity: number;
  price: number;
  fee: number;
  impactCost: number;
  /** A sale's gain against the average purchase cost, fees included; null for a purchase. */
  gain: number | null;
}

export interface BacktestResult {
  provenance: Provenance;
  assumptions: string[];
  strategy: BacktestStrategyId;
  symbols: string[];
  market: BacktestMarket;
  currency: string;
  start: string;
  end: string;
  initialCash: number;
  finalEquity: number;
  params: BacktestRunRequest['params'];
  metrics: BacktestMetrics;
  /** Buying once and holding the same shares, with the same costs; null when that is the strategy tested. */
  reference: BacktestMetrics | null;
  fees: number;
  impactCost: number;
  dividends: number;
  curve: { date: string; equity: number; drawdown: number; reference: number | null }[];
  trades: BacktestTrade[];
}

export const BACKTEST_STRATEGIES: { id: BacktestStrategyId; label: string; hint: string }[] = [
  { id: 'BUY_AND_HOLD', label: 'Acheter et conserver', hint: 'On achète une fois, à parts égales, puis on ne touche plus à rien.' },
  {
    id: 'MA_CROSSOVER',
    label: 'Croisement de moyennes',
    hint: 'On détient un titre tant que son cours moyen récent dépasse son cours moyen long. Sinon, on reste en cash.',
  },
  { id: 'PERIODIC_REBALANCE', label: 'Rééquilibrage périodique', hint: 'On remet plusieurs titres à parts égales, à intervalle fixe.' },
];

@Injectable({ providedIn: 'root' })
export class BacktestApi {
  private readonly api = inject(ApiClient);

  strategies(): Promise<{
    strategies: { id: string; title: string; description: string }[];
    markets: BacktestPeriod[];
    note: string;
  }> {
    return this.api.request('/backtests/strategies', { method: 'GET' });
  }

  run(body: BacktestRunRequest): Promise<BacktestResult> {
    return this.api.request<BacktestResult>('/backtests/run', { method: 'POST', body });
  }
}
