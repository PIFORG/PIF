import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormErrorComponent } from '../../shared/form-messages.component';
import { RouterLink } from '@angular/router';
import { AdminOverviewController } from './admin-overview.controller';

@Component({
  selector: 'mtr-admin-overview-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, FormErrorComponent],
  host: { style: 'display: contents' },
  templateUrl: './admin-overview.page.html',
})
export class AdminOverviewPage extends AdminOverviewController {}
