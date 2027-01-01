import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AdminUsersController } from '@pif/admin/users/admin-users.controller';
import type { UserRole, UserStatus } from '@pif/core/api/types';
import { ago, atTime, onDay } from '../settings/when';
import { AdminMessagesComponent } from './admin-messages.component';
import { ROLE_LABEL, STATUS_LABEL } from './admin-text';

const TONE: Record<UserStatus, string> = { ACTIVE: 'ok', PENDING_VERIFICATION: 'warn', SUSPENDED: 'bad', DEACTIVATED: 'none', DELETED: 'none' };

/** /admin/users: find an account, then open it. Addresses stay masked. */
@Component({
  selector: 'mtr-admin-users-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AdminMessagesComponent],
  templateUrl: './users.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './admin.css'],
})
export class AdminUsersPage extends AdminUsersController {
  protected readonly statuses: { id: UserStatus | ''; label: string }[] = [
    { id: '', label: 'Tous' },
    { id: 'ACTIVE', label: 'Actifs' },
    { id: 'PENDING_VERIFICATION', label: 'En attente' },
    { id: 'SUSPENDED', label: 'Suspendus' },
    { id: 'DEACTIVATED', label: 'Désactivés' },
  ];
  protected readonly roles = Object.entries(ROLE_LABEL) as [UserRole, string][];
  protected readonly roleLabel = ROLE_LABEL;
  protected readonly statusLabel = STATUS_LABEL;
  protected readonly tone = TONE;
  protected readonly ago = ago;
  protected readonly atTime = atTime;
  protected readonly onDay = onDay;

  constructor() {
    super();
    const asked = inject(ActivatedRoute).snapshot.queryParamMap.get('statut') as UserStatus | null;
    if (asked && this.statuses.some((s) => s.id === asked)) this.status.set(asked);
  }
}
