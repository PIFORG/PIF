import type { EchoOrderDraft } from '../core/echo/echo-api';
import { EchoContextService } from '../core/echo/echo-context.service';
import { DestroyRef, Directive, computed, effect, inject, signal, untracked } from '@angular/core';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  inAssetClass,
  type AssetClass,
  type ExecutionView,
  type HistoricalReplay,
  type HistoryRange,
  type MarketSnapshot,
  type OrderView,
  type OrderBookView,
  type PortfolioSummary,
  type PriceHistory,
  type Quote,
  type SubmitOrderResult,
} from '../core/api/trading-api';
import { describeChartData } from './chart-data-badge';
import { REPLAY_SPEEDS, replayIntervalForSpeed, type ReplayProgress, type ReplaySpeed } from './pro-terminal-chart.component';
import { emptyTicket, toOrderTerms, type TicketDraft } from './ticket-draft';
import { assetClassLabel, dateTime, describeTradingError, dt, price, sectorLabel, shortTime, units } from './trading-format';
import { instrumentLabel } from '../shared/instrument-label/instrument-label';

export const DESK_RANGES: HistoryRange[] = ['1D', '5D', '1M', '3M', '6M', 'ALL'];
export const DESK_RANGE_LABELS: Record<HistoryRange, string> = {
  '1D': '1 j',
  '5D': '5 j',
  '1M': '1 mois',
  '3M': '3 mois',
  '6M': '6 mois',
  ALL: 'Tout',
};
const REFRESH_MS = 30_000;

export type DeskFilter = 'ALL' | 'WATCHLIST' | AssetClass;
export interface DeskToast {
  tone: 'pos' | 'neg' | 'amber';
  text: string;
}

export function resultMessage(result: SubmitOrderResult): DeskToast {
  const { order, executions } = result;
  const verb = order.side === 'BUY' ? 'Acheté' : 'Vendu';
  const prefix = result.replayed ? 'Cet ordre avait déjà été passé ; voici son résultat. ' : '';
  const fees = executions.reduce((sum, e) => sum + e.fee, 0);
  const filled =
    order.filledQuantity > 0
      ? `${verb} ${units(order.filledQuantity)} ${instrumentLabel(order.symbol)} à ${price(order.averagePrice)} DT en moyenne (frais ${dt(fees)}).`
      : '';
  switch (order.status) {
    case 'REJECTED':
      return { tone: 'neg', text: `${prefix}Ordre refusé : ${order.statusReason ?? 'il n\'a pas passé les contrôles.'}` };
    case 'FILLED':
      return { tone: 'pos', text: `${prefix}${filled}` };
    case 'CANCELLED':
    case 'EXPIRED':
      return { tone: 'amber', text: `${prefix}${filled} ${order.statusReason ?? ''}`.trim() };
    case 'PARTIALLY_FILLED':
      return { tone: 'amber', text: `${prefix}${filled} Les ${units(order.remainingQuantity)} unités restantes restent actives.` };
    case 'OPEN':
    default: {
      const what =
        order.type === 'STOP'
          ? `Stop-loss placé : ${units(order.quantity)} ${instrumentLabel(order.symbol)} seront vendus au marché si le dernier cours descend à ${price(order.stopPrice)} DT.`
          : order.type === 'TAKE_PROFIT'
            ? `Prise de bénéfices placée : ${units(order.quantity)} ${instrumentLabel(order.symbol)} seront vendus au marché si le dernier cours monte à ${price(order.stopPrice)} DT.`
          : `Votre ordre ${order.side === 'BUY' ? 'd\'achat' : 'de vente'} à cours limité de ${units(order.quantity)} ${instrumentLabel(order.symbol)} à ${price(order.limitPrice)} DT est en cours.`;
      return { tone: 'pos', text: `${prefix}${what}${order.expiresAt ? ` Il expire le ${dateTime(order.expiresAt)} s'il n'est pas exécuté.` : ''}` };
    }
  }
}

/**
 * Trading desk logic (portfolios, market, replay, activity polling), shared by every desk view.
 * A view extends this class and only supplies its template and styles.
 */
@Directive()
export abstract class TradingDeskController {
  private readonly marketApi = inject(MarketApi);
  private readonly portfolioApi = inject(PortfolioApi);
  private destroyed = false;

