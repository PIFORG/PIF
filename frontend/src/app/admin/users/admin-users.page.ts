import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormErrorComponent } from '../../shared/form-messages.component';
import { AdminUserTableComponent } from './admin-user-table.component';
import { AdminUsersController } from './admin-users.controller';

@Component({
  selector: 'mtr-admin-users-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormErrorComponent, AdminUserTableComponent],
  host: { style: 'display: contents' },
  templateUrl: './admin-users.page.html',
})
export class AdminUsersPage extends AdminUsersController {}
