import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

/** An address that leads nowhere: it is named, and the way back is one click. */
@Component({
  selector: 'mtr-not-found-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <section class="k-card missing" aria-labelledby="missing-title">
      <header class="k-cardHead"><h1 id="missing-title">Page introuvable</h1></header>
      <div class="body">
        <p class="muted">Rien à l'adresse <span class="num">{{ path }}</span>. Le lien est peut-être ancien ou mal recopié.</p>
        <a class="k-pill" routerLink="/dashboard">Revenir à l'accueil</a>
      </div>
    </section>
  `,
  styles: `
    .missing { max-width: 560px; margin: 12vh auto 0; }
    h1 { margin: 0; font-size: 16px; }
    .body { display: grid; grid-template-columns: minmax(0, 1fr); gap: 16px; padding: 24px; justify-items: start; }
    p { margin: 0; overflow-wrap: anywhere; }
    .k-pill { color: var(--k-text); text-decoration: none; }
  `,
})
export class NotFoundPage {
  /** Without the query: it can carry a one-time code. */
  protected readonly path = inject(Router).url.split(/[?#]/)[0];
}
