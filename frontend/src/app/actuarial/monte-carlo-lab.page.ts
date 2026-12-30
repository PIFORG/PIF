import '../../styles/lazy-actuarial';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FR } from '../core/i18n/fr';
import { IconComponent } from '../shared/icon/icon.component';
import { PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ActuarialTabsComponent, NumberFieldComponent } from './actuarial-parts.components';
import { AssumptionsFormComponent } from './assumptions-form.component';
import { MonteCarloLabController } from './monte-carlo-lab.controller';
import { RunKpisComponent, RunResultsComponent, SimulatedNoteComponent, SimulationMethodPanelComponent, SimulationRunsPanelComponent } from './monte-carlo.components';

/** /actuarial/monte-carlo: Monte Carlo lab. The server runs the simulation synchronously. */
@Component({
  selector: 'mtr-monte-carlo-lab-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    IconComponent,
    PageHeadingComponent,
    ...WORKSPACE_PRIMITIVES,
    ActuarialTabsComponent,
    NumberFieldComponent,
    AssumptionsFormComponent,
    SimulatedNoteComponent,
    RunKpisComponent,
    RunResultsComponent,
    SimulationRunsPanelComponent,
    SimulationMethodPanelComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './monte-carlo-lab.page.html',
})
export class MonteCarloLabPage extends MonteCarloLabController {
  protected readonly copy = FR.actuarial;
}
