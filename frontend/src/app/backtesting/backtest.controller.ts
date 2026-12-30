import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import {
  BACKTEST_STRATEGIES,
  BacktestApi,
  type BacktestMarket,
  type BacktestPeriod,
  type BacktestResult,
  type BacktestRunRequest,
  type BacktestStrategyId,
} from '../core/api/backtest-api';
import { MarketApi, PortfolioApi, rememberedPortfolio, type InstrumentView } from '../core/api/trading-api';
import { formatNumber } from '../core/format/finance';
import type { ChartSeries } from '../shared/charts/charts.components';
import { frDate } from '../trading/chart-data-badge';
import { describeTradingError, dt, pct, signedDt, units } from '../trading/trading-format';

/** The moving-average rules tested by Brock, Lakonishok and LeBaron (1992): short and long periods, in sessions. */
export const AVERAGE_RULES: [number, number][] = [
  [1, 50],
  [1, 150],
  [5, 150],
  [1, 200],
  [2, 200],
];
/** A month, a quarter and a year of sessions. */
export const REBALANCINGS = [
  { every: 21, label: 'Chaque mois (21 séances)' },
  { every: 63, label: 'Chaque trimestre (63 séances)' },
  { every: 252, label: 'Chaque année (252 séances)' },
];
export const MAX_SHARES = 7;
const MIN_CASH = 1_000;
const MAX_CASH = 1_000_000;
const CHOICES_SHOWN = 8;
/** Two standard errors either side: the usual 95 % threshold. */
const Z_95 = 1.96;

const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** What the backtest page does, whatever its look: choose a strategy, shares and a period, run it, read the result. */
@Directive()
export abstract class BacktestController {
  private readonly backtests = inject(BacktestApi);
  private readonly instruments = signal<InstrumentView[] | null>(null);
  protected readonly periods = signal<BacktestPeriod[]>([]);
  private destroyed = false;

  protected readonly strategies = BACKTEST_STRATEGIES;
  protected readonly averageRules = AVERAGE_RULES;
  protected readonly rebalancings = REBALANCINGS;
  protected readonly maxShares = MAX_SHARES;

  protected readonly loading = signal(true);
  protected readonly loadError = signal<string | null>(null);
  protected readonly runError = signal<string | null>(null);
  protected readonly running = signal(false);
  protected readonly result = signal<BacktestResult | null>(null);
  /** The settings behind the result shown, to say when they have changed since. */
  protected readonly ran = signal<string | null>(null);

  protected readonly market = signal<BacktestMarket>('TN');
  protected readonly strategy = signal<BacktestStrategyId>('BUY_AND_HOLD');
  protected readonly averages = signal(0);
  protected readonly every = signal(REBALANCINGS[0].every);
  private readonly chosen = signal<string[]>([]);
  protected readonly query = signal('');
  protected readonly from = signal('');
  protected readonly to = signal('');
  protected readonly cash = signal(100_000);

  protected readonly money = dt;
  protected readonly signedMoney = signedDt;
  protected readonly pct = pct;
  protected readonly units = units;
  protected readonly frDate = frDate;
  protected readonly two = (value: number) => `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 2)}`;
  protected readonly axis = (value: number) => formatNumber(value, 0);
  protected readonly ruleLabel = ([short, long]: [number, number]) =>
    short === 1 ? `Cours > moyenne ${long} séances` : `Moyenne ${short} > moyenne ${long} séances`;

  protected readonly period = computed(() => this.periods().find((p) => p.market === this.market()) ?? null);
  protected readonly single = computed(() => this.strategy() === 'MA_CROSSOVER');
  private readonly offered = computed(() =>
    (this.instruments() ?? []).filter(
      (i) => !i.fictional && (i.market ?? 'TN') === this.market() && (i.assetClass === 'EQUITY' || i.assetClass === 'FUND'),
    ),
  );
  protected readonly currency = computed(() => this.offered()[0]?.currency ?? 'TND');
  protected readonly shares = computed(() => {
    const found = this.chosen().flatMap((symbol) => this.offered().find((i) => i.symbol === symbol) ?? []);
    return this.single() ? found.slice(0, 1) : found;
  });
  private readonly matches = computed(() => {
    const text = plain(this.query().trim());
    const taken = new Set(this.shares().map((i) => i.symbol));
    return this.offered()
      .filter((i) => !taken.has(i.symbol) && (!text || [i.name, i.symbol, i.sector].some((v) => plain(v).includes(text))))
      .sort((a, b) => a.name.localeCompare(b.name, 'fr'));
  });
  /** The list opens while a share is missing, then only when one is searched for. */
  protected readonly choosing = computed(
    () => this.query().trim() !== '' || this.shares().length < (this.strategy() === 'PERIODIC_REBALANCE' ? 2 : 1),
  );
  protected readonly choices = computed(() => this.matches().slice(0, CHOICES_SHOWN));
  protected readonly hidden = computed(() => this.matches().length - this.choices().length);

