import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-learning';
import { formatDT, type SessionState } from '../core/api/learning-api';
import { formatNumber } from '../core/format/finance';
import { LineChartComponent } from '../shared/charts/charts.components';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ObjectiveListComponent, pct } from './learning-parts.components';
import { MissionPlayerController } from './mission-player.controller';
import { MissionTicketComponent } from './mission-ticket.component';

const ORDER_STATUS_BADGE: Record<string, string> = {
  OPEN: 'badge badge-info',
  FILLED: 'badge badge-active',
  PARTIALLY_FILLED: 'badge badge-pending',
  CANCELLED: 'badge badge-muted',
  EXPIRED: 'badge badge-muted',
  REJECTED: 'badge badge-danger',
};

@Component({
  selector: 'dl[mtr-mission-metrics]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'lr-metricGrid' },
  template: `
    <div>
      <dt>Perte depuis le plus haut</dt>
      <dd>{{ pct(state().metrics.maxDrawdownPct) }}</dd>
    </div>
    <div>
      <dt>Investi</dt>
      <dd>{{ pct(state().metrics.exposurePct) }}</dd>
    </div>
    <div>
      <dt>Plus grosse position</dt>
      <dd>{{ pct(state().metrics.maxWeightPct) }}</dd>
    </div>
    <div>
      <dt>Actifs effectifs</dt>
      <dd>{{ state().metrics.effectiveAssets === null ? '—' : formatNumber(state().metrics.effectiveAssets!, 1) }}</dd>
    </div>
    <div>
      <dt [attr.title]="varTitle">VaR 1 jour 95 %</dt>
      <dd>{{ state().metrics.var95 === null ? '—' : formatDT(state().metrics.var95!, 0) }}</dd>
    </div>
    <div>
      <dt>Volatilité par jour</dt>
      <dd>{{ pct(state().metrics.volatilityPct, 2) }}</dd>
    </div>
    <div>
      <dt>Frais payés</dt>
      <dd>{{ formatDT(state().metrics.feesPaid) }}</dd>
    </div>
    <div>
      <dt>Coût de l'écart</dt>
      <dd>{{ formatDT(state().metrics.spreadCost) }}</dd>
    </div>
  `,
})
export class MissionMetricsComponent {
  readonly state = input.required<SessionState>();
  protected readonly pct = pct;
  protected readonly formatDT = formatDT;
  protected readonly formatNumber = formatNumber;
  protected readonly varTitle = 'Valeur à risque historique à 1 jour et 95 % des positions actuelles';
}

/** /learn/sessions/:id: mission player. */
@Component({
  selector: 'mtr-mission-player-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    IconComponent,
    ...WORKSPACE_PRIMITIVES,
    LineChartComponent,
    ObjectiveListComponent,
    MissionTicketComponent,
    MissionMetricsComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './mission-player.page.html',
})
export class MissionPlayerPage extends MissionPlayerController {
  protected readonly orderStatusBadge = ORDER_STATUS_BADGE;
}
