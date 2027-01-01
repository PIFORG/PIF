import { Directive, computed, inject, output, signal } from '@angular/core';
import { PortfolioApi, type PortfolioSummary } from '../core/api/trading-api';
import { currencyUnit, describeTradingError } from './trading-format';

const NAME = /^[\p{L}\p{N} .,'&()-]{1,60}$/u;
const CAPITAL = /^\d+(\.\d{1,3})?$/;

export type AccountChoice = 'TND-CTO' | 'EUR-CTO' | 'EUR-PEA' | 'USD-CTO';

/** Opening an account: its name, its currency and type, its virtual starting cash; without any display. */
@Directive()
export abstract class CreatePortfolioController {
  private readonly api = inject(PortfolioApi);
  readonly created = output<PortfolioSummary>();

  protected readonly name = signal('');
  protected readonly capital = signal('100000');
  /** Currency and account type: a dinar account trades the BVMT, a euro account Euronext Paris, a dollar account New York. */
  protected readonly account = signal<AccountChoice>('TND-CTO');
  protected readonly unit = computed(() => currencyUnit(this.account().split('-')[0]));
  protected readonly maxCapital = computed(() => (this.account() === 'EUR-PEA' ? 150_000 : 1_000_000));
  protected readonly error = signal<string | null>(null);
  protected readonly pending = signal(false);
  protected readonly nameValid = computed(() => NAME.test(this.name().trim()));
  protected readonly capitalValid = computed(() => {
    const value = Number(this.capital());
    return CAPITAL.test(this.capital().trim()) && value >= 1000 && value <= this.maxCapital();
  });

  protected async submit(event: Event): Promise<void> {
    event.preventDefault();
    if (!this.nameValid() || !this.capitalValid() || this.pending()) return;
    this.pending.set(true);
    this.error.set(null);
    try {
      const [currency, accountType] = this.account().split('-') as ['TND' | 'EUR' | 'USD', 'CTO' | 'PEA'];
      const portfolio = await this.api.create({
        name: this.name().trim(),
        initialCapital: Number(this.capital()),
        currency,
        accountType,
      });
      this.name.set('');
      this.created.emit(portfolio);
    } catch (err) {
      this.error.set(describeTradingError(err, 'Le portefeuille n\'a pas pu être créé.'));
    } finally {
      this.pending.set(false);
    }
  }
}
