import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, linkedSignal, signal } from '@angular/core';
import { MarketIntegrityController } from '@pif/actuarial/market-integrity.controller';
import { signedPercent } from '../lab/ai-text';
import { reducedMotion } from '../finboursa/answer-text';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { chance, dt, rate } from './actuarial-text';
import { HistogramComponent, type HistogramMarker } from './histogram.component';
import { SliderFieldComponent } from './slider-field.component';

const REST_MS = 400;

/** /actuarial/integrity: real pump-and-dump events hour by hour, then what a late buyer would lose. Nothing is stored. */
@Component({
  selector: 'mtr-integrity-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, HistogramComponent, SliderFieldComponent],
  templateUrl: './integrity.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css', './integrity.page.css'],
})
export class IntegrityPage extends MarketIntegrityController {
  private playTimer = 0;
  private restTimer = 0;

  /** Position of the hour looked at, in the points of the event; the whole event is shown at first. */
  protected readonly hour = linkedSignal(() => Math.max(0, (this.monitor()?.points.length ?? 1) - 1));
  protected readonly playing = signal(false);
  protected readonly now = computed(() => this.monitor()?.points[this.hour()] ?? null);
  protected readonly reveal = computed(() => {
    const n = this.monitor()?.points.length ?? 1;
    return n > 1 ? (this.hour() / (n - 1)) * 100 : 100;
  });

  /** What the monitoring says at the hour looked at. */
  protected readonly verdict = computed(() => {
    const p = this.now();
    const m = this.monitor();
    if (!p || !m) return null;
    if (p.phase === 'MISSING') return { alert: false, text: 'Heure sans cours' };
    if (p.phase === 'ESTIMATION') return { alert: false, text: 'On mesure le comportement habituel' };
    const past = m.points.slice(0, this.hour() + 1).filter((x) => x.signal || x.volumeSignal);
    if (past.length === 0) return { alert: false, text: 'Aucune alerte' };
    return { alert: true, text: past[0].hour === 0 ? "Alerte à l'heure du pump" : `Alerte ${this.when(past[0].hour)} le pump` };
  });

  protected readonly marks = computed<HistogramMarker[]>(() => {
    const o = this.result()?.outcome;
    if (!o) return [];
    const level = this.levelLabel(o.risk.level);
    return [
      { label: 'Perte moyenne', value: o.expectedLoss, tone: 'cyan' },
      { label: `VaR ${level}`, value: o.risk.valueAtRisk, tone: 'amber' },
      { label: `Moyenne au-delà (TVaR ${level})`, value: o.risk.tailValueAtRisk, tone: 'neg' },
    ];
  });

  protected readonly dt = dt;
  protected readonly rate = rate;
  protected readonly chance = chance;
  protected readonly signedPercent = signedPercent;
  protected readonly share = (v: number) => rate(v, 0);

  constructor() {
    super();
    effect(() => {
      if (this.calibration()) this.later();
    });
    inject(DestroyRef).onDestroy(() => {
      window.clearInterval(this.playTimer);
      window.clearTimeout(this.restTimer);
    });
  }

  protected choose(id: string): void {
    this.pause();
    this.scenario = id;
    void this.selectScenario();
  }

  /** The losses follow the settings, once they rest. */
  protected later(): void {
    window.clearTimeout(this.restTimer);
    this.restTimer = window.setTimeout(() => {
      if (this.busy()) this.later();
      else if (this.calibration() && this.ready()) void this.simulate();
    }, REST_MS);
  }

  protected ready(): boolean {
    const between = (v: number, low: number, high: number) => Number.isFinite(v) && v >= low && v <= high;
    return between(this.exposure, 1, 1e9) && Number.isInteger(this.horizonMonths) && between(this.horizonMonths, 1, 60) && (this.lambda === null || between(this.lambda, 0, 52));
  }

  /** An empty box is a value to correct, never zero. */
  protected number(text: string): number {
    return text.trim() === '' ? NaN : Number(text);
  }

  protected shown(value: number): string {
    return Number.isFinite(value) ? String(value) : '';
  }

  protected decimalPlain(value: number): string {
    return String(Number(value.toFixed(2)));
  }

  protected setConfidence(level: number): void {
    this.confidence = level as 0.95 | 0.99;
  }

  protected horizonLabel(): string {
    const months = Math.round((this.result()?.outcome.horizonYears ?? 0) * 12);
    return months === 12 ? 'un an' : `${months} mois`;
  }

  protected look(index: number): void {
    this.pause();
    this.hour.set(index);
  }

  protected point(event: PointerEvent): void {
    const box = (event.currentTarget as HTMLElement).getBoundingClientRect();
    const n = this.monitor()?.points.length ?? 0;
    if (box.width <= 0 || n < 2) return;
    this.look(Math.min(n - 1, Math.max(0, Math.round(((event.clientX - box.left) / box.width) * (n - 1)))));
  }

  protected play(): void {
    if (this.playing()) return this.pause();
    const points = this.monitor()?.points ?? [];
    if (reducedMotion()) return this.hour.set(points.length - 1);
    // from the first monitored hour: the weeks before only teach what is usual
    this.hour.set(Math.max(0, points.findIndex((p) => p.phase === 'MONITORED')));
    this.playing.set(true);
    this.playTimer = window.setInterval(() => {
      this.hour.update((h) => Math.min(points.length - 1, h + 1));
      if (this.hour() >= points.length - 1) this.pause();
    }, 90);
  }

  private pause(): void {
    window.clearInterval(this.playTimer);
    this.playing.set(false);
  }

  protected when(hour: number): string {
    if (hour === 0) return "à l'heure du pump";
    const size = Math.abs(hour) >= 72 ? `${this.decimal(Math.abs(hour) / 24, 0)} jours` : `${Math.abs(hour)} h`;
    return `${size} ${hour < 0 ? 'avant' : 'après'}`;
  }
}
