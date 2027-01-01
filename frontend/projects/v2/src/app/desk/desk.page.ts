import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import type { OrderView } from '@pif/core/api/trading-api';
import { InstrumentLabelPipe, IsIsinPipe } from '@pif/shared/instrument-label/instrument-label';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { TradingDeskController } from '@pif/trading/trading-desk.controller';
import { frDate } from '@pif/trading/options.controller';
import { TYPE_LABEL } from '@pif/trading/order-ticket.controller';
import { ProTerminalChartComponent } from '@pif/trading/pro-terminal-chart.component';
import { pct, signedDt } from '@pif/trading/trading-format';
import { STATUS_LABEL, kitChart } from '../shared/trading-look';
import { initialsOf } from '../shell/initials';
import { DeskTicketComponent } from './desk-ticket.component';

type DeskTab = 'chart' | 'book' | 'orders' | 'trades' | 'positions';

/** /trading in the new look: the kit's Dashboard screen (chart panel, trade ticket, time & sales). */
@Component({
  selector: 'mtr-desk-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, InstrumentLabelPipe, IsIsinPipe, IconComponent, ProTerminalChartComponent, DeskTicketComponent],
  templateUrl: './desk.page.html',
  styleUrl: './desk.page.css',
})
export class DeskPage extends TradingDeskController {
  private readonly auth = inject(AuthService);
  protected readonly kitChart = kitChart();
  protected readonly tab = signal<DeskTab>('chart');
  protected readonly searchOpen = signal(false);
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly pct = pct;
  protected readonly frDate = frDate;
  protected readonly signed = (value: number) => signedDt(value, this.portfolio()?.baseCurrency);
  protected readonly tabs: { id: DeskTab; label: string }[] = [
    { id: 'chart', label: 'Graphique' },
    { id: 'book', label: "Carnet d'ordres" },
    { id: 'orders', label: 'Ordres en cours' },
    { id: 'trades', label: 'Exécutions récentes' },
    { id: 'positions', label: 'Positions' },
  ];
  protected readonly filters = [
    { id: 'ALL', label: 'Tous' },
    { id: 'WATCHLIST', label: 'Suivi' },
    { id: 'EQUITY', label: 'Actions' },
    { id: 'FUND', label: 'Fonds' },
    { id: 'BOND', label: 'Obligations' },
    { id: 'COMMODITY', label: 'Matières premières' },
  ] as const;

  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  /** Instruments offered by the header search: the desk's list, first 12 matches. */
  protected readonly matches = computed(() => this.visible().slice(0, 12));
  /** Time & Sales slot: the four best offers above the four best bids. */
  protected readonly topBook = computed(() => {
    const book = this.deskQuote()?.book;
    if (!book) return null;
    return { asks: book.asks.slice(0, 4).reverse(), bids: book.bids.slice(0, 4) };
  });
  protected readonly unit = computed(() => {
    const c = this.instrument()?.currency;
    return c && c !== 'TND' ? c : 'DT';
  });

  protected pick(symbol: string): void {
    this.selectSymbol(symbol);
    this.searchOpen.set(false);
    this.query.set('');
    this.tab.set('chart');
  }

  protected onSearchBlur(event: FocusEvent): void {
    const next = event.relatedTarget as Node | null;
    const box = (event.currentTarget as HTMLElement).closest('.search');
    if (!next || !box?.contains(next)) this.searchOpen.set(false);
  }

  protected orderPrice(order: OrderView): string {
    if (order.type === 'LIMIT') return `${this.price(order.limitPrice)} limite`;
    if (order.type === 'STOP' || order.type === 'TAKE_PROFIT') return `${this.price(order.stopPrice)} seuil`;
    return 'Au marché';
  }

  protected setPortfolio(event: Event): void {
    this.activeId.set(this.value(event));
  }

  protected chooseFilter(id: string): void {
    this.filter.set(id as never);
  }
}
