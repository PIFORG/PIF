import { Directive, computed, inject, signal } from '@angular/core';
import { AiApi, type NewsReaction, type NewsToneKey, type NewsWindowKey } from '../core/api/ai-api';
import { describeActuarialError } from './actuarial-parts.components';
import { newsPathChart } from './news-reaction.chart';

/** What New York prices did before, during and after real company news. Measured by the server. */
@Directive()
export abstract class NewsReactionController {
  private readonly api = inject(AiApi);

  protected readonly study = signal<NewsReaction | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  protected readonly windows: NewsWindowKey[] = ['BEFORE', 'SESSION', 'NEXT', 'AFTER'];
  protected readonly tones: { key: NewsToneKey; label: string }[] = [
    { key: 'POSITIVE', label: 'Nouvelles positives' },
    { key: 'NEGATIVE', label: 'Nouvelles négatives' },
    { key: 'NEUTRAL', label: 'Sans mot de sentiment' },
  ];

  protected readonly chart = computed(() => {
    const s = this.study();
    const pos = s?.byTone?.POSITIVE.path;
    const neg = s?.byTone?.NEGATIVE.path;
    return pos && neg ? newsPathChart(pos, neg) : null;
  });

  constructor() {
    void this.load();
  }

  private async load(): Promise<void> {
    try {
      this.study.set(await this.api.newsReaction('US'));
    } catch (e) {
      this.error.set(describeActuarialError(e, 'L’étude des actualités est indisponible.'));
    } finally {
      this.loading.set(false);
    }
  }

  private readonly fr = (digits: number) => new Intl.NumberFormat('fr-FR', { minimumFractionDigits: digits, maximumFractionDigits: digits });

  /** A fraction as a signed percentage, « +0,38 % ». */
  protected signedPct(v: number | null | undefined, digits = 2): string {
    if (v === null || v === undefined) return '—';
    return `${v > 0 ? '+' : v < 0 ? '−' : ''}${this.fr(digits).format(Math.abs(v * 100))} %`;
  }

  /** A gap between two means, in percentage points. */
  protected points(v: number | null | undefined): string {
    if (v === null || v === undefined) return '—';
    return `${v > 0 ? '+' : v < 0 ? '−' : ''}${this.fr(2).format(Math.abs(v * 100))} pt`;
  }

  protected pct(v: number | null | undefined, digits = 1): string {
    return v === null || v === undefined ? '—' : `${this.fr(digits).format(v * 100)} %`;
  }

  protected pValue(p: number | null | undefined): string {
    if (p === null || p === undefined) return '—';
    return p < 0.001 ? 'p < 0,001' : `p = ${this.fr(p < 0.01 ? 4 : 3).format(p)}`;
  }

  protected tStat(t: number | null | undefined): string {
    return t === null || t === undefined ? '—' : `${t < 0 ? '−' : ''}${this.fr(2).format(Math.abs(t))}`;
  }

  protected significant(p: number | null | undefined): boolean {
    return p !== null && p !== undefined && p < 0.05;
  }

  protected date(iso: string | undefined): string {
    return iso ? new Date(`${iso}T12:00:00Z`).toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' }) : '';
  }

  protected count(v: number | undefined): string {
    return v === undefined ? '—' : new Intl.NumberFormat('fr-FR').format(v);
  }
}
