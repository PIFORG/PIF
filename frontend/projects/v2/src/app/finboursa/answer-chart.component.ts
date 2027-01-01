import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import type { EchoChart } from '@pif/core/echo/echo-api';
import { formatNumber } from '@pif/core/format/finance';
import { type ChartSeries, LineChartComponent } from '@pif/shared/charts/charts.components';
import { amount, percent, readable } from './answer-text';

/** The chart of an answer. Bars about shares can be picked, which offers what to ask about that share. */
@Component({
  selector: 'mtr-answer-chart',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LineChartComponent],
  template: `
    @if (chart().type === 'line') {
      <figure
        mtr-line-chart
        [series]="series()"
        [summary]="summary()"
        [height]="150"
        [formatY]="format()"
        [pointLabels]="labels()"
        [xLabels]="ends()"
      ></figure>
    } @else {
      <ul>
        @for (b of bars(); track b.key) {
          <li>
            @if (pickable()) {
              <button type="button" [attr.aria-pressed]="picked() === b.key" (click)="picked.set(picked() === b.key ? null : b.key)">
                <span class="name">{{ b.name }}</span>
                <span class="track" aria-hidden="true"><span [class.neg]="b.negative" [style.width.%]="b.width"></span></span>
                <span class="num">{{ b.text }}</span>
              </button>
              @if (picked() === b.key) {
                <div class="ask">
                  <button type="button" class="k-pill" (click)="ask.emit('Peux-tu analyser ' + b.key + ' ?')">Analyser {{ b.name }}</button>
                  <button type="button" class="k-pill" (click)="ask.emit('Et si je vendais la moitié de ' + b.key + ' ?')">Simuler une vente</button>
                </div>
              }
            } @else {
              <div class="row">
                <span class="name">{{ b.name }}</span>
                <span class="track" aria-hidden="true"><span [class.neg]="b.negative" [style.width.%]="b.width"></span></span>
                <span class="num">{{ b.text }}</span>
              </div>
            }
          </li>
        }
      </ul>
      @if (pickable()) {  }
    }
  `,
  styles: `
    :host { display: grid; gap: 10px; }
    figure { margin: 0; }
    ul { display: grid; gap: 4px; margin: 0; padding: 0; list-style: none; }
    li > button, .row {
      display: grid; grid-template-columns: minmax(64px, 1fr) minmax(0, 1.6fr) 60px; align-items: center; gap: 12px;
      width: 100%; min-height: 32px; padding: 4px 8px; border: 1px solid transparent; border-radius: 6px; background: none; text-align: left;
    }
    li > button { cursor: pointer; }
    li > button:hover { background: var(--k-field); }
    li > button[aria-pressed='true'] { border-color: color-mix(in srgb, var(--k-cyan) 45%, transparent); background: var(--k-field); }
    .name { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .track { height: 8px; border-radius: 4px; background: var(--k-page); overflow: hidden; }
    .track span { display: block; height: 100%; border-radius: 4px; background: var(--k-cyan); animation: grow 0.6s cubic-bezier(0.2, 0.8, 0.2, 1); transform-origin: left; }
    .track span.neg { background: var(--k-up); }
    .num { text-align: right; }
    .ask { display: flex; flex-wrap: wrap; gap: 8px; padding: 8px; }
    .ask .k-pill { padding: 6px 12px; font-size: 13px; }
    @keyframes grow { from { transform: scaleX(0); } }
    @media (prefers-reduced-motion: reduce) { .track span { animation: none; } }
  `,
})
export class AnswerChartComponent {
  readonly chart = input.required<EchoChart>();
  /** The bars are shares of the portfolio. */
  readonly pickable = input(false);
  readonly ask = output<string>();
  protected readonly picked = signal<string | null>(null);

  protected readonly format = computed(() => {
    const unit = this.chart().unit;
    if (unit === 'ratio') return (v: number) => percent(v);
    if (unit) return (v: number) => amount(v, unit);
    return (v: number) => formatNumber(v, 2);
  });
  private readonly points = computed(() => this.chart().points.filter((p) => Number.isFinite(Number(p.y))));
  protected readonly labels = computed(() =>
    this.points().map((p) => (typeof p.x === 'number' ? `Étape ${p.x}` : readable(String(p.x).slice(0, 10)))),
  );
  protected readonly ends = computed<[string, string]>(() => [this.labels()[0] ?? '', this.labels().at(-1) ?? '']);
  protected readonly series = computed<ChartSeries[]>(() => [
    { label: readable(this.chart().title.split(' — ')[0]), values: this.points().map((p) => Number(p.y)), tone: 'brand', area: true },
  ]);
  protected readonly summary = computed(() => {
    const p = this.points();
    const f = this.format();
    const last = p.at(-1);
    return last ? `${readable(this.chart().title)} : de ${f(Number(p[0].y))} (${this.ends()[0]}) à ${f(Number(last.y))} (${this.ends()[1]}).` : '';
  });
  protected readonly bars = computed(() => {
    const p = this.points();
    const top = Math.max(...p.map((x) => Math.abs(Number(x.y)))) || 1;
    return p.map((x) => ({
      key: String(x.x),
      name: readable(String(x.x)),
      text: this.format()(Number(x.y)),
      negative: Number(x.y) < 0,
      width: Math.max(1, (Math.abs(Number(x.y)) / top) * 100),
    }));
  });
}
