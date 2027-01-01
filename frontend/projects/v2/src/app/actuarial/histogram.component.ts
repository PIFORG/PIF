import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { chance, dtShort } from './actuarial-text';

export interface HistogramMarker {
  label: string;
  value: number;
  tone: 'cyan' | 'amber' | 'neg' | 'text';
}

/**
 * How likely each amount is, one bar per range of amounts. Pointing at a bar (or the arrow keys) gives its range, its
 * probability and the chance of going beyond it. Bars past `tailFrom` are red.
 */
@Component({
  selector: 'mtr-histogram',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="plot" role="img" tabindex="0" [attr.aria-label]="summary()" [style.height.px]="height()" (pointermove)="point($event)" (pointerdown)="point($event)" (pointerleave)="at.set(null)" (blur)="at.set(null)" (keydown)="move($event)">
      <div class="bars">
        @for (b of bars(); track $index) {
          <i [class.tail]="b.tail" [class.on]="at() === $index" [style.height.%]="b.height"></i>
        }
      </div>
      @for (m of lines(); track m.label) {
        <span class="line" [attr.data-tone]="m.tone" [style.left.%]="m.left"></span>
      }
      @if (tip(); as t) {
        <div class="tip" [class.flip]="t.left > 55" [style.left.%]="t.left" role="status">
          <strong class="num">{{ t.range }}</strong>
          <span>{{ share() }} : <b class="num">{{ t.probability }}</b></span>
          <span>Dépasser {{ t.to }} : <b class="num">{{ t.beyond }}</b></span>
        </div>
      }
    </div>
    <p class="axis num" aria-hidden="true">
      @for (x of axis(); track $index) {
        <span>{{ x }}</span>
      }
    </p>
    @if (markers().length) {
      <ul>
        @for (m of markers(); track m.label) {
          <li><i [attr.data-tone]="m.tone"></i>{{ m.label }} <b class="num">{{ formatX()(m.value) }}</b></li>
        }
      </ul>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    .plot {
      position: relative;
      border-bottom: 1px solid var(--k-line);
      cursor: crosshair;
      touch-action: pan-y;
    }
    .bars {
      display: flex;
      align-items: end;
      gap: 2px;
      height: 100%;
    }
    .bars i {
      flex: 1 1 0;
      min-width: 0;
      min-height: 1px;
      border-radius: 3px 3px 0 0;
      background: var(--k-blue);
      transition: height 0.25s;
    }
    .bars i.tail {
      background: var(--k-down);
    }
    .bars i.on {
      background: var(--k-cyan);
    }
    .line {
      position: absolute;
      inset-block: 0;
      border-left: 2px dashed currentcolor;
      pointer-events: none;
    }
    [data-tone='cyan'] {
      color: var(--k-cyan);
    }
    [data-tone='amber'] {
      color: var(--k-amber);
    }
    [data-tone='neg'] {
      color: var(--k-down);
    }
    [data-tone='text'] {
      color: var(--k-text);
    }
    .tip {
      position: absolute;
      z-index: 2;
      top: 0;
      display: grid;
      margin-left: 12px;
      padding: 8px 12px;
      border: 1px solid var(--k-line);
      border-radius: 6px;
      background: var(--k-head);
      font-size: 12px;
      white-space: nowrap;
      pointer-events: none;
    }
    .tip.flip {
      margin-left: -12px;
      transform: translateX(-100%);
    }
    b {
      font-weight: 600;
    }
    .axis {
      display: flex;
      justify-content: space-between;
      padding-top: 4px;
      color: var(--k-text-3);
      font-size: 12px;
    }
    ul {
      display: flex;
      flex-wrap: wrap;
      gap: 4px 20px;
      margin: 0;
      padding: 8px 0 0;
      color: var(--k-text-2);
      list-style: none;
    }
    li {
      display: flex;
      align-items: center;
      gap: 6px;
    }
    li b {
      color: var(--k-text);
    }
    li i {
      width: 14px;
      border-top: 2px dashed currentcolor;
    }
    @media (max-width: 700px) {
      .bars {
        gap: 1px;
      }
      .axis span:nth-child(even) {
        display: none;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .bars i {
        transition: none;
      }
    }
  `,
})
export class HistogramComponent {
  readonly from = input.required<number>();
  readonly binWidth = input.required<number>();
  /** Probability of each range, the lowest amounts first. */
  readonly values = input.required<number[]>();
  readonly markers = input<HistogramMarker[]>([]);
  readonly tailFrom = input<number | null>(null);
  readonly summary = input.required<string>();
  readonly share = input('Probabilité');
  readonly height = input(220);
  readonly formatX = input<(v: number) => string>(dtShort);

  protected readonly at = signal<number | null>(null);

  protected readonly bars = computed(() => {
    const values = this.values();
    const top = Math.max(1e-12, ...values);
    const tail = this.tailFrom();
    return values.map((v, i) => ({ height: (v / top) * 100, tail: tail !== null && this.from() + (i + 0.5) * this.binWidth() > tail }));
  });

  private readonly span = computed(() => this.binWidth() * this.values().length || 1);

  /** A marker outside the drawn amounts keeps its line in the legend only. */
  protected readonly lines = computed(() =>
    this.markers()
      .map((m) => ({ ...m, left: ((m.value - this.from()) / this.span()) * 100 }))
      .filter((m) => m.left >= 0 && m.left <= 100),
  );

  protected readonly axis = computed(() => [0, 0.25, 0.5, 0.75, 1].map((t) => this.formatX()(this.from() + t * this.span())));

  protected readonly tip = computed(() => {
    const i = this.at();
    const values = this.values();
    if (i === null || i >= values.length) return null;
    const format = this.formatX();
    const low = this.from() + i * this.binWidth();
    const upTo = values.slice(0, i + 1).reduce((a, b) => a + b, 0);
    return {
      left: ((i + 0.5) / values.length) * 100,
      range: `${format(low)} à ${format(low + this.binWidth())}`,
      to: format(low + this.binWidth()),
      probability: chance(values[i]),
      beyond: chance(Math.max(0, 1 - upTo)),
    };
  });

  protected point(event: PointerEvent): void {
    const box = (event.currentTarget as HTMLElement).getBoundingClientRect();
    if (box.width <= 0) return;
    const i = Math.floor(((event.clientX - box.left) / box.width) * this.values().length);
    this.at.set(Math.min(this.values().length - 1, Math.max(0, i)));
  }

  protected move(event: KeyboardEvent): void {
    const by = event.key === 'ArrowRight' ? 1 : event.key === 'ArrowLeft' ? -1 : 0;
    if (!by) return;
    event.preventDefault();
    this.at.update((i) => Math.min(this.values().length - 1, Math.max(0, (i ?? -1) + by)));
  }
}
