import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AVAILABILITY_LABEL, type MissionSummary } from '@pif/core/api/learning-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { LearningHubController } from '@pif/learning/learning-hub.controller';
import { EVIDENCE_LABEL } from '@pif/learning/learning-parts.components';
import { episodesOf } from '@pif/stories/story-videos';
import { initialsOf } from '../shell/initials';
import { BarsComponent, type Bar } from './learn-parts';

/** /learn: the mission to do next, every mission by level, and what has been learned so far. */
@Component({
  selector: 'mtr-missions-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, BarsComponent],
  templateUrl: './missions.page.html',
  styleUrls: ['../shared/accounts.css', './learn.css', './missions.page.css'],
})
export class MissionsPage extends LearningHubController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));

  protected readonly skills = computed((): Bar[] =>
    (this.profile()?.competencies ?? []).map((c) => ({
      key: c.competency,
      label: this.competencyLabel[c.competency],
      value: c.score,
      text: c.score === null ? '—' : `${Math.round(c.score)} / 100`,
      note: c.observations ? `${EVIDENCE_LABEL[c.evidenceLevel]}, sur ${c.observations} mission${c.observations > 1 ? 's' : ''}` : undefined,
    })),
  );

  /** Everything started except the mission already proposed at the top. */
  protected readonly otherSessions = computed(() => {
    const top = this.continueFocus()?.sessionId;
    return (this.profile()?.activeSessions ?? []).filter((s) => s.id !== top);
  });

  /** The server's other suggestions, with their reason; the first one is the mission at the top. */
  protected readonly otherSuggestions = computed(() => {
    const top = this.continueFocus()?.mission.slug;
    return (this.profile()?.recommendations ?? []).filter((s) => s.slug !== top);
  });

  protected readonly storyPoster = computed(() => {
    const story = this.nextStory();
    return story ? (episodesOf(story)[0]?.poster ?? null) : null;
  });

  /** One word on where the learner stands with a mission. */
  protected stateOf(m: MissionSummary): { text: string; tone: string | null } {
    if (!m.playable) return { text: AVAILABILITY_LABEL[m.availability], tone: null };
    if (m.progress.activeSessionId) return { text: 'En cours', tone: 'blue' };
    if (m.progress.passed) return { text: `Réussie${this.best(m)}`, tone: 'pos' };
    if (m.progress.attempts > 0) return { text: `À retenter${this.best(m)}`, tone: 'amber' };
    return { text: m.levelLocked ? 'Conseillée plus tard' : 'À faire', tone: null };
  }

  private best(m: MissionSummary): string {
    return m.progress.bestScore === null ? '' : `, ${this.score(m.progress.bestScore)} / 100`;
  }
}
