import { ChangeDetectionStrategy, Component } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { WORKSPACE_PRIMITIVES } from '../../shared/workspace/workspace.components';
import { AdminPlatformController } from './admin-platform.controller';

@Component({
  selector: 'mtr-admin-platform-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...WORKSPACE_PRIMITIVES, FormsModule, DatePipe],
  host: { style: 'display: contents' },
  templateUrl: './admin-platform.page.html',
})
export class AdminPlatformPage extends AdminPlatformController {}
