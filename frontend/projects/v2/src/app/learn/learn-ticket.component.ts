import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MissionTicketController } from '@pif/learning/mission-ticket.controller';
import { price } from '@pif/trading/trading-format';

const TYPE_LABEL = { MARKET: 'Au marché', LIMIT: 'À cours limité', STOP: 'Stop de protection' } as const;

/** Order ticket of a mission: the desk's ticket, plus the reason and the confidence the mission scores. */
@Component({
  selector: 'form[mtr-learn-ticket]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { novalidate: '', 'aria-label': "Ticket d'ordre", '(submit)': 'submit($event)' },
  templateUrl: './learn-ticket.component.html',
  styleUrl: './learn-ticket.component.css',
})
export class LearnTicketComponent extends MissionTicketController {
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly price = price;

  protected value(event: Event): string {
    return (event.target as HTMLSelectElement).value;
  }
}
