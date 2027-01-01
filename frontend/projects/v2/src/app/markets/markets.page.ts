import { ChangeDetectionStrategy, Component, DestroyRef, type ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { NewsApi, type NewsFeed } from '@pif/core/api/news-api';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type Fundamentals,
  type HistoryRange,
  type InstrumentView,
  type MarketSnapshot,
  type MarketStatus,
  type PortfolioSummary,
  type PriceHistory,
} from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { formatNumber } from '@pif/core/format/finance';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { isIsinSymbol } from '@pif/shared/instrument-label/instrument-label';
import { frDate } from '@pif/trading/chart-data-badge';
import { dateTime, describeTradingError, dt, pct, shortTime } from '@pif/trading/trading-format';
import { PLACES, type MarketId } from '../market-choice/places';
import { boardOf } from '../shared/market-board';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';
import { type ListTab, type Sort, type SortKey, listOf, search, sessionLabels, sortBy } from './market-list';

const REFRESH_MS = 30_000;
/** One game day replays one session: 24 h of clock, then 30, 90 or 180 sessions. */
const RANGES: { id: HistoryRange; label: string; name: string }[] = [
  { id: '1D', label: '24 h', name: '24 heures' },
  { id: '1M', label: '30', name: '30 séances' },
  { id: '3M', label: '90', name: '90 séances' },
  { id: '6M', label: '180', name: '180 séances' },
];

/** /markets: one market at a time, in its currency; the share chosen in the list is shown on the right. */
@Component({
  selector: 'mtr-markets-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, LineChartComponent],
  templateUrl: './markets.page.html',
  styleUrls: ['../shared/accounts.css', './markets.page.css'],
})
export class MarketsPage {
  private readonly api = inject(MarketApi);
  private readonly newsApi = inject(NewsApi);
  private readonly router = inject(Router);
  private readonly user = inject(AuthService).user;
  private destroyed = false;

  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly snapshot = signal<MarketSnapshot | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly watched = signal<ReadonlySet<string>>(new Set());
  protected readonly watchError = signal<string | null>(null);
  private readonly portfolios = signal<PortfolioSummary[] | null>(null);
  protected readonly news = signal<NewsFeed | null>(null);

  protected readonly marketId = signal<MarketId>('TN');
  protected readonly tab = signal<ListTab>('shares');
  protected readonly query = signal('');
  protected readonly sector = signal<string | null>(null);
  protected readonly sort = signal<Sort>({ key: 'name', way: 1 });
  private readonly picked = signal<string | null>(null);
  /** The share the player chose, by opposition to the one shown by default: only this one moves the page. */
  protected readonly touched = signal<string | null>(null);

  protected readonly ranges = RANGES;
  protected readonly range = signal<HistoryRange>('1M');
  protected readonly history = signal<PriceHistory | null>(null);
  protected readonly historyError = signal<string | null>(null);
  protected readonly accounts = signal<Fundamentals | null>(null);
  private readonly status = signal<MarketStatus | null>(null);
  /** Where the replay of Tunis stands in our data; the server gives it for that market only. */
  protected readonly source = computed(() => (this.marketId() === 'TN' ? (this.status()?.replay ?? null) : null));

  protected readonly money = dt;
  protected readonly pct = pct;
  protected readonly frDate = frDate;
  protected readonly dateTime = dateTime;
  protected readonly shortTime = shortTime;
  protected readonly change = (percent: number | null) => (percent === null ? '—' : pct(percent / 100, true));
  /** The gap between buying and selling at once, as a share of the price: 29 basis points is 0,29 %. */
  protected readonly gap = (bps: number | undefined) => (bps === undefined ? '—' : bps > 0 && bps < 0.5 ? '< 0,01 %' : pct(bps / 10_000));
  protected readonly times = (value: number) => `${formatNumber(value, 1)} ×`;
  protected readonly millions = (value: number) => `${formatNumber(value / 1e6, 1)} M DT`;
  protected readonly code = (i: InstrumentView) => (isIsinSymbol(i.symbol) || i.symbol === i.name ? '' : `${i.symbol} · `);

  protected readonly place = computed(() => PLACES.find((p) => p.id === this.marketId())!);
  protected readonly cards = computed(() => {
    const all = this.snapshot();
    return PLACES.map((p) => ({ ...p, ...boardOf(all?.instruments ?? [], p.id), closure: all?.closedMarkets?.find((c) => c.market === p.id) ?? null }));
  });
  protected readonly closure = computed(() => this.cards().find((c) => c.id === this.marketId())?.closure ?? null);
  private readonly count = (tab: ListTab) => listOf(this.snapshot()?.instruments ?? [], tab, this.marketId(), this.watched()).length;
  protected readonly counts = computed(() => ({ shares: this.count('shares'), funds: this.count('funds'), watched: this.count('watched') }));

  private readonly held = computed(() => listOf(this.snapshot()?.instruments ?? [], this.tab(), this.marketId(), this.watched()));
  protected readonly sectors = computed(() => [...new Set(this.held().map((i) => i.sector))].sort((a, b) => a.localeCompare(b, 'fr')));
  protected readonly rows = computed(() => sortBy(search(this.held(), this.query(), this.sector()), this.sort()));

  /** The share on the right: the chosen one as long as its market is shown, else the first of the list. */
  protected readonly share = computed(() => {
    const chosen = this.snapshot()?.instruments.find((i) => i.symbol === this.picked());
    return chosen ?? this.rows()[0] ?? null;
  });
  private readonly shareSymbol = computed(() => this.share()?.symbol ?? null);
  private readonly shareMarket = computed(() => (this.share()?.market ?? 'TN') as MarketId);
  protected readonly sharePlace = computed(() => PLACES.find((p) => p.id === this.shareMarket())!);
  protected readonly account = computed(() => {
    const accounts = (this.portfolios() ?? []).filter((p) => (p.market ?? 'TN') === this.shareMarket());
    return accounts.find((p) => p.id === rememberedPortfolio()) ?? accounts[0] ?? null;
  });
  protected readonly accountsKnown = computed(() => this.portfolios() !== null);

