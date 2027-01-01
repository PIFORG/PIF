import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { METRICS, metric, readable } from './answer-text';

type Row = Record<string, unknown>;

/** Situations side by side (before / after, two shares): one bar per situation under each quantity. */
@Component({
  selector: 'mtr-compare-rows',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="legend" role="group" aria-label="Situations comparées">
      @for (r of names(); track $index) {
        <button type="button" [attr.data-n]="$index" [attr.aria-pressed]="focus() === $index" (click)="focus.set(focus() === $index ? null : $index)">
          <i></i>{{ r }}
        </button>
      }
    </div>
    <dl [class.busy]="busy()">
      @for (g of groups(); track g.key) {
        <div class="group">
          <dt>{{ g.label }}</dt>
          @for (b of g.bars; track $index) {
            <dd [class.dim]="focus() !== null && focus() !== $index" [attr.data-n]="$index">
              <span class="sr-only">{{ b.name }} : </span>
              <span class="track" aria-hidden="true"><span [style.width.%]="b.width"></span></span>
              <span class="num">{{ b.text }}</span>
            </dd>
          }
        </div>
      }
    </dl>
  `,
  styles: `
    :host { display: grid; gap: 12px; }
    .legend { display: flex; flex-wrap: wrap; gap: 4px 12px; }
    .legend button {
      display: inline-flex; align-items: center; gap: 6px; padding: 4px 0;
      border: 0; background: none; color: var(--k-text-2); font-size: 12px; text-align: left; cursor: pointer;
    }
    .legend button:hover, .legend button[aria-pressed='true'] { color: var(--k-text); }
    .legend i { flex: none; width: 10px; height: 10px; border-radius: 3px; background: var(--tone); }
    [data-n='0'] { --tone: var(--k-text-3); }
    [data-n='1'] { --tone: var(--k-cyan); }
    [data-n='2'] { --tone: var(--k-violet); }
    dl { display: grid; gap: 14px; transition: opacity 0.2s; }
    dl.busy { opacity: 0.55; }
    dt { margin-bottom: 4px; color: var(--k-text-2); font-size: 12px; }
    dd { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: center; gap: 12px; min-height: 20px; transition: opacity 0.2s; }
    dd.dim { opacity: 0.3; }
    .track { height: 8px; border-radius: 4px; background: var(--k-field); overflow: hidden; }
    .track span { display: block; height: 100%; border-radius: 4px; background: var(--tone); transition: width 0.45s cubic-bezier(0.2, 0.8, 0.2, 1); }
    dd .num { min-width: 96px; text-align: right; }
    @media (prefers-reduced-motion: reduce) { .track span, dl, dd { transition: none; } }
  `,
})
export class CompareRowsComponent {
  readonly rows = input.required<Row[]>();
  readonly currency = input<string | null>(null);
  readonly busy = input(false);
  protected readonly focus = signal<number | null>(null);

  protected readonly names = computed(() => this.rows().map((r) => readable(String(r['label'] ?? ''))));
  protected readonly groups = computed(() => {
    const rows = this.rows();
    return Object.keys(METRICS)
      .filter((k) => rows.some((r) => typeof r[k] === 'number' && Number.isFinite(r[k])))
      .map((key) => {
        const top = Math.max(...rows.map((r) => Math.abs(Number(r[key]) || 0))) || 1;
        return {
          key,
          label: METRICS[key].label,
          bars: rows.map((r, i) => {
            const v = r[key];
            const ok = typeof v === 'number' && Number.isFinite(v);
            return {
              name: this.names()[i],
              text: ok ? metric(key, v, this.currency()) : 'Indisponible',
              width: ok ? Math.max(1, (Math.abs(v) / top) * 100) : 0,
            };
          }),
        };
      });
  });
}
