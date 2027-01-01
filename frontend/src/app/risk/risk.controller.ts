import { DestroyRef, Directive, computed, effect, inject, signal, untracked } from '@angular/core';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type EquityHistory,
  type InstrumentView,
  type OrderTerms,
  type PortfolioAnalytics,
  type PortfolioSummary,
  type PreTradeRiskResult,
  type TradeSide,
} from '../core/api/trading-api';
import { EchoContextService } from '../core/echo/echo-context.service';
import { formatNumber } from '../core/format/finance';
import type { ChartSeries } from '../shared/charts/charts.components';
import { instrumentLabel, rememberInstrumentNames } from '../shared/instrument-label/instrument-label';
import { assetClassLabelPlural, dateTime, describeTradingError, dt, pct, signedDt } from '../trading/trading-format';

interface Detail {
  analytics: PortfolioAnalytics;
  history: EquityHistory;
}

/** One bar of the distribution: the sessions whose result lies in (from, to], in the unit of the account. */
export interface PnlBin {
  from: number;
  to: number;
  count: number;
  /** Beyond the VaR: one of the worst sessions. */
  tail: boolean;
}

/** The most bars a distribution is drawn with: an extreme session widens them instead of adding hundreds. */
const MAX_BINS = 40;

/**
 * The distribution of the simulated results. One edge falls on the VaR, so the tail bars hold exactly the sessions
 * the VaR leaves out; the width of a bar follows Freedman and Diaconis: 2 × interquartile range / ∛n.
 */
export function pnlBins(sorted: readonly number[], valueAtRisk: number): PnlBin[] {
  const n = sorted.length;
  if (n < 2) return [];
  const min = sorted[0];
  const max = sorted[n - 1];
  if (!(max > min)) return [];
  const quartile = (q: number) => sorted[Math.floor(q * (n - 1))];
  const width = Math.max((2 * (quartile(0.75) - quartile(0.25))) / Math.cbrt(n), (max - min) / (MAX_BINS - 2));
  const edge = -valueAtRisk;
  const indexOf = (v: number) => Math.ceil((v - edge) / width - 1e-9);
  const first = indexOf(min);
  const bins: PnlBin[] = [];
  for (let k = first; k <= indexOf(max); k++) bins.push({ from: edge + (k - 1) * width, to: edge + k * width, count: 0, tail: k <= 0 });
  for (const v of sorted) bins[indexOf(v) - first].count += 1;
  return bins;
}

/** The risk of the chosen account, measured by the server, without any display. */
@Directive()
export abstract class RiskController {
  private readonly api = inject(PortfolioApi);
  private readonly market = inject(MarketApi);
  private destroyed = false;

  protected readonly portfolios = signal<PortfolioSummary[] | null>(null);
  protected readonly activeId = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly detailError = signal<string | null>(null);
  private readonly instruments = signal<InstrumentView[]>([]);

  private readonly picked = signal<string | null>(null);
  protected readonly preSide = signal<TradeSide>('BUY');
  protected readonly preQuantity = signal(10);
  protected readonly preTrade = signal<PreTradeRiskResult | null>(null);
  protected readonly preTradeError = signal<string | null>(null);
  protected readonly preTradeLoading = signal(false);

  protected readonly dt = (value: number) => dt(value, this.portfolio()?.baseCurrency);
  protected readonly signed = (value: number) => signedDt(value, this.portfolio()?.baseCurrency);
  protected readonly pct = pct;
  protected readonly dateTime = dateTime;
  protected readonly signedPct = (v: number) => pct(v, true);
  protected readonly plainPct = (v: number) => pct(v);
  protected readonly twoDecimals = (v: number) => formatNumber(v, 2).replace('-', '\u2212');

  protected readonly portfolio = computed(() => this.portfolios()?.find((p) => p.id === this.activeId()) ?? null);
  protected readonly hasPortfolios = computed(() => (this.portfolios()?.length ?? 0) > 0);
  protected readonly analytics = computed(() => this.detail()?.analytics ?? null);

