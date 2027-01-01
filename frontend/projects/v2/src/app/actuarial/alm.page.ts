import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { describeActuarialError } from '@pif/actuarial/actuarial-parts.components';
import { ActuarialApi, type AlmInput } from '@pif/core/api/actuarial-api';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { points } from '../lab/ai-text';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { decimal, dt, dtShort, rate, signedDt } from './actuarial-text';
import { liveCalculation } from './live-calculation';
import { SliderFieldComponent } from './slider-field.component';

interface FlowRow {
  year: number;
  assets: string;
  liabilities: string;
}

const MAX_AMOUNT = 1_000_000_000;
const amountOf = (text: string): number | null => {
  const v = Number(text);
  return text.trim() !== '' && Number.isFinite(v) && v >= 0 && v <= MAX_AMOUNT ? v : null;
};

/** /actuarial/alm: what the insurer owns and owes, year by year, and what a move of the rates does to the difference. */
@Component({
  selector: 'mtr-alm-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, LineChartComponent, SliderFieldComponent],
  templateUrl: './alm.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css', './alm.page.css'],
})
export class AlmPage {
  private readonly api = inject(ActuarialApi);
  private example: AlmInput | null = null;

  protected readonly loadError = signal<string | null>(null);
  protected readonly rows = signal<FlowRow[]>([]);
  protected readonly ratePct = signal('5');
  protected readonly shockPct = signal('1');

  protected readonly rateError = computed(() => this.outside(this.ratePct(), -4, 40));
  protected readonly shockError = computed(() => this.outside(this.shockPct(), -10, 10));
  protected readonly badRows = computed(() => this.rows().some((r) => amountOf(r.assets) === null || amountOf(r.liabilities) === null));

  private readonly request = computed<AlmInput | null>(() => {
    const rows = this.rows();
    if (!rows.length || this.badRows() || this.rateError() || this.shockError()) return null;
    const side = (key: 'assets' | 'liabilities') => rows.map((r) => ({ year: r.year, amount: Number(r[key]) }));
    const [assets, liabilities] = [side('assets'), side('liabilities')];
    // a duration needs at least one flow on each side
    if (![assets, liabilities].every((s) => s.some((f) => f.amount > 0))) return null;
    return { discountRate: this.fraction(this.ratePct()), rateShock: this.fraction(this.shockPct()), assets, liabilities };
  });
  protected readonly emptySide = computed(() => this.rows().length > 0 && !this.badRows() && (['assets', 'liabilities'] as const).some((k) => this.rows().every((r) => Number(r[k]) === 0)));

  protected readonly live = liveCalculation(this.request, (body, signal) => this.api.alm(body, { signal }), "Le bilan n'a pas pu être calculé.");

  protected readonly top = computed(() => Math.max(1, ...this.rows().flatMap((r) => [amountOf(r.assets) ?? 0, amountOf(r.liabilities) ?? 0])));

  protected readonly curve = computed<{ series: ChartSeries[]; labels: string[]; ends: [string, string] } | null>(() => {
    const r = this.live.result();
    if (!r) return null;
    const first = r.curve[0];
    const last = r.curve[r.curve.length - 1];
    return {
      series: [
        { label: 'Excédent', values: r.curve.map((p) => p.surplus), tone: 'cyan', area: true },
        { label: "Aujourd'hui", values: r.curve.map(() => r.surplus), tone: 'muted', dashed: true },
      ],
      labels: r.curve.map((p) => `Taux ${rate(r.discountRate + p.shock, 2)} (${points(p.shock, 2)})`),
      ends: [`Taux ${rate(r.discountRate + first.shock, 1)}`, `Taux ${rate(r.discountRate + last.shock, 1)}`],
    };
  });

  /** The largest and smallest surplus within three points of today's rate. */
  protected readonly extremes = computed(() => {
    const r = this.live.result();
    if (!r) return null;
    const sorted = [...r.curve].sort((a, b) => a.surplus - b.surplus);
    return { worst: sorted[0], best: sorted[sorted.length - 1] };
  });

  protected readonly dt = dt;
  protected readonly dtShort = dtShort;
  protected readonly rate = rate;
  protected readonly decimal = decimal;
  protected readonly signedDt = signedDt;
  protected readonly points = points;

  constructor() {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      this.example = (await this.api.almDemo()).inputs;
      this.reset();
    } catch (e) {
      this.loadError.set(describeActuarialError(e, "L'exemple n'a pas pu être chargé."));
    }
  }

  protected reset(): void {
    const x = this.example;
    if (!x) return;
    const years = [...new Set([...x.assets, ...x.liabilities].map((f) => f.year))].sort((a, b) => a - b);
    const total = (flows: AlmInput['assets'], year: number) => String(flows.filter((f) => f.year === year).reduce((a, f) => a + f.amount, 0));
    this.rows.set(years.map((year) => ({ year, assets: total(x.assets, year), liabilities: total(x.liabilities, year) })));
    this.ratePct.set(String(Number((x.discountRate * 100).toFixed(4))));
    this.shockPct.set(String(Number((x.rateShock * 100).toFixed(4))));
  }

  protected setFlow(year: number, key: 'assets' | 'liabilities', text: string): void {
    const value = text.replace(/\s/g, '').replace(',', '.');
    this.rows.update((rows) => rows.map((r) => (r.year === year ? { ...r, [key]: value } : r)));
  }

  protected bad(text: string): boolean {
    return amountOf(text) === null;
  }

  protected share(text: string): number {
    return ((amountOf(text) ?? 0) / this.top()) * 100;
  }

  protected years(value: number): string {
    return `${decimal(value, 2)} an${Math.abs(value) >= 2 ? 's' : ''}`;
  }

  private fraction(pct: string): number {
    return Number((Number(pct) / 100).toFixed(6));
  }

  private outside(text: string, low: number, high: number): string | undefined {
    const v = Number(text);
    return text.trim() === '' || !Number.isFinite(v) || v < low || v > high ? `Entre ${decimal(low, 0)} et ${decimal(high, 0)} %.` : undefined;
  }
}
