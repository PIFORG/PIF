import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { FR } from '../core/i18n/fr';
import { LineChartComponent } from '../shared/charts/charts.components';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { BacktestController } from './backtest.controller';

@Component({
  selector: 'mtr-backtesting-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ...WORKSPACE_PRIMITIVES, LineChartComponent],
  host: { style: 'display: contents' },
  templateUrl: './backtesting.page.html',
})
export class BacktestingPage extends BacktestController {
  protected readonly copy = FR.backtesting;
  protected readonly nav = FR.nav;
  protected readonly markets = [
    { id: 'TN', label: 'Tunis' },
    { id: 'FR', label: 'Paris' },
    { id: 'US', label: 'New York' },
  ] as const;
}
