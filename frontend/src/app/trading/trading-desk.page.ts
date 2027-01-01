import { ChangeDetectionStrategy, Component } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { OrderTicketComponent } from './order-ticket.component';
import { ProTerminalChartComponent } from './pro-terminal-chart.component';
import {
  CreatePortfolioFormComponent,
  PortfolioPickerComponent,
  SignedAmountComponent,
} from './trading-parts.components';
import { OrdersTableComponent, PositionsTableComponent, TradesTableComponent } from './trading-tables.components';
import { InstrumentLabelPipe, IsIsinPipe } from '../shared/instrument-label/instrument-label';
import { TradingDeskController } from './trading-desk.controller';

export { resultMessage } from './trading-desk.controller';

/** /trading: trading desk. */
@Component({
  selector: 'mtr-trading-desk-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, IsIsinPipe, DatePipe,
    RouterLink,
    IconComponent,
    ...WORKSPACE_PRIMITIVES,
    ProTerminalChartComponent,
    OrderTicketComponent,
    CreatePortfolioFormComponent,
    PortfolioPickerComponent,
    SignedAmountComponent,
    OrdersTableComponent,
    PositionsTableComponent,
    TradesTableComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './trading-desk.page.html',
})
export class TradingDeskPage extends TradingDeskController {}
