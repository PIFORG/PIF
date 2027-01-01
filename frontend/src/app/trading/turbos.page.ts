import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { TurbosController } from './turbos.controller';

/**
 * Turbos infinis BEST on the CAC 40: the simulated issuer's issue of the replayed session, its quotes, the ticket, why
 * each price is what it is, the positions with their knock-outs and the 10 % loss notices of article 62 § 2.
 */
@Component({
  selector: 'mtr-turbos-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="page-shell tr-room tb-page">
      <header class="tr-pageTop">
        <div class="tr-pageTopText">
          <h1 class="tr-pageTitle">Turbos sur le CAC 40</h1>
          <p class="tr-pageLede">
            Turbos infinis BEST call et put émis chaque séance parisienne rejouée par un émetteur simulé. Le prix suit
            le CAC 40 à 1 € par 100 points ; si l'indice touche la barrière, le turbo est désactivé et ne vaut plus rien.
          </p>
        </div>
        <div class="tr-pageTopActions">
          <a class="btn btn-secondary btn-sm" routerLink="/trading">Retour au desk</a>
        </div>
      </header>

      @if (error(); as e) {
        <p class="form-error-banner" role="alert">{{ e }}</p>
      }

      @if (loaded() && accounts().length === 0) {
        <div class="tb-empty">
          <p>
            Les turbos se traitent depuis un compte-titres ordinaire en euros (ils ne sont pas éligibles au PEA).
          </p>
          <a class="btn btn-primary btn-sm" routerLink="/portfolios">Ouvrir un compte-titres en euros</a>
        </div>
      }

      @if (accounts().length > 0) {
        <div class="tb-bar">
          <label class="tb-field">
            <span>Compte</span>
            <select class="form-input" [value]="portfolioId()" (change)="selectPortfolio($any($event.target).value)">
              @for (p of accounts(); track p.id) {
                <option [value]="p.id">{{ p.name }}</option>
              }
            </select>
          </label>
          @if (range(); as r) {
            <div class="tb-spot" aria-live="polite">
              <span class="tb-spotLabel">CAC 40 · séance du {{ frDate(r.session) }}</span>
              <strong class="tb-spotPrice">{{ formatNumber(r.index, 2) }}</strong>
              <span class="tb-spotLabel">ouverture {{ formatNumber(r.open, 2) }}</span>
            </div>
            <dl class="tb-kpis">
              <div><dt>Cash disponible</dt><dd>{{ eur(r.portfolio.availableCash) }}</dd></div>
              <div><dt>Valeur des turbos (au prix acheteur)</dt><dd>{{ eur(r.portfolio.turbosValue ?? 0) }}</dd></div>
              <div><dt>Fonds propres</dt><dd>{{ eur(r.portfolio.equity) }}</dd></div>
            </dl>
          }
        </div>
      }

      @if (alerts().length > 0) {
        <section class="tb-alerts" aria-labelledby="tb-alerts-title">
          <h2 id="tb-alerts-title" class="tb-h2">Avis de baisse de 10 %</h2>
          <ul>
            @for (a of alerts().slice(0, 5); track a.id) {
              <li>
                {{ shortDateTime(a.crossedAt) }} · {{ turboName(sideOf(a.product), initialStrikeOf(a.product)) }} :
                la valeur a baissé de {{ a.lossPct }} % par rapport à sa valeur initiale ({{ eur(a.initial) }} →
                {{ eur(a.value) }}, CAC 40 à {{ formatNumber(a.index, 2) }}).
              </li>
            }
          </ul>
          <p class="tb-muted">
            Votre prestataire vous informe quand un instrument à effet de levier perd 10 % de sa valeur initiale, puis
            à chaque multiple de 10 % (règlement délégué (UE) 2017/565, article 62 § 2).
          </p>
        </section>
      }

      @if (range(); as r) {
        <div class="tb-grid">
          <section class="tb-range" aria-labelledby="tb-range-title">
            <div class="tb-rangeHead">
              <h2 id="tb-range-title" class="tb-h2">Émission du jour</h2>
              <div class="tb-tabs" role="tablist" aria-label="Sens">
                <button type="button" role="tab" class="tb-tab" [attr.aria-selected]="side() === 'CALL'"
                  (click)="selectSide('CALL')">Call (hausse)</button>
                <button type="button" role="tab" class="tb-tab" [attr.aria-selected]="side() === 'PUT'"
                  (click)="selectSide('PUT')">Put (baisse)</button>
              </div>
            </div>
            <div class="tb-tabs" role="group" aria-label="Distance à la barrière">
              @for (b of bands; track b.label; let i = $index) {
                <button type="button" class="tb-tab" [attr.aria-pressed]="band() === i" (click)="band.set(i)">
                  {{ b.label }}
                </button>
              }
            </div>
            <p class="tb-note">
              Prix d'exercice tous les {{ formatNumber(r.rules.grid, 0) }} points, de
              {{ pct(r.rules.minDistance, 0) }} à {{ pct(r.rules.maxDistance, 0) }} du CAC 40 à l'ouverture ; la
              barrière est le prix d'exercice. Cliquez l'offre (ask) pour acheter. Seule l'émission du jour est en vente ;
              les turbos détenus restent cotés jusqu'à leur revente ou leur désactivation.
            </p>
            @if (closedReason(); as why) {
              <p class="tb-closed" role="status">{{ why }}</p>
            }
            <div class="table-wrap">
              <table class="data-table tb-table">
                <caption class="sr-only">Turbos {{ side() === 'CALL' ? 'call' : 'put' }} émis le {{ frDate(r.session) }}</caption>
                <thead>
                  <tr>
                    <th scope="col">Prix d'exercice = barrière</th>
                    <th scope="col">Distance</th>
                    <th scope="col">Levier</th>
                    <th scope="col">Bid</th>
                    <th scope="col">Ask</th>
                  </tr>
                </thead>
                <tbody>
                  @for (q of visible(); track q.product) {
                    <tr [class.tb-ko]="q.knockedOutAt">
                      <th scope="row" class="tb-num">{{ formatNumber(q.strike, 0) }}</th>
                      <td class="tb-num">{{ q.knockedOutAt ? 'désactivé' : pct(q.distance) }}</td>
                      <td class="tb-num">{{ q.knockedOutAt ? '\u2014' : formatNumber(q.leverage, 1) }}</td>
                      <td class="tb-num">{{ formatNumber(q.bid, 2) }}</td>
                      <td class="tb-num">
                        <button type="button" class="tb-px" [class.tb-sel]="isSelected(q, 'BUY')"
                          [disabled]="!!q.knockedOutAt" (click)="pick(q, 'BUY')"
                          [attr.aria-label]="'Acheter ' + turboName(q.side, q.initialStrike) + ' à ' + eur(q.ask)">
                          {{ formatNumber(q.ask, 2) }}
                        </button>
                      </td>
                    </tr>
                  } @empty {
                    <tr><td colspan="5" class="tb-muted">Aucun turbo dans cette tranche de distance.</td></tr>
                  }
                </tbody>
              </table>
            </div>
          </section>

          <aside class="tb-sidePanel">
            <section class="tb-card" aria-labelledby="tb-ticket-title">
              <h2 id="tb-ticket-title" class="tb-h2">Ticket</h2>
              @if (ticket(); as t) {
                <p class="tb-contract">
                  {{ t.side === 'BUY' ? 'Achat' : 'Vente' }} · {{ turboName(t.quote.side, t.quote.initialStrike) }}
                  <span class="tb-code">{{ t.quote.product }} · émis le {{ frDate(t.quote.issueDate) }}</span>
                </p>
                <label class="tb-field">
                  <span>Turbos</span>
                  <input class="form-input" type="number" min="1" max="1000000" step="1" [value]="quantity()"
                    (input)="setQuantity($any($event.target).value)" />
                </label>
                <dl class="tb-lines">
                  <div><dt>Prix</dt><dd>{{ eur(tradePrice()) }}</dd></div>
                  <div><dt>Montant</dt><dd>{{ eur(amount()) }}</dd></div>
                  <div>
                    <dt>Courtage ({{ formatNumber(r.rules.feeBps / 100, 2) }} %, min. {{ eur(r.rules.minFee) }})</dt>
                    <dd>{{ eur(fee()) }}</dd>
                  </div>
                  <div class="tb-strong">
                    <dt>{{ t.side === 'BUY' ? 'Total débité' : 'Net crédité' }}</dt>
                    <dd>{{ eur(t.side === 'BUY' ? amount() + fee() : amount() - fee()) }}</dd>
                  </div>
                </dl>
                @if (t.side === 'BUY') {
                  <p class="tb-warn">
                    Si le CAC 40 {{ t.quote.side === 'CALL' ? 'descend à' : 'monte à' }}
                    {{ formatNumber(t.quote.strike, 2) }} points, même un instant, le turbo est désactivé : vous perdez
                    toute la mise. Pas de taxe sur les transactions financières (un turbo n'est pas une action).
                  </p>
                }
                <button type="button" class="btn btn-primary tb-submit" [disabled]="busy() || !t.quote.tradable"
                  (click)="submit()">
                  {{ t.side === 'BUY' ? 'Acheter' : 'Vendre' }} {{ formatNumber(quantity(), 0) }} turbo{{ quantity() > 1 ? 's' : '' }}
                </button>
                @if (result(); as res) {
                  <p class="tb-ok" role="status">{{ res }}</p>
                }
                @if (tradeError(); as e) {
                  <p class="tb-err" role="alert">{{ e }}</p>
                }
              } @else {
                <p class="tb-muted">Choisissez une offre dans l'émission du jour, ou « Vendre » une position.</p>
              }
            </section>

            @if (ticket(); as t) {
              <section class="tb-card" aria-labelledby="tb-why-title">
                <h2 id="tb-why-title" class="tb-h2">Pourquoi ce prix ?</h2>
                <dl class="tb-lines">
                  <div><dt>S, CAC 40</dt><dd>{{ formatNumber(t.quote.index, 2) }}</dd></div>
                  <div><dt>K, prix d'exercice du jour</dt><dd>{{ formatNumber(t.quote.strike, 2) }}</dd></div>
                  <div><dt>K à l'émission ({{ frDate(t.quote.issueDate) }})</dt><dd>{{ formatNumber(t.quote.initialStrike, 0) }}</dd></div>
                  <div>
                    <dt>Valeur intrinsèque {{ t.quote.side === 'CALL' ? '(S − K)' : '(K − S)' }} / {{ r.rules.parity }}</dt>
                    <dd>{{ eur3(t.quote.intrinsic) }}</dd>
                  </div>
                  <div>
                    <dt>Prime de gap ({{ pct(t.quote.index > 0 ? (t.quote.gap * r.rules.parity) / t.quote.index : null, 3) }} du CAC à {{ pct(t.quote.distance) }} de la barrière)</dt>
                    <dd>{{ eur3(t.quote.gap) }}</dd>
                  </div>
                  <div class="tb-strong"><dt>Prix de l'émetteur</dt><dd>{{ eur3(t.quote.mid) }}</dd></div>
                  <div><dt>Bid / Ask (fourchette {{ eur(r.rules.spread) }})</dt><dd>{{ eur(t.quote.bid) }} / {{ eur(t.quote.ask) }}</dd></div>
                  <div><dt>Levier S / (100 × ask)</dt><dd>{{ formatNumber(t.quote.leverage, 1) }}</dd></div>
                </dl>
                <h3 class="tb-h3">Chaque nuit</h3>
                <p class="tb-muted">
                  Le prix d'exercice augmente du coût de financement : €STR ({{ pct(r.rules.estr, 3) }})
                  {{ t.quote.side === 'CALL' ? '+' : '−' }} marge {{ pct(r.rules.margin) }} =
                  {{ pct(t.quote.financingRate) }} par an, sur les jours calendaires / 360. Un jour de détachement, il
                  baisse des dividendes de l'indice (lus dans le CAC 40 dividendes réinvestis) : le détachement ne change
                  pas le prix du turbo.
                </p>
              </section>
            }
          </aside>
        </div>

        <section class="tb-card tb-wide" aria-labelledby="tb-pos-title">
          <h2 id="tb-pos-title" class="tb-h2">Positions de turbos</h2>
          @if (r.positions.length === 0) {
            <p class="tb-muted">Aucun turbo détenu.</p>
          } @else {
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th scope="col">Turbo</th>
                    <th scope="col">Quantité</th>
                    <th scope="col">Prix moyen</th>
                    <th scope="col">Barrière</th>
                    <th scope="col">Distance</th>
                    <th scope="col">Valeur (bid)</th>
                    <th scope="col">Variation</th>
                    <th scope="col"><span class="sr-only">Action</span></th>
                  </tr>
                </thead>
                <tbody>
                  @for (p of r.positions; track p.product) {
                    <tr>
                      <th scope="row">
                        {{ turboName(p.side, initialStrikeOf(p.product)) }}
                        <span class="tb-code">{{ p.product }}</span>
                      </th>
                      <td class="tb-num">{{ formatNumber(p.quantity, 0) }}</td>
                      <td class="tb-num">{{ eur(p.averagePrice) }}</td>
                      <td class="tb-num">{{ p.quote ? formatNumber(p.quote.strike, 2) : '\u2014' }}</td>
                      <td class="tb-num">{{ p.quote ? pct(p.quote.distance) : '\u2014' }}</td>
                      <td class="tb-num">{{ eur(p.marketValue) }}</td>
                      <td class="tb-num" [class.tb-pos]="(p.change ?? 0) > 0" [class.tb-neg]="(p.change ?? 0) < 0">
                        {{ pct(p.change) }}
                      </td>
                      <td>
                        @if (p.quote && !p.quote.knockedOutAt) {
                          <button type="button" class="btn btn-secondary btn-sm" (click)="sell(p)">Vendre</button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </section>

        @if (trades().length > 0) {
          <section class="tb-card tb-wide" aria-labelledby="tb-trades-title">
            <h2 id="tb-trades-title" class="tb-h2">Opérations</h2>
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th scope="col">Date (jeu)</th>
                    <th scope="col">Opération</th>
                    <th scope="col">Turbo</th>
                    <th scope="col">Quantité</th>
                    <th scope="col">Prix</th>
                    <th scope="col">CAC 40</th>
                    <th scope="col">Frais</th>
                    <th scope="col">Réalisé</th>
                  </tr>
                </thead>
                <tbody>
                  @for (t of trades(); track t.id) {
                    <tr [class.tb-ko]="t.kind === 'KNOCK_OUT'">
                      <td>{{ shortDateTime(t.executedAt) }}</td>
                      <td>{{ kindLabel(t) }}</td>
                      <td>{{ turboName(t.side, initialStrikeOf(t.product)) }}</td>
                      <td class="tb-num">{{ t.quantity > 0 ? '+' : '' }}{{ formatNumber(t.quantity, 0) }}</td>
                      <td class="tb-num">{{ eur(t.price) }}</td>
                      <td class="tb-num">{{ formatNumber(t.index, 2) }}</td>
                      <td class="tb-num">{{ eur(t.fee) }}</td>
                      <td class="tb-num">{{ t.kind === 'BUY' ? '\u2014' : eur(t.realizedPnl) }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        }
      } @else if (portfolioId() && !error()) {
        <p class="tr-railEmpty">Chargement de l'émission…</p>
      }
    </div>
  `,
  styles: `
    .tb-page { display: grid; gap: 1rem; }
    .tb-empty { display: flex; gap: 1rem; align-items: center; }
    .tb-bar { display: flex; flex-wrap: wrap; gap: 1rem 1.5rem; align-items: end; }
    .tb-field { display: grid; gap: 0.25rem; font-size: 0.8125rem; color: var(--text-muted); }
    .tb-spot { display: grid; }
    .tb-spotLabel { font-size: 0.8125rem; color: var(--text-muted); }
    .tb-spotPrice { font-size: 1.5rem; font-variant-numeric: tabular-nums; }
    .tb-kpis { display: flex; flex-wrap: wrap; gap: 0.5rem 1.25rem; margin: 0; }
    .tb-kpis div { display: grid; }
    .tb-kpis dt { font-size: 0.75rem; color: var(--text-muted); }
    .tb-kpis dd { margin: 0; font-variant-numeric: tabular-nums; font-weight: 600; }
    .tb-alerts { border: 1px solid var(--warning, #c58a00); border-radius: 10px; padding: 0.75rem 1rem; display: grid;
      gap: 0.25rem; }
    .tb-alerts ul { margin: 0; padding-left: 1.1rem; font-size: 0.8125rem; display: grid; gap: 0.2rem; }
    .tb-grid { display: grid; grid-template-columns: minmax(0, 1fr) 21rem; gap: 1rem; align-items: start; }
    @media (max-width: 900px) { .tb-grid { grid-template-columns: 1fr; } }
    .tb-rangeHead { display: flex; flex-wrap: wrap; gap: 0.75rem; align-items: center; justify-content: space-between; }
    .tb-h2 { font-size: 1rem; margin: 0; }
    .tb-h3 { font-size: 0.875rem; margin: 0.75rem 0 0.25rem; }
    .tb-tabs { display: flex; flex-wrap: wrap; gap: 0.25rem; margin-top: 0.5rem; }
    .tb-tab { border: 1px solid var(--border); background: transparent; border-radius: 6px; padding: 0.3rem 0.6rem;
      cursor: pointer; color: inherit; font: inherit; font-size: 0.8125rem; }
    .tb-tab[aria-selected='true'], .tb-tab[aria-pressed='true'] {
      background: var(--accent-soft, rgba(80, 120, 255, 0.15)); border-color: var(--accent, #5078ff); }
    .tb-note { font-size: 0.8125rem; color: var(--text-muted); margin: 0.5rem 0; }
    .tb-closed { font-size: 0.8125rem; color: var(--warning, #c58a00); margin: 0.25rem 0; }
    .tb-warn { font-size: 0.8125rem; color: var(--warning, #c58a00); margin: 0; }
    .tb-table { width: 100%; font-variant-numeric: tabular-nums; }
    .tb-range { border: 1px solid var(--border); border-radius: 10px; padding: 1rem; min-width: 0; }
    .tb-range .table-wrap { max-height: 32rem; overflow-y: auto; }
    .tb-table tbody th { font-weight: 700; color: inherit; opacity: 1; }
    .tb-num { text-align: right; font-variant-numeric: tabular-nums; }
    .tb-ko { opacity: 0.55; }
    .tb-px { border: 1px solid transparent; background: transparent; color: inherit; font: inherit; cursor: pointer;
      padding: 0.15rem 0.4rem; border-radius: 4px; font-variant-numeric: tabular-nums; }
    .tb-px:hover:not(:disabled), .tb-px:focus-visible { border-color: var(--accent, #5078ff); }
    .tb-px:disabled { cursor: default; }
    .tb-sel { background: var(--accent, #5078ff); color: #fff; }
    .tb-sidePanel { display: grid; gap: 1rem; position: sticky; top: 1rem; }
    .tb-card { border: 1px solid var(--border); border-radius: 10px; padding: 1rem; display: grid; gap: 0.5rem; }
    .tb-contract { margin: 0; font-weight: 600; }
    .tb-code { display: block; font-family: var(--font-mono, monospace); font-size: 0.75rem; color: var(--text-muted);
      font-weight: 400; }
    .tb-lines { margin: 0; display: grid; gap: 0.25rem; }
    .tb-lines div { display: flex; justify-content: space-between; gap: 1rem; font-size: 0.8125rem; }
    .tb-lines dt { color: var(--text-muted); }
    .tb-lines dd { margin: 0; font-variant-numeric: tabular-nums; text-align: right; }
    .tb-strong dt, .tb-strong dd { font-weight: 700; color: inherit; }
    .tb-submit { width: 100%; }
    .tb-ok { font-size: 0.8125rem; color: var(--positive, #1f9d55); margin: 0; }
    .tb-err { font-size: 0.8125rem; color: var(--negative, #d64545); margin: 0; }
    .tb-muted { font-size: 0.8125rem; color: var(--text-muted); margin: 0; }
    .tb-pos { color: var(--positive, #1f9d55); }
    .tb-neg { color: var(--negative, #d64545); }
  `,
})
export class TurbosPage extends TurbosController {}
