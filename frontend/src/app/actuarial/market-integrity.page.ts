import '../../styles/lazy-actuarial';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ActuarialTabsComponent, ColumnChartComponent } from './actuarial-parts.components';
import { MarketIntegrityController } from './market-integrity.controller';

/**
 * « Risque de manipulation » : vrais pump-and-dump, surveillance CUSUM et distribution des pertes d'un participant
 * arrivé en retard. Tout est calculé par le serveur ; la page ne fait que présenter.
 */
@Component({
  selector: 'mtr-market-integrity-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, PageHeadingComponent, ...WORKSPACE_PRIMITIVES, ActuarialTabsComponent, ColumnChartComponent],
  host: { style: 'display: contents' },
  templateUrl: './market-integrity.page.html',
  styleUrl: './market-integrity.page.css',
})
export class MarketIntegrityPage extends MarketIntegrityController {}
