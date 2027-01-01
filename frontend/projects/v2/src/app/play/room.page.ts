import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import type { OrderView } from '@pif/core/api/trading-api';
import { decisionLabel, roomStatusLabel } from '@pif/rooms/room-labels';
import { RoomSessionController } from '@pif/rooms/room-session.controller';
import { InstrumentLabelPipe, IsIsinPipe } from '@pif/shared/instrument-label/instrument-label';
import { TYPE_LABEL } from '@pif/trading/order-ticket.controller';
import { ProTerminalChartComponent } from '@pif/trading/pro-terminal-chart.component';
import { initialsOf } from '../shell/initials';
import { keepInView } from '../shared/keep-in-view';
import { STATUS_LABEL, kitChart } from '../shared/trading-look';

type Panel = 'story' | 'board' | 'committee' | 'review' | 'master' | 'chat';

/** /rooms/:id: the market of the room, what the player holds in it, and what happens there. */
@Component({
  selector: 'mtr-room-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, InstrumentLabelPipe, IsIsinPipe, ProTerminalChartComponent],
  templateUrl: './room.page.html',
  styleUrls: ['../shared/accounts.css', '../learn/learn.css', '../learn/player.page.css', './play.css', './room.page.css'],
})
export class RoomPage extends RoomSessionController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly kitChart = kitChart();
  protected readonly orderStatus = STATUS_LABEL;
  protected readonly typeLabel = TYPE_LABEL;
  protected readonly statusLabel = roomStatusLabel;
  protected readonly decisionLabel = decisionLabel;
  /** Ending or leaving a room cannot be undone: the button asks once more. */
  protected readonly confirming = signal<'end' | 'leave' | 'trough' | null>(null);
  protected readonly confirmText = {
    end: 'Terminer la partie pour tout le monde ?',
    leave: 'Quitter la salle ?',
    trough: "Sauter jusqu'au pire jour de la crise ? On ne revient pas en arrière.",
  };
  protected readonly confirmYes = { end: 'Oui, terminer', leave: 'Oui, quitter', trough: 'Oui, y aller' };
  protected readonly streamText = {
    connecté: 'mise à jour en direct',
    reconnexion: 'reconnexion en cours',
    'lecture régulière': 'mise à jour toutes les quelques secondes',
  };
  /** Weights of RoomEconomy.ipgBreakdown. */
  protected readonly learningScoreText =
    'Le bilan pédagogique, sur 100, réunit la performance (35 %), la maîtrise du risque (25 %), les points gagnés (20 %), la discipline (10 %) et la coopération (10 %).';

  protected readonly active = computed(() => this.room()?.status === 'ACTIVE');
  protected readonly ended = computed(() => this.room()?.status === 'ENDED');
  protected readonly panels = computed(() => {
    const r = this.room();
    const story = { ARCHIVE: 'Récit', ARENA: "Fil d'info", FORECAST: 'Scénario', DIRECT: '' }[this.roomKind() ?? 'DIRECT'];
    const list: { id: Panel; label: string }[] = [];
    if (story) list.push({ id: 'story', label: story });
    if (r?.teamEnabled) list.push({ id: 'committee', label: 'Comité' });
    list.push({ id: 'board', label: 'Classement' });
    if (this.onRoomClock()) list.push({ id: 'review', label: 'Bilan des chocs' });
    if (r?.canModerate && this.gameMaster()?.available) list.push({ id: 'master', label: 'Meneur de jeu' });
    list.push({ id: 'chat', label: 'Discussion' });
    return list;
  });
  /** The panel shown: the first one until the player, or a piece of news, picks another. */
  protected readonly panel = computed<Panel>(() => {
    const tab = this.sideTab();
    return this.panels().find((p) => p.id === tab)?.id ?? this.panels()[0].id;
  });

  /** The last thing that happened, above the market: the latest news of the room or the latest dated event. */
  protected readonly latestNews = computed(() => {
    if (this.roomKind() === 'ARCHIVE') {
      const brief = this.historicalBriefs().at(-1);
      return brief ? { label: 'Événement', text: `${this.frDate(brief['date'])} : ${this.str(brief['title'])}` } : null;
    }
    const news = this.onRoomClock() ? this.perturbations()[0] : undefined;
    return news ? { label: "Fil d'info", text: `${this.str(news['headline'])} (${this.verificationBadge(news['verification']).toLowerCase()})` } : null;
  });

  private readonly ticketRef = viewChild<ElementRef<HTMLElement>>('ticketRef');
  /** The holding being sold, so the ticket comes on screen on a phone. */
  private readonly selling = signal<string | null>(null);

  constructor() {
    super();
    keepInView(this.ticketRef, this.selling);
  }

  protected openPanel(id: Panel): void {
    if (id === 'review') void this.openReview();
    else this.sideTab.set(id);
  }

  /** What the server says of the player's return, in percent; null when it cannot be computed. */
  protected readonly returnPct = computed(() => {
    const p = this.portfolio() ?? this.room()?.you;
    if (!p || p['twrCalculable'] === false) return null;
    return typeof p['timeWeightedReturnPct'] === 'number' ? p['timeWeightedReturnPct'] : null;
  });

  protected readonly priceError = computed(() => (this.draft().type === 'LIMIT' ? this.ticketErrors().limitPrice : this.ticketErrors().stopPrice));

  /** The room's price of a share, null when it has none yet. */
  protected mid(symbol: string, desk?: number | null): number | null {
    return this.shownMid(desk, symbol) || null;
  }

  protected orderPrice(o: OrderView): string {
    if (o.type === 'LIMIT') return `${this.fmtPrice(o.limitPrice)} limite`;
    if (o.type === 'STOP' || o.type === 'TAKE_PROFIT') return `${this.fmtPrice(o.stopPrice)} seuil`;
    return 'Au marché';
  }

  protected value(event: Event): string {
    return (event.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected submitTicket(): void {
    if (this.ordersDirectly()) void this.placeOrder();
    else this.proposeOrder();
  }

  protected sell(symbol: string, quantity: number): void {
    this.selectSymbol(symbol);
    this.update({ side: 'SELL', type: 'MARKET', quantity: String(quantity) });
    this.selling.set(symbol);
  }

  protected confirm(): void {
    const what = this.confirming();
    this.confirming.set(null);
    if (what === 'end') this.end();
    if (what === 'leave') this.leave();
    if (what === 'trough') this.showTrough();
  }
}
