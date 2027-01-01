import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { SessionReviewController, comparisonView } from '@pif/learning/session-review.controller';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { initialsOf } from '../shell/initials';
import { BarsComponent, GoalsComponent, type Bar } from './learn-parts';

/** /learn/sessions/:id/review: the score and why, then the same mission replayed from another decision. */
@Component({
  selector: 'mtr-review-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, LineChartComponent, BarsComponent, GoalsComponent],
  templateUrl: './review.page.html',
  styleUrls: ['../shared/accounts.css', './learn.css', './review.page.css'],
})
export class ReviewPage extends SessionReviewController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly ends: [string, string] = ['Début', 'Fin'];
  protected readonly skills = computed((): Bar[] =>
    this.competencyScores().map((c) => ({ key: c.competency, label: c.label, value: c.score, text: c.score === null ? 'Non observée' : `${Math.round(c.score)} / 100` })),
  );
  protected readonly sideBySide = computed(() => {
    const comparison = this.comparison();
    return comparison ? comparisonView(comparison) : null;
  });

  protected value(event: Event): string {
    return (event.target as HTMLSelectElement).value;
  }
}
