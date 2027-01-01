import { ChangeDetectionStrategy, Component } from '@angular/core';
import { EmptyStateComponent } from '../shared/workspace/workspace.components';
import { InstrumentLabelPipe, IsIsinPipe } from '../shared/instrument-label/instrument-label';
import { OrderTicketController } from './order-ticket.controller';

/** Order ticket of the desk. Previews and fills come from the server; nothing is simulated here. */
@Component({
  selector: 'mtr-order-ticket',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, IsIsinPipe, EmptyStateComponent],
  host: { style: 'display: contents' },
  templateUrl: './order-ticket.component.html',
})
export class OrderTicketComponent extends OrderTicketController {}
