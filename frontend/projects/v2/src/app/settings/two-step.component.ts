import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import { MfaEnrollmentController } from '@pif/settings/security/mfa-enrollment.controller';
import { ConfirmDialogComponent } from '@pif/shared/confirm-dialog.component';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { PasswordFieldComponent } from '@pif/shared/fields/password-field.component';
import { StepUpFieldsComponent } from '@pif/shared/fields/step-up-fields.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';

/** Second factor: secret to add to an authenticator application, six-digit code, recovery codes shown once. */
@Component({
  selector: 'mtr-two-step',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormErrorComponent, FormSuccessComponent, FormFieldComponent, PasswordFieldComponent, StepUpFieldsComponent, ConfirmDialogComponent],
  host: { style: 'display: contents' },
  templateUrl: './two-step.component.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './settings.css'],
})
export class TwoStepComponent extends MfaEnrollmentController {
  protected readonly copied = signal<string | null>(null);
  /** Groups of four: easier to type on a phone. */
  protected readonly readableSecret = computed(() => this.secret()?.match(/.{1,4}/g)?.join(' ') ?? null);

  protected async copy(what: 'secret' | 'codes', value: string): Promise<void> {
    try {
      await navigator.clipboard.writeText(value);
      this.copied.set(what);
    } catch {
      this.copied.set(null);
      this.error.set('Copie refusée par le navigateur : recopiez à la main.');
    }
  }
}
