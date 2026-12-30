import { ChangeDetectionStrategy, Component } from '@angular/core';
import { AccountStatusBadgeComponent } from '../../shared/account-status-badge.component';
import { ConfirmDialogComponent } from '../../shared/confirm-dialog.component';
import { StepUpFieldsComponent } from '../../shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { RouterLink } from '@angular/router';
import { AdminUserDetailController } from './admin-user-detail.controller';

@Component({
  selector: 'mtr-admin-user-detail-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    FormErrorComponent,
    FormSuccessComponent,
    AccountStatusBadgeComponent,
    ConfirmDialogComponent,
    StepUpFieldsComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './admin-user-detail.page.html',
})
export class AdminUserDetailPage extends AdminUserDetailController {}
