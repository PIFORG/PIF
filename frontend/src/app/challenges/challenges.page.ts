import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ChallengesController } from './challenges.controller';

@Component({
  selector: 'mtr-challenges-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  templateUrl: './challenges.page.html',
})
export class ChallengesPage extends ChallengesController {}