  /** What is missing before the test can run, in words; null when it can. */
  protected readonly missing = computed(() => {
    const p = this.period();
    if (!p) return this.loading() ? 'Lecture des séances…' : 'Aucune séance disponible sur ce marché.';
    const n = this.shares().length;
    if (n === 0) return this.single() ? 'Choisissez un titre.' : 'Choisissez au moins un titre.';
    if (this.strategy() === 'PERIODIC_REBALANCE' && n < 2) return 'Choisissez au moins deux titres : on rééquilibre entre eux.';
    if (!this.from() || !this.to() || this.from() >= this.to()) return 'La date de début doit précéder la date de fin.';
    if (this.from() > p.to || this.to() < p.from) return `Les séances connues vont du ${frDate(p.from)} au ${frDate(p.to)}.`;
    const cash = this.cash();
    if (!(cash >= MIN_CASH && cash <= MAX_CASH)) return `Le capital va de ${units(MIN_CASH)} à ${units(MAX_CASH)}.`;
    return null;
  });

  private readonly request = computed<BacktestRunRequest>(() => {
    const [shortPeriod, longPeriod] = AVERAGE_RULES[this.averages()];
    const strategy = this.strategy();
    return {
      strategy,
      symbols: this.shares().map((i) => i.symbol),
      start: `${this.from()}T00:00:00.000Z`,
      end: `${this.to()}T00:00:00.000Z`,
      params: strategy === 'MA_CROSSOVER' ? { shortPeriod, longPeriod } : strategy === 'PERIODIC_REBALANCE' ? { rebalanceEvery: this.every() } : {},
      initialCash: this.cash(),
    };
  });
  protected readonly changed = computed(() => this.result() !== null && this.ran() !== JSON.stringify(this.request()));

  /** The result in words, with the curve ready to draw. */
  protected readonly reading = computed(() => {
    const r = this.result();
    if (!r) return null;
    const names = r.symbols.map((s) => this.instruments()?.find((i) => i.symbol === s)?.name ?? s);
    const label = BACKTEST_STRATEGIES.find((s) => s.id === r.strategy)?.label ?? r.strategy;
    const dates = r.curve.map((p) => frDate(p.date));
    const series: ChartSeries[] = [{ label, values: r.curve.map((p) => p.equity), tone: 'brand', area: true }];
    if (r.reference) series.push({ label: 'Acheter et conserver', values: r.curve.map((p) => p.reference ?? 0), tone: 'violet' });
    const m = r.metrics;
    return {
      label,
      names: names.join(', '),
      gap: r.reference ? m.totalReturn - r.reference.totalReturn : null,
      /** Whether the Sharpe ratio differs from zero at the 95 % threshold; null when it is not measured. */
      beyondLuck: m.sharpe === null || m.sharpeStandardError === null ? null : Math.abs(m.sharpe) > Z_95 * m.sharpeStandardError,
      margin: m.sharpeStandardError === null ? null : Z_95 * m.sharpeStandardError,
      series,
      dates,
      ends: [dates[0], dates[dates.length - 1]] as [string, string],
      summary: `${label} : de ${dt(r.initialCash, r.currency)} à ${dt(r.finalEquity, r.currency)}.`,
    };
  });
  protected readonly nameOf = (symbol: string) => this.instruments()?.find((i) => i.symbol === symbol)?.name ?? symbol;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    const asked = inject(ActivatedRoute).snapshot.queryParamMap;
    const strategy = BACKTEST_STRATEGIES.find((s) => s.id === asked.get('strategy'));
    if (strategy) this.strategy.set(strategy.id);
    void this.load(inject(MarketApi), inject(PortfolioApi), asked.get('symbol')?.toUpperCase() ?? null);
  }

  private async load(markets: MarketApi, portfolios: PortfolioApi, symbol: string | null): Promise<void> {
    try {
      const [{ instruments }, catalog, accounts] = await Promise.all([
        markets.instruments(),
        this.backtests.strategies(),
        portfolios.list().then((l) => l.portfolios, () => []), // only used to open on the market of the account in use
      ]);
      if (this.destroyed) return;
      this.instruments.set(instruments);
      this.periods.set(catalog.markets);
      const share = instruments.find((i) => i.symbol === symbol);
      const market = share ? share.market : accounts.find((a) => a.id === rememberedPortfolio())?.market;
      this.chooseMarket((market ?? 'TN') as BacktestMarket);
      if (share) this.chosen.set([share.symbol]);
    } catch (err) {
      if (!this.destroyed) this.loadError.set(describeTradingError(err, "Les titres et les séances n'ont pas pu être lus."));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }

  protected chooseMarket(market: BacktestMarket): void {
    this.market.set(market);
    this.chosen.set([]);
    this.query.set('');
    this.from.set(this.period()?.from ?? '');
    this.to.set(this.period()?.to ?? '');
  }

  protected add(symbol: string): void {
    this.runError.set(null);
    if (this.single()) this.chosen.set([symbol]);
    else if (this.chosen().length < MAX_SHARES) this.chosen.update((list) => [...list, symbol]);
    this.query.set('');
  }

  protected remove(symbol: string): void {
    this.chosen.update((list) => list.filter((s) => s !== symbol));
  }

  protected async run(): Promise<void> {
    if (this.running() || this.missing()) return;
    const request = this.request();
    this.running.set(true);
    this.runError.set(null);
    try {
      const result = await this.backtests.run(request);
      if (this.destroyed) return;
      this.result.set(result);
      this.ran.set(JSON.stringify(request));
    } catch (err) {
      if (!this.destroyed) this.runError.set(describeTradingError(err, "Le test n'a pas pu être lancé."));
    } finally {
      if (!this.destroyed) this.running.set(false);
    }
  }
}
