import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormFieldComponent } from '../../shared/fields/form-field.component';
import { PasswordFieldComponent } from '../../shared/fields/password-field.component';
import { PasswordStrengthHintComponent } from '../../shared/fields/password-strength-hint.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { RegisterController } from './register.controller';

@Component({
  selector: 'mtr-register-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    AuthLayoutComponent,
    FormErrorComponent,
    FormSuccessComponent,
    FormFieldComponent,
    PasswordFieldComponent,
    PasswordStrengthHintComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './register.page.html',
})
export class RegisterPage extends RegisterController {}
