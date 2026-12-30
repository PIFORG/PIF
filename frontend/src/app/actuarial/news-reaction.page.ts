import '../../styles/lazy-actuarial';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ActuarialTabsComponent } from './actuarial-parts.components';
import { NewsReactionController } from './news-reaction.controller';

/**
 * « Réaction aux actualités » : ce que font les cours de New York avant, pendant et après les vraies nouvelles des
 * sociétés, par analogie avec un pump-and-dump. Tout est mesuré par le serveur ; la page ne fait que présenter.
 */
@Component({
  selector: 'mtr-news-reaction-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PageHeadingComponent, ...WORKSPACE_PRIMITIVES, ActuarialTabsComponent],
  host: { style: 'display: contents' },
  templateUrl: './news-reaction.page.html',
  styleUrl: './news-reaction.page.css',
})
export class NewsReactionPage extends NewsReactionController {}
