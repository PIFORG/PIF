import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { formatTriangle, parseTriangle, type ReservingTextKey } from '@pif/actuarial/reserving-form';
import { ReservingStudioController } from '@pif/actuarial/reserving-studio.controller';
import type { Cell, FactorAverage, ReservingBasis, ReservingMethod } from '@pif/core/api/actuarial-api';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { GapBarComponent, barBounds } from '../lab/gap-bar.component';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { decimal, dt, rate, shortDate, signedDt } from './actuarial-text';
import { SliderFieldComponent } from './slider-field.component';

type Grid = 'paid' | 'incurred' | 'increments' | 'factors' | 'projected';
type Detail = 'years' | 'when' | 'methods' | 'factors' | 'whatif' | 'help';

interface TriangleCell {
  text: string;
  /** 0 to 100: how strong the cell's colour is. */
  heat: number;
  /** Not observed yet: estimated by the method. */
  estimated: boolean;
}

/** /actuarial/reserving: what to keep for claims that happened but are not fully paid. Any known amount can be changed. */
@Component({
  selector: 'mtr-reserving-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, GapBarComponent, LineChartComponent, SliderFieldComponent],
  templateUrl: './reserving.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css', './reserving.page.css'],
})
export class ReservingPage extends ReservingStudioController {
  protected readonly grids: { id: Grid; label: string }[] = [
    { id: 'paid', label: 'Déjà payé' },
    { id: 'incurred', label: 'Payé et provisionné' },
    { id: 'increments', label: 'Ajouté chaque année' },
    { id: 'factors', label: "Hausse d'une année à l'autre" },
    { id: 'projected', label: 'Triangle complété' },
  ];
  protected readonly details: { id: Detail; label: string }[] = [
    { id: 'years', label: 'Par année' },
    { id: 'when', label: 'Quand payer' },
    { id: 'methods', label: 'Comparer les méthodes' },
    { id: 'factors', label: 'Facteurs' },
    { id: 'whatif', label: 'Et si…' },
    { id: 'help', label: 'Vocabulaire' },
  ];
  protected readonly averages: { id: FactorAverage; label: string }[] = [
    { id: 'VOLUME_WEIGHTED', label: 'Moyenne pondérée' },
    { id: 'SIMPLE_AVERAGE', label: 'Moyenne simple' },
    { id: 'LATEST_DIAGONALS', label: 'Dernières années' },
  ];
  protected readonly grid = signal<Grid>('paid');
  protected readonly detail = signal<Detail>('years');
  protected readonly picked = signal<{ row: number; col: number } | null>(null);
  protected readonly runName = signal('');
  private lastExample = '';

  /** The triangle the chosen method reads. */
  protected readonly basis = computed<ReservingBasis>(() => (this.method().endsWith('INCURRED') ? 'INCURRED' : 'PAID'));
  protected readonly chain = computed(() => {
    const c = this.results()?.chainLadder;
    return c ? ((this.basis() === 'INCURRED' ? c.incurred : null) ?? c.paid) : null;
  });
  protected readonly estimate = computed(() => {
    const e = this.results()?.methods.find((m) => m.method === this.method());
    return e?.available ? e : null;
  });
  protected readonly refusal = computed(() => {
    const e = this.results()?.methods.find((m) => m.method === this.method());
    return e && !e.available ? e.reason : null;
  });

  private readonly typed = computed(() => {
    const f = this.form();
    const g = this.grid();
    if (!f || (g !== 'paid' && g !== 'incurred')) return null;
    const parsed = parseTriangle(f[g]);
    return 'rows' in parsed ? parsed.rows : null;
  });
  protected readonly editable = computed(() => this.typed() !== null);

  protected readonly table = computed(() => {
    const g = this.grid();
    const first = Number(this.form()?.firstOrigin ?? 0);
    const chain = this.chain();
    const amounts: Cell[][] | null = this.typed() ?? (g === 'projected' ? (chain?.projected ?? null) : g === 'increments' ? (chain?.incremental ?? null) : g === 'factors' ? (chain?.linkRatios ?? null) : null);
    if (!amounts) return null;
    const known = amounts.flat().filter((v): v is number => v !== null);
    const top = Math.max(1e-9, ...known.map((v) => (g === 'factors' ? v - 1 : v)));
    const n = amounts.length;
    const rows = amounts.map((row, i) => ({
      year: first + i,
      cells: (g === 'increments' ? row.slice(0, n - i) : row).map((v, j): TriangleCell => ({
        text: v === null ? 'manque' : g === 'factors' ? `× ${decimal(v, 3)}` : decimal(v / this.scale(), 0),
        heat: v === null ? 0 : Math.max(0, ((g === 'factors' ? v - 1 : v) / top) * 100),
        estimated: g === 'projected' && j >= n - i,
      })),
    }));
    return { rows: g === 'factors' ? rows.slice(0, -1) : rows, columns: Array.from({ length: Math.max(...amounts.map((r) => r.length)) }, (_, j) => j + 1) };
  });

  /** Whole triangles are shown in thousands when the amounts are large. */
  protected readonly scale = computed(() => {
    const parsed = parseTriangle(this.form()?.paid ?? '');
    return 'rows' in parsed && Math.max(...parsed.rows.flat().map((v) => v ?? 0)) >= 1_000_000 ? 1000 : 1;
  });

  protected readonly edited = computed(() => {
    const at = this.picked();
    const rows = this.typed();
    if (!at || !rows || rows[at.row]?.[at.col] === undefined) return null;
    const value = rows[at.row][at.col];
    return { ...at, year: Number(this.form()?.firstOrigin) + at.row, value: value === null ? '' : String(value) };
  });

