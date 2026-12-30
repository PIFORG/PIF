import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DiagnosticController, ReferralController } from '@pif/settings/profile/profile-progress.controllers';

/** Level found by the assessment, and the way to take it or take it again. */
@Component({
  selector: 'mtr-level-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  host: { style: 'display: contents' },
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
  template: `
    <section class="k-card" aria-labelledby="diagnostic-title">
      <header class="k-cardHead"><h2 id="diagnostic-title">Évaluation de départ</h2></header>
      @if (state(); as s) {
        <dl class="k-lines">
          <div><dt>Niveau trouvé</dt><dd>{{ s.initialLevel ? levels[s.initialLevel] : 'pas encore évalué' }}</dd></div>
          @if (s.initialAssessedAt) {
            <div><dt>Première évaluation</dt><dd>{{ day(s.initialAssessedAt) }}</dd></div>
          }
          @if (s.lastResult; as r) {
            <div><dt>Dernier résultat</dt><dd><strong>{{ r.score }}</strong> / 100, {{ r.levelLabel }}</dd></div>
          }
        </dl>
        <div class="foot row">
          <a class="k-pill go" routerLink="/onboarding">{{ actionLabel(s) }}</a>
          @if (s.lastResult) {
            <a routerLink="/onboarding" [queryParams]="{ vue: 'resultat' }">Voir le détail</a>
          }
        </div>
      } @else {
        <p class="k-empty" [attr.role]="error() ? 'alert' : 'status'">{{ error() ?? 'Lecture du niveau…' }}</p>
      }
    </section>
  `,
})
export class LevelCardComponent extends DiagnosticController {}

/** Referral code, the link to send, and the people who came with it (first name and state only). */
@Component({
  selector: 'mtr-sponsor-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
  template: `
    <section class="k-card" aria-labelledby="referral-title">
      <header class="k-cardHead"><h2 id="referral-title">Parrainage</h2></header>
      @if (data(); as d) {
        <div class="body">
          <div class="row">
            <code aria-label="Votre code">{{ d.code }}</code>
            <button type="button" class="k-pill" (click)="copy(d.code)">{{ copied() ? 'Lien copié' : 'Copier le lien' }}</button>
          </div>
          <p class="faint">
            {{ d.rewardPoints }} points par ami qui termine une première mission, {{ d.maxRewarded }} amis au plus
          </p>
          @if (d.referrals.length) {
            <dl class="k-lines flat">
              @for (r of d.referrals; track $index) {
                <div>
                  <dt>{{ r.firstName }}, {{ day(r.joinedAt) }}</dt>
                  <dd [class.up]="r.points">{{ r.status === 'QUALIFIED' ? (r.points ? '+' + r.points + ' points' : 'plafond atteint') : 'en attente' }}</dd>
                </div>
              }
              <div class="total"><dt>Vos points</dt><dd>{{ d.points }}</dd></div>
            </dl>
          } @else {
            <p class="muted">Personne n'a encore utilisé votre code.</p>
          }
        </div>
      } @else {
        <p class="k-empty" [attr.role]="error() ? 'alert' : 'status'">{{ error() ?? 'Lecture du parrainage…' }}</p>
      }
    </section>
  `,
})
export class SponsorCardComponent extends ReferralController {}
