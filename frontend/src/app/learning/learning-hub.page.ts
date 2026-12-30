import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-learning';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { LearningHubController } from './learning-hub.controller';
import { AvailabilityBadgeComponent, CompetencyListComponent } from './learning-parts.components';

/** /learn — parcours pédagogique : progression + prochaine action + carte des missions. */
@Component({
  selector: 'mtr-learning-hub-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [NgTemplateOutlet, RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES, AvailabilityBadgeComponent, CompetencyListComponent],
  host: { style: 'display: contents' },
  templateUrl: './learning-hub.page.html',
})
export class LearningHubPage extends LearningHubController {}
