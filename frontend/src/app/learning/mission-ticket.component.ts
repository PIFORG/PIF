import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MissionTicketController } from './mission-ticket.controller';

/** The order ticket of the mission player, with the server pre-trade preview. */
@Component({
  selector: 'form[mtr-mission-ticket]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'lr-ticket', novalidate: '', 'aria-describedby': 'ticket-preview', '(submit)': 'submit($event)' },
  templateUrl: './mission-ticket.component.html',
})
export class MissionTicketComponent extends MissionTicketController {}
