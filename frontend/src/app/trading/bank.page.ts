import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { BankController } from './bank.controller';

/**
 * « Ma banque »: the cash account the bank holds for each compte-titres. The platform consults the bank before money
 * leaves and informs it of every movement; it never writes to the account. The page shows the bank's balance next to
 * the courtier's cash, so the player sees that both agree.
 */
@Component({
  selector: 'mtr-bank-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="page-shell tr-room bk-page">
      <header class="tr-pageTop">
        <div class="tr-pageTopText">
          <h1 class="tr-pageTitle">Ma banque</h1>
          <p class="tr-pageLede">
            Chaque compte-titres a son compte espèces à la banque. Les achats y sont débités, les ventes créditées. La
            plateforme consulte la banque avant qu'un montant sorte et l'informe de chaque opération ; elle ne modifie
            jamais le compte.
          </p>
        </div>
      </header>

      @if (error(); as e) {
        <p class="bk-err" role="alert">{{ e }}</p>
      }

      @if (loaded() && accounts().length === 0) {
        <section class="bk-card bk-empty">
          <p class="bk-muted">Vous n'avez pas encore de compte-titres, donc pas de compte en banque.</p>
          <a class="btn btn-primary btn-sm" routerLink="/portfolios">Ouvrir un compte-titres</a>
        </section>
      }

      @if (accounts().length > 0) {
        <section class="bk-card bk-bar">
          <label class="bk-field">
            <span>Compte</span>
            <select class="form-input" [value]="portfolioId()" (change)="selectPortfolio($any($event.target).value)">
              @for (p of accounts(); track p.id) {
                <option [value]="p.id" [selected]="p.id === portfolioId()">{{ p.name }} · {{ p.accountType ?? 'CTO' }} · {{ p.baseCurrency }}</option>
              }
            </select>
          </label>
          @if (statement(); as s) {
            <dl class="bk-kpis">
              <div><dt>Solde à la banque</dt><dd>{{ money(s.balance, currency()) }}</dd></div>
              <div><dt>Cash du compte-titres</dt><dd>{{ money(s.portfolioCash, currency()) }}</dd></div>
              <div>
                <dt>Rapprochement</dt>
                @if (gap() === 0) {
                  <dd class="bk-pos">Concordant</dd>
                } @else {
                  <dd class="bk-neg">Écart de {{ money(gap(), currency()) }}</dd>
                }
              </div>
            </dl>
          }
        </section>

        <section class="bk-card" aria-labelledby="bk-fx-title">
          <h2 id="bk-fx-title" class="bk-h2">Changer des devises</h2>
          <p class="bk-muted">
            La banque convertit l'argent entre vos comptes en dinars, en euros et en dollars, au cours moyen publié par
            la Banque Centrale de Tunisie pour le jour rejoué, avec sa fourchette et sa commission.
          </p>
          @if (desk(); as d) {
            @if (d.fixing; as f) {
              <div class="table-wrap">
                <table class="table bk-table bk-fxRates">
                  <caption class="bk-muted">Cours BCT du {{ frDate(f.date) }} (jour rejoué)</caption>
                  <thead>
                    <tr>
                      <th scope="col">Paire</th>
                      <th scope="col" class="bk-num">Cours moyen BCT</th>
                      <th scope="col" class="bk-num">La banque achète</th>
                      <th scope="col" class="bk-num">La banque vend</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (p of f.pairs; track p.pair) {
                      <tr>
                        <td>{{ p.pair }}</td>
                        <td class="bk-num">{{ rate(p.mid) }}</td>
                        <td class="bk-num">{{ rate(p.bid) }}</td>
                        <td class="bk-num">{{ rate(p.ask) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            } @else {
              <p class="bk-muted">Les cours de change de la BCT ne sont pas chargés : le change est indisponible.</p>
            }

            @if (d.fixing) {
              @if (targets().length === 0) {
                <p class="bk-muted">
                  Pour changer de l'argent, ouvrez un compte-titres dans une autre devise.
                  <a routerLink="/portfolios">Ouvrir un compte-titres</a>
                </p>
              } @else {
                <form class="bk-fxForm" (submit)="$event.preventDefault(); convert()">
                  <label class="bk-field">
                    <span>Vers le compte</span>
                    <select class="form-input" [value]="targetId()" (change)="setTarget($any($event.target).value)">
                      @for (t of targets(); track t.id) {
                        <option [value]="t.id" [selected]="t.id === targetId()">{{ t.name }} · {{ t.accountType ?? 'CTO' }} · {{ t.baseCurrency }}</option>
                      }
                    </select>
                  </label>
                  <label class="bk-field">
                    <span>Montant débité ({{ currency() }})</span>
                    <input class="form-input" inputmode="decimal" autocomplete="off" [attr.aria-invalid]="amountInvalid()"
                      [value]="amountText()" (input)="setAmount($any($event.target).value)" />
                  </label>
                  <button type="submit" class="btn btn-primary btn-sm" [disabled]="!convertible()">
                    Convertir
                  </button>
                </form>
                @if (quote(); as q) {
                  <dl class="bk-kpis bk-fxQuote" aria-live="polite">
                    <div><dt>Cours appliqué</dt><dd>{{ q.rateText }}</dd></div>
                    <div><dt>Commission (2 ‰)</dt><dd>{{ money(q.commission, q.from) }}</dd></div>
                    <div><dt>Coût de la fourchette</dt><dd>{{ money(q.spreadCost, q.to) }}</dd></div>
                    <div><dt>Vous recevez</dt><dd class="bk-pos">{{ money(q.credited, q.to) }}</dd></div>
                    <div><dt>Disponible sur ce compte</dt><dd>{{ money(q.availableCash, q.from) }}</dd></div>
                  </dl>
                }
                @if (quote()?.refusal; as why) {
                  <p class="bk-err" role="alert">{{ why }}</p>
                }
                @if (fxError(); as e) {
                  <p class="bk-err" role="alert">{{ e }}</p>
                }
                @if (done(); as m) {
                  <p class="bk-pos" role="status">{{ m }}</p>
                }
              }
            }

            @if (d.conversions.length > 0) {
              <div class="table-wrap">
                <table class="table bk-table bk-fxHistory">
                  <caption class="bk-muted">Vos opérations de change sur ce compte</caption>
                  <thead>
                    <tr>
                      <th scope="col">Date</th>
                      <th scope="col">Opération</th>
                      <th scope="col" class="bk-num">Débité</th>
                      <th scope="col" class="bk-num">Commission</th>
                      <th scope="col" class="bk-num">Crédité</th>
                      <th scope="col">Cours BCT du</th>
                    </tr>
                  </thead>
                  <tbody>
                    @for (c of d.conversions; track c.id) {
                      <tr>
                        <td>{{ dateTime(c.occurredAt) }}</td>
                        <td>{{ c.from }} → {{ c.to }}</td>
                        <td class="bk-num">{{ money(c.debited, c.from) }}</td>
                        <td class="bk-num">{{ money(c.commission, c.from) }}</td>
                        <td class="bk-num">{{ money(c.credited, c.to) }}</td>
                        <td>{{ frDate(c.fixingDate) }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }

            <details class="bk-fxRules">
              <summary>D'où vient chaque paramètre</summary>
              <div class="table-wrap">
                <table class="table bk-table">
                  <tbody>
                    @for (r of d.rules; track r.label) {
                      <tr>
                        <th scope="row">{{ r.label }}</th>
                        <td>{{ r.value }}</td>
                        <td><span [class]="status[r.status].badge" [attr.data-status]="r.status">{{ status[r.status].label }}</span></td>
                        <td class="bk-muted">{{ r.source }}</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            </details>
          }
        </section>

        @if (statement(); as s) {
          <section class="bk-card" aria-labelledby="bk-statement-title">
            <h2 id="bk-statement-title" class="bk-h2">Relevé</h2>
            <p class="bk-muted">
              Un avis par opération, du plus récent au plus ancien. Montants au millième ; date de l'opération sur
              l'horloge du jeu.
            </p>
            <div class="table-wrap">
              <table class="table bk-table">
                <thead>
                  <tr>
                    <th scope="col">N°</th>
                    <th scope="col">Date</th>
                    <th scope="col">Opération</th>
                    <th scope="col">Libellé</th>
                    <th scope="col" class="bk-num">Montant</th>
                    <th scope="col" class="bk-num">Solde</th>
                  </tr>
                </thead>
                <tbody>
                  @for (e of s.entries; track e.seq) {
                    <tr>
                      <td>{{ e.seq }}</td>
                      <td>{{ dateTime(e.valueAt) }}</td>
                      <td>{{ kindLabel(e.kind) }}</td>
                      <td>{{ movement(e.label) }}</td>
                      <td class="bk-num" [class.bk-pos]="e.amount > 0" [class.bk-neg]="e.amount < 0">
                        {{ e.amount > 0 ? '+' : '' }}{{ money(e.amount, currency()) }}
                      </td>
                      <td class="bk-num">{{ money(e.balanceAfter, currency()) }}</td>
                    </tr>
                  } @empty {
                    <tr><td colspan="6" class="bk-muted">Aucun mouvement sur ce compte.</td></tr>
                  }
                </tbody>
              </table>
            </div>
          </section>

          <section class="bk-card" aria-labelledby="bk-rules-title">
            <h2 id="bk-rules-title" class="bk-h2">Comment votre argent est protégé</h2>
            <ul class="bk-rules">
              <li>
                <strong>La plateforme ne touche pas au solde.</strong> Elle demande seulement à la banque si l'argent
                suffit (réponse oui ou non) et lui envoie un avis par opération ; c'est la banque qui calcule le solde.
              </li>
              <li>
                <strong>Un avis ne compte qu'une fois.</strong> Chaque avis a un identifiant unique : reçu deux fois, il
                n'est débité qu'une fois.
              </li>
              <li>
                <strong>Un mouvement n'est jamais modifié.</strong> La base de données refuse toute modification ou
                suppression ; une erreur se corrige par un mouvement inverse.
              </li>
              <li>
                <strong>Chaque soir, la banque et le courtier sont comparés.</strong> Un écart, même d'un millième, est
                signalé à l'administrateur.
              </li>
            </ul>
          </section>
        }
      }
    </div>
  `,
  styles: `
    .bk-page { display: grid; gap: 1rem; }
    .bk-card { border: 1px solid var(--border); border-radius: 10px; padding: 1rem; display: grid; gap: 0.5rem; }
    .bk-empty { display: flex; gap: 1rem; align-items: center; }
    .bk-bar { display: flex; flex-wrap: wrap; gap: 1rem 1.5rem; align-items: end; }
    .bk-field { display: grid; gap: 0.25rem; font-size: 0.8125rem; color: var(--text-muted); }
    .bk-kpis { display: flex; flex-wrap: wrap; gap: 0.5rem 1.5rem; margin: 0; }
    .bk-kpis div { display: grid; }
    .bk-kpis dt { font-size: 0.75rem; color: var(--text-muted); }
    .bk-kpis dd { margin: 0; font-variant-numeric: tabular-nums; font-weight: 600; }
    .bk-h2 { font-size: 1rem; margin: 0; }
    .bk-table { width: 100%; font-variant-numeric: tabular-nums; }
    .bk-num { text-align: right; white-space: nowrap; }
    .bk-rules { margin: 0; padding-left: 1.1rem; display: grid; gap: 0.4rem; font-size: 0.875rem; }
    .bk-muted { font-size: 0.8125rem; color: var(--text-muted); margin: 0; }
    .bk-err { font-size: 0.8125rem; color: var(--negative, #d64545); margin: 0; }
    .bk-pos { color: var(--positive, #1f9d55); }
    .bk-neg { color: var(--negative, #d64545); }
    .bk-fxRates caption, .bk-fxHistory caption { caption-side: top; text-align: left; padding-bottom: 0.25rem; }
    .bk-fxForm { display: flex; flex-wrap: wrap; gap: 0.75rem 1rem; align-items: end; }
    .bk-fxRules summary { cursor: pointer; font-size: 0.875rem; }
    .bk-fxRules .badge { white-space: nowrap; }
  `,
})
export class BankPage extends BankController {}
