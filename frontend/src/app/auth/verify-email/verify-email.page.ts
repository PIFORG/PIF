import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { VerifyEmailController } from './verify-email.controller';

@Component({
  selector: 'mtr-verify-email-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AuthLayoutComponent, FormErrorComponent, FormSuccessComponent],
  host: { style: 'display: contents' },
  templateUrl: './verify-email.page.html',
})
export class VerifyEmailPage extends VerifyEmailController {}
