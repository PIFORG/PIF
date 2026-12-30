import { ChangeDetectionStrategy, Component, booleanAttribute, computed, input, output } from '@angular/core';

const STEPS = 1000;

/**
 * One figure set two ways: typed, or moved with a slider. Values are texts with a point as decimal separator, as the
 * forms expect them; the screen shows and accepts a comma. The slider covers the usual range, the box accepts more.
 */
@Component({
  selector: 'mtr-slider-field',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label [attr.for]="fieldId()">{{ label() }}</label>
    <span class="box" [class.bad]="error()">
      <input [id]="fieldId()" class="num" inputmode="decimal" autocomplete="off" [value]="shown()" [attr.aria-invalid]="error() ? true : null" [attr.aria-describedby]="error() || hint() ? fieldId() + '-hint' : null" (input)="type($any($event.target).value)" />
      @if (unit()) {
        <span class="faint">{{ unit() }}</span>
      }
    </span>
    <input type="range" min="0" [max]="steps" step="1" [value]="position()" [style.--at.%]="position() / 10" [attr.aria-label]="label()" [attr.aria-valuetext]="shown() + ' ' + unit()" (input)="slide(+$any($event.target).value)" />
    @if (error()) {
      <p class="k-error" [id]="fieldId() + '-hint'">{{ error() }}</p>
    } @else if (hint()) {
      <p class="sr-only" [id]="fieldId() + '-hint'">{{ hint() }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
      gap: 2px 12px;
    }
    label {
      color: var(--k-text-2);
    }
    .box {
      display: flex;
      align-items: center;
      gap: 6px;
      width: 132px;
      height: 30px;
      padding: 0 10px;
      border: 0.5px solid var(--k-line);
      border-radius: 6px;
      background: var(--k-field);
    }
    .box:focus-within {
      border-color: var(--k-cyan);
    }
    .box.bad {
      border-color: var(--k-down);
    }
    .box input {
      flex: 1;
      min-width: 0;
      border: 0;
      outline: none;
      background: none;
      text-align: right;
    }
    input[type='range'],
    p {
      grid-column: 1 / -1;
    }
  `,
})
export class SliderFieldComponent {
  readonly fieldId = input.required<string>();
  readonly label = input.required<string>();
  readonly value = input.required<string | number>();
  readonly min = input.required<number>();
  readonly max = input.required<number>();
  readonly step = input(1);
  /** Each move multiplies instead of adding: for figures spread over several orders of magnitude. */
  readonly log = input(false, { transform: booleanAttribute });
  readonly unit = input('');
  readonly hint = input('');
  readonly error = input<string | undefined>(undefined);
  readonly changed = output<string>();

  protected readonly steps = STEPS;
  protected readonly shown = computed(() => String(this.value()).replace('.', ','));

  protected readonly position = computed(() => {
    const value = Number(this.value());
    if (!Number.isFinite(value) || String(this.value()).trim() === '') return 0;
    const [low, high] = [this.scale(this.min()), this.scale(this.max())];
    return Math.round(Math.min(1, Math.max(0, (this.scale(Math.max(value, this.log() ? this.min() : value)) - low) / (high - low))) * STEPS);
  });

  protected type(text: string): void {
    this.changed.emit(text.replace(/\s/g, '').replace(',', '.').replace('\u2212', '-'));
  }

  protected slide(position: number): void {
    const [low, high] = [this.scale(this.min()), this.scale(this.max())];
    const at = low + (position / STEPS) * (high - low);
    const raw = this.log() ? Number(Math.exp(at).toPrecision(2)) : at;
    const value = Math.min(this.max(), Math.max(this.min(), Math.round(raw / this.step()) * this.step()));
    this.changed.emit(String(Number(value.toFixed(6))));
  }

  private scale(v: number): number {
    return this.log() ? Math.log(v) : v;
  }
}
