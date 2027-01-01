import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { NewsWireController } from '@pif/shared/news-wire/news-wire.controller';

/** Real headlines above every page; one opens its summary and a link to the article. */
@Component({
  selector: 'mtr-news-tape',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  host: { role: 'region', 'aria-label': 'Actualités financières' },
  styleUrl: './tape.css',
  template: `
    <a class="label" routerLink="/markets/news">Actualités</a>
    @if (items().length) {
      <div class="window" (mouseenter)="paused.set(true)" (mouseleave)="leave()" (focusin)="paused.set(true)" (focusout)="onFocusOut($event)">
        <div class="track" [class.still]="paused() || selectedItem()" [class.fixed]="reduceMotion()" [style.animationDuration.s]="scrollSeconds()">
          @for (copy of reduceMotion() ? [0] : [0, 1]; track copy) {
            <ul [attr.aria-hidden]="copy ? true : null">
              @for (i of items(); track i.id) {
                <li>
                  <button type="button" (click)="select(i.id)" [attr.aria-expanded]="selected() === i.id" [attr.tabindex]="copy ? -1 : null">
                    <span class="faint">{{ i.sector }}</span> {{ i.title }}
                  </button>
                </li>
              }
            </ul>
          }
        </div>
      </div>
      @if (!reduceMotion()) {
        <button type="button" (click)="togglePause()" [attr.aria-label]="paused() ? 'Faire défiler les actualités' : 'Arrêter le défilement des actualités'">{{ paused() ? 'Reprendre' : 'Pause' }}</button>
      }
    } @else {
      <p class="faint" role="status">{{ error() ?? (loading() ? 'Lecture des actualités…' : stopped() ? "Fil en pause, à la demande de l'administrateur." : 'Aucune actualité récente.') }}</p>
    }
    @if (selectedItem(); as n) {
      <section class="k-card opened" role="dialog" aria-label="Détail de l'actualité">
        <p class="faint">{{ n.sector }}@if (n.pedagogical) { <span class="k-tag">Scénario pédagogique simulé</span>}</p>
        <h2>{{ n.title }}</h2>
        @if (n.summary && n.summary !== n.title) {
          <p class="muted">{{ n.summary }}</p>
        }
        <p class="actions">
          @if (n.url) {
            <a class="k-pill" [href]="n.url" target="_blank" rel="noopener noreferrer">Lire l'article</a>
          }
          <button type="button" class="k-ghost" (click)="close()">Fermer</button>
        </p>
      </section>
    }
  `,
})
export class NewsTapeComponent extends NewsWireController {
  /** An opened headline keeps the wire still while it is read. */
  protected leave(): void {
    if (!this.selectedItem()) this.onHoverLeave();
  }
}
