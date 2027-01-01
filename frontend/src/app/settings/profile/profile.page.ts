import { ChangeDetectionStrategy, Component } from '@angular/core';
import { AccountStatusBadgeComponent } from '../../shared/account-status-badge.component';
import { FormErrorComponent, FormSuccessComponent } from '../../shared/form-messages.component';
import { DiagnosticCardComponent, ReferralCardComponent } from './profile-progress.components';
import { RouterLink } from '@angular/router';
import { ProfileController } from './profile.controller';

@Component({
  selector: 'mtr-profile-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    RouterLink,
    AccountStatusBadgeComponent,
    FormErrorComponent,
    FormSuccessComponent,
    DiagnosticCardComponent,
    ReferralCardComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './profile.page.html',
})
export class ProfilePage extends ProfileController {}
