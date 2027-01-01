import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { AuthLayoutComponent } from '../auth-layout/auth-layout.component';
import { ConfirmEmailChangeController } from './confirm-email-change.controller';

@Component({
  selector: 'mtr-confirm-email-change-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, AuthLayoutComponent, FormErrorComponent, FormSuccessComponent],
  host: { style: 'display: contents' },
  templateUrl: './confirm-email-change.page.html',
})
export class ConfirmEmailChangePage extends ConfirmEmailChangeController {}
