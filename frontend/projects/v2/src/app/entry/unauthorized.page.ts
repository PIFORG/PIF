import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EntryFrameComponent } from './entry-frame.component';

/** /unauthorized: signed in, but the page is not open to this account. */
@Component({
  selector: 'mtr-unauthorized-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, EntryFrameComponent],
  template: `
    <mtr-entry-frame heading="Accès refusé" lead="Cette page n'est pas ouverte à votre compte.">
      <p class="muted">Si vous pensez que c'est une erreur, contactez l'administrateur de votre salle.</p>
      <a class="k-cta" routerLink="/dashboard">Revenir à l'accueil</a>
    </mtr-entry-frame>
  `,
})
export class UnauthorizedPage {}
