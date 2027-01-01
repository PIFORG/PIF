import { ChangeDetectionStrategy, Component, computed, input, linkedSignal } from '@angular/core';
import { formatNumber } from '@pif/core/format/finance';
import { amount, percent, readable, signedAmount } from './answer-text';

/** Largest shock the server accepts, up or down (EchoScenarioService.shock). */
const LIMIT = 95;

/**
 * The uniform shock of the answer, replayed at any size. The server's model is linear (each line loses its value
 * times the shock, cash does not move), so the slider gives exactly what a new question would answer.
 */
@Component({
  selector: 'mtr-shock-simulator',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="sum">
      <div>
        <span class="faint">Variation de toutes les positions</span>
        <strong class="num" [class.up]="shock() > 0" [class.down]="shock() < 0">{{ shock() > 0 ? '+' : shock() < 0 ? '−' : '' }}{{ abs(shock()) }} %</strong>
      </div>
      @if (equity() !== null) {
        <div class="r">
          <span class="faint">Valeur du portefeuille</span>
          <strong class="num">{{ amount(after(), currency()) }}</strong>
        </div>
      }
    </div>
    <input
      type="range"
      [min]="-limit"
      [max]="limit"
      step="1"
      [value]="shock()"
      [style.--at]="at()"
      (input)="shock.set(+$any($event.target).value)"
      aria-label="Taille du choc, en pour cent"
      [attr.aria-valuetext]="shock() + ' %, impact ' + signed(total(), currency())"
    />
    <p class="impact" role="status">
      Impact <b class="num" [class.up]="total() > 0" [class.down]="total() < 0">{{ signed(total(), currency()) }}</b>
      @if (relative() !== null) { <span class="muted num">soit {{ ratio(relative()!) }} du portefeuille</span> }
    </p>
    <ul>
      @for (l of lines(); track $index) {
        <li>
          <span class="name">{{ l.name }}</span>
          <span class="track" aria-hidden="true"><span [class.gain]="shock() > 0" [style.width.%]="l.width"></span></span>
          <span class="num">{{ signed(l.impact, currency()) }}</span>
        </li>
      }
    </ul>
  `,
  styles: `
    :host { display: grid; gap: 12px; }
    .sum { display: flex; justify-content: space-between; gap: 16px; }
    .sum > div { display: grid; gap: 2px; }
    .sum strong { font-size: 20px; line-height: 26px; font-weight: 600; }
    .r { text-align: right; }
    .impact { display: flex; flex-wrap: wrap; gap: 4px 8px; }
    ul { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(64px, 1fr) minmax(0, 1.4fr) auto; align-items: center; gap: 12px; }
    .name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: var(--k-text-2); }
    .track { height: 8px; border-radius: 4px; background: var(--k-field); overflow: hidden; }
    .track span { display: block; height: 100%; border-radius: 4px; background: var(--k-down); transition: width 0.15s; }
    .track span.gain { background: var(--k-up); }
    li .num { min-width: 92px; text-align: right; }
  `,
})
export class ShockSimulatorComponent {
  readonly rows = input.required<Record<string, unknown>[]>();
  /** Size of the shock in the answer, in per cent. */
  readonly start = input.required<number>();
  readonly equity = input<number | null>(null);
  readonly currency = input<string | null>(null);

  protected readonly limit = LIMIT;
  protected readonly amount = amount;
  protected readonly signed = signedAmount;
  protected readonly shock = linkedSignal(() => Math.max(-LIMIT, Math.min(LIMIT, this.start())));
  protected readonly at = computed(() => `${((this.shock() + LIMIT) / (2 * LIMIT)) * 100}%`);

  private readonly positions = computed(() =>
    this.rows().map((r) => ({ name: readable(String(r['label'] ?? '')), value: Number(r['value']) || 0 })),
  );
  protected readonly total = computed(() => this.positions().reduce((s, p) => s + p.value, 0) * (this.shock() / 100));
  protected readonly after = computed(() => (this.equity() ?? 0) + this.total());
  protected readonly relative = computed(() => {
    const equity = this.equity();
    return equity && equity > 0 ? this.total() / equity : null;
  });
  protected readonly lines = computed(() => {
    const top = Math.max(...this.positions().map((p) => Math.abs(p.value))) || 1;
    const size = this.shock() / 100;
    return this.positions().map((p) => ({ name: p.name, impact: p.value * size, width: (Math.abs(p.value * size) / top) * 100 }));
  });

  protected abs(v: number): string {
    return formatNumber(Math.abs(v), Number.isInteger(v) ? 0 : 1);
  }

  protected ratio(v: number): string {
    return `${v > 0 ? '+' : ''}${percent(v)}`;
  }
}
