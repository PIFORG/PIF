import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthLayoutComponent } from '../../auth/auth-layout/auth-layout.component';

/** 404 page for any unknown address. */
@Component({
  selector: 'mtr-not-found',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AuthLayoutComponent],
  host: { style: 'display: contents' },
  template: `
    <mtr-auth-layout
      title="Page introuvable"
      lead="Cette adresse ne correspond à aucun écran de Market Trading Room."
      [showFooter]="true"
    >
      <div class="notfound-actions">
        <a routerLink="/" class="btn btn-primary">Accueil</a>
        <a routerLink="/login" class="btn btn-secondary">Connexion</a>
      </div>
      <ng-container ngProjectAs="[authFooter]">
        <span>Besoin d'aide ? Retournez à l'accueil ou connectez-vous à votre espace.</span>
      </ng-container>
    </mtr-auth-layout>
  `,
  styles: `
    .notfound-actions {
      display: grid;
      gap: 0.65rem;
    }
    .notfound-actions .btn {
      justify-content: center;
    }
  `,
})
export class NotFoundPage {}
