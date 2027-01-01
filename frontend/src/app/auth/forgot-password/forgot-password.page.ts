import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormFieldComponent } from '../../shared/fields/form-field.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { ForgotPasswordController } from './forgot-password.controller';

@Component({
  selector: 'mtr-forgot-password-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AuthLayoutComponent, FormErrorComponent, FormSuccessComponent, FormFieldComponent],
  host: { style: 'display: contents' },
  templateUrl: './forgot-password.page.html',
})
export class ForgotPasswordPage extends ForgotPasswordController {}