  /** What this account can trade: the instruments of its own market, by name. */
  protected readonly choices = computed(() => {
    const currency = this.portfolio()?.baseCurrency;
    const place = currency === 'EUR' ? 'FR' : currency === 'USD' ? 'US' : 'TN';
    return this.instruments()
      .filter((i) => i.tradable !== false && (i.market === 'FR' || i.market === 'US' ? i.market : 'TN') === place)
      .map((i) => ({ symbol: i.symbol, label: i.name && i.name !== i.symbol ? `${i.name}${instrumentLabel(i.symbol, i.name) === i.symbol ? ` (${i.symbol})` : ''}` : i.symbol }))
      .sort((a, b) => a.label.localeCompare(b.label, 'fr'));
  });
  /** The instrument to test: the one picked, else the largest line held, else the first of the market. */
  protected readonly preSymbol = computed(() => {
    const choices = this.choices();
    const known = (symbol: string | null | undefined) => (choices.some((c) => c.symbol === symbol) ? symbol : null);
    return known(this.picked()) ?? known(this.analytics()?.allocation.byInstrument[0]?.name) ?? choices[0]?.symbol ?? '';
  });

  protected readonly equityChart = computed(() => {
    const points = this.detail()?.history.points ?? [];
    if (points.length <= 2) {
      return {
        enough: false as const,
        description: `Le graphique commence après la première fin de journée du portefeuille (00:00 UTC). Pour l'instant : ${this.dt(points[0]?.equity ?? 0)} à la création, ${this.dt(points[points.length - 1]?.equity ?? 0)} maintenant.`,
      };
    }
    const first = points[0];
    const last = points[points.length - 1];
    const series: ChartSeries[] = [
      { label: 'Valeur', values: points.map((p) => p.equity), tone: 'brand', area: true },
      { label: 'Apports nets', values: points.map((p) => p.netContributions), tone: 'mauve', dashed: true },
    ];
    return {
      enough: true as const,
      series,
      summary: `La valeur est passée de ${this.dt(first.equity)} à ${this.dt(last.equity)} ; les apports nets sont de ${this.dt(last.netContributions)}.`,
      xLabels: [dateTime(first.at), dateTime(last.at)] as [string, string],
      minSpan: Math.max(1, last.equity * 0.01),
    };
  });

  /** The fall from the highest value, deposits and withdrawals left out: its top is the maximum drawdown shown. */
  protected readonly drawdownChart = computed(() => {
    const points = this.analytics()?.risk.drawdown ?? [];
    if (points.length <= 2) return { enough: false as const };
    const worst = points.reduce((a, b) => (b.value > a.value ? b : a));
    return {
      enough: true as const,
      series: [{ label: 'Sous le plus haut', values: points.map((p) => p.value), tone: 'brand', area: true }] as ChartSeries[],
      summary: `Baisse depuis le plus haut, dépôts et retraits retirés. La plus forte : ${pct(worst.value)}, le ${dateTime(worst.at)}.`,
      xLabels: [dateTime(points[0].at), dateTime(points[points.length - 1].at)] as [string, string],
      minSpan: 0.01,
    };
  });

  protected readonly bins = computed(() => {
    const risk = this.analytics()?.risk;
    return risk?.simulatedPnl && risk.valueAtRisk95.value !== null ? pnlBins(risk.simulatedPnl, risk.valueAtRisk95.value) : [];
  });

  protected readonly allocationItems = computed(() => {
    const a = this.analytics();
    if (!a) return [];
    return [
      ...a.allocation.byInstrument.filter((line) => line.weight !== null).map((line) => ({ label: instrumentLabel(line.name, line.label), weight: line.weight as number })),
      ...(a.allocation.cash.weight !== null ? [{ label: 'Espèces', weight: a.allocation.cash.weight }] : []),
    ];
  });

  protected readonly assetClassItems = computed(() =>
    (this.analytics()?.allocation.byAssetClass ?? [])
      .filter((line) => line.weight !== null)
      .map((line) => ({ label: assetClassLabelPlural(line.name), weight: line.weight as number })),
  );

