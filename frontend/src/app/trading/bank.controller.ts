import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type BankStatement,
  type FxDesk,
  type FxQuote,
  type PortfolioSummary,
} from '../core/api/trading-api';
import { hasErrorCode } from '../core/api/errors';
import { formatNumber } from '../core/format/finance';
import { rememberInstrumentNames } from '../shared/instrument-label/instrument-label';
import { FX_STATUS } from './rule-status';
import { ENTRY_LABEL, dateTime, describeTradingError, dt, movementText } from './trading-format';

/** A rate to five decimals, French style. */
export function rate(value: number): string {
  return formatNumber(value, 5);
}

const thousandth = (value: number) => Math.round(value * 1000) / 1000;

/** An amount as typed: digits, a comma or a point, at most three decimals. Null when it is not one. */
export function typedAmount(raw: string): number | null {
  const text = raw.replace(/\s/g, '').replace(',', '.');
  if (!/^\d+(\.\d{1,3})?$/.test(text)) return null;
  const value = Number(text);
  return value > 0 ? value : null;
}

/** What one kind of operation brought to the account, or took from it. */
export interface BankFlow {
  kind: string;
  label: string;
  count: number;
  amount: number;
}

/** What a conversion costs in all, commission and spread, against the average rate of the day. */
export interface FxCost {
  amount: number;
  /** Share of the amount converted. */
  share: number;
}

/** The bank account of the chosen compte-titres and the exchange desk, without any display. */
@Directive()
export abstract class BankController {
  private readonly api = inject(PortfolioApi);
  private readonly market = inject(MarketApi);
  private destroyed = false;
  private quoteTimer: ReturnType<typeof setTimeout> | null = null;

  protected readonly rate = rate;
  protected readonly money = dt;
  protected readonly dateTime = dateTime;
  protected readonly movement = (label: string) => movementText(label, this.currency());
  protected readonly status = FX_STATUS;

  protected readonly loaded = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly accounts = signal<PortfolioSummary[]>([]);
  protected readonly portfolioId = signal<string | null>(null);
  protected readonly statement = signal<BankStatement | null>(null);
  protected readonly desk = signal<FxDesk | null>(null);
  protected readonly targetId = signal<string | null>(null);
  protected readonly amountText = signal('');
  protected readonly quote = signal<FxQuote | null>(null);
  protected readonly fxError = signal<string | null>(null);
  protected readonly done = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly account = computed(() => this.accounts().find((p) => p.id === this.portfolioId()) ?? null);
  /** The holder's other accounts in another currency: where this account's money can be converted to. */
  protected readonly targets = computed(() => {
    const from = this.account();
    return from ? this.accounts().filter((p) => p.id !== from.id && p.baseCurrency !== from.baseCurrency) : [];
  });
  protected readonly currency = computed(() => this.statement()?.currency ?? this.account()?.baseCurrency);
  /** Bank balance minus the courtier's cash, to the thousandth. */
  protected readonly gap = computed(() => {
    const s = this.statement();
    return s ? thousandth(s.balance - s.portfolioCash) : 0;
  });

  /** The statement summed by kind of operation. With what came before the oldest line shown, it gives the balance. */
  protected readonly flows = computed<BankFlow[]>(() => {
    const byKind = new Map<string, BankFlow>();
    for (const e of this.statement()?.entries ?? []) {
      const flow = byKind.get(e.kind) ?? { kind: e.kind, label: this.kindLabel(e.kind), count: 0, amount: 0 };
      byKind.set(e.kind, { ...flow, count: flow.count + 1, amount: thousandth(flow.amount + e.amount) });
    }
    return [...byKind.values()].sort((a, b) => b.amount - a.amount);
  });
  /** The balance before the oldest line shown: zero when the whole statement is there. */
  protected readonly before = computed(() => {
    const oldest = this.statement()?.entries.at(-1);
    return oldest ? thousandth(oldest.balanceAfter - oldest.amount) : 0;
  });

