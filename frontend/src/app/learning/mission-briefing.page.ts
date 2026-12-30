import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-learning';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { AvailabilityBadgeComponent, MeterComponent } from './learning-parts.components';
import { MissionBriefingController } from './mission-briefing.controller';

/** /learn/missions/:slug: mission briefing. */
@Component({
  selector: 'mtr-mission-briefing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES, AvailabilityBadgeComponent, MeterComponent],
  host: { style: 'display: contents' },
  templateUrl: './mission-briefing.page.html',
})
export class MissionBriefingPage extends MissionBriefingController {}
