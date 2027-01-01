import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormFieldComponent } from '../../shared/fields/form-field.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { ResendVerificationController } from './resend-verification.controller';

@Component({
  selector: 'mtr-resend-verification-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AuthLayoutComponent, FormErrorComponent, FormSuccessComponent, FormFieldComponent],
  host: { style: 'display: contents' },
  templateUrl: './resend-verification.page.html',
})
export class ResendVerificationPage extends ResendVerificationController {}