  protected readonly amount = computed(() => typedAmount(this.amountText()));
  protected readonly amountInvalid = computed(() => this.amountText().trim() !== '' && this.amount() === null);
  /** The quote can be accepted as it stands. */
  protected readonly convertible = computed(() => {
    const q = this.quote();
    return !!q && !q.refusal && q.credited > 0 && q.debited === this.amount() && !this.busy();
  });
  protected readonly cost = computed<FxCost | null>(() => {
    const q = this.quote();
    if (!q) return null;
    const atMid = q.debited * q.midRate;
    return atMid > 0 ? { amount: Math.max(0, thousandth(atMid - q.credited)), share: Math.max(0, 1 - q.credited / atMid) } : null;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.cancelQuote();
    });
    void this.init();
    void this.loadNames();
  }

  protected kindLabel(kind: string): string {
    return (ENTRY_LABEL as Record<string, string>)[kind] ?? kind;
  }

  /** A calendar date (YYYY-MM-DD) in French. */
  protected frDate(iso: string): string {
    const [y, m, d] = iso.split('-');
    return d && m && y ? `${d}/${m}/${y}` : iso;
  }

  protected setTarget(id: string): void {
    this.targetId.set(id);
    this.requestQuote();
  }

  protected setAmount(raw: string): void {
    this.amountText.set(raw);
    this.requestQuote();
  }

  /** Fills in a share of the cash that can leave the account. */
  protected useShare(share: number): void {
    const free = this.account()?.availableCash ?? 0;
    this.setAmount((Math.floor(free * share * 1000 + 1e-6) / 1000).toFixed(3).replace('.', ','));
  }

  protected selectPortfolio(id: string): void {
    this.cancelQuote();
    this.portfolioId.set(id);
    rememberPortfolio(id);
    this.error.set(null);
    this.statement.set(null);
    this.desk.set(null);
    this.quote.set(null);
    this.amountText.set('');
    this.fxError.set(null);
    this.done.set(null);
    this.targetId.set(this.targets()[0]?.id ?? null);
    void this.load(id);
  }

  protected retry(): void {
    const id = this.portfolioId();
    if (id) this.selectPortfolio(id);
    else void this.init();
  }

  protected async convert(): Promise<void> {
    const q = this.quote();
    const from = this.account();
    if (!q || !from || !this.convertible()) return;
    this.busy.set(true);
    this.fxError.set(null);
    try {
      const r = await this.api.exchange(from.id, {
        toPortfolioId: q.toPortfolioId,
        amount: q.debited,
        fixingDate: q.fixingDate,
        expectedVersion: from.version,
      });
      if (this.gone(from.id)) return;
      this.done.set(`Change effectué : ${dt(r.debited, r.from)} débités, ${dt(r.credited, r.to)} crédités.`);
      this.amountText.set('');
      this.quote.set(null);
      await this.reload(from.id);
    } catch (e) {
      if (this.gone(from.id)) return;
      let why = describeTradingError(e, 'La banque a refusé ce change.');
      if (hasErrorCode(e, 'FX_RATE_CHANGED', 'PORTFOLIO_CHANGED')) {
        // What the player saw is out of date: show the new rate and the new balance, so that they can decide again.
        await this.reload(from.id);
        await this.fetchQuote(from.id, q.toPortfolioId, q.debited);
        why += ' Le devis ci-dessus est à jour.';
      }
      if (!this.gone(from.id)) this.fxError.set(why);
    } finally {
      this.busy.set(false);
    }
  }

  /** True when an answer comes too late: the page is closed, or another account was chosen. */
  private gone(id: string): boolean {
    return this.destroyed || this.portfolioId() !== id;
  }

  private cancelQuote(): void {
    if (this.quoteTimer) clearTimeout(this.quoteTimer);
    this.quoteTimer = null;
  }

  /** Asks the bank what the conversion would give, once the player stops typing. */
  private requestQuote(): void {
    this.cancelQuote();
    this.done.set(null);
    this.fxError.set(null);
    const from = this.portfolioId();
    const to = this.targetId();
    const amount = this.amount();
    if (!from || !to || amount === null) {
      this.quote.set(null);
      return;
    }
    this.quoteTimer = setTimeout(() => void this.fetchQuote(from, to, amount), 300);
  }

  private async fetchQuote(from: string, to: string, amount: number): Promise<void> {
    const late = () => this.gone(from) || this.targetId() !== to || this.amount() !== amount;
    try {
      const q = await this.api.exchangeQuote(from, to, amount);
      if (!late()) this.quote.set(q);
    } catch (e) {
      if (late()) return;
      this.quote.set(null);
      this.fxError.set(describeTradingError(e, 'La banque ne peut pas coter ce change.'));
    }
  }

  private async reload(id: string): Promise<void> {
    try {
      const { portfolios } = await this.api.list();
      if (!this.destroyed) this.accounts.set(portfolios.filter((p) => p.status === 'ACTIVE'));
    } catch {
      /* the statement below says it if the server no longer answers */
    }
    if (!this.gone(id)) await this.load(id);
  }

  /** The statement names a share by its code: its name comes from the market. */
  private async loadNames(): Promise<void> {
    try {
      const { instruments } = await this.market.instruments();
      rememberInstrumentNames(instruments);
    } catch {
      /* the codes stay on screen: the statement does not depend on the names */
    }
  }

  private async init(): Promise<void> {
    this.error.set(null);
    try {
      const { portfolios } = await this.api.list();
      if (this.destroyed) return;
      const active = portfolios.filter((p) => p.status === 'ACTIVE');
      this.accounts.set(active);
      const remembered = rememberedPortfolio();
      const chosen = active.find((p) => p.id === remembered) ?? active[0];
      if (chosen) this.selectPortfolio(chosen.id);
      this.loaded.set(true);
    } catch (e) {
      if (!this.destroyed) this.error.set(describeTradingError(e, 'Impossible de charger vos comptes.'));
    }
  }

  private async load(id: string): Promise<void> {
    try {
      const [statement, desk] = await Promise.all([this.api.bank(id), this.api.exchangeDesk(id)]);
      if (this.gone(id)) return;
      this.statement.set(statement);
      this.desk.set(desk);
      this.error.set(null);
    } catch (e) {
      if (!this.gone(id)) this.error.set(describeTradingError(e, 'Impossible de lire le relevé de la banque.'));
    }
  }
}
