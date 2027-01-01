import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { EVENT_GROUPS, labelSecurityEvent } from '@pif/admin/admin-security-labels';
import { AdminOverviewController } from '@pif/admin/overview/admin-overview.controller';
import { formatPercent } from '@pif/core/format/finance';
import { ago, atTime } from '../settings/when';
import { AdminMessagesComponent } from './admin-messages.component';
import { STATUS_LABEL, isRefusal, outcomeText } from './admin-text';

/** /admin: how many accounts, how well protected, and what happened this week. Every figure opens its list. */
@Component({
  selector: 'mtr-admin-overview-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AdminMessagesComponent],
  templateUrl: './overview.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './admin.css'],
})
export class AdminOverviewPage extends AdminOverviewController {
  protected readonly groups = EVENT_GROUPS;
  protected readonly group = signal('');
  protected readonly ago = ago;
  protected readonly atTime = atTime;
  protected readonly eventLabel = labelSecurityEvent;
  protected readonly outcomeText = outcomeText;
  protected readonly isRefusal = isRefusal;

  protected readonly shares = computed(() => {
    const u = this.data()?.users;
    if (!u) return [];
    return [
      { status: 'ACTIVE' as const, label: 'Actifs', count: u.active },
      { status: 'PENDING_VERIFICATION' as const, label: 'En attente', count: u.pending },
      { status: 'SUSPENDED' as const, label: 'Suspendus', count: u.suspended },
      { status: 'DEACTIVATED' as const, label: 'Désactivés', count: u.deactivated },
    ].map((s) => ({ ...s, title: STATUS_LABEL[s.status] }));
  });
  protected readonly protections = computed(() => {
    const u = this.data()?.users;
    if (!u) return [];
    const share = (n: number) => (u.total ? n / u.total : 0);
    return [
      { label: 'Adresse vérifiée', count: u.verified, width: share(u.verified) },
      { label: 'Connexion en deux étapes', count: u.mfaEnabled, width: share(u.mfaEnabled) },
    ].map((p) => ({ ...p, text: `${p.count} sur ${u.total} (${formatPercent(p.width, { digits: 0 })})` }));
  });
  protected readonly week = computed(() => {
    const items = this.data()?.eventTotals.items ?? [];
    const events = EVENT_GROUPS.find((g) => g.title === this.group())?.events;
    const shown = events ? items.filter((i) => i.eventType in events) : items;
    const max = Math.max(1, ...shown.map((i) => i.count));
    return shown.map((i) => ({ ...i, label: labelSecurityEvent(i.eventType), refused: isRefusal(i.outcome), width: (i.count / max) * 100 }));
  });
}
