import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ConfirmDialogComponent } from '../../shared/confirm-dialog.component';
import { FormFieldComponent } from '../../shared/fields/form-field.component';
import { PasswordFieldComponent } from '../../shared/fields/password-field.component';
import { StepUpFieldsComponent } from '../../shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { MfaEnrollmentController } from './mfa-enrollment.controller';

/**
 * Authenticator enrolment: QR/otpauth link, code confirmation and one-time display of the recovery codes.
 */
@Component({
  selector: 'mtr-mfa-enrollment',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    FormErrorComponent,
    FormSuccessComponent,
    FormFieldComponent,
    PasswordFieldComponent,
    StepUpFieldsComponent,
    ConfirmDialogComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './mfa-enrollment.component.html',
})
export class MfaEnrollmentComponent extends MfaEnrollmentController {}
