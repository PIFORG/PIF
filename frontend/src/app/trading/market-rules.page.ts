import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import { MarketApi, type MarketRulesPanel, type RuleCell } from '../core/api/trading-api';
import { RULE_STATUS_LABEL } from './rule-status';
import { describeTradingError } from './trading-format';

/** The rules of the three markets side by side: the text, its source, and what the game does with it. */
@Component({
  selector: 'mtr-market-rules-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    <div class="page-shell tr-room">
      <header class="tr-pageTop">
        <div class="tr-pageTopText">
          <h1 class="tr-pageTitle">Règles comparées des trois marchés</h1>
          <p class="tr-pageLede">
            Pour chaque règle : ce que dit le texte, sa source, et ce qu'en fait le jeu. Les chiffres de Tunis et de
            Paris sont lus dans le code qui les applique.
          </p>
        </div>
        <div class="tr-pageTopActions">
          <a class="btn btn-secondary btn-sm" routerLink="/markets">Retour aux marchés</a>
        </div>
      </header>

      @if (error(); as e) {
        <p class="form-error-banner" role="alert">{{ e }}</p>
      }

      @if (panel(); as p) {
        <div class="table-wrap mr-wrap">
          <table class="data-table mr-table">
            <caption class="sr-only">Règles de la Bourse de Tunis, d'Euronext Paris et des marchés américains</caption>
            <thead>
              <tr>
                <th scope="col">Règle</th>
                @for (m of p.markets; track m.id) {
                  <th scope="col">
                    <span class="mr-market">{{ m.name }}</span>
                    <span class="mr-data">{{ m.currency }} · {{ m.data }}</span>
                  </th>
                }
              </tr>
            </thead>
            <tbody>
              @for (r of p.rows; track r.id) {
                <tr>
                  <th scope="row">{{ r.topic }}</th>
                  @for (c of [r.tn, r.fr, r.us]; track $index) {
                    <td [class.mr-planned]="c.status === 'PLANNED'">
                      <p class="mr-rule">{{ c.rule }}</p>
                      <p class="mr-game">
                        <span class="mr-status" [attr.data-status]="c.status">{{ label(c) }}</span>
                        {{ c.game }}
                      </p>
                      <p class="mr-source">Source : {{ c.source }}</p>
                    </td>
                  }
                </tr>
              }
            </tbody>
          </table>
        </div>
      } @else if (!error()) {
        <p class="tr-railEmpty">Chargement des règles…</p>
      }
    </div>
  `,
  styles: `
    .mr-wrap { overflow-x: auto; }
    .mr-table { table-layout: fixed; width: 100%; min-width: 760px; }
    .mr-table th[scope='col']:first-child, .mr-table th[scope='row'] { width: 9rem; }
    .mr-table th, .mr-table td { vertical-align: top; white-space: normal; text-align: left; }
    .mr-market { display: block; font-weight: 600; color: var(--mtr-text); }
    .mr-data { display: block; font-weight: 400; font-size: 0.75rem; color: var(--mtr-text-3); }
    .mr-rule { margin: 0 0 var(--space-2); color: var(--mtr-text); }
    .mr-game { margin: 0 0 var(--space-2); font-size: 0.8125rem; color: var(--mtr-text-2); }
    .mr-source { margin: 0; font-size: 0.75rem; color: var(--mtr-text-3); }
    .mr-planned .mr-rule { color: var(--mtr-text-2); }
    .mr-status {
      display: inline-block;
      margin-right: var(--space-2);
      padding: 0 var(--space-2);
      border: 1px solid var(--mtr-border);
      border-radius: var(--radius-sm);
      font-size: 0.6875rem;
      font-weight: 600;
      color: var(--mtr-text-2);
    }
    .mr-status[data-status='APPLIED'] { color: var(--mtr-pos); border-color: currentColor; }
    .mr-status[data-status='ROOMS'] { color: var(--mtr-brand); border-color: currentColor; }
    .mr-status[data-status='NOT_APPLIED'] { color: var(--mtr-amber); border-color: currentColor; }
  `,
})
export class MarketRulesPage {
  private readonly market = inject(MarketApi);
  protected readonly panel = signal<MarketRulesPanel | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.market.rules().then(
      (p) => this.panel.set(p),
      (e: unknown) => this.error.set(describeTradingError(e, 'Impossible de charger les règles des marchés.')),
    );
  }

  protected label(c: RuleCell): string {
    return RULE_STATUS_LABEL[c.status];
  }
}
