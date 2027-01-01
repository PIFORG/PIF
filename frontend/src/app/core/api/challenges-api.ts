import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';

export interface ChallengeSummary {
  id: string;
  title: string;
  description: string;
  startingCapital: number;
  open: boolean;
  createdAt: string;
  currency: string;
}

/** Risk-adjusted standing frozen at submission (server `RiskAdjusted`): percentages in %, Sharpe annualised. */
export interface RiskAdjustedScore {
  sessions: number;
  returnPct: number | null;
  volatilityPct: number | null;
  sharpe: number | null;
  sharpeStandardError: number | null;
  maxDrawdownPct: number | null;
  effectivePositions: number | null;
  ranked: boolean;
  reason: string | null;
}

export interface ChallengeDetail extends ChallengeSummary {
  ranking: {
    displayName: string;
    /** The asking player's own row. */
    me?: boolean;
    sharpe: number;
    metrics: RiskAdjustedScore | null;
    finalEquity: number;
    submittedAt: string | null;
  }[];
  minSessions: number;
  participants: number;
  /** Where the asking player stands: the account the server opened for them, and whether the result is frozen. */
  me: {
    joined: boolean;
    accountId: string | null;
    submitted: boolean;
    /** Before submission: the account as the server would read it now (null when it cannot be valued). */
    progress?: { equity: number; contributions: number; metrics: RiskAdjustedScore | null } | null;
  };
  scoreRule: string;
}

@Injectable({ providedIn: 'root' })
export class ChallengesApi {
  private readonly api = inject(ApiClient);

  list(): Promise<{ challenges: ChallengeSummary[]; note: string }> {
    return this.api.request('/challenges', { method: 'GET' });
  }

  detail(id: string): Promise<ChallengeDetail> {
    return this.api.request(`/challenges/${encodeURIComponent(id)}`, { method: 'GET' });
  }

  join(id: string): Promise<ChallengeDetail> {
    return this.api.request(`/challenges/${encodeURIComponent(id)}/join`, { method: 'POST', body: {} });
  }

  /** Freezes the result: the server reads the challenge account; no number is sent. */
  submit(id: string): Promise<ChallengeDetail> {
    return this.api.request(`/challenges/${encodeURIComponent(id)}/submit`, { method: 'POST', body: {} });
  }

  create(input: { title: string; description?: string; startingCapital?: number }): Promise<ChallengeSummary> {
    return this.api.request('/challenges', { method: 'POST', body: input });
  }
}