import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActuarialApi, type CapitalInput, type CapitalSensitivityKey } from '@pif/core/api/actuarial-api';
import { GapBarComponent, barBounds } from '../lab/gap-bar.component';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { decimal, dt, oneIn, rate, signedDt } from './actuarial-text';
import { HistogramComponent, type HistogramMarker } from './histogram.component';
import { liveCalculation } from './live-calculation';
import { SliderFieldComponent } from './slider-field.component';

type Field = 'policies' | 'intensity' | 'mean' | 'cv' | 'horizon';

/** Bounds the server accepts, checked before asking. */
const BOUNDS: Record<Field, [number, number]> = {
  policies: [1, 1_000_000],
  intensity: [0.0001, 2],
  mean: [1, 10_000_000],
  cv: [0.05, 5],
  horizon: [0.25, 10],
};

const LEVELS = [0.9, 0.95, 0.99, 0.995, 0.999];

/** /actuarial/capital: what to set aside so that a very bad year does not ruin the insurer. Nothing is stored. */
@Component({
  selector: 'mtr-capital-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, GapBarComponent, HistogramComponent, SliderFieldComponent],
  templateUrl: './capital.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css'],
})
export class CapitalPage {
  private readonly api = inject(ActuarialApi);

  protected readonly levels = LEVELS;
  protected readonly values = signal<Record<Field, string>>({ policies: '50', intensity: '0.05', mean: '1000', cv: '0.8', horizon: '1' });
  protected readonly level = signal(0.995);

  protected readonly errors = computed(() => {
    const out: Partial<Record<Field, string>> = {};
    for (const [key, [low, high]] of Object.entries(BOUNDS) as [Field, [number, number]][]) {
      const text = this.values()[key].trim();
      const v = Number(text);
      if (text === '' || !Number.isFinite(v) || v < low || v > high || (key === 'policies' && !Number.isInteger(v)))
        out[key] = `Entre ${decimal(low, low < 0.01 ? 4 : low < 1 ? 2 : 0)} et ${decimal(high, 0)}${key === 'policies' ? ', sans décimale' : ''}.`;
    }
    return out;
  });

  private readonly request = computed<CapitalInput | null>(() => {
    if (Object.keys(this.errors()).length) return null;
    const v = this.values();
    return {
      frequency: { family: 'POISSON', policies: Number(v.policies), years: 1, intensity: Number(v.intensity) },
      severity: { family: 'GAMMA', mean: Number(v.mean), cv: Number(v.cv) },
      confidenceLevel: this.level(),
      horizonYears: Number(v.horizon),
    };
  });

  protected readonly live = liveCalculation(this.request, (body, signal) => this.api.economicCapital(body, { signal }), "Le capital n'a pas pu être calculé.");

  protected readonly markers = computed<HistogramMarker[]>(() => {
    const r = this.live.result();
    return r
      ? [
          { label: 'Perte attendue', value: r.expectedLoss, tone: 'cyan' },
          { label: `VaR ${this.levelText(r.confidenceLevel)}`, value: r.valueAtRisk, tone: 'neg' },
          { label: 'Moyenne au-delà (TVaR)', value: r.tailValueAtRisk, tone: 'amber' },
        ]
      : [];
  });

  protected readonly moves = computed(() => {
    const rows = this.live.result()?.sensitivities ?? [];
    return { rows, ...barBounds(rows.map((r) => r.capitalDelta)) };
  });

  protected readonly dt = dt;
  protected readonly rate = rate;
  protected readonly decimal = decimal;
  protected readonly oneIn = oneIn;
  protected readonly signedDt = signedDt;

  protected set(key: Field, value: string): void {
    this.values.update((v) => ({ ...v, [key]: value }));
  }

  protected levelText(level: number): string {
    return rate(level, level > 0.99 ? 1 : 0);
  }

  protected moveLabel(key: CapitalSensitivityKey, from: number, to: number): string {
    if (key === 'severity.mean') return `Coût moyen de ${dt(from)} à ${dt(to)}`;
    if (key === 'frequency') return `Sinistres par contrat de ${decimal(from, 4)} à ${decimal(to, 4)}`;
    return `Confiance de ${rate(from, 2)} à ${rate(to, 2)}`;
  }

  protected years(value: number): string {
    return `${decimal(value, Number.isInteger(value) ? 0 : 2)} an${value >= 2 ? 's' : ''}`;
  }
}
