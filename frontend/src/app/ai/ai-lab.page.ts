import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  AiApi,
  type AiExplanation,
  type AiInsightsResponse,
  type AiSentiment,
  type AiMarketCode,
  type AiModelCard,
  type AiOverview,
  type AiPredictions,
} from '../core/api/ai-api';
import { describeApiError } from '../core/api/errors';
import { formatNumber, formatPercent } from '../core/format/finance';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';

const DEFAULT_MODEL = 'market-return-gbm';
/**
 * A signal counts when its daily rank correlation has t ≥ 3 (Harvey, Liu & Zhu 2016) and the model finds the right
 * sign more often than always saying the more frequent one.
 */
const SIGNIFICANT_T = 3;
const MARKETS: { id: AiMarketCode; label: string }[] = [
  { id: 'TN', label: 'Tunis' },
  { id: 'FR', label: 'Paris' },
  { id: 'US', label: 'New York' },
];

type Quality = 'strong' | 'modest' | 'weak' | 'unsuitable';

@Component({
  selector: 'mtr-ai-lab-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  templateUrl: './ai-lab.page.html',
  styleUrl: './ai-lab.page.css',
})
export class AiLabPage {
  private readonly api = inject(AiApi);
  private destroyed = false;

  protected readonly overview = signal<AiOverview | null>(null);
  protected readonly insights = signal<AiInsightsResponse | null>(null);
  protected readonly sentiment = signal<AiSentiment | null>(null);
  protected readonly hasNewsTone = computed(() => (this.predictions()?.predictions ?? []).some((p) => p.newsTone !== undefined));
  protected readonly toneOf = (label: string): string => (label === 'POSITIF' ? 'pos' : label === 'NEGATIF' ? 'neg' : 'muted');
  protected readonly model = signal<AiModelCard | null>(null);
  protected readonly explanation = signal<AiExplanation | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly selectedInsight = signal<string | null>(null);
  protected readonly selectedModelId = signal(DEFAULT_MODEL);
  protected readonly market = signal<AiMarketCode>('TN');
  protected readonly predictions = signal<AiPredictions | null>(null);
  protected readonly markets = MARKETS;
  protected readonly formatNumber = formatNumber;
  protected readonly formatPercent = formatPercent;

  protected readonly predictiveQuality = computed((): Quality => {
    const test = this.model()?.metrics.test;
    if (!test || test.n === 0) return 'weak';
    const r2 = test.r2OutOfSample ?? 0;
    const t = test.icT ?? 0;
    const beatsMajority = (test.hitRate ?? 0) > (test.majorityHitRate ?? 1);
    if (r2 <= 0 || t < 2) return 'unsuitable';
    if (t >= SIGNIFICANT_T && beatsMajority) return 'modest';
    return 'weak';
  });

  protected readonly predictiveQualityLabel = computed(() => {
    switch (this.predictiveQuality()) {
      case 'strong':
        return 'Correcte';
      case 'modest':
        return 'Modeste';
      case 'weak':
        return 'Faible';
      default:
        return 'Aucun signal';
    }
  });

  protected readonly decisionQuality = computed((): Quality => {
    const q = this.predictiveQuality();
    if (q === 'strong' || q === 'modest') return q;
    return 'unsuitable';
  });

  protected readonly decisionQualityLabel = computed(() => {
    switch (this.decisionQuality()) {
      case 'strong':
        return 'Peut informer';
      case 'modest':
        return 'Indicative seulement';
      default:
        return 'Non recommandable';
    }
  });

  protected readonly r2Interpretation = computed(() => {
    const m = this.model();
    if (!m) return '';
    const test = m.metrics.test;
    if (test.n === 0) {
      return `Aucune année passée à juger avant le ${m.gameDate} : le modèle de ${m.modelYear} est le premier.`;
    }
    const r2 = formatNumber(test.r2OutOfSample ?? 0, 3);
    const hit = formatPercent(test.hitRate ?? 0);
    const majority = formatPercent(test.majorityHitRate ?? 0);
    const ic = `${formatNumber(test.ic ?? 0, 3)} (t = ${formatNumber(test.icT ?? 0, 1)})`;
    switch (this.predictiveQuality()) {
      case 'modest':
        return `Sur les années passées : R² hors échantillon ${r2}, bon sens ${hit} contre ${majority} en disant toujours le sens majoritaire, corrélation de rang ${ic}. Le signal est faible mais mesurable ; il reste indicatif.`;
      case 'unsuitable':
        return `Sur les années passées : R² hors échantillon ${r2}, bon sens ${hit} contre ${majority} pour le sens majoritaire, corrélation de rang ${ic}. Aucun signal : sur ce marché, le rendement d'une séance n'est pas prévisible avec ces variables.`;
      default:
        return `Sur les années passées : R² hors échantillon ${r2}, bon sens ${hit}, corrélation de rang ${ic}. Signal trop faible pour décider.`;
    }
  });

  protected readonly bestAndWorst = computed(() => {
    const rows = this.predictions()?.predictions ?? [];
    if (rows.length <= 10) return rows;
    return [...rows.slice(0, 5), ...rows.slice(-5)];
  });

  protected readonly importanceBars = computed(() => {
    const rows = this.model()?.globalImportance ?? [];
    const max = Math.max(...rows.map((r) => Math.abs(r.importanceMean)), 1e-9);
    return rows.map((r) => ({ ...r, widthPct: Math.min(100, (Math.abs(r.importanceMean) / max) * 100) }));
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.load();
  }

  protected async onMarketChange(event: Event): Promise<void> {
    this.market.set((event.target as HTMLSelectElement).value as AiMarketCode);
    await this.load();
  }

  protected async onModelChange(event: Event): Promise<void> {
    const id = (event.target as HTMLSelectElement).value;
    this.selectedModelId.set(id);
    this.loading.set(true);
    try {
      const model = await this.api.model(id, this.market());
      if (!this.destroyed) this.model.set(model);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger le modèle.'));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }

  private async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    this.insights.set(null);
    this.model.set(null);
    this.predictions.set(null);
    this.sentiment.set(null);
    this.explanation.set(null);
    try {
      const market = this.market();
      const overview = await this.api.overview(market);
      if (this.destroyed) return;
      this.overview.set(overview);
      // before enough real sessions, the page says why instead of guessing
      if (!overview.available) return;
      const [insights, model, predictions, sentiment] = await Promise.all([
        this.api.insights(market),
        this.api.model(this.selectedModelId(), market),
        this.api.predictions(market),
        this.api.sentiment(market),
      ]);
      if (this.destroyed) return;
      this.insights.set(insights);
      this.sentiment.set(sentiment);
      this.model.set(model);
      this.predictions.set(predictions);
      const first = insights.insights.find((i) => i.hasExplanation);
      if (first) await this.showExplanation(first.id);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, "Impossible de charger le laboratoire d'IA."));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }

  protected async showExplanation(id: string): Promise<void> {
    this.selectedInsight.set(id);
    try {
      const explanation = await this.api.explanation(id, this.market());
      if (!this.destroyed) this.explanation.set(explanation);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, "Impossible de charger l'explication."));
    }
  }
}
