import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { RoomsController } from './rooms.controller';

@Component({
  selector: 'mtr-rooms-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...WORKSPACE_PRIMITIVES, FormsModule, RouterLink],
  host: { style: 'display: contents' },
  templateUrl: './rooms.page.html',
  styleUrl: './rooms.page.css',
})
export class RoomsPage extends RoomsController {}
