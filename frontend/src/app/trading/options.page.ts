import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { OptionsController } from './options.controller';

/**
 * European, cash-settled SPY options on the American replay: the chain of the replayed session, the market maker's
 * quotes, the ticket, the positions and why each price is what it is.
 */
@Component({
  selector: 'mtr-options-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="page-shell tr-room op-page">
      <header class="tr-pageTop">
        <div class="tr-pageTopText">
          <h1 class="tr-pageTitle">Options sur SPY</h1>
          <p class="tr-pageLede">
            Options européennes réglées en espèces sur l'ETF SPY, cotées pendant la séance américaine rejouée. Le
            teneur de marché affiche le prix de Black-Scholes ± la demi-fourchette mesurée ; chaque contrat porte sur
            100 parts.
          </p>
        </div>
        <div class="tr-pageTopActions">
          <a class="btn btn-secondary btn-sm" routerLink="/trading">Retour au desk</a>
        </div>
      </header>

      @if (error(); as e) {
        <p class="form-error-banner" role="alert">{{ e }}</p>
      }

      @if (loaded() && dollarPortfolios().length === 0) {
        <div class="op-empty">
          <p>Les options se traitent depuis un compte en dollars.</p>
          <a class="btn btn-primary btn-sm" routerLink="/portfolios">Ouvrir un compte en dollars</a>
        </div>
      }

      @if (dollarPortfolios().length > 0) {
        <div class="op-bar">
          <label class="op-field">
            <span>Compte</span>
            <select class="form-input" [value]="portfolioId()" (change)="selectPortfolio($any($event.target).value)">
              @for (p of dollarPortfolios(); track p.id) {
                <option [value]="p.id">{{ p.name }}</option>
              }
            </select>
          </label>
          @if (chain(); as c) {
            <div class="op-spot" aria-live="polite">
              <span class="op-spotLabel">SPY · séance du {{ frDate(c.session) }}</span>
              <strong class="op-spotPrice">{{ usd(c.spot.price) }}</strong>
            </div>
            <dl class="op-kpis">
              <div><dt>Cash disponible</dt><dd>{{ usd(c.portfolio.availableCash) }}</dd></div>
              <div><dt>Cash réservé (puts vendus)</dt><dd>{{ usd(c.portfolio.optionCollateral ?? 0) }}</dd></div>
              <div><dt>Actions bloquées (calls vendus)</dt><dd>{{ c.portfolio.lockedShares ?? 0 }}</dd></div>
              <div><dt>Valeur des options</dt><dd>{{ usd(c.portfolio.optionsValue ?? 0) }}</dd></div>
              <div><dt>Fonds propres</dt><dd>{{ usd(c.portfolio.equity) }}</dd></div>
            </dl>
          }
        </div>
      }

      @if (chain(); as c) {
        <div class="op-grid">
          <section class="op-chain" aria-labelledby="op-chain-title">
            <div class="op-chainHead">
              <h2 id="op-chain-title" class="op-h2">Chaîne d'options</h2>
              <div class="op-tabs" role="tablist" aria-label="Échéance">
                @for (e of c.expiries; track e.expiry; let i = $index) {
                  <button
                    type="button"
                    role="tab"
                    class="op-tab"
                    [attr.aria-selected]="expiryIndex() === i"
                    (click)="expiryIndex.set(i)"
                  >
                    {{ frDate(e.expiry) }} <span class="op-tabDays">{{ formatNumber(e.days, 1) }} j</span>
                  </button>
                }
              </div>
            </div>
            @if (expiry(); as e) {
              <p class="op-note">
                σ de l'échéance : {{ pctOf(e.sigma) }} = {{ formatNumber(c.inputs.ivToVix, 3) }} × la courbe Cboe
                (VIX9D {{ formatNumber(c.inputs.vix9d, 2) }}, VIX {{ formatNumber(c.inputs.vix, 2) }}, VIX3M
                {{ formatNumber(c.inputs.vix3m, 2) }} à la clôture du {{ frDate(c.inputs.eve) }}). Cliquez un prix pour
                le ticket : acheter à l'offre (ask), vendre à la demande (bid).
              </p>
              @if (closedReason(); as why) {
                <p class="op-closed" role="status">{{ why }}</p>
              }
              <div class="table-wrap">
                <table class="data-table op-table">
                  <caption class="sr-only">Calls et puts de l'échéance du {{ frDate(e.expiry) }}</caption>
                  <thead>
                    <tr>
                      <th scope="colgroup" colspan="3" class="op-side">Calls</th>
                      <th scope="col" rowspan="2" class="op-strike">Prix d'exercice</th>
                      <th scope="colgroup" colspan="3" class="op-side">Puts</th>
                    </tr>
                    <tr>
                      <th scope="col">Delta</th>
                      <th scope="col">Bid</th>
                      <th scope="col">Ask</th>
                      <th scope="col">Bid</th>
                      <th scope="col">Ask</th>
                      <th scope="col">Delta</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (r of e.rows; track r.strike) {
                      <tr [class.op-atm]="r.strike === atmStrike()">
                        <td class="op-num" [class.op-itm]="r.strike < c.spot.price">{{ formatNumber(r.call.delta, 3) }}</td>
                        <td class="op-num">
                          <button type="button" class="op-px" [class.op-sel]="isSelected(r.call, 'SELL')"
                            (click)="pick(r.call, 'SELL')" [attr.aria-label]="'Vendre ' + r.call.contract + ' à ' + usd(r.call.bid)">
                            {{ formatNumber(r.call.bid, 2) }}
                          </button>
                        </td>
                        <td class="op-num">
                          <button type="button" class="op-px" [class.op-sel]="isSelected(r.call, 'BUY')"
                            (click)="pick(r.call, 'BUY')" [attr.aria-label]="'Acheter ' + r.call.contract + ' à ' + usd(r.call.ask)">
                            {{ formatNumber(r.call.ask, 2) }}
                          </button>
                        </td>
                        <th scope="row" class="op-strike">{{ formatNumber(r.strike, 0) }}</th>
                        <td class="op-num">
                          <button type="button" class="op-px" [class.op-sel]="isSelected(r.put, 'SELL')"
                            (click)="pick(r.put, 'SELL')" [attr.aria-label]="'Vendre ' + r.put.contract + ' à ' + usd(r.put.bid)">
                            {{ formatNumber(r.put.bid, 2) }}
                          </button>
                        </td>
                        <td class="op-num">
                          <button type="button" class="op-px" [class.op-sel]="isSelected(r.put, 'BUY')"
                            (click)="pick(r.put, 'BUY')" [attr.aria-label]="'Acheter ' + r.put.contract + ' à ' + usd(r.put.ask)">
                            {{ formatNumber(r.put.ask, 2) }}
                          </button>
                        </td>
                        <td class="op-num" [class.op-itm]="r.strike > c.spot.price">{{ formatNumber(r.put.delta, 3) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </section>

          <aside class="op-side-panel">
            <section class="op-card" aria-labelledby="op-ticket-title">
              <h2 id="op-ticket-title" class="op-h2">Ticket</h2>
              @if (ticket(); as t) {
                <p class="op-contract">
                  {{ t.side === 'BUY' ? 'Achat' : 'Vente' }} · {{ t.quote.right === 'CALL' ? 'Call' : 'Put' }}
                  {{ formatNumber(t.quote.strike, 0) }} · échéance {{ frDate(t.quote.expiry) }}
                  <span class="op-code">{{ t.quote.contract }}</span>
                </p>
                <label class="op-field">
                  <span>Contrats (100 parts chacun)</span>
                  <input class="form-input" type="number" min="1" max="100" step="1" [value]="quantity()"
                    (input)="setQuantity($any($event.target).value)" />
                </label>
                <dl class="op-lines">
                  <div><dt>Prix</dt><dd>{{ usd(tradePrice()) }}</dd></div>
                  <div><dt>Prime ({{ quantity() }} × 100 × prix)</dt><dd>{{ usd(premium()) }}</dd></div>
                  <div><dt>Commission ({{ usd(chain()?.inputs?.commissionPerContract) }} par contrat)</dt><dd>{{ usd(commission()) }}</dd></div>
                  @if (t.side === 'SELL') {
                    <div><dt>Taxe SEC</dt><dd>sur la prime, au taux de la séance</dd></div>
                  }
                </dl>
                @if (coverNote(); as note) {
                  <p class="op-note">{{ note }}</p>
                }
                <button type="button" class="btn btn-primary op-submit" [disabled]="busy() || !t.quote.tradable"
                  (click)="submit()">
                  {{ t.side === 'BUY' ? 'Acheter' : 'Vendre' }} {{ quantity() }} contrat{{ quantity() > 1 ? 's' : '' }}
                </button>
                @if (result(); as r) {
                  <p class="op-ok" role="status">{{ r }}</p>
                }
                @if (tradeError(); as e) {
                  <p class="op-err" role="alert">{{ e }}</p>
                }
              } @else {
                <p class="op-muted">Choisissez un prix dans la chaîne.</p>
              }
            </section>

            @if (ticket(); as t) {
              <section class="op-card" aria-labelledby="op-why-title">
                <h2 id="op-why-title" class="op-h2">Pourquoi ce prix ?</h2>
                @if (chain(); as c) {
                  <dl class="op-lines">
                    <div><dt>S, cours de SPY</dt><dd>{{ usd(c.spot.price) }}</dd></div>
                    <div><dt>K, prix d'exercice</dt><dd>{{ usd(t.quote.strike) }}</dd></div>
                    <div><dt>T, jours restants</dt><dd>{{ formatNumber(t.quote.days, 2) }} j / 365</dd></div>
                    <div>
                      <dt>σ = {{ formatNumber(c.inputs.ivToVix, 3) }} × VIX interpolé</dt>
                      <dd>{{ pctOf(t.quote.sigma) }}</dd>
                    </div>
                    <div>
                      <dt>r, bon du Trésor 3 mois ({{ formatNumber(c.inputs.dtb3, 2) }} % escompte)</dt>
                      <dd>{{ pctOf(c.inputs.rate, 3) }}</dd>
                    </div>
                    <div>
                      <dt>q, dividendes 12 mois ({{ usd(c.inputs.dividends12m) }} / {{ usd(c.inputs.eveClose) }})</dt>
                      <dd>{{ pctOf(c.inputs.dividendYield, 3) }}</dd>
                    </div>
                    <div class="op-strong"><dt>Prix de Black-Scholes</dt><dd>{{ usd(t.quote.mid) }}</dd></div>
                    <div><dt>Demi-fourchette mesurée</dt><dd>± {{ usd(t.quote.halfSpread) }}</dd></div>
                    <div><dt>Bid / Ask (arrondis au cent)</dt><dd>{{ usd(t.quote.bid) }} / {{ usd(t.quote.ask) }}</dd></div>
                  </dl>
                  <h3 class="op-h3">Grecques (par part)</h3>
                  <dl class="op-lines">
                    <div><dt>Delta</dt><dd>{{ formatNumber(t.quote.delta, 3) }}</dd></div>
                    <div><dt>Gamma (par $ de SPY)</dt><dd>{{ formatNumber(t.quote.gamma, 4) }}</dd></div>
                    <div><dt>Vega (par point de volatilité)</dt><dd>{{ usd(t.quote.vega) }}</dd></div>
                    <div><dt>Theta (par jour)</dt><dd>{{ usd(t.quote.theta) }}</dd></div>
                    <div><dt>Rho (par point de taux)</dt><dd>{{ usd(t.quote.rho) }}</dd></div>
                  </dl>
                }
              </section>
            }
          </aside>
        </div>

        <section class="op-card op-wide" aria-labelledby="op-pos-title">
          <h2 id="op-pos-title" class="op-h2">Positions d'options</h2>
          @if (c.positions.length === 0) {
            <p class="op-muted">Aucune position ouverte.</p>
          } @else {
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th scope="col">Contrat</th>
                    <th scope="col">Contrats</th>
                    <th scope="col">Prix moyen</th>
                    <th scope="col">Valeur</th>
                    <th scope="col">Latent</th>
                    <th scope="col">Couverture</th>
                    <th scope="col"><span class="sr-only">Action</span></th>
                  </tr>
                </thead>
                <tbody>
                  @for (p of c.positions; track p.contract) {
                    <tr>
                      <th scope="row">
                        {{ p.right === 'CALL' ? 'Call' : 'Put' }} {{ formatNumber(p.strike, 0) }} · {{ frDate(p.expiry) }}
                        <span class="op-code">{{ p.contract }}</span>
                      </th>
                      <td class="op-num">{{ p.quantity > 0 ? '+' : '' }}{{ p.quantity }}</td>
                      <td class="op-num">{{ usd(p.averagePrice) }}</td>
                      <td class="op-num">{{ usd(p.marketValue) }}</td>
                      <td class="op-num" [class.op-pos]="p.unrealizedPnl > 0" [class.op-neg]="p.unrealizedPnl < 0">
                        {{ usd(p.unrealizedPnl) }}
                      </td>
                      <td>{{ coverText(p) }}</td>
                      <td>
                        @if (p.quote) {
                          <button type="button" class="btn btn-secondary btn-sm" (click)="close(p.quote, p.quantity)">
                            Fermer
                          </button>
                        }
                      </td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
          <p class="op-muted">
            À l'échéance, chaque contrat est réglé en espèces au cours de clôture de référence de SPY : un call vaut
            max(S − K, 0) × 100, un put max(K − S, 0) × 100. Un put vendu garde K × 100 en cash ; un call vendu bloque 100
            actions SPY, vendues au cours de clôture si le cash manque pour payer le règlement.
          </p>
        </section>

        @if (trades().length > 0) {
          <section class="op-card op-wide" aria-labelledby="op-trades-title">
            <h2 id="op-trades-title" class="op-h2">Opérations</h2>
            <div class="table-wrap">
              <table class="data-table">
                <thead>
                  <tr>
                    <th scope="col">Date (jeu)</th>
                    <th scope="col">Opération</th>
                    <th scope="col">Contrat</th>
                    <th scope="col">Contrats</th>
                    <th scope="col">Prix</th>
                    <th scope="col">Frais</th>
                    <th scope="col">Réalisé</th>
                  </tr>
                </thead>
                <tbody>
                  @for (t of trades(); track t.id) {
                    <tr>
                      <td>{{ shortDateTime(t.executedAt) }}</td>
                      <td>{{ kindLabel(t) }}</td>
                      <td class="op-code">{{ t.contract }}</td>
                      <td class="op-num">{{ t.quantity > 0 ? '+' : '' }}{{ t.quantity }}</td>
                      <td class="op-num">{{ usd(t.price) }}</td>
                      <td class="op-num">{{ usd(t.fee + t.secFee) }}</td>
                      <td class="op-num">{{ t.kind === 'SETTLEMENT' || t.realizedPnl !== 0 ? usd(t.realizedPnl) : '\u2014' }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          </section>
        }
      } @else if (portfolioId() && !error()) {
        <p class="tr-railEmpty">Chargement de la chaîne…</p>
      }
    </div>
  `,
  styles: `
    .op-page { display: grid; gap: 1rem; }
    .op-empty { display: flex; gap: 1rem; align-items: center; }
    .op-bar { display: flex; flex-wrap: wrap; gap: 1rem 1.5rem; align-items: end; }
    .op-field { display: grid; gap: 0.25rem; font-size: 0.8125rem; color: var(--text-muted); }
    .op-spot { display: grid; }
    .op-spotLabel { font-size: 0.8125rem; color: var(--text-muted); }
    .op-spotPrice { font-size: 1.5rem; font-variant-numeric: tabular-nums; }
    .op-kpis { display: flex; flex-wrap: wrap; gap: 0.5rem 1.25rem; margin: 0; }
    .op-kpis div { display: grid; }
    .op-kpis dt { font-size: 0.75rem; color: var(--text-muted); }
    .op-kpis dd { margin: 0; font-variant-numeric: tabular-nums; font-weight: 600; }
    .op-grid { display: grid; grid-template-columns: minmax(0, 1fr) 19rem; gap: 1rem; align-items: start; }
    @media (max-width: 900px) { .op-grid { grid-template-columns: 1fr; } }
    .op-chainHead { display: flex; flex-wrap: wrap; gap: 0.75rem; align-items: center; justify-content: space-between; }
    .op-h2 { font-size: 1rem; margin: 0; }
    .op-h3 { font-size: 0.875rem; margin: 0.75rem 0 0.25rem; }
    .op-tabs { display: flex; gap: 0.25rem; }
    .op-tab { border: 1px solid var(--border); background: transparent; border-radius: 6px; padding: 0.3rem 0.6rem;
      cursor: pointer; color: inherit; font: inherit; font-size: 0.8125rem; }
    .op-tab[aria-selected='true'] { background: var(--accent-soft, rgba(80, 120, 255, 0.15)); border-color: var(--accent, #5078ff); }
    .op-tabDays { color: var(--text-muted); }
    .op-note { font-size: 0.8125rem; color: var(--text-muted); margin: 0.5rem 0; }
    .op-closed { font-size: 0.8125rem; color: var(--warning, #c58a00); margin: 0.25rem 0; }
    .op-table { width: 100%; font-variant-numeric: tabular-nums; }
    .op-table th, .op-table td { text-align: center; }
    .op-side { text-transform: uppercase; letter-spacing: 0.04em; font-size: 0.75rem; }
    .op-table .op-strike { font-weight: 700; color: var(--text, inherit); opacity: 1; }
    .op-atm { background: var(--accent-soft, rgba(80, 120, 255, 0.08)); }
    .op-itm { color: var(--text-strong, inherit); font-weight: 600; }
    .op-num { text-align: right; font-variant-numeric: tabular-nums; }
    .op-px { border: 1px solid transparent; background: transparent; color: inherit; font: inherit; cursor: pointer;
      padding: 0.15rem 0.4rem; border-radius: 4px; font-variant-numeric: tabular-nums; }
    .op-px:hover, .op-px:focus-visible { border-color: var(--accent, #5078ff); }
    .op-sel { background: var(--accent, #5078ff); color: #fff; }
    .op-side-panel { display: grid; gap: 1rem; position: sticky; top: 1rem; }
    .op-card { border: 1px solid var(--border); border-radius: 10px; padding: 1rem; display: grid; gap: 0.5rem; }
    .op-chain { border: 1px solid var(--border); border-radius: 10px; padding: 1rem; min-width: 0; }
    .op-contract { margin: 0; font-weight: 600; }
    .op-code { display: block; font-family: var(--font-mono, monospace); font-size: 0.75rem; color: var(--text-muted);
      font-weight: 400; }
    .op-lines { margin: 0; display: grid; gap: 0.25rem; }
    .op-lines div { display: flex; justify-content: space-between; gap: 1rem; font-size: 0.8125rem; }
    .op-lines dt { color: var(--text-muted); }
    .op-lines dd { margin: 0; font-variant-numeric: tabular-nums; text-align: right; }
    .op-strong dt, .op-strong dd { font-weight: 700; color: inherit; }
    .op-submit { width: 100%; }
    .op-ok { font-size: 0.8125rem; color: var(--positive, #1f9d55); margin: 0; }
    .op-err { font-size: 0.8125rem; color: var(--negative, #d64545); margin: 0; }
    .op-muted { font-size: 0.8125rem; color: var(--text-muted); margin: 0; }
    .op-pos { color: var(--positive, #1f9d55); }
    .op-neg { color: var(--negative, #d64545); }
  `,
})
export class OptionsPage extends OptionsController {}
