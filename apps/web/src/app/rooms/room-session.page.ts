import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { environment } from '../../environments/environment';
import { describeApiError } from '../core/api/errors';
import { RoomsApi, type RoomDetail, type RoomKind } from '../core/api/rooms-api';
import {
  MarketApi,
  type HistoryRange,
  type InstrumentView,
  type PriceHistory,
  type PriceHistoryPoint,
} from '../core/api/trading-api';
import { TokenStore } from '../core/auth/token-store';
import { formatMoney, formatNumber } from '../core/format/finance';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { price as fmtPrice } from '../trading/trading-format';
import { ProTerminalChartComponent, type ChartShock } from '../trading/pro-terminal-chart.component';
import { SignedAmountComponent } from '../trading/trading-parts.components';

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

@Component({
  selector: 'mtr-room-session-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    ...WORKSPACE_PRIMITIVES,
    FormsModule,
    RouterLink,
    ProTerminalChartComponent,
    SignedAmountComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './room-session.page.html',
  styleUrl: './room-session.page.css',
})
export class RoomSessionPage {
  private readonly api = inject(RoomsApi);
  private readonly marketApi = inject(MarketApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly tokens = inject(TokenStore);
  private destroyed = false;
  private sinceSeq = 0;
  private pollTimer: number | null = null;
  private streamAbort: AbortController | null = null;

  protected readonly room = signal<RoomDetail | null>(null);
  protected readonly portfolio = signal<Record<string, unknown> | null>(null);
  protected readonly credit = signal<Record<string, unknown> | null>(null);
  protected readonly messages = signal<{ id: string; senderName: string; body: string; at: string }[]>([]);
  protected readonly events = signal<Record<string, unknown>[]>([]);
  protected readonly perturbations = signal<Record<string, unknown>[]>([]);
  protected readonly historicalBriefs = signal<Record<string, unknown>[]>([]);
  protected readonly archive = signal<Record<string, unknown> | null>(null);
  protected readonly forecastDebrief = signal<Record<string, unknown> | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly streamStatus = signal<'connecté' | 'reconnexion' | 'polling seul'>('polling seul');
  protected readonly sideTab = signal<'ticket' | 'story' | 'chat' | 'board' | 'committee'>('ticket');

  protected readonly instruments = signal<InstrumentView[]>([]);
  protected readonly symbol = signal('CTB');
  protected readonly range = signal<HistoryRange>('3M');
  protected readonly history = signal<PriceHistory | null>(null);
  protected readonly historyError = signal<string | null>(null);
  protected readonly marketError = signal<string | null>(null);
  protected readonly replay = signal<Record<string, unknown> | null>(null);
  /** Only the clock date: polling replaces the room object every few seconds and must not reload the chart. */
  private readonly simClock = computed(() => this.room()?.simClockDate ?? '');

  protected chatBody = '';
  protected convertPts = 50;
  protected rewardRef = 'my-first-trade';
  protected proposalSymbol = 'TEK';
  protected proposalQty = 10;
  protected proposalSide: 'BUY' | 'SELL' = 'BUY';
  protected proposalRationale = '';
  protected creditAmount = 2000;
  protected repayAmount = 500;
  protected orderQty = 10;
  protected orderSide: 'BUY' | 'SELL' = 'BUY';
  protected debriefChased = false;
  protected debriefSized = true;
  protected debriefSelfScore = 60;

  protected readonly formatMoney = formatMoney;
  protected readonly formatNumber = formatNumber;
  protected readonly fmtPrice = fmtPrice;
  protected readonly ranges = RANGES;
  protected readonly rangeLabel = RANGE_LABEL;

  protected readonly roomId = computed(() => this.route.snapshot.paramMap.get('id') ?? '');
  protected readonly roomKind = computed((): RoomKind | null => {
    const k = this.room()?.roomKind ?? (this.room()?.rules?.['roomKind'] as string | undefined);
    if (k === 'ARCHIVE' || k === 'ARENA' || k === 'FORECAST') return k;
    return null;
  });

  protected readonly selected = computed(() => {
    const sym = this.symbol();
    return this.instruments().find((i) => i.symbol === sym) ?? null;
  });

  protected readonly arenaBook = signal<Record<string, number>>({});

  protected readonly scripted = computed(() => {
    if (this.roomKind() === 'FORECAST') return forecastPath(this.forecast());
    return null;
  });

  protected readonly arenaSeries = computed(() => {
    if (this.roomKind() !== 'ARENA') return null;
    const history = this.history();
    const symbol = this.symbol();
    if (!history || history.symbol !== symbol || history.points.length < 1) return null;
    return applyArenaShocks(history.points, symbol, this.perturbations(), this.arenaFactor(symbol));
  });

  protected readonly chart = computed(() => {
    const arena = this.arenaSeries();
    if (arena && arena.points.length > 1) {
      const first = arena.points[0];
      const last = arena.points[arena.points.length - 1];
      const rangeChange = first.mid > 0 ? last.mid / first.mid - 1 : null;
      return { enough: true as const, points: arena.points, resolution: arena.resolution, rangeChange, symbol: this.symbol() };
    }
    const scripted = this.scripted();
    if (scripted && scripted.points.length > 1) {
      const first = scripted.points[0];
      const last = scripted.points[scripted.points.length - 1];
      const rangeChange = first.mid > 0 ? last.mid / first.mid - 1 : null;
      return { enough: true as const, points: scripted.points, resolution: scripted.resolution, rangeChange, symbol: scripted.symbol };
    }
    const history = this.history();
    const symbol = this.symbol();
    if (!history || history.symbol !== symbol) return null;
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

  protected readonly chartShocks = computed((): ChartShock[] => {
    const archive = this.replay()?.['shocks'];
    if (Array.isArray(archive) && archive.length) {
      return archive.map((s) => {
        const row = s as Record<string, unknown>;
        return { date: String(row['date'] ?? ''), label: String(row['title'] ?? ''), severity: String(row['severity'] ?? '') };
      });
    }
    const arena = this.arenaSeries();
    if (arena?.shocks.length) return arena.shocks;
    const scripted = this.scripted();
    return scripted?.shocks ?? [];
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
    if (this.roomKind() === 'ARENA') {
      const preferred = ['CTB', 'TEK', 'MDX', 'SFX', 'OLV', 'ATL', 'GOV', 'OILX'];
      const ranked = [...base];
      ranked.sort((a, b) => {
        const ia = preferred.indexOf(a.symbol);
        const ib = preferred.indexOf(b.symbol);
        return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
      });
      const fictional = ranked.filter((i) => preferred.includes(i.symbol));
      return (fictional.length ? fictional : ranked).slice(0, 8);
    }
    if (this.roomKind() !== 'ARCHIVE') return base.slice(0, 8);
    const preferred = ['SPX', 'SPY', 'VIX', 'DJI', 'BIAT', 'TUNINDEX'];
    const ranked = [...base];
    ranked.sort((a, b) => {
      const ia = preferred.indexOf(a.symbol);
      const ib = preferred.indexOf(b.symbol);
      return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
    });
    return ranked.slice(0, 8);
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      if (this.pollTimer != null) window.clearInterval(this.pollTimer);
      this.streamAbort?.abort();
    });

    effect(() => {
      if (this.roomKind() !== 'ARENA') return;
      const preferred = ['CTB', 'TEK', 'MDX', 'SFX', 'OLV', 'ATL', 'GOV', 'OILX'];
      if (!preferred.includes(this.symbol())) untracked(() => this.symbol.set('CTB'));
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
      const kind = this.roomKind();
      const id = this.roomId();
      this.simClock();
      if (!symbol && kind !== 'ARCHIVE') return;
      let cancelled = false;
      untracked(() => this.historyError.set(null));
      const load =
        kind === 'ARCHIVE' && id
          ? this.api.archiveReplay(id, symbol).then((data) => {
              if (cancelled || this.destroyed) return;
              this.replay.set(data);
              const points = (data['points'] as PriceHistory['points']) ?? [];
              const sym = String(data['symbol'] ?? symbol);
              this.history.set({
                symbol: sym,
                range: 'ALL',
                resolution: '1d',
                currency: 'USD',
                provenance: {
                  providerId: String(data['source'] ?? 'REFERENCE'),
                  kind: 'HISTORICAL',
                  currency: 'USD',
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
    await Promise.all([this.reload(), this.loadMarket()]);
    this.pollTimer = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        void this.pollState();
        void this.loadMarket(true);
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
      // An Archive replay may chart a reference series (e.g. SPX) that is not in the tradable list: keep it.
      const replaySymbol = this.roomKind() === 'ARCHIVE' ? String(this.replay()?.['symbol'] ?? '') : '';
      if (!list.some((i) => i.symbol === this.symbol()) && this.symbol() !== replaySymbol && list[0]) {
        this.symbol.set(list[0].symbol);
      }
    } catch (err) {
      if (!this.destroyed && !soft) {
        this.marketError.set(describeApiError(err, 'Marché indisponible.'));
      }
    }
  }

  /** Lightweight instrument set for the room rail (avoids the full market book). */
  private async loadRoomTapeInstruments(): Promise<InstrumentView[]> {
    const kind = this.roomKind();
    const preferred =
      kind === 'ARCHIVE'
        ? ['SPX', 'SPY', 'VIX', 'DJI', 'BIAT', 'TUNINDEX', 'SFBT', 'TJARI']
        : ['CTB', 'TEK', 'MDX', 'SFX', 'OLV', 'ATL', 'GOV'];
    const found = await Promise.all(
      preferred.map(async (sym) => {
        try {
          return await this.marketApi.instrument(sym);
        } catch {
          return null;
        }
      }),
    );
    const list = found.filter((i): i is InstrumentView => i != null);
    if (list.length) return list;
    // Last resort: small search, never the unfiltered 1000+ book inside a room.
    const snap = await this.marketApi.instruments({ q: preferred[0] ?? 'CTB' });
    return snap.instruments ?? [];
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
      this.streamStatus.set('polling seul');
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
          this.streamStatus.set('polling seul');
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
    if (type.startsWith('ARENA_')) {
      this.perturbations.update((cur) => [payload, ...cur].slice(0, 40));
      const book = payload['book'];
      if (book && typeof book === 'object') this.arenaBook.set(book as Record<string, number>);
      this.sideTab.set('story');
    }
    if (type === 'HISTORICAL_BRIEF') {
      this.historicalBriefs.update((cur) => {
        if (cur.some((b) => b['date'] === payload['date'])) return cur;
        return [...cur, payload];
      });
      this.sideTab.set('story');
    }
    if (
      [
        'ORDER_EVENT',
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
      const state = detail.rules?.['arenaState'];
      if (state && typeof state === 'object') {
        const book = (state as Record<string, unknown>)['book'];
        if (book && typeof book === 'object') this.arenaBook.set(book as Record<string, number>);
      }
      if (detail.roomKind === 'ARCHIVE' || detail.rules?.['roomKind'] === 'ARCHIVE') {
        const arch = (detail.archive as Record<string, unknown>) ?? (await this.api.archive(id).catch(() => null));
        if (arch) {
          this.archive.set(arch);
          this.historicalBriefs.set((arch['briefsRevealed'] as Record<string, unknown>[]) ?? []);
        }
      }
      const [msgs, pf, cr] = await Promise.all([
        this.api.messages(id),
        detail.you?.['portfolioId'] ? this.api.portfolio(id).catch(() => null) : Promise.resolve(null),
        detail.you?.['portfolioId'] ? this.api.credit(id).catch(() => null) : Promise.resolve(null),
      ]);
      if (this.destroyed) return;
      this.messages.set(msgs.messages);
      this.portfolio.set(pf);
      this.credit.set(cr);
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger la session.'));
    }
  }

  private async pollState(): Promise<void> {
    const id = this.roomId();
    if (!id || !this.room()) return;
    try {
      const state = await this.api.state(id, this.sinceSeq);
      if (this.destroyed) return;
      for (const e of (state['events'] as Record<string, unknown>[]) ?? []) this.ingestEvent(e);
    } catch {
      /* soft */
    }
  }

  protected async run(action: () => Promise<unknown>, ok: string): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.notice.set(ok);
      await this.reload();
    } catch (err) {
      this.error.set(describeApiError(err, 'Action refusée.'));
    } finally {
      this.busy.set(false);
    }
  }

  /** True while Archive clock is still at the pre-crash peak (flat REFERENCE tape). */
  protected archiveAtPeak(rp: Record<string, unknown>): boolean {
    const dd = this.num(rp['drawdownFromPeakPct']);
    const hasNext = rp['nextShock'] != null;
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
    void this.run(() => this.api.advanceClock(this.roomId()), 'Horloge historique avancée.');
  }
  protected nextShock(): void {
    void this.run(() => this.api.nextShock(this.roomId()), 'Horloge avancée jusqu’au prochain choc.');
  }
  protected showTrough(): void {
    void this.run(() => this.api.revealTrough(this.roomId()), 'Creux révélé sur la courbe.');
  }
  protected async openCovid(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const room = await this.api.create({
        roomKind: 'ARCHIVE',
        archiveMode: 'COVID',
        title: 'Archive — Krach COVID-19',
      });
      await this.router.navigate(['/rooms', room.id]);
    } catch (err) {
      this.error.set(describeApiError(err, 'Impossible d’ouvrir l’archive COVID.'));
    } finally {
      this.busy.set(false);
    }
  }
  protected leave(): void {
    void this.run(() => this.api.leave(this.roomId()), 'Vous avez quitté la session.');
  }
  protected agentTick(): void {
    void this.run(async () => {
      const res = await this.api.agentTick(this.roomId());
      this.perturbations.update((cur) => [res.perturbation, ...cur].slice(0, 20));
      this.sideTab.set('story');
    }, 'Perturbation Arena injectée.');
  }
  protected submitForecastDebrief(): void {
    void this.run(async () => {
      const res = await this.api.forecastDebrief(this.roomId(), {
        chasedFirstNews: this.debriefChased,
        sizedForDrawdown: this.debriefSized,
        selfScore: this.debriefSelfScore,
      });
      if (res.debrief) this.forecastDebrief.set(res.debrief);
      this.sideTab.set('story');
    }, 'Debrief Forecast enregistré.');
  }

  protected async sendChat(): Promise<void> {
    const body = this.chatBody.trim();
    if (!body) return;
    await this.run(async () => {
      await this.api.postMessage(this.roomId(), body);
      this.chatBody = '';
    }, 'Message envoyé.');
  }

  protected convert(): void {
    void this.run(() => this.api.convertPoints(this.roomId(), this.convertPts, idem()), 'PMF convertis en capital.');
  }
  protected askCredit(): void {
    void this.run(() => this.api.requestCredit(this.roomId(), this.creditAmount, idem()), 'Crédit accordé.');
  }
  protected repay(): void {
    void this.run(() => this.api.repayCredit(this.roomId(), this.repayAmount, idem()), 'Remboursement enregistré.');
  }
  protected claimTutorial(): void {
    void this.run(
      () => this.api.claimReward(this.roomId(), 'TUTORIAL', this.rewardRef.trim() || 'tutorial-session'),
      'PMF tutoriel obtenus.',
    );
  }
  protected claimMission(): void {
    void this.run(
      () => this.api.claimReward(this.roomId(), 'MISSION', this.rewardRef.trim() || 'my-first-trade'),
      'PMF mission vérifiés et crédités.',
    );
  }
  protected proposeDecision(): void {
    void this.run(
      () =>
        this.api.proposeDecision(this.roomId(), {
          symbol: this.proposalSymbol.trim().toUpperCase(),
          side: this.proposalSide,
          type: 'MARKET',
          quantity: this.proposalQty,
          rationale: this.proposalRationale.trim(),
        }),
      'Proposition enregistrée.',
    );
  }
  protected vote(decisionId: string, vote: 'FOR' | 'AGAINST' | 'ABSTAIN'): void {
    void this.run(() => this.api.voteDecision(this.roomId(), decisionId, vote), 'Vote enregistré.');
  }
  protected executeDecision(decisionId: string): void {
    void this.run(() => this.api.executeDecision(this.roomId(), decisionId), 'Décision exécutée via le moteur.');
  }

  protected async trade(): Promise<void> {
    await this.run(async () => {
      const preview = await this.api.previewOrder(this.roomId(), {
        symbol: this.symbol().trim().toUpperCase(),
        side: this.orderSide,
        type: 'MARKET',
        quantity: this.orderQty,
      });
      const quote = preview['quote'] as { asOf?: string } | undefined;
      const version = Number(preview['portfolioVersion'] ?? 0);
      await this.api.submitOrder(this.roomId(), {
        symbol: this.symbol().trim().toUpperCase(),
        side: this.orderSide,
        type: 'MARKET',
        quantity: this.orderQty,
        clientOrderId: idem().replace(/[^A-Za-z0-9_-]/g, '').slice(0, 40).padEnd(8, '0'),
        expectedVersion: version,
        quoteAsOf: quote?.asOf,
      });
    }, 'Ordre simulé exécuté.');
  }

  protected arenaFactor(symbol: string): number {
    const v = this.arenaBook()[symbol];
    return typeof v === 'number' && v > 0 ? v : 1;
  }

  protected shownMid(mid: number | null | undefined, symbol: string): number {
    const base = mid ?? 0;
    return this.roomKind() === 'ARENA' ? base * this.arenaFactor(symbol) : base;
  }

  protected num(v: unknown): number {
    return typeof v === 'number' ? v : Number(v ?? 0);
  }
  protected str(v: unknown): string {
    return v == null ? '' : String(v);
  }
  protected kindLabel(kind: string | null): string {
    switch (kind) {
      case 'ARCHIVE':
        return 'Archive';
      case 'ARENA':
        return 'Arena';
      case 'FORECAST':
        return 'Forecast';
      default:
        return 'Session';
    }
  }
  protected forecast(): Record<string, unknown> | null {
    const r = this.room();
    if (!r) return null;
    if (r.forecast) return r.forecast;
    const nested = r.rules?.['forecastScenario'];
    return nested && typeof nested === 'object' ? (nested as Record<string, unknown>) : null;
  }
  protected verificationBadge(v: unknown): string {
    const s = String(v ?? 'UNVERIFIED');
    if (s === 'FALSE' || s === 'SIMULATED') return s;
    if (s === 'NONE') return 'CALME';
    return 'NON VÉRIFIÉ';
  }
}

interface ScriptedSeries {
  symbol: string;
  resolution: string;
  points: PriceHistoryPoint[];
  shocks: ChartShock[];
}

function candle(at: string, open: number, close: number): PriceHistoryPoint {
  return { at, mid: close, open, high: Math.max(open, close), low: Math.min(open, close), close };
}

function dayIso(index: number): string {
  return new Date(Date.UTC(2026, 0, 2 + index, 15, 0, 0)).toISOString();
}

function forecastPath(scenario: Record<string, unknown> | null): ScriptedSeries | null {
  if (!scenario) return null;
  const revealed = Math.max(1, Number(scenario['revealedDay'] ?? 1));
  const horizon = Math.max(revealed, Number(scenario['horizonDays'] ?? revealed));
  const events = Array.isArray(scenario['events']) ? (scenario['events'] as Record<string, unknown>[]) : [];
  let price = 100;
  const points: PriceHistoryPoint[] = [candle(dayIso(0), price, price)];
  const shocks: ChartShock[] = [];
  for (let day = 1; day <= revealed; day++) {
    const todays = events.filter((e) => Number(e['day']) === day);
    const move = todays.reduce((sum, e) => sum + Number(e['moveHintPct'] ?? 0), 0);
    const prev = price;
    price = Math.max(1, price * (1 + move / 100));
    const at = dayIso(day);
    points.push(candle(at, prev, price));
    const headline = todays.find((e) => String(e['type'] ?? '') !== 'BRIEF');
    if (headline) {
      shocks.push({
        date: at.slice(0, 10),
        label: String(headline['title'] ?? headline['type'] ?? 'Événement'),
        severity: Math.abs(move) >= 2 ? 'HIGH' : 'MEDIUM',
      });
    }
  }
  const label = scenario['archetypeLabel']
    ? String(scenario['archetypeLabel'])
    : `jour ${revealed} / ${horizon} · la suite n'est pas révélée`;
  return { symbol: 'FCST', resolution: label, points, shocks };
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

function applyArenaShocks(
  points: PriceHistoryPoint[],
  symbol: string,
  events: Record<string, unknown>[],
  factor: number,
): { points: PriceHistoryPoint[]; shocks: ChartShock[]; resolution: string } {
  const base = points.map((p) => ({ ...p }));
  const last = base[base.length - 1];
  const lastAt = Date.parse(last.at);
  let cursor = last.mid;
  const extras: PriceHistoryPoint[] = [];
  const shocks: ChartShock[] = [];
  let step = 0;
  for (const ev of [...events].reverse()) {
    const moves = Array.isArray(ev['moves']) ? (ev['moves'] as Record<string, unknown>[]) : [];
    const move = moves.find((m) => String(m['symbol']) === symbol);
    const pct = move ? Number(move['shockPct'] ?? 0) : 0;
    if (!pct) continue;
    const prev = cursor;
    cursor = prev * (1 + pct / 100);
    step += 1;
    const at = new Date((Number.isFinite(lastAt) ? lastAt : Date.now()) + step * 86_400_000).toISOString();
    extras.push(candle(at, prev, cursor));
    shocks.push({
      date: at.slice(0, 10),
      label: String(ev['headline'] ?? symbol),
      severity: Math.abs(pct) >= 2 ? 'CRITICAL' : 'HIGH',
    });
  }
  if (extras.length && cursor > 0) {
    const scale = (last.mid * factor) / cursor;
    for (const p of extras) {
      p.open = (p.open ?? p.mid) * scale;
      p.high = (p.high ?? p.mid) * scale;
      p.low = (p.low ?? p.mid) * scale;
      p.close = (p.close ?? p.mid) * scale;
      p.mid *= scale;
    }
  } else if (factor !== 1 && last.mid > 0) {
    const at = new Date((Number.isFinite(lastAt) ? lastAt : Date.now()) + 86_400_000).toISOString();
    extras.push(candle(at, last.mid, last.mid * factor));
  }
  const moved = factor === 1 ? 'carnet fictif' : `choc salle ×${factor.toFixed(3)}`;
  return { points: base.concat(extras), shocks, resolution: moved };
}
