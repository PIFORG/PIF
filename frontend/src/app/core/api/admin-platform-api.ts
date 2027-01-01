import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';

@Injectable({ providedIn: 'root' })
export class AdminPlatformApi {
  private readonly api = inject(ApiClient);

  supervision(): Promise<{
    title: string;
    modules: { id: string; label: string; status: string }[];
    note: string;
    stats?: Record<string, unknown>;
    simulation?: Record<string, unknown>;
  }> {
    return this.api.request('/admin/platform/supervision', { method: 'GET' });
  }

  /** `query` narrows the instruments by code or name, among all of them. */
  markets(query = ''): Promise<{
    instruments: Record<string, unknown>[];
    provider: string;
    description: string;
    writable?: boolean;
  }> {
    return this.api.request(`/admin/platform/markets${query.trim() ? `?q=${encodeURIComponent(query.trim())}` : ''}`, { method: 'GET' });
  }

  setInstrumentStatus(symbol: string, status: 'ACTIVE' | 'HALTED'): Promise<{ symbol: string; status: string }> {
    return this.api.request(`/admin/platform/markets/${encodeURIComponent(symbol)}/status`, {
      method: 'PATCH',
      body: { status },
    });
  }

  learning(): Promise<{
    missions: { slug: string; title: string; level: string; availability: string; adminDisabled?: boolean }[];
    stats: Record<string, number>;
    progression?: Record<string, unknown>;
  }> {
    return this.api.request('/admin/platform/learning', { method: 'GET' });
  }

  setMissionDisabled(slug: string, disabled: boolean): Promise<{ slug: string; adminDisabled: boolean }> {
    return this.api.request(`/admin/platform/learning/${encodeURIComponent(slug)}`, {
      method: 'PATCH',
      body: { disabled },
    });
  }

  ai(): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/ai', { method: 'GET' });
  }

  setAiDisabled(modelId: string, disabled: boolean): Promise<{ modelId: string; adminDisabled: boolean }> {
    return this.api.request(`/admin/platform/ai/${encodeURIComponent(modelId)}`, {
      method: 'PATCH',
      body: { disabled },
    });
  }

  stress(): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/stress', { method: 'GET' });
  }

  setStressDisabled(presetId: string, disabled: boolean): Promise<{ presetId: string; adminDisabled: boolean }> {
    return this.api.request(`/admin/platform/stress/${encodeURIComponent(presetId)}`, {
      method: 'PATCH',
      body: { disabled },
    });
  }

  news(): Promise<{
    items: { id?: string; title: string; publishedAt: string; symbol: string | null; provenance: string; adminManaged?: boolean }[];
    source: { description: string };
  }> {
    return this.api.request('/admin/platform/news', { method: 'GET' });
  }

  publishNews(body: { title: string; summary?: string; symbol?: string; sector?: string }): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/news', { method: 'POST', body });
  }

  deleteNews(id: string): Promise<{ id: string; deleted: boolean }> {
    return this.api.request(`/admin/platform/news/${encodeURIComponent(id)}`, { method: 'DELETE' });
  }

  actuarial(): Promise<{ title: string; modules: { id: string; label: string; status: string }[]; note: string }> {
    return this.api.request('/admin/platform/actuarial', { method: 'GET' });
  }

  challenges(): Promise<{ challenges: { id: string; title: string; open?: boolean; startingCapital?: number }[]; note?: string }> {
    return this.api.request('/admin/platform/challenges', { method: 'GET' });
  }

  createChallenge(body: { title: string; description?: string; startingCapital?: number }): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/challenges', { method: 'POST', body });
  }

  simulation(): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/simulation', { method: 'GET' });
  }

  updateSimulation(body: { newsPaused?: boolean }): Promise<Record<string, unknown>> {
    return this.api.request('/admin/platform/simulation', { method: 'PATCH', body });
  }

  /** Job journal, data freshness per market and alerts; read-only. */
  operations(): Promise<Operations> {
    return this.api.request('/admin/platform/operations', { method: 'GET' });
  }

  /** Players' performance, read-only, under pseudonyms. */
  players(): Promise<PlayersPerformance> {
    return this.api.request('/admin/platform/players', { method: 'GET' });
  }

  /** CSV export of the same table; the server writes the export to the audit log. */
  exportPlayers(): Promise<{ fileName: string; csv: string }> {
    return this.api.request('/admin/platform/players/export', { method: 'POST' });
  }

  /** State of the three replayed markets, the latest decisions and the rules they follow. */
  sessions(): Promise<MarketSessions> {
    return this.api.request('/admin/platform/sessions', { method: 'GET' });
  }

  /** Close or reopen a replayed market: the reason is shown to players; the password is asked again. */
  decideSession(
    market: MarketCode,
    body: { action: 'CLOSE' | 'OPEN'; reason: string; password: string; totpCode?: string },
  ): Promise<MarketSessions> {
    return this.api.request(`/admin/platform/sessions/${market}`, { method: 'POST', body });
  }
}

export type MarketCode = 'TN' | 'FR' | 'US';

export interface MarketSessionState {
  market: MarketCode;
  open: boolean;
  closedAt?: string;
  reason?: string;
}

export interface MarketSessions {
  markets: MarketSessionState[];
  history: { market: MarketCode; action: 'CLOSE' | 'OPEN'; reason: string; actorId: string; at: string }[];
  rules: string[];
}

export interface PlayerPerformanceRow {
  player: string;
  portfolioRef: string;
  kind: 'DESK' | 'ROOM';
  currency: string;
  initialCapital: number;
  netContributions: number;
  lastValuation: number | null;
  valuedAt: string | null;
  profit: number | null;
  timeWeightedReturn: number | null;
  maxDrawdown: number | null;
  realizedPnl: number;
  feesPaid: number;
  orders: number;
  rejectedOrders: number;
  executions: number;
  lastTrade: string | null;
  lastActiveAt: string | null;
}

export interface PlayersPerformance {
  asOf: string;
  players: PlayerPerformanceRow[];
  method: string[];
}

export interface OpsAlert {
  level: 'CRITICAL' | 'WARNING' | 'INFO';
  code: string;
  title: string;
  detail: string;
  threshold: string;
}

export interface OpsJobRun {
  job: string;
  trigger: 'SCHEDULED' | 'STARTUP' | 'MANUAL';
  startedAt: string;
  durationMs: number;
  status: 'SUCCESS' | 'PARTIAL' | 'FAILURE' | 'SKIPPED';
  read: number | null;
  written: number | null;
  rejected: number | null;
  message: string | null;
}

export interface OpsFreshness {
  market: string;
  label: string;
  replayedSession?: string | null;
  firstStored?: string | null;
  lastStored?: string | null;
  storedSessions?: number;
  lastImport?: string | null;
  closedByOperator?: boolean;
  configured?: boolean;
  lastTrade?: string | null;
  readAt?: string | null;
  phase?: string | null;
  lastError?: string | null;
  lastCollected?: string | null;
  ageHours?: number | null;
}

export interface AuditChainCheck {
  intact: boolean;
  rows: number;
  beforeChain: number;
  linked: number;
  broken: { seq: number; reason: string }[];
  headSeq: number | null;
  headTag: string | null;
}

export interface Operations {
  asOf: string;
  auditChain: AuditChainCheck | null;
  alerts: OpsAlert[];
  freshness: OpsFreshness[];
  jobs: OpsJobRun[];
}
