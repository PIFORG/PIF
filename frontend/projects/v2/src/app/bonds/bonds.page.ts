import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type InstrumentView,
  type PortfolioSummary,
  type SubmitOrderResult,
} from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { formatNumber } from '@pif/core/format/finance';
import { BondsController } from '@pif/trading/bonds.controller';
import { emptyTicket, type TicketDraft } from '@pif/trading/ticket-draft';
import { resultMessage, type DeskToast } from '@pif/trading/trading-desk.controller';
import { describeTradingError, signedDt } from '@pif/trading/trading-format';
import { DeskTicketComponent } from '../desk/desk-ticket.component';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';
import { priceMove } from './price-move';

/** /bonds in the new look: the quoted lines on the left, the desk's own ticket and the reason for the price on the right. */
@Component({
  selector: 'mtr-bonds-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DeskTicketComponent],
  templateUrl: './bonds.page.html',
  styleUrls: ['../shared/products.css', './bonds.page.css'],
})
export class BondsPage extends BondsController {
  private readonly portfolioApi = inject(PortfolioApi);
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  protected readonly formatNumber = formatNumber;
  protected readonly signedDt = signedDt;
  protected readonly priceMove = priceMove;

  protected readonly tab = signal<'positions' | 'unquoted' | 'rules'>('positions');
  /** The dinar accounts, or null until they are loaded: BTA are quoted in Tunis. */
  protected readonly accounts = signal<PortfolioSummary[] | null>(null);
  protected readonly accountId = signal<string | null>(null);
  protected readonly accountError = signal<string | null>(null);
  protected readonly draft = signal<TicketDraft>(emptyTicket());
  protected readonly toast = signal<DeskToast | null>(null);
  private readonly instruments = signal<InstrumentView[]>([]);
  private readonly order = viewChild<ElementRef<HTMLElement>>('order');

  protected readonly account = computed(() => this.accounts()?.find((p) => p.id === this.accountId()) ?? null);
  protected readonly quoted = computed(() => this.lines().filter((l) => l.quoted));
  protected readonly unquoted = computed(() => this.lines().filter((l) => !l.quoted));
  protected readonly line = computed(() => this.quoted().find((l) => l.symbol === this.draft().symbol) ?? null);
  /** The ticket offers the lines quoted at this session, in the order of the list, and nothing else. */
  protected readonly offered = computed(() => {
    const tradable = new Map(this.instruments().filter((i) => i.tradable !== false).map((i) => [i.symbol, i]));
    return this.quoted().flatMap((l) => tradable.get(l.symbol) ?? []);
  });
  protected readonly holdings = computed(() =>
    (this.account()?.positions ?? [])
      .filter((p) => p.assetClass === 'BOND')
      .map((position) => ({ position, line: this.quoted().find((l) => l.symbol === position.symbol) ?? null })),
  );
  protected readonly bondsValue = computed(() => this.holdings().reduce((sum, h) => sum + h.position.marketValue, 0));
  /** Lowest and highest yields on sale. */
  protected readonly yields = computed(() => {
    const all = this.quoted().flatMap((l) => (l.yieldPct === undefined ? [] : [l.yieldPct]));
    return all.length > 0 ? { min: Math.min(...all), max: Math.max(...all) } : null;
  });
  private readonly prepared = computed(() => {
    const d = this.draft();
    return d.symbol ? `${d.side} ${d.symbol}` : null;
  });

  constructor() {
    super();
    void this.loadInstruments();
    void this.loadAccounts();
    // A new session may have paid a coupon: the accounts are read again, as the prices are.
    const timer = window.setInterval(() => void this.loadAccounts(), 60_000);
    inject(DestroyRef).onDestroy(() => window.clearInterval(timer));
    keepInView(this.order, this.prepared);
  }

  private async loadAccounts(): Promise<void> {
    try {
      const { portfolios } = await this.portfolioApi.list();
      const dinars = portfolios.filter((p) => p.baseCurrency === 'TND' && p.status === 'ACTIVE');
      const wanted = this.accountId() ?? rememberedPortfolio();
      this.accounts.set(dinars);
      this.accountId.set((dinars.find((p) => p.id === wanted) ?? dinars[0])?.id ?? null);
      this.accountError.set(null);
    } catch (err) {
      this.accountError.set(describeTradingError(err, 'Vos comptes n\u2019ont pas pu être chargés.'));
    }
  }

  private async loadInstruments(): Promise<void> {
    try {
      const { instruments } = await this.api.instruments();
      this.instruments.set(instruments.filter((i) => i.assetClass === 'BOND'));
    } catch (err) {
      this.accountError.set(describeTradingError(err, 'Les lignes négociables n\u2019ont pas pu être chargées.'));
    }
  }

  protected selectAccount(id: string): void {
    this.accountId.set(id);
    rememberPortfolio(id);
    this.draft.set(emptyTicket());
    this.toast.set(null);
  }

  protected buy(symbol: string): void {
    this.draft.set(emptyTicket(symbol));
    this.toast.set(null);
  }

  protected sell(symbol: string, quantity: number): void {
    this.draft.set({ ...emptyTicket(symbol), side: 'SELL', quantity: String(quantity) });
    this.toast.set(null);
  }

  protected onResult(result: SubmitOrderResult): void {
    this.accounts.update((list) => list?.map((p) => (p.id === result.portfolio.id ? result.portfolio : p)) ?? null);
    this.toast.set(resultMessage(result));
  }

  protected onStale(): void {
    void this.loadAccounts();
  }
}