  protected readonly portfolios = signal<PortfolioSummary[] | null>(null);
  protected readonly activeId = signal<string | null>(null);
  protected readonly portfolioError = signal<string | null>(null);

  protected readonly market = signal<MarketSnapshot | null>(null);
  protected readonly marketError = signal<string | null>(null);
  protected readonly watched = signal<Set<string>>(new Set());
  protected readonly query = signal('');
  protected readonly filter = signal<DeskFilter>('ALL');

  protected readonly draft = signal<TicketDraft>(emptyTicket());
  protected readonly range = signal<HistoryRange>('1D');
  protected readonly history = signal<PriceHistory | null>(null);
  protected readonly historyError = signal<string | null>(null);
  /** Real instruments open in accelerated replay of their recorded sessions; CLOSE shows the static closes. */
  protected readonly chartMode = signal<'REPLAY' | 'CLOSE'>('REPLAY');
  protected readonly replayData = signal<HistoricalReplay | null>(null);
  protected readonly replayError = signal<string | null>(null);
  protected readonly replayRun = signal(0);
  protected readonly replayProgress = signal<ReplayProgress | null>(null);
  /** Play / Pause and speed of the replay: pausing or changing speed continues from the current session. */
  protected readonly replayPaused = signal(false);
  protected readonly replaySpeed = signal<ReplaySpeed>(60);
  protected readonly replaySpeeds = REPLAY_SPEEDS;
  protected readonly replayIntervalMs = computed(() => replayIntervalForSpeed(this.replaySpeed()));

  protected readonly openOrders = signal<OrderView[] | null>(null);
  protected readonly trades = signal<ExecutionView[] | null>(null);
  protected readonly cancelling = signal<string | null>(null);
  protected readonly toast = signal<DeskToast | null>(null);

  protected readonly ranges = DESK_RANGES;
  protected readonly rangeLabel = DESK_RANGE_LABELS;
  protected readonly dash = '\u2014';
  protected readonly dt = (value: number) => dt(value, this.portfolio()?.baseCurrency);
  protected readonly price = price;
  protected readonly units = units;
  protected readonly shortTime = shortTime;
  /** Width of a book level's bar: its quantity relative to the largest level shown on either side. */
  protected bookFill(quantity: number, book: OrderBookView): string {
    const max = Math.max(1, ...book.asks.map((l) => l.quantity), ...book.bids.map((l) => l.quantity));
    return `${Math.round((quantity / max) * 100)}%`;
  }

  /** BVMT trading phase in French (règlement de parquet, art. 3 et 8.5). */
  protected phaseLabel(phase: string): string {
    return (
      {
        CONTINUOUS: 'Continu',
        AUCTION: 'Fixing (cours unique)',
        CLOSED: 'Cotée au fixing — prochain fixing',
        RESERVED: 'Réservée — reprise',
        SUSPENDED: 'Suspendue (coupe-circuit) — reprise',
      } as Record<string, string>
    )[phase] ?? phase;
  }
  protected readonly dateTime = dateTime;
  protected readonly sectorLabel = sectorLabel;
  protected readonly assetClassLabel = assetClassLabel;

  protected readonly portfolio = computed(() => this.portfolios()?.find((p) => p.id === this.activeId()) ?? null);
  protected readonly symbol = computed(() => this.draft().symbol);
  protected readonly instrument = computed(() => this.market()?.instruments.find((i) => i.symbol === this.symbol()) ?? null);
  /** Quote of the selected instrument as the active portfolio trades on it (its footprint and reservations). */
  private readonly ownQuote = signal<(Quote & { symbol: string; portfolioId: string }) | null>(null);
  /** The desk shows the portfolio's own quote when loaded, the market quote otherwise. */
  protected readonly deskQuote = computed<Quote | null>(() => {
    const base = this.instrument()?.quote ?? null;
    const own = this.ownQuote();
    return own && own.symbol === this.symbol() && own.portfolioId === this.activeId() ? { ...base, ...own } : base;
  });
  protected readonly loading = computed(() => this.portfolios() === null);
  /** The portfolios offered by the heading picker, or null when there is nothing to pick. */
  protected readonly pickable = computed(() => {
    const list = this.portfolios();
    return list && list.length > 0 ? list : null;
  });
  protected readonly held = computed(() => this.portfolio()?.positions.find((p) => p.symbol === this.symbol()) ?? null);
  /** The market of the active portfolio: dinars trade the BVMT, euros Euronext Paris, dollars New York. */
  protected readonly deskMarket = computed(() => this.portfolio()?.market ?? 'TN');
  /** The tick of the latent book: 0.010 DT at the BVMT, the MiFID II grid in Paris, 0.01 $ in New York. */
  protected readonly tickText = computed(() => {
    const market = this.deskMarket();
    if (market === 'FR') return 'de la grille MiFID II (selon le prix et la liquidité)';
    return market === 'US' ? 'de 0,01 $' : 'de 0,010 DT';
  });
  private inDeskMarket(i: { market?: string; fictional?: boolean }): boolean {
    const market = i.market === 'FR' || i.market === 'US' ? i.market : 'TN';
    return market === this.deskMarket();
  }

