import { ChangeDetectionStrategy, Component, ViewEncapsulation } from '@angular/core';
import { NewsWireController } from './news-wire.controller';

@Component({
  selector: 'mtr-financial-news-wire',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  styleUrl: '../market-pulse/market-pulse.component.css',
  host: { class: 'nw-root', role: 'region', 'aria-label': 'Fil d\'actualités financières' },
  template: `
    <div class="nw-bar">
      <span class="nw-label">Actualités</span>

      @if (error()) {
        <p class="nw-error" role="status">{{ error() }}</p>
      } @else if (loading() && items().length === 0) {
        <p class="nw-loading" role="status">Chargement…</p>
      } @else if (items().length === 0) {
        <p class="nw-empty" role="status">Aucun titre disponible.</p>
      } @else {
        <div
          class="nw-viewport"
          tabindex="0"
          (mouseenter)="paused.set(true)"
          (mouseleave)="onHoverLeave()"
          (focusin)="paused.set(true)"
          (focusout)="onFocusOut($event)"
        >
          <div class="nw-track" [class.nw-paused]="paused() || reduceMotion()" [style.animationDuration.s]="scrollSeconds()">
            <div class="nw-seq">
              @for (item of items(); track item.id) {
                <button type="button" class="nw-item" (click)="select(item.id)" [attr.aria-expanded]="selected() === item.id">
                  <span class="nw-sector">{{ item.sector }}</span>
                  <span class="nw-sep" aria-hidden="true"></span>
                  <span class="nw-title">{{ item.title }}</span>
                </button>
              }
            </div>
            @if (!reduceMotion()) {
              <div class="nw-seq" aria-hidden="true">
                @for (item of items(); track item.id + '-dup') {
                  <span class="nw-item">
                    <span class="nw-sector">{{ item.sector }}</span>
                    <span class="nw-sep" aria-hidden="true"></span>
                    <span class="nw-title">{{ item.title }}</span>
                  </span>
                }
              </div>
            }
          </div>
        </div>

        <ul class="sr-only">
          @for (item of items(); track 'sr-' + item.id) {
            <li>{{ item.sector }} — {{ item.title }}@if (item.pedagogical) { (scénario pédagogique)}</li>
          }
        </ul>
      }

      <button
        type="button"
        class="nw-pause"
        (click)="togglePause()"
        [attr.aria-pressed]="paused()"
        [attr.aria-label]="paused() ? 'Reprendre le défilement des actualités' : 'Mettre en pause le défilement des actualités'"
      >
        {{ paused() ? 'Reprendre' : 'Pause' }}
      </button>
    </div>

    @if (selectedItem(); as detail) {
      <div class="nw-detail" role="dialog" aria-modal="true" aria-label="Détail de l'actualité">
        <div class="nw-detailInner">
          <p class="nw-detailMeta">
            <span>{{ detail.sector }}</span>
            @if (detail.pedagogical) {
              <span class="nw-tag">Scénario pédagogique simulé</span>
            }
          </p>
          <p class="nw-detailTitle">{{ detail.title }}</p>
          <p class="nw-detailSummary">{{ detail.summary }}</p>
          <div class="nw-detailActions">
            @if (detail.url) {
              <a class="btn btn-primary btn-sm" [href]="detail.url" target="_blank" rel="noopener noreferrer">Lire l'article ↗</a>
            }
            <button type="button" class="btn btn-ghost btn-sm" (click)="close()">Fermer</button>
          </div>
        </div>
      </div>
    }
  `,
})
export class FinancialNewsWireComponent extends NewsWireController {}
