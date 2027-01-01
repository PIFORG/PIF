import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { labelSecurityEvent } from '@pif/admin/admin-security-labels';
import { AdminUserDetailController } from '@pif/admin/user-detail/admin-user-detail.controller';
import type { UserRole, UserStatus } from '@pif/core/api/types';
import { ConfirmDialogComponent } from '@pif/shared/confirm-dialog.component';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { StepUpFieldsComponent } from '@pif/shared/fields/step-up-fields.component';
import { ago, atTime, onDay } from '../settings/when';
import { AdminMessagesComponent } from './admin-messages.component';
import { STATUS_LABEL, isRefusal } from './admin-text';

/** /admin/users/:id: one account, its status and its role. Every decision is confirmed and written to the audit log. */
@Component({
  selector: 'mtr-admin-user-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ConfirmDialogComponent, FormFieldComponent, StepUpFieldsComponent, AdminMessagesComponent],
  host: { class: 'k-forms' },
  templateUrl: './user.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', '../settings/settings.css', './admin.css'],
})
export class AdminUserPage extends AdminUserDetailController {
  protected readonly choices: { id: UserStatus; label: string; hint: string }[] = [
    { id: 'ACTIVE', label: 'Actif', hint: 'La personne se connecte et joue.' },
    { id: 'SUSPENDED', label: 'Suspendu', hint: 'Connexion bloquée, sessions fermées ; vous pouvez lever la mesure.' },
    { id: 'DEACTIVATED', label: 'Désactivé', hint: 'Compte mis de côté, sessions fermées ; vous pouvez le rouvrir.' },
  ];
  protected readonly roles = Object.keys(this.roleLabels) as UserRole[];
  protected readonly statusName = computed(() => STATUS_LABEL[this.user()?.status ?? 'ACTIVE']);
  protected readonly initials = computed(() => {
    const u = this.user();
    return u ? `${u.firstName[0] ?? ''}${u.lastName[0] ?? ''}`.toUpperCase() : '';
  });
  protected readonly ago = ago;
  protected readonly atTime = atTime;
  protected readonly onDay = onDay;
  protected readonly eventLabel = labelSecurityEvent;
  protected readonly isRefusal = isRefusal;
}
