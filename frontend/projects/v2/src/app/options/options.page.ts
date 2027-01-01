import { ChangeDetectionStrategy, Component, ElementRef, afterRenderEffect, computed, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { OptionsController } from '@pif/trading/options.controller';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';

/** /options in the new look: the chain on the left, the ticket and the reason for the price on the right. */
@Component({
  selector: 'mtr-options-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './options.page.html',
  styleUrls: ['../shared/products.css', './options.page.css'],
})
export class OptionsPage extends OptionsController {
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  protected readonly tab = signal<'positions' | 'trades'>('positions');
  protected readonly sides = ['BUY', 'SELL'] as const;
  private readonly rows = viewChild<ElementRef<HTMLElement>>('rows');
  private readonly order = viewChild<ElementRef<HTMLElement>>('order');
  /** The contract and side being prepared; unchanged when only its price is refreshed. */
  private readonly prepared = computed(() => {
    const t = this.ticket();
    return t ? `${t.side} ${t.quote.contract}` : null;
  });
  /** The chain on screen; it stays the same when only its prices are refreshed. */
  private readonly shown = computed(() => {
    const e = this.expiry();
    return e ? `${this.portfolioId()} ${e.expiry}` : null;
  });

  constructor() {
    super();
    // Opens each chain on the strikes around the price of SPY.
    afterRenderEffect(() => {
      const box = this.rows()?.nativeElement;
      if (!this.shown() || !box) return;
      const row = box.querySelector<HTMLElement>('.atm');
      if (row) box.scrollTop = row.offsetTop - (box.clientHeight - row.offsetHeight) / 2;
    });
    keepInView(this.order, this.prepared);
  }

  /** Leaving the field, it shows the quantity the order will carry (1 to 100), whatever was typed. */
  protected showQuantity(event: Event): void {
    (event.target as HTMLInputElement).value = String(this.quantity());
  }
}
