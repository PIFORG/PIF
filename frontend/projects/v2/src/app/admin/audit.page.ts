import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EVENT_GROUPS } from '@pif/admin/admin-security-labels';
import { AdminAuditController, type AuditFilters } from '@pif/admin/audit/admin-audit.controller';
import { AuthService } from '@pif/core/auth/auth.service';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { atTime } from '../settings/when';
import { AdminMessagesComponent } from './admin-messages.component';
import { contextHint, contextLines, isRefusal, shortId } from './admin-text';

const OUTCOMES: AuditFilters['outcome'][] = ['SUCCESS', 'FAILURE', 'DENIED'];

/** /admin/audit: who did what, when, and through which session. The log itself refuses any change. */
@Component({
  selector: 'mtr-admin-audit-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, AdminMessagesComponent],
  templateUrl: './audit.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './admin.css'],
})
export class AdminAuditPage extends AdminAuditController {
  private readonly auth = inject(AuthService);
  protected readonly groups = EVENT_GROUPS.map((g) => ({ title: g.title, events: Object.entries(g.events) }));
  protected readonly shortcuts: { label: string; eventType: string }[] = [
    { label: 'Tout', eventType: '' },
    { label: "Mouvements d'argent", eventType: 'CASH_MOVEMENT' },
    { label: "Refus d'argent", eventType: 'CASH_MOVEMENT_REFUSED' },
    { label: 'Échecs de connexion', eventType: 'LOGIN_FAILURE' },
    { label: 'Données consultées', eventType: 'PII_VIEW' },
    { label: 'Rôles modifiés', eventType: 'ADMIN_ROLE_CHANGE' },
  ];
  protected readonly opened = signal<string | null>(null);
  protected readonly rows = computed(() =>
    (this.data()?.items ?? []).map((e) => ({ ...e, hint: contextHint(e.context), lines: contextLines(e.context), refused: isRefusal(e.outcome) })),
  );
  /** Only the administrator may open an account: the auditor reads the log alone. */
  protected readonly canOpenAccounts = computed(() => this.auth.user()?.role === 'ADMIN');
  protected readonly atTime = atTime;
  protected readonly shortId = shortId;

  constructor() {
    super();
    const asked = inject(ActivatedRoute).snapshot.queryParamMap;
    const outcome = asked.get('resultat') as AuditFilters['outcome'];
    if (asked.keys.length) {
      this.show({
        eventType: asked.get('type') ?? '',
        subjectUserId: asked.get('compte') ?? '',
        outcome: OUTCOMES.includes(outcome) ? outcome : '',
      });
    }
  }

  protected toggle(id: string): void {
    this.opened.update((open) => (open === id ? null : id));
  }
}