  protected readonly visible = computed(() => {
    const text = this.query().trim().toLowerCase();
    const filter = this.filter();
    const watched = this.watched();
    return (this.market()?.instruments ?? []).filter((i) => {
      if (!this.inDeskMarket(i)) return false;
      if (filter === 'WATCHLIST' && !watched.has(i.symbol)) return false;
      if ((filter === 'EQUITY' || filter === 'FUND' || filter === 'BOND' || filter === 'COMMODITY') && !inAssetClass(i, filter)) {
        return false;
      }
      return !text || i.symbol.toLowerCase().includes(text) || i.name.toLowerCase().includes(text) || i.sector.toLowerCase().includes(text);
    });
  });
  /** Order ticket: only instruments eligible for paper trading (excludes non-tradable indices). */
  protected readonly tradableInstruments = computed(() =>
    (this.market()?.instruments ?? []).filter((i) => i.tradable !== false && this.inDeskMarket(i)),
  );

  /** True for a real (recorded) instrument, false for a fictional one, null while unknown. Stable across quote polls. */
  protected readonly isReal = computed(() => {
    const i = this.instrument();
    return i ? !i.fictional : null;
  });
  protected readonly replaying = computed(() => this.isReal() === true && this.chartMode() === 'REPLAY');
  /**
   * What the chart shows, always visible: recorded closes, an accelerated replay of them, or simulator output.
   * A replayed or simulated curve never passes for a live feed.
   */
  protected readonly dataBadge = computed(() => {
    const inst = this.instrument();
    return describeChartData(this.isReal(), this.chartMode(), this.replayProgress(), {
      speed: this.replaySpeed(),
      paused: this.replayPaused(),
      market: inst?.market ?? null,
      closeDate: inst?.quote?.asOf ?? null,
      assetClass: inst?.assetClass ?? null,
    });
  });

  protected setChartMode(mode: 'REPLAY' | 'CLOSE'): void {
    this.chartMode.set(mode);
  }

  protected restartReplay(): void {
    this.chartMode.set('REPLAY');
    this.replayPaused.set(false);
    this.replayRun.update((n) => n + 1);
  }

  /** Play / Pause. Play after the last session starts the replay over. */
  protected toggleReplay(): void {
    if (this.replayPaused()) {
      if (this.replayProgress()?.done) this.restartReplay();
      else this.replayPaused.set(false);
    } else if (this.replayProgress()?.done) {
      this.restartReplay();
    } else {
      this.replayPaused.set(true);
    }
  }

  protected setReplaySpeed(speed: ReplaySpeed): void {
    this.replaySpeed.set(speed);
  }

  /** Chart meta for the selected instrument, or null while history is missing / for another symbol. */
  protected readonly chart = computed(() => {
    const history = this.history();
    const symbol = this.symbol();
    if (!history || history.symbol !== symbol) return null;
    const first = history.points[0];
    const last = history.points[history.points.length - 1];
    const rangeChange = first && last && first.mid > 0 ? last.mid / first.mid - 1 : null;
    if (history.points.length <= 1) return { enough: false as const };
    return {
      enough: true as const,
      points: history.points,
      resolution: history.resolution,
      rangeChange,
    };
  });
  /** Parsed ticket for Finboursa's pre-trade check; null until symbol and a positive quantity are typed. */
  protected readonly echoDraft = computed<EchoOrderDraft | null>(() => {
    const d = this.draft();
    const qty = Number(d.quantity.trim());
    if (!d.symbol || !(qty > 0)) return null;
    const t = toOrderTerms(d);
    return { symbol: t.symbol, side: t.side, type: t.type, quantity: t.quantity, limitPrice: t.limitPrice ?? null, stopPrice: t.stopPrice ?? null };
  });
  private readonly echo = inject(EchoContextService);
  protected examineWithEcho(): void {
    this.echo.askEcho('Examiner le risque de cet ordre');
  }

