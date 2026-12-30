import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { TurbosController } from '@pif/trading/turbos.controller';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';

/** /turbos in the new look: the issue of the day on the left, the ticket and the reason for the price on the right. */
@Component({
  selector: 'mtr-turbos-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './turbos.page.html',
  styleUrls: ['../shared/products.css', './turbos.page.css'],
})
export class TurbosPage extends TurbosController {
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  protected readonly tab = signal<'positions' | 'trades' | 'alerts'>('positions');
  private readonly order = viewChild<ElementRef<HTMLElement>>('order');
  private readonly prepared = computed(() => {
    const t = this.ticket();
    return t ? `${t.side} ${t.quote.product}` : null;
  });
  /** The position on the turbo of the ticket: only what is held can be sold. */
  protected readonly held = computed(() => {
    const product = this.ticket()?.quote.product;
    return this.range()?.positions.find((p) => p.product === product) ?? null;
  });
  /** Only the issue of the day is for sale; an older turbo can only be sold back. */
  protected readonly forSale = computed(() => {
    const product = this.ticket()?.quote.product;
    return !!this.range()?.products.some((q) => q.product === product);
  });

  constructor() {
    super();
    keepInView(this.order, this.prepared);
  }

  /** Leaving the field, it shows the quantity the order will carry, whatever was typed. */
  protected showQuantity(event: Event): void {
    (event.target as HTMLInputElement).value = String(this.quantity());
  }
}
