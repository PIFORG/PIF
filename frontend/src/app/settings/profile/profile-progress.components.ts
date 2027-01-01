import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DiagnosticController, ReferralController } from './profile-progress.controllers';

/** Niveau initial diagnostiqué, niveau actuel, accès au diagnostic. */
@Component({
  selector: 'mtr-diagnostic-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  styles: `.definition-list { margin-bottom: 12px; }`,
  template: `
    <section class="card-panel" aria-labelledby="diagnostic-heading">
      <h2 id="diagnostic-heading">Niveau</h2>
      @if (state(); as s) {
        <dl class="definition-list">
          <dt>Niveau actuel</dt>
          <dd>{{ levels[s.currentLevel] }}</dd>
          <dt>Niveau initial diagnostiqué</dt>
          <dd>{{ s.initialLevel ? levels[s.initialLevel] + ' · ' + day(s.initialAssessedAt) : 'Pas encore évalué' }}</dd>
          @if (s.lastResult; as r) {
            <dt>Dernier diagnostic</dt>
            <dd>{{ r.levelLabel }}, {{ r.score }}/100 · <a routerLink="/onboarding" [queryParams]="{ vue: 'resultat' }">voir</a></dd>
          }
        </dl>
        <a class="btn btn-secondary btn-sm" routerLink="/onboarding">
          {{ actionLabel(s) }}
        </a>
      } @else if (error()) {
        <p class="form-error-banner">{{ error() }}</p>
      }
    </section>
  `,
})
export class DiagnosticCardComponent extends DiagnosticController {}

/** Code de parrainage, lien à partager, filleuls (prénom et état seulement) et points. */
@Component({
  selector: 'mtr-referral-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .set-lead { color: var(--mtr-text-3); font-size: 0.88rem; margin: 0 0 12px; }
    .set-referral { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 12px; }
    .set-referral code { font-family: var(--font-mono); font-size: 1.1rem; letter-spacing: 0.12em; padding: 4px 10px;
      border-radius: 8px; background: var(--mtr-brand-soft); color: var(--mtr-brand-text); }
    .set-referees { margin: 0; padding-left: 18px; color: var(--mtr-text-2); font-size: 0.88rem; }
  `,
  template: `
    <section class="card-panel" aria-labelledby="referral-heading">
      <h2 id="referral-heading">Parrainage</h2>
      @if (data(); as d) {
        <p class="set-lead">
          {{ d.rewardPoints }} points d'apprentissage par filleul qui vérifie son adresse et termine une première mission,
          pour {{ d.maxRewarded }} filleuls au plus. Ces points ne donnent ni capital ni avantage au classement.
        </p>
        <div class="set-referral">
          <code aria-label="Votre code">{{ d.code }}</code>
          <button type="button" class="btn btn-secondary btn-sm" (click)="copy(d.code)">{{ copied() ? 'Lien copié' : 'Copier le lien' }}</button>
          <span>{{ d.points }} points</span>
        </div>
        @if (d.referrals.length) {
          <ul class="set-referees">
            @for (r of d.referrals; track $index) {
              <li>{{ r.firstName }} · inscrit le {{ day(r.joinedAt) }} ·
                {{ r.status === 'QUALIFIED' ? (r.points ? '+' + r.points + ' points' : 'qualifié, plafond atteint') : 'en attente' }}</li>
            }
          </ul>
        } @else {
          <p class="set-lead">Aucun filleul pour l'instant.</p>
        }
      } @else if (error()) {
        <p class="form-error-banner">{{ error() }}</p>
      }
    </section>
  `,
})
export class ReferralCardComponent extends ReferralController {}
