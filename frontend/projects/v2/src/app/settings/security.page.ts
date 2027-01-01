import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { SecurityController } from '@pif/settings/security/security.controller';
import { ConfirmDialogComponent } from '@pif/shared/confirm-dialog.component';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { PasswordFieldComponent } from '@pif/shared/fields/password-field.component';
import { PasswordStrengthHintComponent } from '@pif/shared/fields/password-strength-hint.component';
import { StepUpFieldsComponent } from '@pif/shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { TwoStepComponent } from './two-step.component';
import { ago } from './when';

/** /settings/security: password, second factor, address, personal data, closing of the account. */
@Component({
  selector: 'mtr-security-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    NgTemplateOutlet,
    RouterLink,
    IconComponent,
    FormErrorComponent,
    FormSuccessComponent,
    FormFieldComponent,
    PasswordFieldComponent,
    PasswordStrengthHintComponent,
    StepUpFieldsComponent,
    ConfirmDialogComponent,
    TwoStepComponent,
  ],
  host: { class: 'k-forms' },
  templateUrl: './security.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
})
export class SecurityPage extends SecurityController {
  protected readonly lastSeen = computed(() => ago(this.user()?.lastLoginAt));
  /** Said while typing, before the form is sent. */
  protected readonly match = computed(() => {
    const { newPassword, confirmPassword } = this.passwordForm.values();
    return confirmPassword ? newPassword === confirmPassword : null;
  });
}
