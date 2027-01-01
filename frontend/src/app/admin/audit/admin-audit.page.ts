import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormErrorComponent } from '../../shared/form-messages.component';
import { AdminAuditController } from './admin-audit.controller';

@Component({
  selector: 'mtr-admin-audit-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormErrorComponent],
  host: { style: 'display: contents' },
  templateUrl: './admin-audit.page.html',
})
export class AdminAuditPage extends AdminAuditController {}
