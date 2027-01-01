import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { ORDER_STATUS_LABEL, type Metric, type OrderView } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { InstrumentLabelPipe, IsIsinPipe } from '@pif/shared/instrument-label/instrument-label';
import { TYPE_LABEL } from '@pif/trading/order-ticket.controller';
import { PortfoliosController } from '@pif/trading/portfolios.controller';
import { ENTRY_LABEL, dt, movementText, price, signedDt, units } from '@pif/trading/trading-format';
import { accountKind } from '../shared/account-kind';
import { initialsOf } from '../shell/initials';
import { CashFlowComponent, CreateAccountComponent } from './account-forms';

type BookTab = 'positions' | 'orders' | 'trades' | 'cash';
type CheckTab = 'risk' | 'stress' | 'proof';

interface MetricRow {
  label: string;
  /** What the figure means, in plain words. */
  metric: Metric;
  format: (value: number) => string;
}

/** /portfolios in the new look: the accounts, the value of the chosen one over time, what it holds and what it risks. */
@Component({
  selector: 'mtr-portfolios-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, InstrumentLabelPipe, IsIsinPipe, LineChartComponent, CreateAccountComponent, CashFlowComponent],
  templateUrl: './portfolios.page.html',
  styleUrl: '../shared/accounts.css',
})
export class PortfoliosPage extends PortfoliosController {
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  /** The kind of account another page sent the player to open, if any. */
  protected readonly wanted = inject(ActivatedRoute).snapshot.queryParamMap.get('compte');
  protected readonly book = signal<BookTab>('positions');
  protected readonly check = signal<CheckTab>('risk');
  protected readonly units = units;
  protected readonly price = price;
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly statusLabel = ORDER_STATUS_LABEL;
  protected readonly entryLabel = ENTRY_LABEL;
  protected readonly movement = (description: string) => movementText(description, this.portfolio()?.baseCurrency);
  protected readonly accountKind = accountKind;
  protected readonly signed = (value: number) => signedDt(value, this.portfolio()?.baseCurrency);
  protected readonly amountIn = (value: number, currency: string) => dt(value, currency);

  protected readonly riskRows = computed<MetricRow[]>(() => {
    const a = this.analytics();
    if (!a) return [];
    return [
      { label: 'Perte d\u2019un jour à 95 % (VaR)', metric: a.risk.valueAtRisk95, format: this.dt },
      { label: 'Perte moyenne des pires jours (ES)', metric: a.risk.expectedShortfall95, format: this.dt },
      { label: 'Baisse maximale', metric: a.risk.maxDrawdown, format: this.plainPct },
      { label: 'Volatilité des positions, par jour', metric: a.risk.holdingsVolatilityDaily, format: this.plainPct },
      { label: 'Volatilité réalisée, par an', metric: a.risk.realizedVolatilityAnnualized, format: this.plainPct },
      { label: 'Part investie', metric: a.concentration.exposure, format: this.plainPct },
      { label: 'Plus grosse position', metric: a.concentration.largestWeight, format: this.plainPct },
      { label: 'Nombre effectif de positions', metric: a.concentration.effectiveHoldings, format: this.twoDecimals },
    ];
  });

  /** The server measures the risk of shares only: said wherever the account also holds something else. */

  constructor() {
    super();
    if (this.wanted) this.creating.set(true);
  }

  protected choose(id: string): void {
    this.creating.set(false);
    this.message.set(null);
    this.activeId.set(id);
  }

  protected orderPrice(order: OrderView): string {
    if (order.type === 'LIMIT') return `${price(order.limitPrice)} limite`;
    if (order.type === 'STOP' || order.type === 'TAKE_PROFIT') return `${price(order.stopPrice)} seuil`;
    return 'Au marché';
  }
}
