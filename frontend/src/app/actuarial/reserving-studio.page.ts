import '../../styles/lazy-actuarial';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FR } from '../core/i18n/fr';
import { IconComponent } from '../shared/icon/icon.component';
import { PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ActuarialTabsComponent } from './actuarial-parts.components';
import { ReservingStudioController } from './reserving-studio.controller';
import {
  CashFlowPanelComponent,
  ChecksPanelComponent,
  CurvesPanelComponent,
  FactorsPanelComponent,
  MethodsPanelComponent,
  PaidIncurredPanelComponent,
  ReserveKpisComponent,
  ReservesPanelComponent,
  ReservingAssumptionsComponent,
  ReservingDataFormComponent,
  ReservingMethodNotesComponent,
  ReservingRunsPanelComponent,
  ReservingSensitivityPanelComponent,
  TrianglePanelComponent,
} from './reserving.components';

/** /actuarial/reserving: claims reserving studio. */
@Component({
  selector: 'mtr-reserving-studio-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    IconComponent,
    PageHeadingComponent,
    ...WORKSPACE_PRIMITIVES,
    ActuarialTabsComponent,
    ReservingDataFormComponent,
    ReservingAssumptionsComponent,
    ReserveKpisComponent,
    ChecksPanelComponent,
    TrianglePanelComponent,
    FactorsPanelComponent,
    ReservesPanelComponent,
    MethodsPanelComponent,
    PaidIncurredPanelComponent,
    CurvesPanelComponent,
    ReservingSensitivityPanelComponent,
    CashFlowPanelComponent,
    ReservingRunsPanelComponent,
    ReservingMethodNotesComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './reserving-studio.page.html',
})
export class ReservingStudioPage extends ReservingStudioController {
  protected readonly copy = FR.actuarial;
}
