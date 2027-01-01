import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AiApi, type AiMarketCode, type AiModelCard, type AiModelId, type AiPredictions, type AiShareExplanation } from '@pif/core/api/ai-api';
import { describeApiError } from '@pif/core/api/errors';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { readable } from '../finboursa/answer-text';
import { PLACES } from '../market-choice/places';
import { points, signedPercent, variableLabel, variableValue } from './ai-text';
import { GapBarComponent, barBounds } from './gap-bar.component';
import { LabChoice, MODELS } from './lab-choice';
import { ShareReasonsComponent } from './share-reasons.component';

/** The model is asked again once the slider has rested this long. */
const REST_MS = 250;

/** /explainability: why a model expects this return of a share, and what it would say if the variables were different. */
@Component({
  selector: 'mtr-explain-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, GapBarComponent, LineChartComponent, ShareReasonsComponent],
  templateUrl: './explain.page.html',
  styleUrls: ['../shared/accounts.css', './lab.css', './explain.page.css'],
})
export class ExplainPage {
  private readonly api = inject(AiApi);
  protected readonly choice = inject(LabChoice);
  protected readonly places = PLACES;
  protected readonly models = MODELS;
  protected readonly readable = readable;
  protected readonly signed = signedPercent;
  protected readonly points = points;
  protected readonly label = variableLabel;
  protected readonly value = variableValue;
  protected readonly axis = (v: number) => signedPercent(v, 2);

  protected readonly predictions = signal<AiPredictions | null>(null);
  protected readonly card = signal<AiModelCard | null>(null);
  protected readonly why = signal<AiShareExplanation | null>(null);
  protected readonly error = signal<string | null>(null);
  /** Values on the sliders, in the order of the variables; null when they are the share's own. */
  protected readonly moved = signal<number[] | null>(null);
  protected readonly focus = signal(0);
  protected readonly busy = signal(false);
  private timer: ReturnType<typeof setTimeout> | undefined;
  private seq = 0;

  protected readonly shares = computed(() => [...(this.predictions()?.predictions ?? [])].sort((a, b) => a.name.localeCompare(b.name, 'fr')));
  protected readonly picked = computed(() => this.choice.share() ?? this.predictions()?.predictions[0]?.symbol ?? null);

  protected readonly sliders = computed(() => {
    const e = this.why();
    if (!e) return [];
    return e.variables.map((v, i) => {
      const value = this.moved()?.[i] ?? v.value;
      const span = v.max - v.min || 1;
      return { ...v, value, step: span / 200, at: ((value - v.min) / span) * 100, changed: value !== v.actual };
    });
  });

  /** The model's answer along the range of the variable in focus, the others where they are. */
  protected readonly curve = computed(() => {
    const e = this.why();
    const v = e?.variables[this.focus()];
    if (!e || !v) return null;
    const at = (k: number) => v.min + ((v.max - v.min) * k) / (v.curve.length - 1);
    const spread = Math.max(...v.curve) - Math.min(...v.curve);
    return {
      name: variableLabel(v.feature),
      series: [{ label: 'Prévision du modèle', values: v.curve, tone: 'brand' as const }],
      points: v.curve.map((_, k) => `${variableLabel(v.feature)} : ${variableValue(v.feature, at(k))}`),
      ends: [variableValue(v.feature, v.min), variableValue(v.feature, v.max)] as [string, string],
      flat: spread < 1e-9,
      spread,
    };
  });

  protected readonly importance = computed(() => {
    const rows = [...(this.card()?.globalImportance ?? [])].sort((a, b) => b.importanceMean - a.importanceMean);
    return { rows, useful: rows.some((r) => r.importanceMean > r.importanceStd), ...barBounds(rows.map((r) => r.importanceMean)) };
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
    effect(() => {
      const market = this.choice.market();
      const model = this.choice.model();
      void untracked(() => this.load(market, model));
    });
    effect(() => {
      const symbol = this.picked();
      const model = this.choice.model();
      untracked(() => {
        this.moved.set(null);
        void this.ask(symbol, model);
      });
    });
  }

  protected chooseMarket(id: AiMarketCode): void {
    this.choice.chooseMarket(id);
  }

  protected move(index: number, raw: string): void {
    const now = this.sliders().map((s) => s.value);
    now[index] = Number(raw);
    this.focus.set(index);
    this.moved.set(now);
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.ask(this.picked(), this.choice.model()), REST_MS);
  }

  protected reset(): void {
    clearTimeout(this.timer);
    this.moved.set(null);
    void this.ask(this.picked(), this.choice.model());
  }

  private async load(market: AiMarketCode, model: AiModelId): Promise<void> {
    const current = () => market === this.choice.market() && model === this.choice.model();
    this.error.set(null);
    if (this.predictions()?.market !== market) {
      this.predictions.set(null);
      this.why.set(null);
    }
    try {
      const [card, predictions] = await Promise.all([this.api.model(model, market), this.api.predictions(market)]);
      if (!current()) return;
      this.card.set(card);
      this.predictions.set(predictions);
    } catch (err) {
      if (current()) this.error.set(describeApiError(err, 'Les explications sont indisponibles pour le moment.'));
    }
  }

  private async ask(symbol: string | null, model: AiModelId): Promise<void> {
    if (!symbol) return;
    const seq = ++this.seq;
    this.busy.set(true);
    try {
      const why = await this.api.explainShare(symbol, this.choice.market(), model, this.moved() ?? undefined);
      if (seq !== this.seq) return;
      this.why.set(why);
      this.error.set(null);
    } catch (err) {
      if (seq === this.seq) this.error.set(describeApiError(err, 'Cette prévision ne peut pas être expliquée pour le moment.'));
    } finally {
      if (seq === this.seq) this.busy.set(false);
    }
  }
}
