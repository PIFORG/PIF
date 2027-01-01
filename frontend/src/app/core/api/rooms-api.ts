import { Injectable, inject } from '@angular/core';
import { ApiClient } from './api-client';
import type { OrderPreviewResult, OrderView, SubmitOrderResult } from './trading-api';

export type RoomKind = 'ARCHIVE' | 'ARENA' | 'FORECAST' | 'DIRECT';

export interface RoomDoor {
  id: RoomKind;
  title: string;
  subtitle: string;
  promise: string;
  durationHint: string;
  accent: string;
}

export interface CrisisEpisodeView {
  id: string;
  title: string;
  startDate: string;
  endDate: string;
  kind?: string;
}

export interface RoomSummary {
  id: string;
  code: string;
  title: string;
  description: string;
  visibility: string;
  mode: string;
  status: string;
  marketScope: string;
  crisisEpisodeId?: string | null;
  simClockDate?: string | null;
  roomKind?: RoomKind | string | null;
  archiveMode?: string | null;
  /** Archive: real minutes per replayed session (1440 = the desk's pace). */
  sessionMinutes?: number;
  agentEnabled?: boolean;
  /** One shared portfolio and votes, instead of a portfolio each. */
  teamEnabled?: boolean;
  /** In the list of rooms: whether the asking player is in it, and whether they opened it. */
  member?: boolean;
  host?: boolean;
  participantCount: number;
  maxParticipants: number;
  eventSeq: number;
  createdAt: string;
}

export interface RoomMemberPublic {
  displayName: string;
  role: string;
  functionRole?: string | null;
  level: string;
  learningPoints: number;
  convertiblePoints?: number;
  pmf?: number;
  tradingLocked: boolean;
  joinedAt: string;
}

/** A mission passed on the platform, whose points can still be taken in this room. */
export interface ClaimableMission {
  slug: string;
  title: string;
}

export interface RoomDecision {
  id: string;
  symbol: string;
  side: string;
  type: string;
  quantity: number;
  limitPrice?: number | null;
  rationale: string;
  riskNote?: string | null;
  status: string;
  votesFor: number;
  votesAgainst: number;
  votesRequired: number;
  proposerMemberId: string;
  createdAt: string;
  resolvedAt?: string | null;
}

export interface RoomDetail extends RoomSummary {
  rules: Record<string, unknown>;
  members: RoomMemberPublic[];
  leaderboard: Record<string, unknown>[];
  scoreExplanation?: { fr?: string; weights?: Record<string, number>; name?: string };
  you: Record<string, unknown> | null;
  isHost: boolean;
  canModerate: boolean;
  team?: { id: string; name: string; portfolioId: string };
  decisions?: RoomDecision[];
  market: Record<string, unknown>;
  gameMaster?: GameMasterOptions;
  archive?: Record<string, unknown>;
  forecast?: Record<string, unknown>;
  voice: { available: boolean; reason: string };
  recoveryHints: string[];
}

export type CrashScope = 'SHARE' | 'SECTOR' | 'MARKET';

/** A measured size the game master can pick, with where it comes from. */
export interface CrashMarker {
  scope: CrashScope;
  fallPct: number;
  label: string;
  source: string;
}

/** What the game master can choose for a crash: measured sizes, bounds and the players to aim at. */
export interface GameMasterOptions {
  available: boolean;
  shareMaxFallPct: number;
  marketMaxFallPct: number;
  method: string;
  markers: CrashMarker[];
  /** The BVMT's official sectors, each bounded by the worst fall measured on its index. */
  sectors: { name: string; shares: number; maxFallPct: number; markers: CrashMarker[] }[];
  /** A fictional player's massive order: sizes in multiples of the mean daily volume. */
  massiveOrder?: { maxMultiple: number; method: string; markers: { multiple: number; label: string; source: string }[] };
  players: { memberId: string; displayName: string; role: string }[];
}

@Injectable({ providedIn: 'root' })
export class RoomsApi {
  private readonly api = inject(ApiClient);

  list(): Promise<{
    rooms: RoomSummary[];
    onboarding: Record<string, unknown>;
    disclaimer: string;
    doors?: RoomDoor[];
    crises?: CrisisEpisodeView[];
  }> {
    return this.api.request('/rooms', { method: 'GET' });
  }

  doors(): Promise<{ doors: RoomDoor[]; crises: CrisisEpisodeView[] }> {
    return this.api.request('/rooms/doors', { method: 'GET' });
  }

  create(body: Record<string, unknown>): Promise<RoomDetail> {
    return this.api.request('/rooms', { method: 'POST', body });
  }

  join(body: { code?: string; roomId?: string; role?: string }): Promise<RoomDetail> {
    return this.api.request('/rooms/join', { method: 'POST', body });
  }

