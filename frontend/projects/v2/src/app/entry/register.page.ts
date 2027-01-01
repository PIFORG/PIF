import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { RegisterController } from '@pif/auth/register/register.controller';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { PasswordFieldComponent } from '@pif/shared/fields/password-field.component';
import { PasswordStrengthHintComponent } from '@pif/shared/fields/password-strength-hint.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { EntryFrameComponent } from './entry-frame.component';

/** /register: account creation, with what becomes of the data given (loi 2004-63, art. 31). */
@Component({
  selector: 'mtr-register-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    EntryFrameComponent,
    FormErrorComponent,
    FormSuccessComponent,
    FormFieldComponent,
    PasswordFieldComponent,
    PasswordStrengthHintComponent,
  ],
  templateUrl: './register.page.html',
})
export class RegisterPage extends RegisterController {}
