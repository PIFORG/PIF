import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, linkedSignal, signal } from '@angular/core';
import { MonteCarloLabController } from '@pif/actuarial/monte-carlo-lab.controller';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { reducedMotion } from '../finboursa/answer-text';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { chance, decimal, dt, dtShort, oneIn, rate, shortDate } from './actuarial-text';
import { AssumptionsComponent } from './assumptions.component';
import { HistogramComponent, type HistogramMarker } from './histogram.component';
import { followPortfolio } from './portfolio-choice';
import { SliderFieldComponent } from './slider-field.component';

type View = 'losses' | 'replay' | 'exact' | 'beyond' | 'method';

/** /actuarial/monte-carlo: thousands of years drawn at random by the server, next to the exact answer. */
@Component({
  selector: 'mtr-monte-carlo-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, AssumptionsComponent, HistogramComponent, LineChartComponent, SliderFieldComponent],
  templateUrl: './monte-carlo.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css'],
})
export class MonteCarloPage extends MonteCarloLabController {
  private readonly choice = followPortfolio(this.presets, (id) => this.applyPreset(id));
  private timer = 0;

  protected readonly views: { id: View; label: string }[] = [
    { id: 'losses', label: 'Pertes tirées' },
    { id: 'replay', label: 'Revoir le tirage' },
    { id: 'exact', label: 'Tirage et calcul exact' },
    { id: 'beyond', label: 'Dépasser un montant' },
    { id: 'method', label: 'Méthode' },
  ];
  protected readonly view = signal<View>('losses');
  protected readonly results = computed(() => this.run()?.results ?? null);

  protected readonly shares = computed(() => {
    const r = this.results();
    return r ? r.histogram.counts.map((c) => c / r.simulations) : [];
  });

  protected readonly markers = computed<HistogramMarker[]>(() => {
    const r = this.results();
    if (!r) return [];
    const extreme = r.risk.find((x) => x.level === 0.995);
    return [
      { label: 'Moyenne', value: r.statistics.mean, tone: 'cyan' },
      { label: 'Budget sinistres', value: r.thresholds.claimsBudget, tone: 'amber' },
      ...(extreme ? [{ label: 'Une année sur 200', value: extreme.valueAtRisk, tone: 'neg' as const }] : []),
    ];
  });

  /** How many of the measured points of the draw are shown; all of them for a new run. */
  protected readonly step = linkedSignal(() => this.results()?.convergence.length ?? 0);
  protected readonly playing = signal(false);

  protected readonly replay = computed(() => {
    const r = this.results();
    if (!r?.convergence.length) return null;
    const shown = r.convergence.slice(0, Math.max(2, this.step()));
    const now = shown[shown.length - 1];
    const series: ChartSeries[] = [
      { label: 'Moyenne des tirages', values: shown.map((p) => p.mean), tone: 'brand' },
      { label: 'Marge basse à 95 %', values: shown.map((p) => p.lower), tone: 'muted', dashed: true },
      { label: 'Marge haute à 95 %', values: shown.map((p) => p.upper), tone: 'muted', dashed: true },
      { label: 'Valeur exacte', values: r.convergence.map(() => r.analytic.mean), tone: 'violet', dashed: true },
    ];
    return { now, series, count: r.convergence.length, labels: r.convergence.map((p) => `${decimal(p.simulations, 0)} années`) };
  });

  protected readonly beyond = computed<{ series: ChartSeries[]; labels: string[]; ends: [string, string] } | null>(() => {
    const curve = this.results()?.exceedanceCurve;
    if (!curve?.length) return null;
    const exact = curve.every((p) => p.exact !== null);
    return {
      series: [
        { label: 'Tirages', values: curve.map((p) => p.simulated), tone: 'cyan', area: true },
        ...(exact ? [{ label: 'Calcul exact', values: curve.map((p) => p.exact ?? 0), tone: 'violet' as const, dashed: true }] : []),
      ],
      labels: curve.map((p) => `Plus de ${dt(p.threshold)}`),
      ends: [dtShort(curve[0].threshold), dtShort(curve[curve.length - 1].threshold)],
    };
  });

  protected readonly comparisons = computed(() => {
    const r = this.results();
    if (!r) return [];
    const p = r.probabilities;
    const amount = (label: string, simulated: number, interval: { lower: number; upper: number } | null, exact: number | null) => ({
      label, simulated: dt(simulated), interval: interval ? `${dt(interval.lower)} à ${dt(interval.upper)}` : '—', exact: dt(exact),
      inside: exact === null || !interval ? null : exact >= interval.lower && exact <= interval.upper,
    });
    const probability = (label: string, x: typeof p.claimsExceedBudget) => ({
      label, simulated: chance(x.simulated), interval: `${chance(x.interval.lower)} à ${chance(x.interval.upper)}`, exact: chance(x.exact), inside: x.withinInterval,
    });
    return [
      amount('Coût moyen des sinistres', r.statistics.mean, r.statistics.meanInterval, r.analytic.mean),
      ...r.risk.map((x) => amount(`VaR ${rate(x.level, x.level === 0.995 ? 1 : 0)}`, x.valueAtRisk, x.valueAtRiskInterval, x.exactValueAtRisk)),
      probability('Dépasser le budget sinistres', p.claimsExceedBudget),
      probability('Dépasser toute la prime', p.claimsExceedPremium),
      probability('Épuiser le capital', p.capitalInsufficient),
    ];
  });

  protected readonly dt = dt;
  protected readonly dtShort = dtShort;
  protected readonly rate = rate;
  protected readonly chance = chance;
  /** The chart leaves room above its highest point: a probability has no label there. */
  protected readonly chanceAxis = (v: number) => (v > 1 ? '' : rate(Math.max(0, v), 0));
  protected readonly oneIn = oneIn;
  protected readonly decimal = decimal;
  protected readonly shortDate = shortDate;

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => window.clearInterval(this.timer));
  }

  protected choose(id: string): void {
    this.choice.id.set(id);
    this.applyPreset(id);
  }

  protected rewind(step: number): void {
    this.pause();
    this.step.set(step);
  }

  protected play(): void {
    if (this.playing()) return this.pause();
    const count = this.replay()?.count ?? 0;
    if (reducedMotion()) return this.step.set(count);
    this.step.set(2);
    this.playing.set(true);
    this.timer = window.setInterval(() => {
      this.step.update((s) => s + 1);
      if (this.step() >= (this.replay()?.count ?? 0)) this.pause();
    }, Math.max(40, 3000 / Math.max(1, count)));
  }

  private pause(): void {
    window.clearInterval(this.timer);
    this.playing.set(false);
  }
}
