import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { PricingStudioController } from '@pif/actuarial/pricing-studio.controller';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { GapBarComponent, barBounds } from '../lab/gap-bar.component';
import { signedPercent } from '../lab/ai-text';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { chance, decimal, dt, dtShort, oneIn, rate, signedDt } from './actuarial-text';
import { AssumptionsComponent } from './assumptions.component';
import { HistogramComponent, type HistogramMarker } from './histogram.component';
import { followPortfolio } from './portfolio-choice';
import { SavedScenariosComponent } from './saved-scenarios.component';

type View = 'build' | 'risk' | 'count' | 'cost' | 'whatif' | 'formulas';

/** /actuarial/pricing: the premium moves with the assumptions. */
@Component({
  selector: 'mtr-pricing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, AssumptionsComponent, GapBarComponent, HistogramComponent, LineChartComponent, SavedScenariosComponent],
  templateUrl: './pricing.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css'],
})
export class PricingPage extends PricingStudioController {
  private readonly choice = followPortfolio(this.presets, (id) => this.applyPreset(id));

  protected readonly views: { id: View; label: string }[] = [
    { id: 'build', label: 'De quoi est faite la prime' },
    { id: 'risk', label: 'Risque de perte' },
    { id: 'count', label: 'Nombre de sinistres' },
    { id: 'cost', label: "Coût d'un sinistre" },
    { id: 'whatif', label: 'Et si…' },
    { id: 'formulas', label: 'Formules' },
  ];
  protected readonly view = signal<View>('build');

  /** Each part of the premium, starting where the previous one ends. */
  protected readonly parts = computed(() => {
    const p = this.result()?.premium.perPolicy;
    if (!p) return [];
    let from = 0;
    return [
      { label: 'Sinistres attendus', value: p.purePremium, tone: 'blue' },
      { label: 'Prudence', value: p.riskLoading, tone: 'cyan' },
      { label: 'Frais fixes et par contrat', value: p.fixedExpenses, tone: 'amber' },
      { label: 'Frais variables', value: p.variableExpenses, tone: 'amber' },
      { label: 'Marge', value: p.profitMargin, tone: 'cyan' },
    ].map((x) => {
      const share = p.grossPremium > 0 ? (x.value / p.grossPremium) * 100 : 0;
      const row = { ...x, left: from, width: share };
      from += share;
      return row;
    });
  });

  protected readonly markers = computed<HistogramMarker[]>(() => {
    const r = this.result();
    if (!r) return [];
    const extreme = r.aggregate.risk.find((x) => x.level === 0.995)?.valueAtRisk;
    return [
      { label: 'Moyenne', value: r.aggregate.mean, tone: 'cyan' },
      { label: 'Budget sinistres', value: r.premium.totals.claimsBudget, tone: 'amber' },
      ...(extreme === null || extreme === undefined ? [] : [{ label: 'Une année sur 200', value: extreme, tone: 'neg' as const }]),
    ];
  });

  protected readonly countMarkers = computed<HistogramMarker[]>(() => {
    const f = this.result()?.frequency;
    return f ? [{ label: 'Moyenne', value: f.mean, tone: 'cyan' }] : [];
  });

  protected readonly costCurve = computed<{ series: ChartSeries[]; labels: string[]; ends: [string, string] } | null>(() => {
    const curve = this.result()?.severity.curve;
    if (!curve?.length) return null;
    const top = Math.max(...curve.map((c) => c.density));
    return {
      series: [{ label: 'Fréquence relative', values: curve.map((c) => (c.density / top) * 100), tone: 'cyan', area: true }],
      labels: curve.map((c) => dt(c.x)),
      ends: [dt(0), dtShort(curve[curve.length - 1].x)],
    };
  });

  protected readonly whatIf = computed(() => {
    const rows = this.result()?.sensitivities ?? [];
    return { rows, ...barBounds(rows.map((r) => r.premiumChange)) };
  });

  protected readonly dt = dt;
  protected readonly rate = rate;
  protected readonly chance = chance;
  protected readonly oneIn = oneIn;
  protected readonly decimal = decimal;
  protected readonly signedDt = signedDt;
  protected readonly signedPercent = signedPercent;
  protected readonly whole = (v: number) => decimal(v, 0);

  protected choose(id: string): void {
    this.choice.id.set(id);
    this.applyPreset(id);
  }
}
