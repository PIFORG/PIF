import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import {
  OptionsApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type OptionChain,
  type OptionPosition,
  type OptionQuote,
  type OptionTradeView,
  type PortfolioSummary,
} from '../core/api/trading-api';
import { formatNumber, formatPercent } from '../core/format/finance';
import { describeTradingError } from './trading-format';

interface Ticket {
  quote: OptionQuote;
  side: 'BUY' | 'SELL';
}

/** Dollars with two decimals (option prices are quoted to the cent). */
export function usd(value: number | null | undefined): string {
  if (value === null || value === undefined) return '\u2014';
  return `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 2)} $`;
}

export function pctOf(value: number | null | undefined, digits = 2): string {
  return value === null || value === undefined ? '\u2014' : formatPercent(value, { digits });
}

/** dd/mm/yyyy of an ISO date. */
export function frDate(iso: string): string {
  const [y, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}

/**
 * State and actions of the SPY options page, without any display: the accounts in dollars, the chain of the replayed
 * session, the ticket and the trades. Each front gives it its own template.
 */
@Directive()
export abstract class OptionsController {
  private readonly portfolios = inject(PortfolioApi);
  private readonly options = inject(OptionsApi);

  protected readonly usd = usd;
  protected readonly pctOf = pctOf;
  protected readonly frDate = frDate;
  protected readonly formatNumber = formatNumber;

  protected readonly loaded = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly dollarPortfolios = signal<PortfolioSummary[]>([]);
  protected readonly portfolioId = signal<string | null>(null);
  protected readonly chain = signal<OptionChain | null>(null);
  protected readonly trades = signal<OptionTradeView[]>([]);
  protected readonly expiryIndex = signal(0);
  protected readonly ticket = signal<Ticket | null>(null);
  protected readonly quantity = signal(1);
  protected readonly busy = signal(false);
  protected readonly result = signal<string | null>(null);
  protected readonly tradeError = signal<string | null>(null);

  protected readonly expiry = computed(() => this.chain()?.expiries[this.expiryIndex()] ?? null);
  protected readonly atmStrike = computed(() => {
    const c = this.chain();
    const e = this.expiry();
    if (!c || !e || e.rows.length === 0) return null;
    return e.rows.reduce((best, r) => (Math.abs(r.strike - c.spot.price) < Math.abs(best - c.spot.price) ? r.strike : best),
      e.rows[0].strike);
  });
  protected readonly closedReason = computed(() => {
    const e = this.expiry();
    return e?.rows.find((r) => !r.call.tradable)?.call.closedReason ?? null;
  });
  protected readonly tradePrice = computed(() => {
    const t = this.ticket();
    return t ? (t.side === 'BUY' ? t.quote.ask : t.quote.bid) : null;
  });
  protected readonly premium = computed(() => (this.tradePrice() ?? 0) * 100 * this.quantity());
  protected readonly commission = computed(
    () => (this.chain()?.inputs.commissionPerContract ?? 0) * this.quantity(),
  );
  /** What opening a short position will hold in the account. */
  protected readonly coverNote = computed(() => {
    const t = this.ticket();
    const c = this.chain();
    if (!t || !c || t.side !== 'SELL') return null;
    const held = c.positions.find((p) => p.contract === t.quote.contract)?.quantity ?? 0;
    const opened = Math.max(0, this.quantity() - Math.max(0, held));
    if (opened === 0) return null;
    return t.quote.right === 'PUT'
      ? `Put vendu garanti en cash : ${usd(t.quote.strike * 100 * opened)} resteront réservés jusqu'à l'échéance.`
      : `Call vendu couvert : ${opened * 100} actions SPY de votre compte resteront bloquées jusqu'à l'échéance.`;
  });

  constructor() {
    void this.init();
    const timer = window.setInterval(() => void this.refresh(), 30_000);
    inject(DestroyRef).onDestroy(() => window.clearInterval(timer));
  }

  private async init(): Promise<void> {
    try {
      const { portfolios } = await this.portfolios.list();
      const dollars = portfolios.filter((p) => p.baseCurrency === 'USD' && p.status === 'ACTIVE');
      this.dollarPortfolios.set(dollars);
      const remembered = rememberedPortfolio();
      const chosen = dollars.find((p) => p.id === remembered) ?? dollars[0] ?? null;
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
    this.chain.set(null);
    void this.refresh();
  }

  protected async refresh(): Promise<void> {
    const id = this.portfolioId();
    if (!id) return;
    try {
      const [chain, book] = await Promise.all([this.options.chain(id), this.options.book(id)]);
      if (id !== this.portfolioId()) return; // the account changed while this was loading
      this.chain.set(chain);
      this.trades.set(book.trades);
      this.error.set(null);
      if (this.expiryIndex() >= chain.expiries.length) this.expiryIndex.set(0);
      // keep the ticket on the same contract, at its fresh quote
      const t = this.ticket();
      if (t) {
        const fresh = chain.expiries
          .flatMap((e) => e.rows.flatMap((r) => [r.call, r.put]))
          .find((q) => q.contract === t.quote.contract);
        const held = chain.positions.find((p) => p.contract === t.quote.contract)?.quote;
        this.ticket.set(fresh || held ? { quote: (fresh ?? held)!, side: t.side } : null);
      }
    } catch (e) {
      if (id !== this.portfolioId()) return;
      this.error.set(describeTradingError(e, 'Impossible de charger la chaîne d\u2019options.'));
    }
  }

  protected isSelected(q: OptionQuote, side: 'BUY' | 'SELL'): boolean {
    const t = this.ticket();
    return !!t && t.side === side && t.quote.contract === q.contract;
  }

  protected pick(q: OptionQuote, side: 'BUY' | 'SELL'): void {
    this.ticket.set({ quote: q, side });
    this.result.set(null);
    this.tradeError.set(null);
  }

  protected close(q: OptionQuote, quantity: number): void {
    this.ticket.set({ quote: q, side: quantity > 0 ? 'SELL' : 'BUY' });
    this.quantity.set(Math.min(100, Math.abs(quantity)));
    this.result.set(null);
    this.tradeError.set(null);
  }

  protected setQuantity(value: string): void {
    const n = Math.floor(Number(value));
    this.quantity.set(Number.isFinite(n) ? Math.min(100, Math.max(1, n)) : 1);
  }

  protected async submit(): Promise<void> {
    const id = this.portfolioId();
    const t = this.ticket();
    const c = this.chain();
    if (!id || !t || !c) return;
    this.busy.set(true);
    this.result.set(null);
    this.tradeError.set(null);
    try {
      const r = await this.options.trade(id, {
        contract: t.quote.contract,
        side: t.side,
        quantity: this.quantity(),
        clientOrderId: `opt-${crypto.randomUUID()}`,
        expectedVersion: c.portfolio.version,
        quoteAsOf: t.quote.asOf,
      });
      this.result.set(
        `${r.trade.kind === 'BUY' ? 'Acheté' : 'Vendu'} ${Math.abs(r.trade.quantity)} ${r.trade.contract} à ${usd(r.trade.price)}` +
          ` (frais ${usd(r.trade.fee + r.trade.secFee)}).`,
      );
    } catch (e) {
      this.tradeError.set(describeTradingError(e, 'Ordre refusé.'));
    } finally {
      this.busy.set(false);
      await this.refresh();
    }
  }

  protected coverText(p: OptionPosition): string {
    if (p.quantity > 0) return '\u2014';
    return p.right === 'PUT'
      ? `Cash réservé : ${usd(p.strike * 100 * -p.quantity)}`
      : `Actions SPY bloquées : ${100 * -p.quantity}`;
  }

  protected kindLabel(t: OptionTradeView): string {
    if (t.kind === 'SETTLEMENT') return 'Échéance';
    return t.kind === 'BUY' ? 'Achat' : 'Vente';
  }

  protected shortDateTime(iso: string): string {
    const d = new Date(iso);
    return d.toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
  }
}
