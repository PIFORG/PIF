import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import {
  ORDER_STATUS_LABEL,
  type Metric,
  type PortfolioSummary,
  type Provenance,
  type TradeOrderStatus,
} from '../core/api/trading-api';
import { IconComponent } from '../shared/icon/icon.component';
import { CreatePortfolioController } from './create-portfolio.controller';
import { dateTime, dt, pct, signedDt } from './trading-format';

/** Signed amount that never relies on colour alone. */
@Component({
  selector: 'span[mtr-signed-amount]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [IconComponent],
  host: { '[class]': 'cssClass()' },
  template: `@if (value() !== 0) {<svg mtrIcon [name]="value() > 0 ? 'arrow-up' : 'arrow-down'" [size]="11" />} {{ text() }}`,
})
export class SignedAmountComponent {
  readonly value = input.required<number>();
  readonly kind = input<'dt' | 'pct'>('dt');
  /** The portfolio's currency for an amount (DT by default). */
  readonly currency = input<string | null | undefined>('TND');
  protected readonly text = computed(() =>
    this.kind() === 'dt' ? signedDt(this.value(), this.currency()) : pct(this.value(), true),
  );
  protected readonly cssClass = computed(() =>
    this.value() > 0 ? 'num tr-pos' : this.value() < 0 ? 'num tr-neg' : 'num',
  );
}

/** A metric is either a number or an explicit reason it cannot be computed. Never a silent zero. */
@Component({
  selector: 'mtr-metric-value',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  template: `@if (formatted(); as text) {<ng-container>{{ text }}</ng-container>} @else {<span aria-hidden="true">{{ dash }}</span><span class="tr-unavailable">Indisponible : {{ metric().unavailableReason ?? 'pas encore assez de données.' }}</span>}`,
})
export class MetricValueComponent {
  readonly metric = input.required<Metric>();
  readonly format = input.required<(value: number) => string>();
  protected readonly dash = '\u2014';
  protected readonly formatted = computed(() => {
    const value = this.metric().value;
    return value === null ? null : this.format()(value);
  });
}

const STATUS_BADGE: Record<TradeOrderStatus, string> = {
  OPEN: 'badge-info',
  PARTIALLY_FILLED: 'badge-pending',
  FILLED: 'badge-active',
  CANCELLED: 'badge-muted',
  REJECTED: 'badge-danger',
  EXPIRED: 'badge-muted',
};

@Component({
  selector: 'span[mtr-order-status]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class]': "'badge ' + badge()" },
  template: `{{ label() }}{{ partial() ? ' après exécution partielle' : '' }}`,
})
export class OrderStatusBadgeComponent {
  readonly status = input.required<TradeOrderStatus>();
  readonly filled = input<number | undefined>(undefined);
  protected readonly badge = computed(() => STATUS_BADGE[this.status()]);
  protected readonly label = computed(() => ORDER_STATUS_LABEL[this.status()]);
  protected readonly partial = computed(() => {
    const filled = this.filled();
    return (this.status() === 'CANCELLED' || this.status() === 'EXPIRED') && !!filled && filled > 0;
  });
}

@Component({
  selector: 'p[mtr-provenance-note]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [IconComponent],
  host: { class: 'tr-provenance' },
  template: `<svg mtrIcon name="flask" [size]="16" /><span><strong>{{ kind() }}</strong> · {{ provenance().description }} Prix en {{ currency() }}{{ quoted() }}. Argent virtuel uniquement ; rien ici n'est une transaction réelle.</span>`,
})
export class ProvenanceNoteComponent {
  readonly provenance = input.required<Provenance>();
  readonly asOf = input<string | undefined>(undefined);
  protected readonly kind = computed(() =>
    this.provenance().kind === 'FICTIONAL' ? 'Prix simulés fictifs' : this.provenance().kind,
  );
  protected readonly currency = computed(() =>
    this.provenance().currency === 'TND' ? 'dinars tunisiens (DT)' : this.provenance().currency,
  );
  protected readonly quoted = computed(() => {
    const asOf = this.asOf();
    return asOf ? `, cotés le ${dateTime(asOf)}` : '';
  });
}

@Component({
  selector: 'mtr-portfolio-picker',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  template: `
    <label class="tr-picker">
      <span class="sr-only">Portefeuille</span>
      <select class="select" (change)="changed.emit($any($event.target).value)">
        @for (portfolio of portfolios(); track portfolio.id) {
          <option [value]="portfolio.id" [selected]="portfolio.id === activeId()">{{ portfolio.name }} · {{ equity(portfolio) }}</option>
        }
      </select>
    </label>
  `,
})
export class PortfolioPickerComponent {
  readonly portfolios = input.required<PortfolioSummary[]>();
  readonly activeId = input<string | null>(null);
  readonly changed = output<string>();

  protected equity(portfolio: PortfolioSummary): string {
    return dt(portfolio.equity, portfolio.baseCurrency);
  }
}

@Component({
  selector: 'mtr-create-portfolio-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  template: `
    <form (submit)="submit($event)" novalidate aria-label="Créer un portefeuille virtuel">
      <div class="tr-createForm">
        <div class="field">
          <label class="field-label" for="portfolio-name">Nom du portefeuille</label>
          <input
            id="portfolio-name"
            class="input"
            [value]="name()"
            maxlength="60"
            placeholder="ex. Croissance"
            (input)="name.set($any($event.target).value)"
            [attr.aria-invalid]="name().length > 0 && !nameValid()"
          />
          @if (name().length > 0 && !nameValid()) {
            <p class="field-error">Utilisez des lettres, des chiffres, des espaces et . , ' &amp; ( ) -</p>
          }
        </div>
        <div class="field">
          <label class="field-label" for="portfolio-account">Compte</label>
          <select id="portfolio-account" class="input" (change)="account.set($any($event.target).value)">
            <option value="TND-CTO" [selected]="account() === 'TND-CTO'">Compte-titres en dinars (BVMT)</option>
            <option value="EUR-CTO" [selected]="account() === 'EUR-CTO'">Compte-titres en euros (Euronext Paris)</option>
            <option value="EUR-PEA" [selected]="account() === 'EUR-PEA'">PEA en euros (Euronext Paris)</option>
            <option value="USD-CTO" [selected]="account() === 'USD-CTO'">Compte-titres en dollars (New York)</option>
          </select>
        </div>
        <div class="field">
          <label class="field-label" for="portfolio-capital">Trésorerie virtuelle de départ ({{ unit() }})</label>
          <input
            id="portfolio-capital"
            class="input num"
            inputmode="decimal"
            [value]="capital()"
            (input)="capital.set($any($event.target).value)"
            [attr.aria-invalid]="!capitalValid()"
            aria-describedby="portfolio-capital-hint"
          />
          <p id="portfolio-capital-hint" [class]="capitalValid() ? 'field-hint' : 'field-error'">
            Entre 1 000 et {{ maxCapital() === 150000 ? '150 000' : '1 000 000' }} {{ unit() }}{{ maxCapital() === 150000 ? ' (plafond des versements sur un PEA)' : '' }}.
          </p>
        </div>
        <button type="submit" class="btn btn-primary" [disabled]="!nameValid() || !capitalValid() || pending()">{{ pending() ? 'Création…' : compact() ? 'Créer' : 'Créer le portefeuille' }}</button>
      </div>
      @if (error()) {
        <p class="form-error-banner" role="alert">{{ error() }}</p>
      }
    </form>
  `,
})
export class CreatePortfolioFormComponent extends CreatePortfolioController {
  readonly compact = input(false);
}
