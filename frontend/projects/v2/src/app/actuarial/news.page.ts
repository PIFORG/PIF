import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import { NewsReactionController } from '@pif/actuarial/news-reaction.controller';
import type { NewsWindowKey } from '@pif/core/api/ai-api';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { ActuarialNavComponent } from './actuarial-nav.component';

/** /actuarial/news: what New York prices really did around company news. A study of the past, not a forecast. */
@Component({
  selector: 'mtr-news-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ActuarialNavComponent, LineChartComponent],
  templateUrl: './news.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css', './news.page.css'],
})
export class NewsPage extends NewsReactionController {
  protected readonly moments: { key: NewsWindowKey; title: string }[] = [
    { key: 'BEFORE', title: 'Avant, sur 5 séances' },
    { key: 'SESSION', title: 'Le jour de la nouvelle' },
    { key: 'AFTER', title: 'Après, sur 5 séances' },
  ];

  protected readonly path = computed<{ series: ChartSeries[]; labels: string[] } | null>(() => {
    const tones = this.study()?.byTone;
    const good = tones?.POSITIVE.path;
    const bad = tones?.NEGATIVE.path;
    if (!good || !bad) return null;
    const half = Math.floor(good.length / 2);
    return {
      series: [
        { label: 'Bonnes nouvelles', values: good, tone: 'cyan' },
        { label: 'Mauvaises nouvelles', values: bad, tone: 'mauve' },
      ],
      labels: good.map((_, i) => (i === half ? 'Jour de la nouvelle' : `${Math.abs(i - half)} séance${Math.abs(i - half) > 1 ? 's' : ''} ${i < half ? 'avant' : 'après'}`)),
    };
  });
  protected readonly axis = (v: number) => this.signedPct(v, 2);
}
