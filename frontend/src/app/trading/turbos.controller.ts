import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import {
  PortfolioApi,
  TurbosApi,
  rememberPortfolio,
  rememberedPortfolio,
  type PortfolioSummary,
  type TurboAlert,
  type TurboPosition,
  type TurboQuote,
  type TurboRange,
  type TurboTradeView,
} from '../core/api/trading-api';
import { formatNumber, formatPercent } from '../core/format/finance';
import { frDate } from './options.controller';
import { describeTradingError } from './trading-format';

interface Ticket {
  quote: TurboQuote;
  side: 'BUY' | 'SELL';
}

/** Bands of distance to the barrier shown at once (the day's issue runs from 1 % to 50 %). */
export const DISTANCE_BANDS: readonly { label: string; min: number; max: number }[] = [
  { label: '< 3 %', min: 0, max: 0.03 },
  { label: '3 à 10 %', min: 0.03, max: 0.1 },
  { label: '10 à 25 %', min: 0.1, max: 0.25 },
  { label: '25 à 50 %', min: 0.25, max: 1 },
];

/** Euros with two decimals (turbos are quoted to the cent). */
export function eur(value: number | null | undefined): string {
  if (value === null || value === undefined) return '\u2014';
  return `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 2)} \u20ac`;
}

/** Euros to the thousandth: the parts of a price, before the issuer rounds it to the cent. */
export function eur3(value: number | null | undefined): string {
  if (value === null || value === undefined) return '\u2014';
  return `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 3)} \u20ac`;
}

export function pct(value: number | null | undefined, digits = 2): string {
  return value === null || value === undefined ? '\u2014' : formatPercent(value, { digits });
}

/** The brokerage of the simulated broker: 0,25 % of the amount, at least 0,50 € (as for shares). */
export function brokerage(amount: number, feeBps: number, minFee: number): number {
  if (amount <= 0) return 0;
  return Math.max(minFee, Math.round((amount * feeBps) / 10) / 1000); // to the thousandth of a euro
}

/** « Call 8 000 » / « Put 8 400 » with its initial strike. */
export function turboName(side: 'CALL' | 'PUT', initialStrike: number): string {
  return `${side === 'CALL' ? 'Call' : 'Put'} BEST ${formatNumber(initialStrike, 0)}`;
}

/** The initial strike in points from a product code TCAC-C-812-8240. */
export function initialStrikeOf(code: string): number {
  return Number(code.split('-')[3] ?? 0);
}

/**
 * State and actions of the CAC 40 turbos page, without any display: the euro accounts, the issue of the replayed
 * session, the ticket, the trades and the 10 % loss notices. Each front gives it its own template.
 */
@Directive()
export abstract class TurbosController {
  private readonly portfolios = inject(PortfolioApi);
  private readonly turbos = inject(TurbosApi);

  protected readonly eur = eur;
  protected readonly eur3 = eur3;
  protected readonly pct = pct;
  protected readonly frDate = frDate;
  protected readonly formatNumber = formatNumber;
  protected readonly turboName = turboName;
  protected readonly initialStrikeOf = initialStrikeOf;
  protected readonly bands = DISTANCE_BANDS;

  protected readonly loaded = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly accounts = signal<PortfolioSummary[]>([]);
  protected readonly portfolioId = signal<string | null>(null);
  protected readonly side = signal<'CALL' | 'PUT'>('CALL');
  protected readonly band = signal(0);
  protected readonly range = signal<TurboRange | null>(null);
  protected readonly trades = signal<TurboTradeView[]>([]);
  protected readonly alerts = signal<TurboAlert[]>([]);
  protected readonly ticket = signal<Ticket | null>(null);
  protected readonly quantity = signal(100);
  protected readonly busy = signal(false);
  protected readonly result = signal<string | null>(null);
  protected readonly tradeError = signal<string | null>(null);

  protected readonly visible = computed(() => {
    const r = this.range();
    const b = DISTANCE_BANDS[this.band()];
    if (!r || !b) return [];
    return r.products.filter((q) => q.distance >= b.min && q.distance < b.max); // a knocked-out one is at 0
  });
  protected readonly closedReason = computed(
    () => this.range()?.products.find((q) => !q.tradable && !q.knockedOutAt)?.closedReason ?? null,
  );
  protected readonly tradePrice = computed(() => {
    const t = this.ticket();
    return t ? (t.side === 'BUY' ? t.quote.ask : t.quote.bid) : null;
  });
  protected readonly amount = computed(() => Math.round((this.tradePrice() ?? 0) * this.quantity() * 1000) / 1000);
  protected readonly fee = computed(() => {
    const r = this.range();
    return r ? brokerage(this.amount(), r.rules.feeBps, r.rules.minFee) : 0;
  });

