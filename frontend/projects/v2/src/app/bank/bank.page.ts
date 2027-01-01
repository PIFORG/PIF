import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { BankController } from '@pif/trading/bank.controller';
import { dt, pct, signedDt } from '@pif/trading/trading-format';
import { accountPlace } from '../shared/account-kind';
import { initialsOf } from '../shell/initials';

type BookTab = 'statement' | 'exchanges' | 'safety';

/** /bank in the new look: what the bank holds for each account, every line of its statement, and the exchange desk. */
@Component({
  selector: 'mtr-bank-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './bank.page.html',
  styleUrls: ['../shared/accounts.css', './bank.page.css'],
})
export class BankPage extends BankController {
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  protected readonly book = signal<BookTab>('statement');
  protected readonly accountPlace = accountPlace;
  protected readonly pct = pct;
  protected readonly signed = (value: number) => signedDt(value, this.currency());
  protected readonly amountIn = (value: number, currency: string) => dt(value, currency);

  /** The largest inflow or outflow, the full length of a bar. */
  protected readonly widest = computed(() => Math.max(1e-9, ...this.flows().map((f) => Math.abs(f.amount))));
  protected readonly abs = Math.abs;

  protected convertNow(event: Event): void {
    event.preventDefault();
    void this.convert();
  }
}
