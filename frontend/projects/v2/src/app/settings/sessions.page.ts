import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import type { AuthSession } from '@pif/core/api/types';
import { describeDevice } from '@pif/core/format/device';
import { SessionsController } from '@pif/settings/sessions/sessions.controller';
import { ConfirmDialogComponent } from '@pif/shared/confirm-dialog.component';
import { StepUpFieldsComponent } from '@pif/shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { ago, atTime, onDay } from './when';

/** /settings/sessions: the devices signed in, this one first, then the most recently active. */
@Component({
  selector: 'mtr-sessions-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormErrorComponent, FormSuccessComponent, ConfirmDialogComponent, StepUpFieldsComponent],
  host: { class: 'k-forms' },
  templateUrl: './sessions.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
})
export class SessionsPage extends SessionsController {
  protected readonly ago = ago;
  protected readonly atTime = atTime;
  protected readonly onDay = onDay;
  protected readonly ordered = computed(() =>
    [...this.sessions()].sort((a, b) => Number(b.current) - Number(a.current) || b.lastSeenAt.localeCompare(a.lastSeenAt)),
  );

  protected device(s: AuthSession): string {
    return describeDevice(s.deviceLabel, s.userAgent);
  }
}