  protected readonly byYear = computed(() => {
    const r = this.results();
    const e = this.estimate();
    if (!r || !e) return [];
    const top = Math.max(1, ...e.origins.map((o) => Math.max(o.ultimate, 0)));
    return e.origins.map((o, i) => {
      const paid = r.reserves.origins[i].paid;
      return { ...o, paid, paidWidth: (Math.max(0, Math.min(paid, o.ultimate)) / top) * 100, leftWidth: (Math.max(0, o.unpaid) / top) * 100 };
    });
  });

  protected readonly payments = computed(() => {
    const c = this.results()?.cashFlows;
    if (!c) return null;
    const rows = [
      ...c.periods.map((p) => ({ label: String(p.calendarYear), value: p.expectedPayment })),
      ...(Math.abs(c.afterLastDevelopmentYear) > 0.5 ? [{ label: 'Ensuite', value: c.afterLastDevelopmentYear }] : []),
    ];
    // the years after the last payment say nothing
    while (rows.length > 1 && Math.abs(rows[rows.length - 1].value) < 0.5) rows.pop();
    const top = Math.max(1, ...rows.map((x) => x.value));
    let paid = 0;
    return {
      total: c.total,
      rows: rows.map((x) => {
        paid += x.value;
        return { ...x, width: (Math.max(0, x.value) / top) * 100, share: c.total > 0 ? paid / c.total : 0 };
      }),
    };
  });

  protected readonly compared = computed(() => {
    const list = this.results()?.methods ?? [];
    const top = Math.max(1, ...list.map((m) => (m.available ? m.totals.unpaid : 0)));
    return list.map((m) => ({
      id: m.method,
      label: this.methodLabel(m.method),
      unpaid: m.available ? m.totals.unpaid : null,
      ultimate: m.available ? m.totals.ultimate : null,
      ibnr: m.available ? m.totals.ibnr : null,
      reason: m.available ? '' : m.reason,
      width: m.available ? (Math.max(0, m.totals.unpaid) / top) * 100 : 0,
    }));
  });

  protected readonly whatIf = computed(() => {
    const id = this.method();
    const rows = (this.results()?.sensitivity.scenarios ?? [])
      .filter((s) => s.id !== 'base')
      .map((s) => ({ id: s.id, label: s.label, note: s.note, change: s.change[id] ?? null, unpaid: s.unpaid[id] ?? null }));
    return { rows, ...barBounds(rows.map((r) => r.change ?? 0)) };
  });

  /** What one more per cent on each factor adds to the unpaid of the chain ladder, on the triangle the method reads. */
  protected readonly oneFactor = computed(() => (this.results()?.sensitivity.factors ?? []).filter((f) => f.basis === (this.chain()?.basis ?? 'PAID')));

  /** Share of the final cost known at the end of each development year. */
  protected readonly pattern = computed(() => {
    const c = this.results()?.chainLadder;
    if (!c) return null;
    const paid = c.paid.percentDeveloped;
    const series: ChartSeries[] = [{ label: 'Payé', values: paid, tone: 'brand', area: true }];
    if (c.incurred) series.push({ label: 'Payé et provisionné', values: c.incurred.percentDeveloped, tone: 'cyan', dashed: true });
    return {
      series,
      labels: paid.map((_, i) => `An ${i + 1}`),
      ends: ['An 1', `An ${paid.length}`] as [string, string],
      summary: `Payé : ${rate(paid[0], 0)} du coût final la première année, ${rate(paid[paid.length - 1], 0)} l'année ${paid.length}.`,
    };
  });
  protected readonly errorList = computed(() => Object.values(this.errors()));

  protected readonly dt = dt;
  protected readonly rate = rate;
  protected readonly wholeRate = (v: number) => rate(v, 0);
  protected readonly decimal = decimal;
  protected readonly signedDt = signedDt;
  protected readonly shortDate = shortDate;

  protected methodLabel(id: ReservingMethod): string {
    return this.methods().find((m) => m.id === id)?.label ?? id;
  }

  protected choose(id: string): void {
    this.lastExample = id;
    this.picked.set(null);
    this.applyExample(id);
  }

  protected backToExample(): void {
    const id = this.lastExample || this.catalogue()?.examples[0]?.id;
    if (id) this.choose(id);
  }

  protected showGrid(id: Grid): void {
    this.grid.set(id);
    this.picked.set(null);
  }

  protected pick(row: number, col: number): void {
    if (this.editable()) this.picked.set({ row, col });
  }

  /** An empty box is a missing amount: the method then does without it. */
  protected editCell(text: string): void {
    const at = this.picked();
    const rows = this.typed();
    const g = this.grid();
    if (!at || !rows || (g !== 'paid' && g !== 'incurred')) return;
    const clean = text.replace(/\s/g, '').replace(',', '.');
    const value = clean === '' ? null : Number(clean);
    if (value !== null && !Number.isFinite(value)) return;
    this.change({ key: g, value: formatTriangle(rows.map((r, i) => r.map((v, j) => (i === at.row && j === at.col ? value : v)))) });
  }

  protected set(key: ReservingTextKey, value: string): void {
    this.change({ key, value });
  }

  protected factor(index: number, text: string): void {
    this.selectFactor({ basis: this.basis(), index, value: text.replace(/\s/g, '').replace(',', '.') });
  }

  protected chosenFactors(): string[] {
    const f = this.form();
    return f ? (this.basis() === 'INCURRED' ? f.selectedIncurred : f.selectedPaid) : [];
  }

  protected async save(event: Event): Promise<void> {
    event.preventDefault();
    const label = this.runName().trim();
    if (label && (await this.saveRun(label))) this.runName.set('');
  }
}
