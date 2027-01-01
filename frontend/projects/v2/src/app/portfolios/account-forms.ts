import { ChangeDetectionStrategy, Component, type OnInit, input } from '@angular/core';
import { CreatePortfolioController, type AccountChoice } from '@pif/trading/create-portfolio.controller';
import { CashFlowController } from '@pif/trading/portfolios.controller';

/** The four accounts one can open: each trades one market, in its currency. */
export const ACCOUNT_CHOICES: readonly { id: AccountChoice; label: string; market: string }[] = [
  { id: 'TND-CTO', label: 'Compte-titres en dinars', market: 'Tunisie : actions et bons du Trésor' },
  { id: 'EUR-CTO', label: 'Compte-titres en euros', market: 'France : actions et turbos' },
  { id: 'EUR-PEA', label: 'PEA en euros', market: 'France : actions, fiscalité allégée après 5 ans' },
  { id: 'USD-CTO', label: 'Compte-titres en dollars', market: 'États-Unis : actions, fonds et options SPY' },
];

/** Opening an account. */
@Component({
  selector: 'mtr-create-account',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './account-forms.css',
  template: `
    <form (submit)="submit($event)" novalidate aria-label="Ouvrir un compte virtuel">
      <fieldset class="choices">
        <legend class="k-label">Marché et devise</legend>
        @for (c of choices; track c.id) {
          <label class="choice">
            <input type="radio" name="account" [value]="c.id" [checked]="account() === c.id" (change)="account.set(c.id)" />
            <span>
              <strong>{{ c.label }}</strong>
              <span class="k-hint">{{ c.market }}</span>
            </span>
          </label>
        }
      </fieldset>
      <div class="fields">
        <div>
          <label class="k-label" for="pf-name">Nom du compte</label>
          <div class="k-field">
            <input id="pf-name" maxlength="60" autocomplete="off" placeholder="ex. Croissance" [value]="name()"
              (input)="name.set($any($event.target).value)" [attr.aria-invalid]="name().length > 0 && !nameValid()" />
          </div>
          @if (name().length > 0 && !nameValid()) {
            <p class="k-error">Utilisez des lettres, des chiffres, des espaces et . , ' &amp; ( ) -</p>
          }
        </div>
        <div>
          <label class="k-label" for="pf-capital">Argent virtuel de départ <span class="k-tag">{{ unit() }}</span></label>
          <div class="k-field">
            <input id="pf-capital" class="num" inputmode="decimal" autocomplete="off" [value]="capital()"
              (input)="capital.set($any($event.target).value)" [attr.aria-invalid]="!capitalValid()" aria-describedby="pf-capital-hint" />
          </div>
          <p id="pf-capital-hint" [class]="capitalValid() ? 'k-hint' : 'k-error'">
            Entre 1 000 et {{ maxCapital() === 150000 ? '150 000' : '1 000 000' }} {{ unit() }}{{ maxCapital() === 150000 ? ' (plafond des versements sur un PEA)' : '' }}.
          </p>
        </div>
        @if (error()) {
          <p class="k-banner" data-tone="neg" role="alert">{{ error() }}</p>
        }
        <button type="submit" class="k-cta" [disabled]="!nameValid() || !capitalValid() || pending()">{{ pending() ? 'Ouverture…' : 'Ouvrir le compte' }}</button>
      </div>
    </form>
  `,
})
export class CreateAccountComponent extends CreatePortfolioController implements OnInit {
  /** The account another page asked for (a turbo needs a euro account, for instance). */
  readonly wanted = input<string | null>(null);
  protected readonly choices = ACCOUNT_CHOICES;

  ngOnInit(): void {
    const choice = ACCOUNT_CHOICES.find((c) => c.id === this.wanted());
    if (choice) this.account.set(choice.id);
  }
}

/** Paying virtual money in, or taking it out. */
@Component({
  selector: 'mtr-cash-flow',
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './account-forms.css',
  template: `
    <form class="flow" (submit)="submit($event)" novalidate aria-label="Déposer ou retirer de l'argent virtuel">
      <div class="k-sides" role="group" aria-label="Mouvement">
        <button type="button" class="k-side" data-side="BUY" [attr.aria-pressed]="type() === 'DEPOSIT'" (click)="type.set('DEPOSIT')">Dépôt</button>
        <button type="button" class="k-side" data-side="SELL" [attr.aria-pressed]="type() === 'WITHDRAWAL'" (click)="type.set('WITHDRAWAL')">Retrait</button>
      </div>
      <div class="flowBody">
        <div>
          <label class="k-label" for="pf-amount">Montant <span class="k-tag">{{ unit() }}</span></label>
          <div class="k-field">
            <input id="pf-amount" class="num" inputmode="decimal" autocomplete="off" [value]="amount()" (input)="amount.set($any($event.target).value)"
              [attr.aria-invalid]="invalid()" aria-describedby="pf-amount-hint" />
          </div>
          <p id="pf-amount-hint" [class]="invalid() ? 'k-error' : 'k-hint'">{{ hint() }}</p>
        </div>
        @if (error()) {
          <p class="k-banner" data-tone="neg" role="alert">{{ error() }}</p>
        }
        <button type="submit" class="k-cta" [attr.data-side]="type() === 'DEPOSIT' ? 'BUY' : 'SELL'" [disabled]="!valid() || pending()">
          {{ pending() ? 'Enregistrement…' : type() === 'DEPOSIT' ? 'Déposer' : 'Retirer' }}
        </button>
      </div>
    </form>
  `,
})
export class CashFlowComponent extends CashFlowController {}