  constructor() {
    void this.loadPortfolios();
    void this.loadMarket();
    const echoCtx = inject(EchoContextService);
    effect(() => echoCtx.publish({ symbol: this.symbol() || null, portfolioId: this.activeId(), orderDraft: this.echoDraft() }));
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));

    effect(() => {
      const id = this.activeId();
      untracked(() => {
        // Nothing is chosen until the list is loaded: clearing here would forget the portfolio to reopen.
        if (id) rememberPortfolio(id);
        this.openOrders.set(null);
        this.trades.set(null);
        if (id) void this.loadActivity(id);
      });
    });

    effect(() => {
      const id = this.activeId();
      const symbol = this.symbol();
      if (id && symbol) untracked(() => void this.loadOwnQuote(id, symbol));
    });

    /* Switching between a dinar and a euro account: the selected share follows the account's market. */
    effect(() => {
      const market = this.deskMarket();
      const instruments = this.market()?.instruments;
      untracked(() => {
        const current = this.instrument();
        if (!instruments || (current && this.inDeskMarket(current))) return;
        const first = instruments.find((i) => i.tradable !== false && this.inDeskMarket(i));
        if (first && market) this.selectSymbol(first.symbol);
      });
    });

    /* Quotes move every 5 minutes and resting orders are matched when the portfolio is read. */
    effect((onCleanup) => {
      const id = this.activeId();
      const timer = window.setInterval(() => {
        if (document.visibilityState !== 'visible') return;
        void this.loadMarket();
        if (id) void this.loadActivity(id);
      }, REFRESH_MS);
      onCleanup(() => window.clearInterval(timer));
    });

    /* Replay: load every recorded session of a real instrument once per symbol; the chart unrolls them. */
    effect((onCleanup) => {
      const symbol = this.symbol();
      if (!symbol || !this.replaying()) return;
      let cancelled = false;
      untracked(() => {
        this.replayError.set(null);
        this.replayProgress.set(null);
        this.replayPaused.set(false);
        if (this.replayData()?.symbol !== symbol) this.replayData.set(null);
      });
      this.marketApi
        .replay(symbol)
        .then((data) => {
          if (!cancelled) this.replayData.set(data);
        })
        .catch((err) => {
          if (!cancelled) {
            this.replayData.set(null);
            this.replayError.set(describeTradingError(err, 'Le rejeu historique n\'a pas pu être chargé.'));
          }
        });
      onCleanup(() => (cancelled = true));
    });

    effect((onCleanup) => {
      const symbol = this.symbol();
      const range = this.range();
      if (!symbol) return;
      let cancelled = false;
      untracked(() => this.historyError.set(null));
      this.marketApi
        .history(symbol, range)
        .then((data) => {
          if (cancelled) return;
          this.history.set(data);
          this.historyError.set(null);
        })
        .catch((err) => {
          if (!cancelled) {
            this.history.set(null);
            this.historyError.set(
              describeTradingError(
                err,
                'L\'historique des prix n\'a pas pu être chargé. Réessayez ou choisissez un autre instrument.',
              ),
            );
          }
        });
      onCleanup(() => (cancelled = true));
    });
  }

  private replacePortfolio(next: PortfolioSummary): void {
    this.portfolios.update((list) => (list ? list.map((p) => (p.id === next.id ? next : p)) : [next]));
  }

  private async loadPortfolios(): Promise<void> {
    try {
      const { portfolios: list } = await this.portfolioApi.list();
      if (this.destroyed) return;
      this.portfolios.set(list);
      this.portfolioError.set(null);
      const wanted = this.activeId() ?? rememberedPortfolio();
      this.activeId.set(list.find((p) => p.id === wanted)?.id ?? list[0]?.id ?? null);
    } catch (err) {
      if (this.destroyed) return;
      this.portfolios.update((list) => list ?? []);
      this.portfolioError.set(describeTradingError(err, 'Vos portefeuilles n\'ont pas pu être chargés.'));
    }
  }

  protected async loadMarket(): Promise<void> {
    try {
      const [data, watchlist] = await Promise.all([this.marketApi.instruments(), this.marketApi.watchlist()]);
      if (this.destroyed) return;
      this.market.set(data);
      this.watched.set(new Set(watchlist.items.map((item) => item.instrument.symbol)));
      this.marketError.set(null);
      this.draft.update((d) => {
        if (d.symbol) return d;
        const requested = new URLSearchParams(window.location.search).get('symbol');
        const tradable = data.instruments.filter((i) => i.tradable !== false);
        // A requested symbol is shown even when consultation-only (US archive, indices): chart + replay still play.
        const initial =
          data.instruments.find((i) => i.symbol === requested) ??
          tradable[0] ??
          data.instruments[0];
        return { ...d, symbol: initial?.symbol ?? '' };
      });
    } catch (err) {
      if (!this.destroyed) this.marketError.set(describeTradingError(err, 'Les données de marché n\'ont pas pu être chargées.'));
    }
  }

  private async loadActivity(id: string): Promise<void> {
    try {
      const [orders, executions, summary] = await Promise.all([
        this.portfolioApi.orders(id, 'open', 50),
        this.portfolioApi.executions(id, 15),
        this.portfolioApi.get(id),
      ]);
      if (this.destroyed) return;
      this.openOrders.set(orders.orders);
      this.trades.set(executions.executions);
      this.replacePortfolio(summary);
      const symbol = this.symbol();
      if (symbol) void this.loadOwnQuote(id, symbol);
    } catch (err) {
      if (!this.destroyed) this.portfolioError.set(describeTradingError(err, 'L\'activité du portefeuille n\'a pas pu être chargée.'));
    }
  }

  private async loadOwnQuote(id: string, symbol: string): Promise<void> {
    try {
      const quote = await this.portfolioApi.quote(id, symbol);
      if (!this.destroyed) this.ownQuote.set({ ...quote, portfolioId: id });
    } catch {
      // No price for this portfolio (consultation-only instrument): the desk keeps the market quote.
      if (!this.destroyed) this.ownQuote.set(null);
    }
  }

  protected async toggleWatch(target: string): Promise<void> {
    const isWatched = this.watched().has(target);
    try {
      const { items } = isWatched ? await this.marketApi.unwatch(target) : await this.marketApi.watch(target);
      if (!this.destroyed) this.watched.set(new Set(items.map((item) => item.instrument.symbol)));
    } catch (err) {
      if (!this.destroyed) this.toast.set({ tone: 'neg', text: describeTradingError(err, 'La liste de suivi n\'a pas pu être mise à jour.') });
    }
  }

  protected selectSymbol(next: string, side?: 'BUY' | 'SELL'): void {
    this.draft.update((d) =>
      d.symbol === next && !side
        ? d
        : {
            ...emptyTicket(next),
            side: side ?? d.side,
            type: (d.type === 'STOP' || d.type === 'TAKE_PROFIT') && side !== 'SELL' ? 'MARKET' : d.type,
          },
    );
  }

  protected onResult(result: SubmitOrderResult): void {
    this.replacePortfolio(result.portfolio);
    this.toast.set(resultMessage(result));
    const id = this.activeId();
    if (id) void this.loadActivity(id);
  }

  protected onStale(): void {
    const id = this.activeId();
    if (id) void this.loadActivity(id);
  }

  protected onCreated(created: PortfolioSummary): void {
    this.portfolios.update((list) => [...(list ?? []), created]);
    this.activeId.set(created.id);
  }

  protected async cancelOrder(order: OrderView): Promise<void> {
    const id = this.activeId();
    if (!id) return;
    this.cancelling.set(order.id);
    try {
      const result = await this.portfolioApi.cancel(id, order.id);
      if (this.destroyed) return;
      this.replacePortfolio(result.portfolio);
      this.toast.set({ tone: 'amber', text: `Ordre ${order.side === 'BUY' ? 'd\'achat' : 'de vente'} de ${instrumentLabel(order.symbol)} annulé.` });
      await this.loadActivity(id);
    } catch (err) {
      if (this.destroyed) return;
      this.toast.set({ tone: 'neg', text: describeTradingError(err, 'L\'ordre n\'a pas pu être annulé.') });
      await this.loadActivity(id);
    } finally {
      if (!this.destroyed) this.cancelling.set(null);
    }
  }

  protected value(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected setFilter(event: Event): void {
    this.filter.set(this.value(event) as DeskFilter);
  }
}