  constructor() {
    void this.init();
    const timer = window.setInterval(() => void this.refresh(), 30_000);
    inject(DestroyRef).onDestroy(() => window.clearInterval(timer));
  }

  private async init(): Promise<void> {
    try {
      const { portfolios } = await this.portfolios.list();
      const euros = portfolios.filter(
        (p) => p.baseCurrency === 'EUR' && p.status === 'ACTIVE' && p.accountType !== 'PEA',
      );
      this.accounts.set(euros);
      const remembered = rememberedPortfolio();
      const chosen = euros.find((p) => p.id === remembered) ?? euros[0] ?? null;
      this.loaded.set(true);
      if (chosen) this.selectPortfolio(chosen.id);
    } catch (e) {
      this.loaded.set(true);
      this.error.set(describeTradingError(e, 'Impossible de charger vos comptes.'));
    }
  }

  protected selectPortfolio(id: string): void {
    this.portfolioId.set(id);
    rememberPortfolio(id);
    this.ticket.set(null);
    this.range.set(null);
    void this.refresh();
  }

  protected selectSide(side: 'CALL' | 'PUT'): void {
    if (this.side() === side) return;
    this.side.set(side);
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    const id = this.portfolioId();
    const side = this.side();
    if (!id) return;
    // The account or the side may change while this is loading: a late answer must not replace the right one.
    const stale = () => id !== this.portfolioId() || side !== this.side();
    try {
      const [range, book] = await Promise.all([this.turbos.range(id, side), this.turbos.book(id)]);
      if (stale()) return;
      this.range.set(range);
      this.trades.set(book.trades);
      this.alerts.set(book.alerts);
      this.error.set(null);
      // keep the ticket on the same product, at its fresh quote
      const t = this.ticket();
      if (t) {
        const fresh =
          range.products.find((q) => q.product === t.quote.product) ??
          range.positions.find((p) => p.product === t.quote.product)?.quote ??
          null;
        const stillHeld = range.positions.some((p) => p.product === t.quote.product);
        const keep = fresh && !fresh.knockedOutAt && (t.side === 'BUY' || stillHeld);
        this.ticket.set(keep ? { quote: fresh, side: t.side } : null);
      }
    } catch (e) {
      if (stale()) return;
      this.error.set(describeTradingError(e, 'Impossible de charger l\u2019émission de turbos.'));
    }
  }

  protected isSelected(q: TurboQuote, side: 'BUY' | 'SELL'): boolean {
    const t = this.ticket();
    return !!t && t.side === side && t.quote.product === q.product;
  }

  protected pick(q: TurboQuote, side: 'BUY' | 'SELL'): void {
    this.ticket.set({ quote: q, side });
    this.result.set(null);
    this.tradeError.set(null);
  }

  protected sell(p: TurboPosition): void {
    if (!p.quote) return;
    this.ticket.set({ quote: p.quote, side: 'SELL' });
    this.quantity.set(p.quantity);
    this.result.set(null);
    this.tradeError.set(null);
  }

  protected setQuantity(value: string): void {
    const n = Math.floor(Number(value));
    this.quantity.set(Number.isFinite(n) ? Math.min(1_000_000, Math.max(1, n)) : 1);
  }

  protected async submit(): Promise<void> {
    const id = this.portfolioId();
    const t = this.ticket();
    const r = this.range();
    if (!id || !t || !r) return;
    this.busy.set(true);
    this.result.set(null);
    this.tradeError.set(null);
    try {
      const res = await this.turbos.trade(id, {
        product: t.quote.product,
        side: t.side,
        quantity: this.quantity(),
        clientOrderId: `turbo-${crypto.randomUUID()}`,
        expectedVersion: r.portfolio.version,
        quoteAsOf: t.quote.asOf,
      });
      this.result.set(
        `${res.trade.kind === 'BUY' ? 'Acheté' : 'Vendu'} ${formatNumber(Math.abs(res.trade.quantity), 0)} ` +
          `${turboName(res.trade.side, initialStrikeOf(res.trade.product))} à ${eur(res.trade.price)} (frais ${eur(res.trade.fee)}).`,
      );
    } catch (e) {
      this.tradeError.set(describeTradingError(e, 'Ordre refusé.'));
    } finally {
      this.busy.set(false);
      await this.refresh();
    }
  }

  protected sideOf(code: string): 'CALL' | 'PUT' {
    return code.split('-')[1] === 'P' ? 'PUT' : 'CALL';
  }

  protected kindLabel(t: TurboTradeView): string {
    if (t.kind === 'KNOCK_OUT') return 'Désactivation (barrière touchée)';
    return t.kind === 'BUY' ? 'Achat' : 'Vente';
  }

  protected shortDateTime(iso: string): string {
    const d = new Date(iso);
    return d.toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
  }
}
