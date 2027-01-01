import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ConfirmDialogComponent } from '../../shared/confirm-dialog.component';
import { FormFieldComponent } from '../../shared/fields/form-field.component';
import { PasswordFieldComponent } from '../../shared/fields/password-field.component';
import { StepUpFieldsComponent } from '../../shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { MfaEnrollmentComponent } from './mfa-enrollment.component';
import { RouterLink } from '@angular/router';
import { SecurityController } from './security.controller';

@Component({
  selector: 'mtr-security-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    FormErrorComponent,
    FormSuccessComponent,
    FormFieldComponent,
    PasswordFieldComponent,
    StepUpFieldsComponent,
    ConfirmDialogComponent,
    MfaEnrollmentComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './security.page.html',
})
export class SecurityPage extends SecurityController {}
