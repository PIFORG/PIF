import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { BondsController } from './bonds.controller';

/**
 * Bons du Trésor assimilables: each line at the replayed session, priced on that day's official zero-coupon curve,
 * with the accrued interest to J+2 and the dealer's bid and ask; the term sheet behind it; the rules and their status.
 * Orders go through the desk's ticket (market orders only).
 */
@Component({
  selector: 'mtr-bonds-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="page-shell tr-room">
      <header class="tr-pageTop">
        <div class="tr-pageTopText">
          <h1 class="tr-pageTitle">Bons du Trésor (BTA)</h1>
          <p class="tr-pageLede">
            Les lignes de l'État tunisien cotées à la Bourse de Tunis, évaluées sur la courbe
            zéro-coupon officielle de la séance rejouée. Le prix affiché est pied de coupon, en % du
            nominal ; on paie en plus le coupon couru jusqu'au règlement, deux séances plus tard. Le
            coupon est versé net de la retenue de 20 % et le capital est remboursé au pair à
            l'échéance.
          </p>
        </div>
        <div class="tr-pageTopActions">
          <a class="btn btn-secondary btn-sm" routerLink="/trading">Desk</a>
        </div>
      </header>

      @if (error(); as e) {
        <p class="form-error-banner" role="alert">{{ e }}</p>
      }

      @if (panel(); as p) {
        <p class="bd-session">
          @if (p.session) {
            Séance rejouée : {{ date(p.session) }} · {{ quotedCount() }} lignes cotées sur
            {{ p.lines.length }}
          } @else {
            Le rejeu de la BVMT n'a pas de séance à cet instant.
          }
        </p>
        <div class="table-wrap">
          <table class="data-table bd-table">
            <caption class="sr-only">
              Lignes de BTA à la séance rejouée
            </caption>
            <thead>
              <tr>
                <th scope="col">Ligne</th>
                <th scope="col" class="num">Coupon</th>
                <th scope="col">Échéance</th>
                <th scope="col" class="num">Prix (% pied de coupon)</th>
                <th scope="col" class="num">Couru</th>
                <th scope="col" class="num">Achat / vente (par titre)</th>
                <th scope="col" class="num">Rendement</th>
                <th scope="col" class="num">Duration</th>
                <th scope="col">Prochain coupon</th>
                <th scope="col">Fiche</th>
                <th scope="col"><span class="sr-only">Négocier</span></th>
              </tr>
            </thead>
            <tbody>
              @for (l of lines(); track l.symbol) {
                <tr [class.bd-off]="!l.quoted">
                  <th scope="row">
                    <span class="bd-name">{{ l.name }}</span>
                    <span class="bd-isin">{{ l.symbol }}</span>
                  </th>
                  <td class="num">{{ num(l.couponRatePct, 2) }} %</td>
                  <td>{{ date(l.maturity) }}</td>
                  @if (l.quoted) {
                    <td class="num">{{ num(l.cleanPct, 3) }}</td>
                    <td class="num">{{ dt3(l.accrued) }}</td>
                    <td class="num">{{ dt3(l.ask) }} / {{ dt3(l.bid) }}</td>
                    <td class="num">{{ num(l.yieldPct, 2) }} %</td>
                    <td class="num">{{ num(l.modifiedDuration, 2) }}</td>
                    <td>{{ date(l.nextCoupon) }} · {{ dt3(l.nextCouponAmount) }}</td>
                  } @else {
                    <td colspan="6" class="bd-reason">{{ l.reason }}</td>
                  }
                  <td>
                    <span
                      [class]="
                        l.terms === 'OFFICIAL' ? 'badge badge-pending' : 'badge badge-active'
                      "
                      [attr.title]="l.termsSource"
                    >
                      {{ l.terms === 'OFFICIAL' ? 'Avis officiel' : 'Coupon mesuré' }}
                    </span>
                  </td>
                  <td>
                    @if (l.quoted) {
                      <a
                        class="btn btn-secondary btn-sm"
                        routerLink="/trading"
                        [queryParams]="{ symbol: l.symbol }"
                        >Négocier</a
                      >
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="bd-note">
          Achat au cours de vente du spécialiste en valeurs du Trésor, vente à son cours d'achat ;
          ordres au marché seulement, commission de 0,05 %. Rendement actuariel et duration modifiée
          calculés au prix plein coupon.
        </p>

        <h2 class="bd-h2">Règles du modèle</h2>
        <div class="table-wrap">
          <table class="data-table">
            <caption class="sr-only">
              Règles du modèle des BTA et leur statut
            </caption>
            <thead>
              <tr>
                <th scope="col">Règle</th>
                <th scope="col">Ce que fait le simulateur</th>
                <th scope="col">Statut</th>
                <th scope="col">Source</th>
              </tr>
            </thead>
            <tbody>
              @for (r of p.rules; track r.label) {
                <tr>
                  <th scope="row">{{ r.label }}</th>
                  <td>{{ r.value }}</td>
                  <td>
                    <span [class]="status[r.status].badge">{{ status[r.status].label }}</span>
                  </td>
                  <td class="bd-source">{{ r.source }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else if (!error()) {
        <p class="tr-railEmpty">Chargement des BTA…</p>
      }
    </div>
  `,
  styles: `
    .bd-session {
      color: var(--text-muted);
      margin: 0 0 0.75rem;
    }
    .bd-table {
      min-width: 980px;
    }
    .bd-name {
      display: block;
      font-weight: 600;
      white-space: nowrap;
    }
    .bd-isin {
      display: block;
      color: var(--text-muted);
      font-size: 0.8em;
    }
    .bd-off {
      color: var(--text-muted);
    }
    .bd-reason {
      font-style: italic;
    }
    .bd-note {
      color: var(--text-muted);
      font-size: 0.9em;
      margin: 0.75rem 0 1.5rem;
    }
    .bd-h2 {
      font-size: 1.1rem;
      margin: 0 0 0.5rem;
    }
    .bd-source {
      color: var(--text-muted);
      font-size: 0.9em;
    }
  `,
})
export class BondsPage extends BondsController {}
