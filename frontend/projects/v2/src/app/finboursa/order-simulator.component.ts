import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { describeApiError } from '@pif/core/api/errors';
import { EchoApi, type EchoAnswer, type EchoOrderDraft } from '@pif/core/echo/echo-api';
import { formatNumber } from '@pif/core/format/finance';
import { InstrumentLabelPipe } from '@pif/shared/instrument-label/instrument-label';
import { percent, readable } from './answer-text';
import { CompareRowsComponent } from './compare-rows.component';

/** The slider asks the server once the hand has rested: its limit is 30 checks a minute. */
const REST_MS = 400;

/**
 * The simulated order of the answer at another quantity. Each quantity is checked by the server's own order engine
 * (price of the side, fees, ceiling per line); nothing is sent to the market and nothing is kept in the conversation.
 */
@Component({
  selector: 'mtr-order-simulator',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CompareRowsComponent, InstrumentLabelPipe],
  template: `
    <label class="head" [for]="id">
      <span class="faint">{{ order().side === 'BUY' ? 'Quantité à acheter' : 'Quantité à vendre' }}</span>
      <strong class="num">{{ count(quantity()) }} {{ order().symbol | instrumentLabel }}</strong>
      @if (held(); as h) { <span class="muted num">{{ share(quantity() / h) }} de la ligne</span> }
    </label>
    <input
      type="range"
      [id]="id"
      min="1"
      [max]="max()"
      step="1"
      [value]="quantity()"
      [style.--at]="at()"
      (input)="move(+$any($event.target).value)"
    />
    @if (rows().length) { <mtr-compare-rows [rows]="rows()" [currency]="currency()" [busy]="busy()" /> }
    <div role="status">
      @if (error(); as e) {
        <p class="k-error">{{ e }}</p>
      } @else if (checked(); as c) {
        <p class="muted">{{ readable(c.answer) }}</p>
        @for (f of c.riskFlags; track $index) { <p class="flag" [attr.data-severity]="f.severity">{{ readable(f.message) }}</p> }
      }
    </div>
  `,
  styles: `
    :host { display: grid; gap: 12px; }
    .head { display: flex; flex-wrap: wrap; align-items: baseline; gap: 2px 10px; }
    .head .faint { flex: 1 0 100%; }
    .head strong { font-size: 20px; line-height: 26px; font-weight: 600; }
    .flag { margin-top: 6px; padding-left: 10px; border-left: 2px solid var(--k-text-3); }
    .flag[data-severity='WARNING'] { border-color: var(--k-amber); }
    .flag[data-severity='CRITICAL'] { border-color: var(--k-down); }
  `,
})
export class OrderSimulatorComponent {
  private static seq = 0;
  private readonly api = inject(EchoApi);
  readonly portfolioId = input.required<string>();
  readonly order = input.required<EchoOrderDraft>();
  /** Units held, for a sale: the slider stops there. */
  readonly held = input<number | null>(null);
  /** Largest quantity offered; twice the order by default. */
  readonly limit = input<number | null>(null);
  readonly startRows = input.required<Record<string, unknown>[]>();
  readonly currency = input<string | null>(null);

  protected readonly id = `fb-quantity-${++OrderSimulatorComponent.seq}`;
  protected readonly readable = readable;
  protected readonly quantity = linkedSignal(() => this.order().quantity);
  protected readonly rows = linkedSignal(() => this.startRows());
  protected readonly checked = signal<EchoAnswer | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly max = computed(() => Math.max(1, Math.floor(this.held() ?? this.limit() ?? this.order().quantity * 2)));
  protected readonly at = computed(() => (this.max() > 1 ? `${((this.quantity() - 1) / (this.max() - 1)) * 100}%` : '100%'));

  private timer = 0;
  private latest = 0;

  constructor() {
    inject(DestroyRef).onDestroy(() => {
      window.clearTimeout(this.timer);
      this.latest = -1;
    });
  }

  protected move(quantity: number): void {
    this.quantity.set(quantity);
    window.clearTimeout(this.timer);
    this.timer = window.setTimeout(() => void this.check(), REST_MS);
  }

  private async check(): Promise<void> {
    const run = ++this.latest;
    this.busy.set(true);
    this.error.set(null);
    try {
      const answer = await this.api.preTrade(this.portfolioId(), { ...this.order(), quantity: this.quantity() });
      if (run !== this.latest) return;
      this.checked.set(answer);
      if (answer.scenario?.rows.length) this.rows.set(answer.scenario.rows);
    } catch (err) {
      if (run === this.latest) this.error.set(describeApiError(err, "Cette quantité n'a pas pu être vérifiée."));
    } finally {
      if (run === this.latest) this.busy.set(false);
    }
  }

  protected count(v: number): string {
    return formatNumber(v, 0);
  }

  protected share(v: number): string {
    return percent(v, 0);
  }
}
