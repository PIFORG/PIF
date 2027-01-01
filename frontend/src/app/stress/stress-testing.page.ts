import '../../styles/lazy-stress';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import type { ProvenanceStatus } from '../core/api/stress-api';
import { FR } from '../core/i18n/fr';
import { LineChartComponent } from '../shared/charts/charts.components';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { StressTestingController } from './stress-testing.controller';

const PROVENANCE_BADGE: Record<ProvenanceStatus, string> = {
  MEASURED: 'badge-active',
  IMPOSED: 'badge-pending',
  PANEL: 'badge-info',
  DESIGN: 'badge-muted',
};

@Component({
  selector: 'mtr-stress-testing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...WORKSPACE_PRIMITIVES, LineChartComponent],
  host: { style: 'display: contents' },
  templateUrl: './stress-testing.page.html',
  styleUrl: './stress-testing.page.css',
})
export class StressTestingPage extends StressTestingController {
  protected readonly nav = FR.nav;
  protected readonly provenanceBadge = PROVENANCE_BADGE;
}
