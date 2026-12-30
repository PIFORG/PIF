import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { MissionPlayerController } from '@pif/learning/mission-player.controller';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { signedDt } from '@pif/trading/trading-format';
import { initialsOf } from '../shell/initials';
import { GoalsComponent } from './learn-parts';
import { LearnTicketComponent } from './learn-ticket.component';

/** /learn/sessions/:id: a mission being played, laid out as the desk: market on the left, ticket on the right. */
@Component({
  selector: 'mtr-player-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, LineChartComponent, GoalsComponent, LearnTicketComponent],
  templateUrl: './player.page.html',
  styleUrls: ['../shared/accounts.css', './learn.css', './player.page.css'],
})
export class PlayerPage extends MissionPlayerController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly signedDt = signedDt;
  /** Share of the allowed loss already used, for the bar under the figure. */
  protected readonly lossUsed = computed(() => {
    const limit = this.maxLoss();
    return limit ? Math.max(0, Math.min(100, (this.lossPct() / limit) * 100)) : 0;
  });

  protected value(event: Event): string {
    return (event.target as HTMLSelectElement).value;
  }

  protected orderTone(status: string): string | null {
    return status === 'FILLED' ? 'pos' : status === 'REJECTED' ? 'neg' : status === 'OPEN' || status === 'PARTIALLY_FILLED' ? 'blue' : null;
  }
}
