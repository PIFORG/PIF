import { ChangeDetectionStrategy, Component } from '@angular/core';
import { InstrumentLabelPipe } from '../shared/instrument-label/instrument-label';
import { EchoAnswerComponent } from './echo-answer.component';
import { EchoAvatar3dComponent } from './echo-avatar-3d.component';
import { EchoPanelController } from './echo-panel.controller';

/** Finboursa launcher + contextual side panel, mounted once in the investor shell. */
@Component({
  selector: 'mtr-echo-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, EchoAnswerComponent, EchoAvatar3dComponent],
  styleUrl: './echo-panel.component.css',
  templateUrl: './echo-panel.component.html',
})
export class EchoPanelComponent extends EchoPanelController {}
