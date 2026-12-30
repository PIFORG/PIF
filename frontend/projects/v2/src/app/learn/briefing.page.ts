import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { MissionBriefingController } from '@pif/learning/mission-briefing.controller';
import { initialsOf } from '../shell/initials';
import { BarsComponent, type Bar } from './learn-parts';

/** /learn/missions/:slug: what the mission asks, with what money, and how it is scored. */
@Component({
  selector: 'mtr-briefing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, BarsComponent],
  templateUrl: './briefing.page.html',
  styleUrls: ['../shared/accounts.css', './learn.css', './briefing.page.css'],
})
export class BriefingPage extends MissionBriefingController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly weights = computed((): Bar[] => {
    const weights = this.mission()?.scoring.weights;
    return weights ? this.weightKeys.map((key) => ({ key, label: this.weightLabel[key], value: weights[key], text: `${weights[key]} %` })) : [];
  });
  protected readonly blocked = computed(() =>
    this.mission()?.availability === 'DISABLED_BY_ADMIN' ? 'Un administrateur a désactivé cette mission pour le moment.' : "Cette mission n'est pas encore jouable.",
  );
}
