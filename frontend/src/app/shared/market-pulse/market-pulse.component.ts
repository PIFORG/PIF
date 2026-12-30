import { ChangeDetectionStrategy, Component, ViewEncapsulation } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SignedAmountComponent } from '../../trading/trading-parts.components';
import { InstrumentLabelPipe } from '../instrument-label/instrument-label';
import { MarketPulseController } from './market-pulse.controller';

@Component({
  selector: 'mtr-market-pulse',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  imports: [InstrumentLabelPipe, RouterLink, SignedAmountComponent],
  styleUrl: './market-pulse.component.css',
  host: { class: 'mp-root', role: 'region', 'aria-label': 'Bandeau de cotations simulées' },
  template: `
    <div class="mp-bar">
      <span class="mp-source" [title]="sourceTitle()">
        {{ sourceLabel() }}
        @if (asOf()) {
          <time class="mp-asOf" [attr.datetime]="asOf()">· {{ asOfLabel() }}</time>
        }
      </span>

      @if (error()) {
        <p class="mp-error" role="status">{{ error() }}</p>
      } @else if (loading() && items().length === 0) {
        <p class="mp-loading" role="status">Chargement des cotations…</p>
      } @else if (items().length === 0) {
        <p class="mp-empty" role="status">Aucune cotation disponible.</p>
      } @else {
        <div
          class="mp-viewport"
          tabindex="0"
          (mouseenter)="paused.set(true)"
          (mouseleave)="onHoverLeave()"
          (focusin)="paused.set(true)"
          (focusout)="onFocusOut($event)"
        >
          <div class="mp-track" [class.mp-paused]="paused() || reduceMotion()">
            <div class="mp-seq">
              @for (item of items(); track item.symbol) {
                <a class="mp-item" [routerLink]="['/trading']" [queryParams]="{ symbol: item.symbol }">
                  <span class="mp-sym">{{ item.symbol | instrumentLabel }}</span>
                  <span class="mp-sep" aria-hidden="true"></span>
                  <span class="mp-px num">{{ formatMid(item) }}</span>
                  <span class="mp-sep" aria-hidden="true"></span>
                  @if (item.changePct !== null) {
                    <span mtr-signed-amount [value]="item.changePct / 100" kind="pct"></span>
                  } @else {
                    <span class="mp-na">—</span>
                  }
                </a>
              }
            </div>
            @if (!reduceMotion()) {
              <div class="mp-seq" aria-hidden="true">
                @for (item of items(); track item.symbol + '-dup') {
                  <span class="mp-item">
                    <span class="mp-sym">{{ item.symbol | instrumentLabel }}</span>
                    <span class="mp-sep" aria-hidden="true"></span>
                    <span class="mp-px num">{{ formatMid(item) }}</span>
                    <span class="mp-sep" aria-hidden="true"></span>
                    @if (item.changePct !== null) {
                      <span mtr-signed-amount [value]="item.changePct / 100" kind="pct"></span>
                    } @else {
                      <span class="mp-na">—</span>
                    }
                  </span>
                }
              </div>
            }
          </div>
        </div>

        <ul class="sr-only" aria-live="polite">
          @for (item of items(); track 'sr-' + item.symbol) {
            <li>
              {{ item.symbol | instrumentLabel }} {{ item.label }}
              {{ formatMid(item) }}
              @if (item.changePct !== null) {
                , variation {{ item.changePct > 0 ? '+' : '' }}{{ item.changePct.toFixed(2) }} %
              }
            </li>
          }
        </ul>
      }

      <button
        type="button"
        class="mp-pause"
        (click)="togglePause()"
        [attr.aria-pressed]="paused()"
        [attr.aria-label]="paused() ? 'Reprendre le défilement des cotations' : 'Mettre en pause le défilement des cotations'"
      >
        {{ paused() ? 'Reprendre' : 'Pause' }}
      </button>
      <a class="mp-link" routerLink="/markets">Marchés</a>
    </div>
  `,
})
export class MarketPulseComponent extends MarketPulseController {}
