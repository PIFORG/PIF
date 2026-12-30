import { ChangeDetectionStrategy, Component } from '@angular/core';
import { InstrumentLabelPipe, IsIsinPipe } from '@pif/shared/instrument-label/instrument-label';
import { OrderTicketController } from '@pif/trading/order-ticket.controller';

/** Quick quantities of the kit's "Trade" panel. */
const QUICK_QUANTITIES = [10, 50, 100, 500];

/** Order ticket in the kit's "Trade" panel look; same logic as the current desk (server preview, then confirm). */
@Component({
  selector: 'mtr-desk-ticket',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, IsIsinPipe],
  templateUrl: './desk-ticket.component.html',
  styleUrl: './desk-ticket.component.css',
})
export class DeskTicketComponent extends OrderTicketController {
  protected readonly quick = QUICK_QUANTITIES;
}