  protected readonly chart = computed(() => {
    const h = this.history();
    const share = this.share();
    if (!h || !share || h.symbol !== share.symbol || h.points.length < 2) return null;
    const labels = sessionLabels(h);
    const first = h.points[0].mid;
    const last = h.points[h.points.length - 1].mid;
    const series: ChartSeries[] = [{ label: 'Cours', values: h.points.map((p) => p.mid), tone: 'brand', area: true }];
    return {
      series,
      labels,
      ends: [labels[0], labels[labels.length - 1]] as [string, string],
      move: last / first - 1,
      summary: `Cours de ${share.name}, de ${dt(first, share.currency)} à ${dt(last, share.currency)}.`,
    };
  });
  protected readonly axis = (value: number) => formatNumber(value, value >= 1000 ? 0 : 2);

  protected readonly headlines = computed(() => {
    const seen = new Set<string>();
    return (this.news()?.items ?? []).filter((n) => !seen.has(n.title) && seen.add(n.title));
  });

  private readonly sheet = viewChild<ElementRef<HTMLElement>>('sheet');

  constructor() {
    void this.load();
    void this.api.status().then((s) => this.status.set(s), () => undefined);
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') void this.load();
    }, REFRESH_MS);
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      window.clearInterval(timer);
    });
    inject(PortfolioApi)
      .list()
      .then(({ portfolios }) => {
        this.portfolios.set(portfolios);
        // the market of the account in use, unless the player has already looked at another one
        const mine = portfolios.find((p) => p.id === rememberedPortfolio())?.market;
        if (mine && !this.touchedMarket) this.marketId.set(mine);
      })
      .catch(() => this.portfolios.set([])); // the market stays readable; the button then leads to the accounts
    this.api
      .watchlist()
      .then((w) => this.watched.set(new Set(w.items.map((x) => x.instrument.symbol))))
      .catch(() => undefined);
    this.newsApi
      .feed()
      .then((feed) => this.news.set(feed))
      .catch(() => undefined);
    keepInView(this.sheet, this.touched);

    effect(() => {
      const symbol = this.shareSymbol();
      const range = this.range();
      untracked(() => void this.loadHistory(symbol, range));
    });
    effect(() => {
      const symbol = this.shareSymbol();
      untracked(() => void this.loadAccounts(symbol));
    });
  }

  private touchedMarket = false;

  protected async load(): Promise<void> {
    try {
      const snapshot = await this.api.instruments();
      if (this.destroyed) return;
      this.snapshot.set(snapshot);
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeTradingError(err, "Les cours n'ont pas pu être lus."));
    }
  }

  private async loadHistory(symbol: string | null, range: HistoryRange): Promise<void> {
    this.history.set(null);
    this.historyError.set(null);
    if (!symbol) return;
    const current = () => !this.destroyed && this.shareSymbol() === symbol && this.range() === range;
    try {
      const history = await this.api.history(symbol, range);
      if (current()) this.history.set(history);
    } catch (err) {
      if (current()) this.historyError.set(describeTradingError(err, "La courbe n'a pas pu être lue."));
    }
  }

  /** Published accounts exist for the shares of Tunis only; a company without any simply has no such card. */
  private async loadAccounts(symbol: string | null): Promise<void> {
    this.accounts.set(null);
    const share = this.share();
    if (!symbol || share?.market !== 'TN' || share.assetClass !== 'EQUITY') return;
    try {
      const found = await this.api.fundamentals(symbol);
      if (!this.destroyed && this.shareSymbol() === symbol && found.fiscalYear !== null) this.accounts.set(found);
    } catch {
      /* no published accounts in our sources */
    }
  }

  protected chooseMarket(id: MarketId): void {
    this.touchedMarket = true;
    this.marketId.set(id);
    this.chooseTab('shares');
  }

  protected chooseTab(tab: ListTab): void {
    this.tab.set(tab);
    this.query.set('');
    this.sector.set(null);
    this.picked.set(null);
    this.touched.set(null);
  }

  protected choose(symbol: string): void {
    this.touchedMarket = true;
    this.picked.set(symbol);
    this.touched.set(symbol);
  }

  /** A name starts from A, a change from the largest rise, a spread from the cheapest; again: the other way. */
  protected sortOn(key: SortKey): void {
    this.sort.update((s) => (s.key === key ? { key, way: s.way === 1 ? -1 : 1 } : { key, way: key === 'change' ? -1 : 1 }));
  }

  protected order(key: SortKey): 'ascending' | 'descending' | null {
    const s = this.sort();
    return s.key !== key ? null : s.way === 1 ? 'ascending' : 'descending';
  }

  protected async toggleWatch(symbol: string): Promise<void> {
    this.watchError.set(null);
    try {
      const { items } = this.watched().has(symbol) ? await this.api.unwatch(symbol) : await this.api.watch(symbol);
      if (!this.destroyed) this.watched.set(new Set(items.map((x) => x.instrument.symbol)));
    } catch (err) {
      if (!this.destroyed) this.watchError.set(describeTradingError(err, "Votre liste de titres suivis n'a pas pu être changée."));
    }
  }

  protected trade(symbol: string, account: PortfolioSummary): void {
    rememberPortfolio(account.id);
    void this.router.navigate(['/trading'], { queryParams: { symbol } });
  }
}
