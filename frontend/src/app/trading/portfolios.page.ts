import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-trading';
import type { Metric } from '../core/api/trading-api';
import { AllocationBarComponent, LineChartComponent } from '../shared/charts/charts.components';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { CashFlowController, PortfoliosController } from './portfolios.controller';
import {
  CreatePortfolioFormComponent,
  MetricValueComponent,
  PortfolioPickerComponent,
  ProvenanceNoteComponent,
  SignedAmountComponent,
} from './trading-parts.components';
import { CashLedgerTableComponent, OrdersTableComponent, PositionsTableComponent, TradesTableComponent } from './trading-tables.components';

@Component({
  selector: 'div[mtr-metric-row]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MetricValueComponent],
  template: `
    <dt>{{ label() }}</dt>
    <dd>
      <mtr-metric-value [metric]="metric()" [format]="format()" />
      <span class="tr-requirement">{{ metric().requirement }}</span>
    </dd>
  `,
})
export class MetricRowComponent {
  readonly label = input.required<string>();
  readonly metric = input.required<Metric>();
  readonly format = input.required<(value: number) => string>();
}

@Component({
  selector: 'mtr-cash-flow-form',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  template: `
    <form (submit)="submit($event)" novalidate aria-label="Déposer ou retirer de la trésorerie virtuelle" class="tr-ticket">
      <div class="tr-segmented" role="group" aria-label="Mouvement">
        <button type="button" [attr.aria-pressed]="type() === 'DEPOSIT'" (click)="type.set('DEPOSIT')">Déposer</button>
        <button type="button" [attr.aria-pressed]="type() === 'WITHDRAWAL'" (click)="type.set('WITHDRAWAL')">Retirer</button>
      </div>
      <div class="field">
        <label class="field-label" for="cash-amount">Montant ({{ unit() }})</label>
        <input
          id="cash-amount"
          class="input num"
          inputmode="decimal"
          autocomplete="off"
          [value]="amount()"
          (input)="amount.set($any($event.target).value)"
          [attr.aria-invalid]="invalid()"
          aria-describedby="cash-amount-hint"
        />
        <p id="cash-amount-hint" [class]="invalid() ? 'field-error' : 'field-hint'">{{ hint() }}</p>
      </div>
      @if (error()) {
        <p class="form-error-banner" role="alert">{{ error() }}</p>
      }
      <button type="submit" class="btn btn-secondary" [disabled]="!valid() || pending()">{{ pending() ? 'Enregistrement…' : type() === 'DEPOSIT' ? 'Déposer' : 'Retirer' }}</button>
    </form>
  `,
})
export class CashFlowFormComponent extends CashFlowController {}

/** /portfolios: portfolio workspace. */
@Component({
  selector: 'mtr-portfolios-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    ...WORKSPACE_PRIMITIVES,
    LineChartComponent,
    AllocationBarComponent,
    CreatePortfolioFormComponent,
    MetricValueComponent,
    PortfolioPickerComponent,
    ProvenanceNoteComponent,
    SignedAmountComponent,
    MetricRowComponent,
    CashFlowFormComponent,
    PositionsTableComponent,
    OrdersTableComponent,
    TradesTableComponent,
    CashLedgerTableComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './portfolios.page.html',
})
export class PortfoliosPage extends PortfoliosController {}
