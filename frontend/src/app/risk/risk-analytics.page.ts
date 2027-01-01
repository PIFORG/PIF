import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import type { Metric } from '../core/api/trading-api';
import { AllocationBarComponent, LineChartComponent } from '../shared/charts/charts.components';
import { InstrumentLabelPipe } from '../shared/instrument-label/instrument-label';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { MetricValueComponent, PortfolioPickerComponent, ProvenanceNoteComponent } from '../trading/trading-parts.components';
import { RiskController } from './risk.controller';

@Component({
  selector: 'div[mtr-risk-metric-row]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MetricValueComponent],
  template: `
    <dt>{{ label() }}</dt>
    <dd>
      <mtr-metric-value [metric]="metric()" [format]="format()" />
      <span class="tr-requirement">{{ metric().requirement }}</span>
    </dd>
  `,
})
export class RiskMetricRowComponent {
  readonly label = input.required<string>();
  readonly metric = input.required<Metric>();
  readonly format = input.required<(value: number) => string>();
}

/** /risk: portfolio risk analytics from GET /portfolios/:id/analytics and /history */
@Component({
  selector: 'mtr-risk-analytics-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    InstrumentLabelPipe,
    FormsModule,
    RouterLink,
    ...WORKSPACE_PRIMITIVES,
    LineChartComponent,
    AllocationBarComponent,
    MetricValueComponent,
    PortfolioPickerComponent,
    ProvenanceNoteComponent,
    RiskMetricRowComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './risk-analytics.page.html',
})
export class RiskAnalyticsPage extends RiskController {}
