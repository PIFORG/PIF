import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { InstrumentLabelPipe } from '@pif/shared/instrument-label/instrument-label';
import { MarketPulseController } from '@pif/shared/market-pulse/market-pulse.controller';
import { currencyUnit } from '@pif/trading/trading-format';
import { signedPercent } from '../lab/ai-text';

/** Prices of the replayed session, above every page; a share opens it in the trading desk. */
@Component({
  selector: 'mtr-quotes-tape',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, RouterLink],
  host: { role: 'region', 'aria-label': 'Cours de la séance rejouée' },
  styleUrl: './tape.css',
  template: `
    <a class="label" routerLink="/markets">Cours</a>
    @if (items().length) {
      <div class="window" (mouseenter)="paused.set(true)" (mouseleave)="onHoverLeave()" (focusin)="paused.set(true)" (focusout)="onFocusOut($event)">
        <div class="track" [class.still]="paused()" [class.fixed]="reduceMotion()" [style.animationDuration.s]="items().length * 4">
          @for (copy of reduceMotion() ? [0] : [0, 1]; track copy) {
            <ul [attr.aria-hidden]="copy ? true : null">
              @for (i of items(); track i.symbol) {
                <li>
                  <a routerLink="/trading" [queryParams]="{ symbol: i.symbol }" [attr.tabindex]="copy ? -1 : null">
                    <span class="name">{{ i.symbol | instrumentLabel }}</span>
                    <span class="num">{{ formatMid(i) }} {{ unit(i.currency) }}</span>
                    @if (i.changePct !== null) {
                      <span class="num" [class.up]="i.changePct > 0" [class.down]="i.changePct < 0">{{ signed(i.changePct / 100) }}</span>
                    }
                  </a>
                </li>
              }
            </ul>
          }
        </div>
      </div>
      @if (!reduceMotion()) {
        <button type="button" (click)="togglePause()" [attr.aria-label]="paused() ? 'Faire défiler les cours' : 'Arrêter le défilement des cours'">{{ paused() ? 'Reprendre' : 'Pause' }}</button>
      }
    } @else {
      <p class="faint" role="status">{{ error() ?? (loading() ? 'Lecture des cours…' : 'Aucun cours pour le moment.') }}</p>
    }
  `,
})
export class QuotesTapeComponent extends MarketPulseController {
  protected readonly unit = currencyUnit;
  protected readonly signed = signedPercent;
}
