import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { PasswordFieldComponent } from '../../shared/fields/password-field.component';
import { PasswordStrengthHintComponent } from '../../shared/fields/password-strength-hint.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { ResetPasswordController } from './reset-password.controller';

@Component({
  selector: 'mtr-reset-password-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    AuthLayoutComponent,
    FormErrorComponent,
    FormSuccessComponent,
    PasswordFieldComponent,
    PasswordStrengthHintComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './reset-password.page.html',
})
export class ResetPasswordPage extends ResetPasswordController {}
