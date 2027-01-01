import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChallengesController } from '@pif/challenges/challenges.controller';
import { AuthService } from '@pif/core/auth/auth.service';
import { initialsOf } from '../shell/initials';

/** /challenges: one challenge at a time, where the player stands in it, and its ranking. */
@Component({
  selector: 'mtr-challenges-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './challenges.page.html',
  styleUrls: ['../shared/accounts.css', '../learn/learn.css', './play.css'],
})
export class ChallengesPage extends ChallengesController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly progress = computed(() => this.selected()?.me.progress ?? null);
  protected readonly sessions = computed(() => this.progress()?.metrics?.sessions ?? 0);
  protected readonly sharpe = computed(() => this.progress()?.metrics?.sharpe ?? null);
  protected readonly ready = computed(() => this.sessions() >= (this.selected()?.minSessions ?? Infinity));

  protected value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
