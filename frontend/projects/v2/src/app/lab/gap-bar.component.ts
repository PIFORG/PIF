import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** A bar that starts from zero in the middle: right and green above, left and red below. `from` makes it float. */
@Component({
  selector: 'mtr-gap-bar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true' },
  template: `<i class="zero" [style.left.%]="at(0)"></i><span [class.neg]="value() < 0" [style.left.%]="left()" [style.width.%]="width()"></span>`,
  styles: `
    :host {
      position: relative;
      display: block;
      min-width: 60px;
      height: 12px;
    }
    span {
      position: absolute;
      top: 2px;
      height: 8px;
      border-radius: 2px;
      background: var(--k-up);
      transition:
        left 0.25s,
        width 0.25s;
    }
    span.neg {
      background: var(--k-down);
    }
    .zero {
      position: absolute;
      inset-block: -4px;
      width: 1px;
      background: var(--k-line);
    }
    @media (prefers-reduced-motion: reduce) {
      span {
        transition: none;
      }
    }
  `,
})
export class GapBarComponent {
  readonly value = input.required<number>();
  /** Where the bar starts, for a running total. */
  readonly from = input(0);
  readonly low = input.required<number>();
  readonly high = input.required<number>();

  protected at(v: number): number {
    const span = this.high() - this.low() || 1;
    return Math.min(100, Math.max(0, ((v - this.low()) / span) * 100));
  }
  protected readonly left = computed(() => this.at(Math.min(this.from(), this.from() + this.value())));
  protected readonly width = computed(() => this.at(Math.max(this.from(), this.from() + this.value())) - this.left());
}

/** Bounds of a set of bars drawn on the same scale: zero is always in, with a little air. */
export function barBounds(values: number[]): { low: number; high: number } {
  const low = Math.min(0, ...values);
  const high = Math.max(0, ...values);
  const air = (high - low || 1) * 0.04;
  return { low: low < 0 ? low - air : low, high: high > 0 || low === 0 ? high + air : high };
}