  constructor() {
    void this.loadPortfolios();
    void this.loadInstruments();
    const echoCtx = inject(EchoContextService);
    effect(() => echoCtx.publish({ portfolioId: this.activeId() }));
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));

    effect(() => {
      const id = this.activeId();
      untracked(() => {
        // Nothing is chosen until the list is loaded: clearing here would forget the account to reopen.
        if (id) rememberPortfolio(id);
        this.detail.set(null);
        this.picked.set(null);
        this.clearPreTrade();
        if (id) void this.loadDetail(id);
      });
    });
  }

  private async loadPortfolios(): Promise<void> {
    try {
      const { portfolios: list } = await this.api.list();
      if (this.destroyed) return;
      this.portfolios.set(list);
      this.error.set(null);
      const wanted = this.activeId() ?? rememberedPortfolio();
      this.activeId.set(list.find((p) => p.id === wanted)?.id ?? list[0]?.id ?? null);
    } catch (err) {
      if (this.destroyed) return;
      this.portfolios.set([]);
      this.error.set(describeTradingError(err, "Vos portefeuilles n'ont pas pu être chargés."));
    }
  }

  private async loadInstruments(): Promise<void> {
    try {
      const { instruments } = await this.market.instruments();
      if (this.destroyed) return;
      rememberInstrumentNames(instruments);
      this.instruments.set(instruments);
    } catch (err) {
      if (!this.destroyed) this.preTradeError.set(describeTradingError(err, "La liste des titres n'a pas pu être chargée."));
    }
  }

  protected async loadDetail(id: string): Promise<void> {
    this.detailError.set(null);
    try {
      const [analytics, history, summary] = await Promise.all([this.api.analytics(id), this.api.history(id), this.api.get(id)]);
      // The account may change while this is loading: a late answer must not replace the right one.
      if (this.destroyed || id !== this.activeId()) return;
      rememberInstrumentNames(analytics.allocation.byInstrument.map((line) => ({ symbol: line.name, name: line.label })));
      this.detail.set({ analytics, history });
      this.portfolios.update((list) => (list ? list.map((p) => (p.id === summary.id ? summary : p)) : [summary]));
    } catch (err) {
      if (!this.destroyed && id === this.activeId()) this.detailError.set(describeTradingError(err, "Le risque de ce compte n'a pas pu être calculé."));
    }
  }

  protected retryDetail(): void {
    const id = this.activeId();
    if (id) void this.loadDetail(id);
  }

  /** Changes the order to test; the previous answer no longer describes it. */
  protected setPreTrade(change: { symbol?: string; side?: TradeSide; quantity?: string | number }): void {
    if (change.symbol !== undefined) this.picked.set(change.symbol);
    if (change.side !== undefined) this.preSide.set(change.side);
    if (change.quantity !== undefined) this.preQuantity.set(Number(change.quantity));
    this.clearPreTrade();
  }

  private clearPreTrade(): void {
    this.preTrade.set(null);
    this.preTradeError.set(null);
  }

  /** Asks the server what the order would change. Nothing is sent to the market. */
  protected async runPreTrade(): Promise<void> {
    const id = this.activeId();
    const symbol = this.preSymbol();
    if (!id || !symbol || this.preTradeLoading()) return;
    const quantity = this.preQuantity();
    if (!Number.isInteger(quantity) || quantity < 1) {
      this.preTrade.set(null);
      this.preTradeError.set('Indiquez une quantité entière, à partir de 1.');
      return;
    }
    const terms: OrderTerms = { symbol, side: this.preSide(), type: 'MARKET', quantity };
    const current = () =>
      !this.destroyed && id === this.activeId() && symbol === this.preSymbol() && terms.side === this.preSide() && quantity === this.preQuantity();
    this.preTradeLoading.set(true);
    this.clearPreTrade();
    try {
      const result = await this.api.preTradeRisk(id, terms);
      if (current()) this.preTrade.set(result);
    } catch (err) {
      if (current()) this.preTradeError.set(describeTradingError(err, "L'effet de cet ordre n'a pas pu être calculé."));
    } finally {
      if (!this.destroyed) this.preTradeLoading.set(false);
    }
  }
}
