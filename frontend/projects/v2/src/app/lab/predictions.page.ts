import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import {
  AiApi,
  type AiMarketCode,
  type AiModelCard,
  type AiModelId,
  type AiOverview,
  type AiPrediction,
  type AiPredictions,
  type AiSentiment,
  type AiShareExplanation,
} from '@pif/core/api/ai-api';
import { describeApiError } from '@pif/core/api/errors';
import { formatNumber } from '@pif/core/format/finance';
import { percent, readable } from '../finboursa/answer-text';
import { PLACES } from '../market-choice/places';
import { LabChoice, MODELS } from './lab-choice';
import { VERDICTS, decimal, points, signedPercent, verdictOf } from './ai-text';
import { GapBarComponent, barBounds } from './gap-bar.component';
import { ShareReasonsComponent } from './share-reasons.component';

/** Shares shown at each end of the ranking before "all of them" is asked. */
const ENDS = 5;

/** /ai: can the next session be predicted? First how the model did on years it had never seen, then what it expects. */
@Component({
  selector: 'mtr-predictions-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, GapBarComponent, ShareReasonsComponent],
  templateUrl: './predictions.page.html',
  styleUrls: ['../shared/accounts.css', './lab.css'],
})
export class PredictionsPage {
  private readonly api = inject(AiApi);
  private readonly router = inject(Router);
  protected readonly choice = inject(LabChoice);
  protected readonly places = PLACES;
  protected readonly models = MODELS;
  protected readonly readable = readable;
  protected readonly percent = percent;
  protected readonly signed = signedPercent;
  protected readonly points = points;
  protected readonly number = formatNumber;
  protected readonly decimal = decimal;

  protected readonly overview = signal<AiOverview | null>(null);
  protected readonly card = signal<AiModelCard | null>(null);
  protected readonly predictions = signal<AiPredictions | null>(null);
  protected readonly tone = signal<AiSentiment | null>(null);
  protected readonly why = signal<AiShareExplanation | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly whyError = signal<string | null>(null);
  protected readonly all = signal(false);

  protected readonly place = computed(() => PLACES.find((p) => p.id === this.choice.market())!);
  protected readonly verdict = computed(() => {
    const card = this.card();
    return card ? VERDICTS[verdictOf(card)] : null;
  });

  protected readonly years = computed(() => {
    const rows = (this.card()?.walkForward ?? []).map((r) => ({ ...r, gap: (r.hitRate ?? 0) - (r.majorityHitRate ?? 0) }));
    return { rows, ...barBounds(rows.map((r) => r.gap)) };
  });

  protected readonly ranking = computed(() => {
    const linear = this.choice.model() === 'market-return-linear';
    const value = (p: AiPrediction) => (linear ? p.predictionLinear : p.predictionGbm);
    const rows = (this.predictions()?.predictions ?? []).map((p) => ({ ...p, value: value(p) })).sort((a, b) => b.value - a.value);
    const cut = !this.all() && rows.length > 2 * ENDS + 2;
    return {
      total: rows.length,
      /** Position of the "all of them" button, between the two ends. */
      cutAfter: cut ? ENDS - 1 : -1,
      rows: cut ? [...rows.slice(0, ENDS), ...rows.slice(-ENDS)] : rows,
      ...barBounds(rows.map((r) => r.value)),
    };
  });

  protected readonly picked = computed(() => this.choice.share() ?? this.ranking().rows[0]?.symbol ?? null);

  constructor() {
    effect(() => {
      const market = this.choice.market();
      const model = this.choice.model();
      void untracked(() => this.load(market, model));
    });
    effect(() => {
      const symbol = this.picked();
      const model = this.choice.model();
      void untracked(() => this.explain(symbol, model));
    });
  }

  protected chooseMarket(id: AiMarketCode): void {
    this.all.set(false);
    this.choice.chooseMarket(id);
  }

  protected explore(): void {
    this.choice.share.set(this.picked());
    void this.router.navigateByUrl('/explainability');
  }

  private async load(market: AiMarketCode, model: AiModelId): Promise<void> {
    const current = () => market === this.choice.market() && model === this.choice.model();
    this.error.set(null);
    if (this.overview()?.market !== market) {
      this.overview.set(null);
      this.card.set(null);
      this.predictions.set(null);
      this.tone.set(null);
    }
    try {
      const overview = await this.api.overview(market);
      if (!current()) return;
      this.overview.set(overview);
      if (!overview.available) return;
      const [card, predictions, tone] = await Promise.all([this.api.model(model, market), this.api.predictions(market), this.api.sentiment(market)]);
      if (!current()) return;
      this.card.set(card);
      this.predictions.set(predictions);
      this.tone.set(tone);
    } catch (err) {
      if (current()) this.error.set(describeApiError(err, 'Les prévisions sont indisponibles pour le moment.'));
    }
  }

  private async explain(symbol: string | null, model: AiModelId): Promise<void> {
    this.whyError.set(null);
    if (!symbol) {
      this.why.set(null);
      return;
    }
    const current = () => symbol === this.picked() && model === this.choice.model();
    try {
      const why = await this.api.explainShare(symbol, this.choice.market(), model);
      if (current()) this.why.set(why);
    } catch (err) {
      if (!current()) return;
      this.why.set(null);
      this.whyError.set(describeApiError(err, 'Cette prévision ne peut pas être expliquée pour le moment.'));
    }
  }
}
