import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ConfirmDialogComponent } from '../../shared/confirm-dialog.component';
import { StepUpFieldsComponent } from '../../shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { SessionCardComponent } from './session-card.component';
import { SessionsController } from './sessions.controller';

@Component({
  selector: 'mtr-sessions-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormErrorComponent, FormSuccessComponent, SessionCardComponent, ConfirmDialogComponent, StepUpFieldsComponent],
  host: { style: 'display: contents' },
  templateUrl: './sessions.page.html',
})
export class SessionsPage extends SessionsController {}