  detail(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}`, { method: 'GET' });
  }

  archive(id: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/archive`, { method: 'GET' });
  }

  archiveReplay(id: string, symbol?: string): Promise<Record<string, unknown>> {
    const q = symbol ? `?symbol=${encodeURIComponent(symbol)}` : '';
    return this.api.request(`/rooms/${encodeURIComponent(id)}/archive/replay${q}`, { method: 'GET' });
  }

  nextShock(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/clock/next-shock`, { method: 'POST', body: {} });
  }

  revealTrough(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/clock/trough`, { method: 'POST', body: {} });
  }

  forecast(id: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/forecast`, { method: 'GET' });
  }

  forecastDebrief(id: string, body: Record<string, unknown>): Promise<RoomDetail & { debrief?: Record<string, unknown> }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/forecast/debrief`, { method: 'POST', body });
  }

  crash(
    id: string,
    body: { scope: CrashScope; symbol?: string; sector?: string; fallPct: number; memberIds: string[] },
  ): Promise<{ ok: boolean; crash: Record<string, unknown>; perturbation: Record<string, unknown> }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/crash`, { method: 'POST', body });
  }

  massiveOrder(
    id: string,
    body: { symbol: string; side: 'BUY' | 'SELL'; multiple: number; memberIds: string[] },
  ): Promise<{ ok: boolean; order: Record<string, unknown>; perturbation: Record<string, unknown> }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/massive-order`, { method: 'POST', body });
  }

  review(id: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/review`, { method: 'GET' });
  }

  agentTick(id: string): Promise<{ ok: boolean; perturbation: Record<string, unknown>; agentTickIndex: number }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/agent/tick`, { method: 'POST', body: {} });
  }

  leave(id: string): Promise<{ ok: boolean }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/leave`, { method: 'POST', body: {} });
  }

  start(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/start`, { method: 'POST', body: {} });
  }

  pause(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/pause`, { method: 'POST', body: {} });
  }

  end(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/end`, { method: 'POST', body: {} });
  }

  advanceClock(id: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/clock/advance`, { method: 'POST', body: {} });
  }

  state(id: string, sinceSeq = 0): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/state?sinceSeq=${sinceSeq}`, { method: 'GET' });
  }

  portfolio(id: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/portfolio`, { method: 'GET' });
  }

  credit(id: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/credit`, { method: 'GET' });
  }

  requestCredit(id: string, amount: number, idempotencyKey: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/credit/request`, {
      method: 'POST',
      body: { amount, idempotencyKey },
    });
  }

  repayCredit(id: string, amount: number, idempotencyKey: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/credit/repay`, {
      method: 'POST',
      body: { amount, idempotencyKey },
    });
  }

  convertPoints(id: string, points: number, idempotencyKey: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/points/convert`, {
      method: 'POST',
      body: { points, idempotencyKey },
    });
  }

  claimReward(id: string, sourceKind: string, sourceRef: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/rewards/claim`, {
      method: 'POST',
      body: { sourceKind, sourceRef },
    });
  }

  decisions(id: string): Promise<{ decisions: RoomDecision[] }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/decisions`, { method: 'GET' });
  }

  proposeDecision(id: string, body: Record<string, unknown>): Promise<RoomDetail & { decision?: RoomDecision }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/decisions`, { method: 'POST', body });
  }

  voteDecision(id: string, decisionId: string, vote: 'FOR' | 'AGAINST' | 'ABSTAIN', note?: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/decisions/${encodeURIComponent(decisionId)}/vote`, {
      method: 'POST',
      body: { vote, note },
    });
  }

  executeDecision(id: string, decisionId: string): Promise<Record<string, unknown>> {
    return this.api.request(
      `/rooms/${encodeURIComponent(id)}/decisions/${encodeURIComponent(decisionId)}/execute`,
      { method: 'POST', body: {} },
    );
  }

  assignFacilitator(id: string, userId: string): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/facilitator`, {
      method: 'POST',
      body: { userId },
    });
  }

  assignFunctionRole(
    id: string,
    userId: string,
    functionRole: 'ANALYST' | 'TRADER' | 'RISK_MANAGER' | 'PORTFOLIO_MANAGER',
  ): Promise<RoomDetail> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/function-role`, {
      method: 'POST',
      body: { userId, functionRole },
    });
  }

  messages(id: string): Promise<{ messages: { id: string; senderName: string; body: string; at: string; status: string }[] }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/messages`, { method: 'GET' });
  }

  postMessage(id: string, body: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/messages`, { method: 'POST', body: { body } });
  }

  previewOrder(id: string, terms: Record<string, unknown>): Promise<OrderPreviewResult> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/orders/preview`, { method: 'POST', body: terms });
  }

  submitOrder(id: string, body: Record<string, unknown>): Promise<SubmitOrderResult> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/orders`, { method: 'POST', body });
  }

  orders(id: string): Promise<{ orders: OrderView[] }> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/orders`, { method: 'GET' });
  }

  cancelOrder(id: string, orderId: string): Promise<Record<string, unknown>> {
    return this.api.request(`/rooms/${encodeURIComponent(id)}/orders/${encodeURIComponent(orderId)}/cancel`, {
      method: 'POST',
      body: {},
    });
  }
}
