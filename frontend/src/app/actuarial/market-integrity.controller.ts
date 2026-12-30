import { Directive, computed, inject, signal } from '@angular/core';
import {
  ActuarialApi,
  type IntegrityMonitor,
  type IntegrityOverview,
  type IntegritySimulation,
  type Interval,
  type LossLaw,
} from '../core/api/actuarial-api';
import { ratio, tndShort, tndWhole } from './actuarial-format';
import { describeActuarialError, type ChartMarker } from './actuarial-parts.components';
import { monitorChart } from './market-integrity.chart';

type Loaded = Extract<IntegrityOverview, { loaded: true }>;

/** Real pump-and-dump events, their CUSUM monitoring, and the losses of a late buyer. Computed by the server, never stored. */
@Directive()
export abstract class MarketIntegrityController {
  private readonly api = inject(ActuarialApi);

  protected readonly overview = signal<IntegrityOverview | null>(null);
  protected readonly monitor = signal<IntegrityMonitor | null>(null);
  protected readonly result = signal<IntegritySimulation | null>(null);
  protected readonly loading = signal(true);
  protected readonly monitoring = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected scenario = '';
  protected exposure = 10_000;
  protected horizonMonths = 12;
  protected confidence: 0.95 | 0.99 = 0.99;
  protected simulations = 20_000;
  protected lambda: number | null = null;

  protected readonly tnd = tndWhole;
  protected readonly tndShort = tndShort;
  /** Nombres en français (virgule décimale), comme le reste de l'onglet. */
  protected readonly decimal = (v: number, digits = 2) => new Intl.NumberFormat('fr-FR', { maximumFractionDigits: digits }).format(v);
  protected readonly pct = (v: number | null | undefined, digits = 1) => ratio(v, digits);

  protected readonly data = computed(() => {
    const o = this.overview();
    return o && o.loaded ? (o as Loaded) : null;
  });

  protected readonly chart = computed(() => {
    const m = this.monitor();
    return m ? monitorChart(m.points, m.estimation.returns.h) : null;
  });

  protected readonly calibration = computed(() => {
    const c = this.monitor()?.calibration;
    return c && 'lossLaw' in c ? c : null;
  });

  protected readonly shares = computed(() => {
    const o = this.result()?.outcome;
    return o ? o.histogram.counts.map((c) => c / o.simulations) : [];
  });

  protected readonly markers = computed<ChartMarker[]>(() => {
    const o = this.result()?.outcome;
    if (!o) return [];
    const level = this.levelLabel(o.risk.level);
    return [
      { label: 'Perte moyenne', value: o.expectedLoss, tone: 'cyan' },
      { label: `VaR ${level}`, value: o.risk.valueAtRisk, tone: 'brand' },
      { label: `TVaR ${level}`, value: o.risk.tailValueAtRisk, tone: 'neg' },
    ];
  });

  constructor() {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      const o = await this.api.integrityOverview();
      this.overview.set(o);
      if (o.loaded && o.scenarios.length) {
        this.scenario = o.scenarios[o.scenarios.length - 1].id;
        await this.selectScenario();
      }
    } catch (e) {
      this.error.set(describeActuarialError(e, 'Le module de surveillance est indisponible.'));
    } finally {
      this.loading.set(false);
    }
  }

  protected async selectScenario(): Promise<void> {
    this.monitoring.set(true);
    this.result.set(null);
    this.error.set(null);
    try {
      this.monitor.set(await this.api.integrityScenario(this.scenario));
    } catch (e) {
      this.monitor.set(null);
      this.error.set(describeActuarialError(e, 'La surveillance de ce scénario a échoué.'));
    } finally {
      this.monitoring.set(false);
    }
  }

  protected async simulate(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      this.result.set(
        await this.api.integritySimulate(this.scenario, {
          exposure: Number(this.exposure),
          horizonMonths: Number(this.horizonMonths),
          simulations: Number(this.simulations),
          confidence: Number(this.confidence) as 0.95 | 0.99,
          seed: 20_260_101,
          lambda: this.lambda === null || (this.lambda as unknown) === '' ? null : Number(this.lambda),
        }),
      );
    } catch (e) {
      this.error.set(describeActuarialError(e, 'La simulation a échoué.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected levelLabel(level: number): string {
    return `${Math.round(level * 100)} %`;
  }

  protected interval(i: Interval | null | undefined, format: (v: number) => string): string {
    return i ? `${format(i.lower)} à ${format(i.upper)}` : '—';
  }

  protected lawLabel(law: LossLaw): string {
    return law.family === 'GAMMA' ? 'Gamma' : 'lognormale';
  }

  protected date(iso: string): string {
    return new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'UTC' }).format(new Date(iso)) + ' UTC';
  }
}
