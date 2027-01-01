import {
  DestroyRef,
  Directive,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { environment } from '../../environments/environment';
import { describeApiError, hasErrorCode } from '../core/api/errors';
import { RoomsApi, type ClaimableMission, type CrashScope, type RoomDecision, type RoomDetail, type RoomKind } from '../core/api/rooms-api';
import {
  MarketApi,
  type HistoryRange,
  type InstrumentView,
  type LiveMarket,
  type LiveQuote,
  type OrderPreviewResult,
  type OrderView,
  type PositionView,
  type PriceHistory,
  type TradeOrderType,
} from '../core/api/trading-api';
import { TokenStore } from '../core/auth/token-store';
import { formatMoney, formatNumber } from '../core/format/finance';
import type { ChartShock } from '../trading/pro-terminal-chart.component';
import { emptyTicket, termsKey, ticketErrors, toOrderTerms, type TicketDraft } from '../trading/ticket-draft';
import { price as fmtPrice, units } from '../trading/trading-format';
import { roomEventText, roomKindLabel } from './room-labels';

function idem(): string {
  return globalThis.crypto?.randomUUID?.() ?? `idem-${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

const RANGES: HistoryRange[] = ['1D', '5D', '1M', '3M', '6M', 'ALL'];
const RANGE_LABEL: Record<HistoryRange, string> = {
  '1D': '1J',
  '5D': '5J',
  '1M': '1M',
  '3M': '3M',
  '6M': '6M',
  ALL: 'Max',
};

/**
 * A game room seen by one player: its market, their portfolio and orders, the ranking, the committee, the game master
 * and the chat. Prices, fills and points all come from the server. A view extends this class and supplies its template.
 */
@Directive()
export abstract class RoomSessionController {
  private readonly api = inject(RoomsApi);
  private readonly marketApi = inject(MarketApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly tokens = inject(TokenStore);
  private destroyed = false;
  private sinceSeq = 0;
  private pollTimer: number | null = null;
  private polls = 0;
  private loadFailed = false;
  private streamAbort: AbortController | null = null;

  protected readonly room = signal<RoomDetail | null>(null);
  protected readonly portfolio = signal<Record<string, unknown> | null>(null);
  protected readonly credit = signal<Record<string, unknown> | null>(null);
  protected readonly messages = signal<{ id: string; senderName: string; body: string; at: string }[]>([]);
  protected readonly events = signal<Record<string, unknown>[]>([]);
  protected readonly perturbations = signal<Record<string, unknown>[]>([]);
  protected readonly historicalBriefs = signal<Record<string, unknown>[]>([]);
  protected readonly archive = signal<Record<string, unknown> | null>(null);
  /** Mid (DT) of every replayed share at the room's instant, for an Archive room. */
  protected readonly roomQuotes = signal<Record<string, number>>({});
  /** Change of each share since its session's reference price, in the room's own market (%). */
  protected readonly roomChanges = signal<Record<string, number>>({});
  /** The room's index (move since the previous close) and the circuit breaker in force, art. 3.7. */
  protected readonly roomIndex = signal<Record<string, unknown> | null>(null);
  protected readonly suspension = computed(() => {
    const s = this.roomIndex()?.['suspended'];
    return s && typeof s === 'object' ? (s as Record<string, unknown>) : null;
  });
  protected readonly forecastDebrief = signal<Record<string, unknown> | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly streamStatus = signal<'connecté' | 'reconnexion' | 'lecture régulière'>('lecture régulière');
  protected readonly sideTab = signal<'ticket' | 'story' | 'chat' | 'board' | 'committee' | 'master' | 'review'>(
    'ticket',
  );
  /** The game master's crash being prepared. */
  protected readonly crashScope = signal<CrashScope>('MARKET');
  protected readonly crashSector = signal<string>('Banques');
  protected readonly crashFall = signal(1.9);
  protected readonly crashTargets = signal<string[]>([]);
  /** The fictional player's massive order being prepared (size: multiple of the mean daily volume). */
  protected readonly massiveSide = signal<'BUY' | 'SELL'>('BUY');
  protected readonly massiveMultiple = signal(6.8);
  protected readonly gameMaster = computed(() => this.room()?.gameMaster ?? null);
  protected readonly crashSectorInfo = computed(
    () => this.gameMaster()?.sectors?.find((s) => s.name === this.crashSector()) ?? null,
  );
  protected readonly crashMarkers = computed(() =>
    this.crashScope() === 'SECTOR'
      ? (this.crashSectorInfo()?.markers ?? [])
      : (this.gameMaster()?.markers ?? []).filter((m) => m.scope === this.crashScope()),
  );
  protected readonly crashMax = computed(() => {
    const gm = this.gameMaster();
    if (!gm) return 0;
    switch (this.crashScope()) {
      case 'MARKET':
        return gm.marketMaxFallPct;
      case 'SECTOR':
        return this.crashSectorInfo()?.maxFallPct ?? 0;
      default:
        return gm.shareMaxFallPct;
    }
  });
  /** The players' review of the room's moves. */
  protected readonly review = signal<Record<string, unknown> | null>(null);
  protected readonly reviewMoves = computed(() => {
    const moves = this.review()?.['moves'];
    return Array.isArray(moves) ? (moves as Record<string, unknown>[]) : [];
  });

  protected readonly instruments = signal<InstrumentView[]>([]);
  /** The share shown and traded; empty until the room's market is read. */
  protected readonly symbol = signal('');
  protected readonly range = signal<HistoryRange>('3M');
  protected readonly history = signal<PriceHistory | null>(null);
  protected readonly historyError = signal<string | null>(null);
  protected readonly marketError = signal<string | null>(null);
  protected readonly replay = signal<Record<string, unknown> | null>(null);
  /** Only the clock date: polling replaces the room object every few seconds and must not reload the chart. */
  private readonly simClock = computed(() => this.room()?.simClockDate ?? '');

  protected readonly chatBody = signal('');
  protected readonly convertPts = signal(50);
  protected readonly creditAmount = signal(2000);
  protected readonly repayAmount = signal(500);
  protected readonly debriefChased = signal(false);
  protected readonly debriefSized = signal(true);
  protected readonly debriefSelfScore = signal(60);

  // ---- the ticket: an order on the share shown, or a proposal to the committee
  protected readonly draft = signal<TicketDraft>({ ...emptyTicket(), quantity: '10' });
  protected readonly ticket = computed<TicketDraft>(() => ({ ...this.draft(), symbol: this.symbol() }));
  protected readonly ticketErrors = computed(() => ticketErrors(this.ticket()));
  protected readonly showTicketErrors = signal(false);
  protected readonly rationale = signal('');
  protected readonly riskNote = signal('');
  /** The server's estimate, shown only for exactly the order it priced. */
  private readonly priced = signal<{ key: string; result: OrderPreviewResult } | null>(null);
  protected readonly estimate = computed(() => {
    const p = this.priced();
    if (!p || Object.keys(this.ticketErrors()).length) return null;
    return p.key === termsKey(toOrderTerms(this.ticket())) ? p.result : null;
  });
  protected readonly orders = signal<OrderView[]>([]);
  protected readonly pendingOrders = computed(() =>
    this.orders().filter((o) => o.status === 'OPEN' || o.status === 'PARTIALLY_FILLED'),
  );
  protected readonly positions = computed(() => (this.portfolio()?.['positions'] as PositionView[] | undefined) ?? []);
  protected readonly held = computed(() => this.positions().find((p) => p.symbol === this.symbol())?.quantity ?? 0);
  protected readonly netWorth = computed(() => {
    const v = this.portfolio()?.['netWorth'] ?? this.room()?.you?.['netWorth'];
    return typeof v === 'number' ? v : null;
  });
  /** In a committee, the host and the portfolio manager may send an order; the others propose it to a vote. */
  protected readonly ordersDirectly = computed(() => {
    const r = this.room();
    return !r?.teamEnabled || r.isHost || r.you?.['functionRole'] === 'PORTFOLIO_MANAGER';
  });
  protected readonly cancelsOrders = computed(() => this.ordersDirectly() || this.room()?.you?.['functionRole'] === 'TRADER');
  /** An approved order is sent by the host, the portfolio manager, the trader or the one who proposed it. */
  protected canExecute(d: RoomDecision): boolean {
    return d.status === 'APPROVED' && (this.cancelsOrders() || d.proposerMemberId === this.room()?.you?.['memberId']);
  }
  /** Missions already passed on the platform and not yet turned into points in this room. */
  protected readonly claimable = computed(() => (this.room()?.you?.['claimableMissions'] as ClaimableMission[] | undefined) ?? []);

  protected readonly formatMoney = formatMoney;
  protected readonly formatNumber = formatNumber;
  protected readonly fmtPrice = fmtPrice;
  protected readonly units = units;
  protected readonly eventText = roomEventText;
  protected readonly ranges = RANGES;
  protected readonly rangeLabel = RANGE_LABEL;

  protected readonly roomId = computed(() => this.route.snapshot.paramMap.get('id') ?? '');
  protected readonly roomKind = computed((): RoomKind | null => {
    const k = this.room()?.roomKind ?? (this.room()?.rules?.['roomKind'] as string | undefined);
    if (k === 'ARCHIVE' || k === 'ARENA' || k === 'FORECAST' || k === 'DIRECT') return k;
    return null;
  });

  /** « Direct »: the American shares at their real price (last IEX trade) and the New York market's clock. */
  protected readonly liveMarket = signal<LiveMarket | null>(null);
  protected readonly liveError = signal<string | null>(null);
  protected readonly direct = computed(() => this.roomKind() === 'DIRECT');
  /** The currency of the room's portfolios: dollars in a « Direct » room, dinars elsewhere. */
  protected readonly roomCurrency = computed(() => (this.direct() ? 'USD' : 'TND'));
  protected readonly liveQuotes = computed(() => {
    const out: Record<string, LiveQuote> = {};
    for (const q of this.liveMarket()?.quotes ?? []) out[q.symbol] = q;
    return out;
  });
  protected readonly liveQuote = computed(() => this.liveQuotes()[this.symbol()] ?? null);

  protected readonly selected = computed(() => {
    const sym = this.symbol();
    return this.instruments().find((i) => i.symbol === sym) ?? null;
  });

  protected readonly chart = computed(() => {
    const stored = this.history();
    const symbol = this.symbol();
    if (!stored || stored.symbol !== symbol) return null;
    const history = this.withLivePoint(stored);
    const first = history.points[0];
    const last = history.points[history.points.length - 1];
    const rangeChange = first && last && first.mid > 0 ? last.mid / first.mid - 1 : null;
    if (history.points.length <= 1) {
      return { enough: false as const, points: history.points, resolution: history.resolution, rangeChange, symbol };
    }
    return {
      enough: true as const,
      points: history.points,
      resolution: history.resolution,
      rangeChange,
      symbol,
    };
  });

  /** « Direct »: the real sessions up to yesterday, then today's real price. */
  private withLivePoint(history: PriceHistory): PriceHistory {
    const live = this.direct() ? this.liveQuote() : null;
    if (!live) return history;
    const today = live.tradedAt.slice(0, 10);
    const points = history.points.filter((p) => p.at.slice(0, 10) < today);
    return { ...history, points: [...points, { at: live.tradedAt, mid: live.last, close: live.last }] };
  }

  protected readonly chartShocks = computed((): ChartShock[] => {
    const archive = this.replay()?.['shocks'];
    if (Array.isArray(archive) && archive.length) {
      return archive.map((s) => {
        const row = s as Record<string, unknown>;
        return { date: String(row['date'] ?? ''), label: String(row['title'] ?? ''), severity: String(row['severity'] ?? '') };
      });
    }
    return [];
  });

  protected readonly replayLast = computed(() => {
    const points = this.replay()?.['points'];
    if (!Array.isArray(points) || !points.length) return null;
    const last = points[points.length - 1] as Record<string, unknown>;
    return typeof last['close'] === 'number' ? last['close'] : Number(last['close'] ?? 0);
  });

  protected readonly tape = computed(() => {
    const all = this.instruments();
    const clean = all.filter((i) => !i.symbol.startsWith('BV'));
    const base = clean.length ? clean : all;
    // Direct: the thirty Dow Jones shares, after SPY.
    if (this.direct()) {
      // the live feed's own list: the raw-material funds of the desk have no real-time price here
      const live = this.liveQuotes();
      const listed = Object.keys(live).length ? base.filter((i) => live[i.symbol]) : [...base];
      return listed.sort((a, b) => Number(b.symbol === 'SPY') - Number(a.symbol === 'SPY'));
    }
    if (!this.onRoomClock()) return base;
    // Archive and Arena: the BVMT shares quoted on the room's session (none before its first one), the banks most traded first.
    const quoted = this.roomQuotes();
    const preferred = ['BIAT', 'SFBT', 'TJARI', 'SAH'];
    const ranked = Object.keys(quoted).length ? base.filter((i) => quoted[i.symbol] !== undefined) : [...base];
    ranked.sort((a, b) => {
      const ia = preferred.indexOf(a.symbol);
      const ib = preferred.indexOf(b.symbol);
      return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
    });
    return ranked;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      if (this.pollTimer != null) window.clearInterval(this.pollTimer);
      this.streamAbort?.abort();
    });


    effect(() => {
      const fc = this.forecast();
      const symbols = fc?.['symbols'];
      if (Array.isArray(symbols) && symbols.length && typeof symbols[0] === 'string') {
        untracked(() => {
          if (!this.instruments().some((i) => i.symbol === this.symbol())) {
            this.symbol.set(String(symbols[0]));
          }
        });
      }
    });

    effect((onCleanup) => {
      const symbol = this.symbol();
      const range = this.range();
      const id = this.roomId();
      this.simClock();
      // the kind of room says where its prices come from: nothing is asked before it is known
      if (!symbol || !this.room()) return;
      let cancelled = false;
      untracked(() => this.historyError.set(null));
      const load = this.direct()
        ? this.marketApi.replay(symbol, isoDaysAgo(92)).then((data) => {
            if (cancelled || this.destroyed) return;
            this.replay.set(null);
            this.history.set({
              symbol: data.symbol,
              range: '3M',
              resolution: '1d',
              currency: 'USD',
              provenance: data.provenance,
              points: data.points,
            });
          })
        : this.onRoomClock() && id
          ? this.api.archiveReplay(id, symbol).then((data) => {
              if (cancelled || this.destroyed) return;
              this.replay.set(data);
              const points = (data['points'] as PriceHistory['points']) ?? [];
              const sym = String(data['symbol'] ?? symbol);
              this.history.set({
                symbol: sym,
                range: 'ALL',
                resolution: '1d',
                currency: 'TND',
                provenance: {
                  providerId: String(data['source'] ?? 'BVMT_REPLAY'),
                  kind: 'HISTORICAL',
                  currency: 'TND',
                  description: String(data['disclaimer'] ?? ''),
                },
                points,
              });
              if (sym && sym !== this.symbol()) this.symbol.set(sym);
            })
          : this.marketApi.history(symbol, range).then((data) => {
              if (cancelled || this.destroyed) return;
              this.replay.set(null);
              this.history.set(data);
            });
      void load.catch((err) => {
        if (!cancelled && !this.destroyed) {
          this.history.set(null);
          this.historyError.set(describeApiError(err, 'Historique des prix indisponible.'));
        }
      });
      onCleanup(() => (cancelled = true));
    });

    void this.bootstrap();
  }

  private async bootstrap(): Promise<void> {
    // the room first: its kind says which market to list
    await this.reload();
    await this.loadMarket();
    void this.pollState();
    void this.loadLive();
    this.pollTimer = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        void this.pollState();
        void this.loadLive();
        // the list of shares, the portfolio and the orders move more slowly than the prices
        if (++this.polls % 4 === 0) {
          void this.loadMarket(true);
          void this.loadAccount();
        }
      }
    }, 4000);
    this.openEventStream();
  }

  private async loadMarket(soft = false): Promise<void> {
    try {
      // Full /market/instruments is ~1.5MB (1000+ rows). Rooms only need a short tape —
      // loading the whole book often leaves the left rail empty while the chart still works.
      const list = await this.loadRoomTapeInstruments();
      if (this.destroyed) return;
      this.instruments.set(list);
      this.marketError.set(list.length ? null : 'Aucun instrument disponible pour cette salle.');
      if (!list.some((i) => i.symbol === this.symbol()) && list[0]) {
        this.symbol.set((this.direct() ? list.find((i) => i.symbol === 'SPY') : list.find((i) => i.symbol === 'BIAT'))?.symbol ?? list[0].symbol);
      }
    } catch (err) {
      if (!this.destroyed && !soft) {
        this.marketError.set(describeApiError(err, 'Marché indisponible.'));
      }
    }
  }

  /** « Direct »: the real prices, read again every 4 s (the server asks IEX at most every 5 s). */
  private async loadLive(): Promise<void> {
    if (!this.direct()) return;
    try {
      const live = await this.marketApi.live();
      if (this.destroyed) return;
      this.liveMarket.set(live);
      this.liveError.set(live.available ? live.error : 'Flux direct non configuré (clés du flux absentes).');
    } catch (err) {
      if (!this.destroyed) this.liveError.set(describeApiError(err, 'Cours réels indisponibles.'));
    }
  }

  /** Hour in Tunis of a New York market instant (open, close). */
  protected tunisTime(iso: string | null | undefined): string {
    if (!iso) return '';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '';
    return new Intl.DateTimeFormat('fr-FR', {
      timeZone: 'Africa/Tunis',
      weekday: 'long',
      day: '2-digit',
      month: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).format(d);
  }

  /** Lightweight instrument set for the room rail (avoids the full market book). */
  private async loadRoomTapeInstruments(): Promise<InstrumentView[]> {
    const kind = this.roomKind();
    if (kind === 'DIRECT') {
      // The 30 Dow Jones shares and SPY, the symbols of the live feed.
      const snap = await this.marketApi.instruments({ market: 'US' });
      return snap.instruments ?? [];
    }
    // The replayed BVMT shares: in a room their prices come from the room's own clock.
    const snap = await this.marketApi.instruments({ market: 'TN' });
    return (snap.instruments ?? []).filter((i) => i.dataKind === 'REPLAY');
  }

  protected selectSymbol(sym: string): void {
    this.symbol.set(sym);
  }

  private openEventStream(): void {
    const id = this.roomId();
    if (!id || this.destroyed) return;
    this.streamAbort?.abort();
    const ac = new AbortController();
    this.streamAbort = ac;
    const token = this.tokens.get();
    if (!token) {
      this.streamStatus.set('lecture régulière');
      return;
    }
    const url = `${environment.apiUrl}/rooms/${encodeURIComponent(id)}/events/stream`;
    void (async () => {
      try {
        const res = await fetch(url, {
          headers: { Accept: 'text/event-stream', Authorization: `Bearer ${token}` },
          signal: ac.signal,
          credentials: 'include',
        });
        if (!res.ok || !res.body) {
          this.streamStatus.set('lecture régulière');
          return;
        }
        this.streamStatus.set('connecté');
        const reader = res.body.getReader();
        const decoder = new TextDecoder();
        let buffer = '';
        while (!this.destroyed) {
          const { done, value } = await reader.read();
          if (done) break;
          buffer += decoder.decode(value, { stream: true });
          const chunks = buffer.split('\n\n');
          buffer = chunks.pop() ?? '';
          for (const chunk of chunks) {
            const dataLine = chunk.split('\n').find((l) => l.startsWith('data:'));
            if (!dataLine) continue;
            try {
              const payload = JSON.parse(dataLine.slice(5).trim()) as Record<string, unknown>;
              if (typeof payload['seq'] === 'number') this.ingestEvent(payload);
            } catch {
              /* ignore */
            }
          }
        }
        if (!this.destroyed) {
          this.streamStatus.set('reconnexion');
          window.setTimeout(() => this.openEventStream(), 2500);
        }
      } catch {
        if (!this.destroyed && !ac.signal.aborted) {
          this.streamStatus.set('reconnexion');
          window.setTimeout(() => this.openEventStream(), 2500);
        }
      }
    })();
  }

  /** Brings the news forward, unless the player is writing a message, a proposal or a crash. */
  private showNews(): void {
    if (['ticket', 'board'].includes(this.sideTab())) this.sideTab.set('story');
  }

  private ingestEvent(ev: Record<string, unknown>): void {
    const seq = Number(ev['seq'] ?? 0);
    if (seq <= this.sinceSeq) return;
    this.sinceSeq = seq;
    this.events.update((cur) => {
      if (cur.some((e) => Number(e['seq']) === seq)) return cur;
      return [...cur, ev].slice(-40);
    });
    const type = String(ev['type'] ?? '');
    const payload = payloadOf(ev);
    if (
      type.startsWith('ARENA_') ||
      ((type === 'GAME_MASTER_CRASH' || type === 'MASSIVE_ORDER') && this.concernsMe(payload))
    ) {
      this.addPerturbation(payload);
      this.showNews();
      void this.pollState();
      if (this.sideTab() === 'review') void this.openReview();
    }
    if (type === 'HISTORICAL_BRIEF') {
      this.historicalBriefs.update((cur) => {
        if (cur.some((b) => b['date'] === payload['date'])) return cur;
        return [...cur, payload];
      });
      this.showNews();
    }
    if (
      [
        'MEMBER_JOINED',
        'MEMBER_LEFT',
        'ORDER_EVENT',
        'ORDER_CANCELLED',
        'ROOM_PAUSED',
        'CREDIT_GRANTED',
        'POINTS_CONVERTED',
        'POINTS_AWARDED',
        'ROOM_ENDED',
        'CLOCK_ADVANCED',
        'FORECAST_DAY',
        'FORECAST_DEBRIEF',
        'ROOM_STARTED',
        'CHAT_MESSAGE',
      ].includes(type) ||
      type.startsWith('DECISION_') ||
      type.includes('CHAT')
    ) {
      void this.reload();
    }
  }

  private async reload(): Promise<void> {
    const id = this.roomId();
    if (!id) return;
    try {
      const detail = await this.api.detail(id);
      if (this.destroyed) return;
      this.room.set(detail);
      this.sinceSeq = detail.eventSeq ?? 0;
      this.loadStoredShocks(detail.rules?.['arenaState']);
      if (detail.roomKind === 'ARCHIVE' || detail.rules?.['roomKind'] === 'ARCHIVE') {
        const arch = (detail.archive as Record<string, unknown>) ?? (await this.api.archive(id).catch(() => null));
        if (arch) {
          this.archive.set(arch);
          this.historicalBriefs.set((arch['briefsRevealed'] as Record<string, unknown>[]) ?? []);
        }
      }
      const [msgs, cr] = await Promise.all([
        this.api.messages(id).catch(() => ({ messages: [] })),
        detail.you?.['portfolioId'] ? this.api.credit(id).catch(() => null) : Promise.resolve(null),
        this.loadAccount(),
      ]);
      if (this.destroyed) return;
      this.messages.set(msgs.messages);
      this.credit.set(cr);
      if (this.loadFailed) this.error.set(null);
      this.loadFailed = false;
    } catch (err) {
      if (this.destroyed) return;
      this.loadFailed = true;
      this.error.set(describeApiError(err, 'Impossible de charger la salle.'));
    }
  }

  /** The player's portfolio and orders in the room (a resting order may have been filled since). */
  private async loadAccount(): Promise<void> {
    if (!this.room()?.you?.['portfolioId']) return;
    const id = this.roomId();
    const [pf, list] = await Promise.all([
      this.api.portfolio(id).catch(() => null),
      this.api.orders(id).catch(() => null),
    ]);
    if (this.destroyed) return;
    if (pf) this.portfolio.set(pf);
    if (list) this.orders.set(list.orders);
  }

  private async pollState(): Promise<void> {
    const id = this.roomId();
    if (!id || !this.room()) return;
    try {
      const state = await this.api.state(id, this.sinceSeq);
      if (this.destroyed) return;
      const quotes = state['roomQuotes'];
      if (quotes && typeof quotes === 'object') this.roomQuotes.set(quotes as Record<string, number>);
      const changes = state['roomChangesPct'];
      if (changes && typeof changes === 'object') this.roomChanges.set(changes as Record<string, number>);
      const index = state['roomIndex'];
      this.roomIndex.set(index && typeof index === 'object' ? (index as Record<string, unknown>) : null);
      for (const e of (state['events'] as Record<string, unknown>[]) ?? []) this.ingestEvent(e);
      // the room's clock runs by itself: a new session, or a room stopped by its host, changes the whole page
      const room = this.room();
      if (room && (state['simClockDate'] !== room.simClockDate || state['status'] !== room.status)) void this.reload();
    } catch {
      /* soft */
    }
  }

  /** Runs an action, then reads the room again. A text returned by the action replaces {@code ok}. */
  protected async run(action: () => Promise<unknown>, ok: string): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    try {
      const said = await action();
      this.notice.set(typeof said === 'string' ? said : ok);
      await this.reload();
    } catch (err) {
      this.error.set(describeApiError(err, 'Action refusée.'));
    } finally {
      this.busy.set(false);
    }
  }

  /** True while the episode is still at its peak, before the events. */
  protected archiveAtPeak(rp: Record<string, unknown>): boolean {
    const dd = this.num(rp['drawdownFromPeakPct']);
    const hasNext = rp['moreEvents'] === true;
    const pts = rp['points'];
    const n = Array.isArray(pts) ? pts.length : 0;
    return hasNext && dd > -0.5 && n > 0 && n < 20;
  }

  protected start(): void {
    void this.run(() => this.api.start(this.roomId()), 'Simulation démarrée.');
  }
  protected pause(): void {
    void this.run(() => this.api.pause(this.roomId()), 'Session en pause.');
  }
  protected end(): void {
    void this.run(() => this.api.end(this.roomId()), 'Session terminée.');
  }
  protected advance(): void {
    void this.run(() => this.api.advanceClock(this.roomId()), 'Séance suivante ouverte.');
  }
  protected nextShock(): void {
    void this.run(() => this.api.nextShock(this.roomId()), 'Horloge avancée jusqu’au prochain événement.');
  }
  protected showTrough(): void {
    void this.run(() => this.api.revealTrough(this.roomId()), 'Creux révélé sur la courbe.');
  }
  protected leave(): void {
    void this.run(async () => {
      await this.api.leave(this.roomId());
      await this.router.navigate(['/rooms']);
    }, 'Vous avez quitté la salle.');
  }
  /** A public room seen from outside: takes a place in it. */
  protected joinRoom(): void {
    void this.run(() => this.api.join({ roomId: this.roomId() }), 'Vous êtes dans la salle : votre capital fictif est prêt.');
  }
  protected agentTick(): void {
    void this.run(async () => {
      const res = await this.api.agentTick(this.roomId());
      this.addPerturbation(res.perturbation);
      this.sideTab.set('story');
      void this.pollState();
    }, 'Choc déclenché à l’instant de la salle.');
  }
  protected submitForecastDebrief(): void {
    void this.run(async () => {
      const res = await this.api.forecastDebrief(this.roomId(), {
        chasedFirstNews: this.debriefChased(),
        sizedForDrawdown: this.debriefSized(),
        selfScore: Number(this.debriefSelfScore()),
      });
      if (res.debrief) this.forecastDebrief.set(res.debrief);
      this.sideTab.set('story');
    }, 'Débrief enregistré.');
  }

  protected async sendChat(): Promise<void> {
    const body = this.chatBody().trim();
    if (!body) return;
    await this.run(async () => {
      await this.api.postMessage(this.roomId(), body);
      this.chatBody.set('');
    }, 'Message envoyé.');
  }

  protected convert(): void {
    void this.run(() => this.api.convertPoints(this.roomId(), Number(this.convertPts()), idem()), 'Points convertis en capital fictif.');
  }
  protected askCredit(): void {
    void this.run(() => this.api.requestCredit(this.roomId(), Number(this.creditAmount()), idem()), 'Crédit accordé.');
  }
  protected repay(): void {
    void this.run(() => this.api.repayCredit(this.roomId(), Number(this.repayAmount()), idem()), 'Remboursement enregistré.');
  }
  protected claimMission(slug: string): void {
    void this.run(() => this.api.claimReward(this.roomId(), 'MISSION', slug), 'Mission vérifiée : ses points sont à vous.');
  }
  protected vote(decisionId: string, vote: 'FOR' | 'AGAINST' | 'ABSTAIN'): void {
    void this.run(() => this.api.voteDecision(this.roomId(), decisionId, vote), 'Vote enregistré.');
  }
  protected executeDecision(decisionId: string): void {
    void this.run(() => this.api.executeDecision(this.roomId(), decisionId), 'Ordre du comité transmis au marché.');
  }

  protected update(patch: Partial<TicketDraft>): void {
    this.draft.update((d) => ({ ...d, ...patch }));
  }

  /** Types offered: market orders only at real prices; the committee votes a market or a limit order. */
  protected orderTypes(proposal = false): TradeOrderType[] {
    if (this.direct()) return ['MARKET'];
    return proposal || !this.ordersDirectly() ? ['MARKET', 'LIMIT'] : ['MARKET', 'LIMIT', 'STOP', 'TAKE_PROFIT'];
  }

  /** The order as typed (a comma is a decimal point), or null with its errors shown. */
  private terms() {
    const t = this.ticket();
    this.draft.update((d) => ({ ...d, limitPrice: t.limitPrice.replace(',', '.'), stopPrice: t.stopPrice.replace(',', '.') }));
    this.showTicketErrors.set(true);
    if (Object.keys(this.ticketErrors()).length) return null;
    this.showTicketErrors.set(false);
    return toOrderTerms(this.ticket());
  }

  protected async estimateOrder(): Promise<void> {
    const terms = this.terms();
    if (!terms) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      this.priced.set({ key: termsKey(terms), result: await this.api.previewOrder(this.roomId(), { ...terms }) });
    } catch (err) {
      this.error.set(describeApiError(err, "L'ordre n'a pas pu être estimé."));
    } finally {
      this.busy.set(false);
    }
  }

  /**
   * Prices then sends the order. The room's clock runs fast: when the price moved between the two, both are done
   * again with the same order id, so the order can never be placed twice.
   */
  protected async placeOrder(): Promise<void> {
    const terms = this.terms();
    if (!terms) return;
    const clientOrderId = idem().replace(/[^A-Za-z0-9_-]/g, '').slice(0, 40).padEnd(8, '0');
    await this.run(async () => {
      for (let attempt = 1; ; attempt++) {
        const preview = await this.api.previewOrder(this.roomId(), { ...terms });
        if (preview.rejection) {
          this.priced.set({ key: termsKey(terms), result: preview });
          return `Ordre non envoyé : ${preview.rejection.message}`;
        }
        try {
          const sent = await this.api.submitOrder(this.roomId(), {
            ...terms,
            clientOrderId,
            expectedVersion: preview.portfolioVersion,
            quoteAsOf: preview.quote.asOf,
          });
          this.priced.set(null);
          return sentText(sent.order);
        } catch (err) {
          if (attempt >= 3 || !(hasErrorCode(err, 'QUOTE_CHANGED') || hasErrorCode(err, 'PORTFOLIO_CHANGED'))) throw err;
        }
      }
    }, 'Ordre envoyé.');
  }

  protected cancelOrder(orderId: string): void {
    void this.run(() => this.api.cancelOrder(this.roomId(), orderId), 'Ordre annulé.');
  }

  /** The order of the ticket, put to the committee's vote with its reasons. */
  protected proposeOrder(): void {
    const terms = this.terms();
    if (!terms) return;
    void this.run(async () => {
      await this.api.proposeDecision(this.roomId(), {
        ...terms,
        rationale: this.rationale().trim(),
        riskNote: this.riskNote().trim() || undefined,
      });
      this.rationale.set('');
      this.riskNote.set('');
    }, 'Proposition soumise au vote du comité.');
  }

  /** A crash aimed at some players concerns them and the game master only. */
  private concernsMe(payload: Record<string, unknown>): boolean {
    const audience = payload['audienceMemberIds'];
    if (!Array.isArray(audience) || this.room()?.canModerate) return true;
    return audience.includes(this.room()?.you?.['memberId']);
  }

  protected setCrashScope(scope: CrashScope): void {
    this.crashScope.set(scope);
    const first = this.crashMarkers()[0];
    if (first) this.crashFall.set(first.fallPct);
  }

  protected setCrashSector(name: string): void {
    this.crashSector.set(name);
    const first = this.crashMarkers()[0];
    if (first) this.crashFall.set(first.fallPct);
  }

  protected toggleTarget(memberId: string): void {
    this.crashTargets.update((cur) =>
      cur.includes(memberId) ? cur.filter((x) => x !== memberId) : [...cur, memberId],
    );
  }

  protected launchCrash(): void {
    const scope = this.crashScope();
    void this.run(async () => {
      const res = await this.api.crash(this.roomId(), {
        scope,
        symbol: scope === 'SHARE' ? this.symbol() : undefined,
        sector: scope === 'SECTOR' ? this.crashSector() : undefined,
        fallPct: Number(this.crashFall()),
        memberIds: this.crashTargets(),
      });
      this.addPerturbation(res.perturbation);
      void this.pollState();
    }, 'Crash lancé à l’instant de la salle.');
  }

  protected launchMassiveOrder(): void {
    void this.run(async () => {
      const res = await this.api.massiveOrder(this.roomId(), {
        symbol: this.symbol(),
        side: this.massiveSide(),
        multiple: Number(this.massiveMultiple()),
        memberIds: this.crashTargets(),
      });
      this.addPerturbation(res.perturbation);
      void this.pollState();
    }, 'Ordre massif passé à l’instant de la salle.');
  }

  protected async openReview(): Promise<void> {
    this.sideTab.set('review');
    try {
      this.review.set(await this.api.review(this.roomId()));
    } catch (err) {
      this.error.set(describeApiError(err, 'Bilan indisponible.'));
    }
  }

  /** What a player did after a move, in words. */
  protected reactionLabel(code: unknown): string {
    switch (String(code)) {
      case 'SOLD_INTO_FALL':
        return 'A vendu dans la baisse';
      case 'BOUGHT_THE_DIP':
        return 'A acheté la baisse';
      case 'SOLD_INTO_RISE':
        return 'A vendu dans la hausse';
      case 'BOUGHT_INTO_RISE':
        return 'A acheté la hausse';
      case 'BOUGHT_FALSE_NEWS':
        return 'A acheté sur une fausse nouvelle';
      case 'MIXED':
        return 'A acheté et vendu';
      case 'HELD':
        return 'N’a pas réagi (exposé)';
      default:
        return 'Non exposé, sans ordre';
    }
  }

  /** A share's change: the room's own market on the room clock, the desk's otherwise. */
  protected changeOf(symbol: string, desk: number | null | undefined): number | null {
    if (this.onRoomClock()) return this.roomChanges()[symbol] ?? null;
    if (this.direct()) return this.liveQuotes()[symbol]?.changePct ?? null;
    return desk ?? null;
  }

  /** Hour of the room's clock (a game session runs from 00:00 to 24:00 of room time). */
  protected roomHour(v: unknown): string {
    const d = new Date(String(v ?? ''));
    if (Number.isNaN(d.getTime())) return '';
    return d.toISOString().slice(11, 16);
  }

  /** Signed percentage in French: −3,02 %. */
  protected signedPct(v: unknown): string {
    const n = this.num(v);
    return `${n > 0 ? '+' : n < 0 ? '−' : ''}${formatNumber(Math.abs(n), 2)} %`;
  }

  /** 2023-03-28 → 28/03/2023. */
  protected frDate(v: unknown): string {
    const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(String(v ?? ''));
    return m ? `${m[3]}/${m[2]}/${m[1]}` : String(v ?? '');
  }

  /** An amount in the room's currency: dollars in a « Direct » room, dinars elsewhere. */
  protected dt(v: unknown): string {
    return `${formatNumber(this.num(v), 2)} ${this.direct() ? '$' : 'DT'}`;
  }

  /** Adds a news item once: the host's button and the live stream both bring the same shock. */
  private addPerturbation(p: Record<string, unknown>): void {
    const id = p['perturbationId'];
    this.perturbations.update((cur) =>
      [p, ...cur.filter((c) => id === undefined || c['perturbationId'] !== id)].slice(0, 40),
    );
  }

  /** The shock's move, French style: « +4,24 % ». */
  protected shockLabel(v: unknown): string {
    const n = Number(v ?? 0);
    return `${n > 0 ? '+' : ''}${n.toLocaleString('fr-FR', { maximumFractionDigits: 2 })} %`;
  }

  /** The room's past shocks (most recent first), so the news feed survives a reload. */
  private loadStoredShocks(state: unknown): void {
    const shocks = (state as { shocks?: unknown } | null)?.shocks;
    if (!Array.isArray(shocks)) return;
    // A crash is stored once per share it moves: one news item per crash, shown to the players it aims at.
    const me = this.room()?.you?.['portfolioId'];
    const everything = this.room()?.canModerate === true;
    const crashes = new Set<string>();
    const stored = (shocks as Record<string, unknown>[])
      .map((s, i) => ({ s, i }))
      .filter(({ s }) => everything || !Array.isArray(s['portfolios']) || s['portfolios'].includes(me))
      .filter(({ s }) => {
        const id = s['crashId'];
        if (typeof id !== 'string') return true;
        if (crashes.has(id)) return false;
        crashes.add(id);
        return true;
      })
      .map(({ s, i }) =>
        typeof s['orderId'] === 'string'
          ? {
              perturbationId: `order#${s['orderId']}`,
              headline: s['headline'],
              body: s['body'],
              verification: 'SIMULATED',
              // hidden from an advanced player: the price tells the side
              shockPct: s['impact'] === undefined ? undefined : Math.round(Number(s['impact']) * 10_000) / 100,
              reservedUntil: s['impact'] === undefined ? undefined : s['reservedUntil'],
              disclaimer: 'Joueur fictif de la salle : ce n’est pas un ordre réel.',
            }
          : typeof s['crashId'] === 'string'
          ? {
              perturbationId: `crash#${s['crashId']}`,
              headline: s['headline'],
              body: 'Exercice du meneur de jeu.',
              verification: 'SIMULATED',
              disclaimer: 'Exercice du meneur de jeu : ce n’est pas une information réelle.',
            }
          : {
              perturbationId: s['perturbationId'] ?? `stored#${i + 1}`,
              headline: s['headline'],
              body: s['body'],
              // A false news item is the one whose move fades over a year.
              verification: s['verification'] ?? (s['decay'] === 'ONE_YEAR' ? 'FALSE' : 'UNVERIFIED'),
              shockPct: s['shockPct'] ?? Math.round(Number(s['impact'] ?? 0) * 10_000) / 100,
              reservedUntil: s['reservedUntil'],
              disclaimer: 'Fiction pédagogique Arena : ce n’est pas une information réelle sur cette société.',
            },
      )
      .reverse();
    if (stored.length >= this.perturbations().length) this.perturbations.set(stored.slice(0, 40));
  }

  /** Archive, Arena and Forecast replay BVMT sessions on the room's own clock. */
  protected onRoomClock(): boolean {
    const k = this.roomKind();
    return k === 'ARCHIVE' || k === 'ARENA' || k === 'FORECAST';
  }

  protected shownMid(mid: number | null | undefined, symbol: string): number {
    // The room's own market (its session and its shocks), never the desk's price of today.
    if (this.onRoomClock()) return this.roomQuotes()[symbol] ?? 0;
    // Direct: the real price, never the replay's
    if (this.direct()) return this.liveQuotes()[symbol]?.last ?? 0;
    return mid ?? 0;
  }

  /** True when the value is neither null nor undefined. */
  protected has(v: unknown): boolean {
    return v !== null && v !== undefined;
  }
  protected num(v: unknown): number {
    return typeof v === 'number' ? v : Number(v ?? 0);
  }
  protected str(v: unknown): string {
    return v == null ? '' : String(v);
  }
  protected readonly kindLabel = roomKindLabel;
  protected forecast(): Record<string, unknown> | null {
    const r = this.room();
    if (!r) return null;
    if (r.forecast) return r.forecast;
    const nested = r.rules?.['forecastScenario'];
    return nested && typeof nested === 'object' ? (nested as Record<string, unknown>) : null;
  }
  protected verificationBadge(v: unknown): string {
    const s = String(v ?? 'UNVERIFIED');
    if (s === 'FALSE') return 'FAUX';
    if (s === 'CONFIRMED') return 'COMMUNIQUÉ';
    if (s === 'SIMULATED') return 'EXERCICE';
    return 'NON VÉRIFIÉ';
  }
}

/** What became of an order once sent. */
function sentText(order: OrderView): string {
  switch (order.status) {
    case 'FILLED':
      return `Ordre exécuté : ${units(order.filledQuantity)} à ${fmtPrice(order.averagePrice)}.`;
    case 'PARTIALLY_FILLED':
      return `Ordre exécuté en partie : ${units(order.filledQuantity)} sur ${units(order.quantity)}. Le reste attend.`;
    case 'REJECTED':
      return `Ordre refusé${order.statusReason ? ` : ${order.statusReason}` : '.'}`;
    default:
      return 'Ordre enregistré : il attend son prix.';
  }
}

/** The date {@code days} days ago, YYYY-MM-DD. */
function isoDaysAgo(days: number): string {
  return new Date(Date.now() - days * 86_400_000).toISOString().slice(0, 10);
}

function payloadOf(ev: Record<string, unknown>): Record<string, unknown> {
  const raw = ev['payload'];
  if (raw && typeof raw === 'object') return raw as Record<string, unknown>;
  if (typeof raw === 'string') {
    try {
      const parsed = JSON.parse(raw) as unknown;
      return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : {};
    } catch {
      return {};
    }
  }
  return {};
}

