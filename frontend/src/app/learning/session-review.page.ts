import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-learning';
import type { Comparison } from '../core/api/learning-api';
import { LineChartComponent } from '../shared/charts/charts.components';
import { IconComponent } from '../shared/icon/icon.component';
import { HeadingActionsSlot, PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { MeterComponent, ObjectiveListComponent } from './learning-parts.components';
import { SessionReviewController, comparisonView, formatEquityAxis } from './session-review.controller';

/** Side-by-side view of two attempts on the same market path. */
@Component({
  selector: 'div[mtr-comparison-view]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LineChartComponent],
  host: { class: 'lr-stack' },
  template: `
    <figure mtr-line-chart [series]="view().series" [xCount]="steps() + 1" [height]="200" [summary]="view().summary" [formatY]="formatY" [xLabels]="xLabels"></figure>
    <div class="lr-compareGrid" role="table" aria-label="Comparaison côte à côte">
      <div role="row" style="display: contents">
        <div class="lr-compareHead" role="columnheader">Mesure</div>
        <div class="lr-compareHead" role="columnheader">{{ view().nameA }}</div>
        <div class="lr-compareHead" role="columnheader">{{ view().nameB }}</div>
      </div>
      @for (r of view().rows; track r.label) {
        <div role="row" style="display: contents">
          <div role="rowheader">{{ r.label }}</div>
          <div role="cell" class="num">{{ r.a }}</div>
          <div role="cell" class="num">{{ r.b }}</div>
        </div>
      }
    </div>
    <p class="lr-muted">{{ view().note }}</p>
  `,
})
export class ComparisonViewComponent {
  readonly comparison = input.required<Comparison>();
  readonly steps = input.required<number>();
  protected readonly formatY = formatEquityAxis;
  protected readonly xLabels: [string, string] = ['Début', 'Fin'];
  protected readonly view = computed(() => comparisonView(this.comparison()));
}

/** /learn/sessions/:id/review: session review (assessment, debrief, Financial Time Machine). */
@Component({
  selector: 'mtr-session-review-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    IconComponent,
    PageHeadingComponent,
    HeadingActionsSlot,
    ...WORKSPACE_PRIMITIVES,
    LineChartComponent,
    MeterComponent,
    ObjectiveListComponent,
    ComparisonViewComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './session-review.page.html',
})
export class SessionReviewPage extends SessionReviewController {}
