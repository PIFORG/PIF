import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { InstrumentLabelPipe, IsIsinPipe } from '../shared/instrument-label/instrument-label';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ProTerminalChartComponent } from '../trading/pro-terminal-chart.component';
import { SignedAmountComponent } from '../trading/trading-parts.components';
import { decisionLabel, roomStatusLabel } from './room-labels';
import { RoomSessionController } from './room-session.controller';

@Component({
  selector: 'mtr-room-session-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    InstrumentLabelPipe,
    IsIsinPipe,
    ...WORKSPACE_PRIMITIVES,
    FormsModule,
    RouterLink,
    ProTerminalChartComponent,
    SignedAmountComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './room-session.page.html',
  styleUrl: './room-session.page.css',
})
export class RoomSessionPage extends RoomSessionController {
  protected readonly statusLabel = roomStatusLabel;
  protected readonly decisionLabel = decisionLabel;
}
