import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import type { AiShareExplanation } from '@pif/core/api/ai-api';
import { points, signedPercent, variableLabel } from './ai-text';
import { GapBarComponent, barBounds } from './gap-bar.component';

/** From the average forecast to this share's: what each variable adds or removes, the largest first. */
@Component({
  selector: 'mtr-share-reasons',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [GapBarComponent],
  template: `
    <dl>
      <div class="end">
        <dt>Titre moyen</dt>
        <dd class="num">{{ pct(why().baseline) }}</dd>
      </div>
      @for (s of steps(); track s.feature) {
        <div>
          <dt>{{ s.label }}</dt>
          <dd class="num" [class.up]="s.contribution > 0" [class.down]="s.contribution < 0">{{ s.text }}</dd>
          <mtr-gap-bar [value]="s.contribution" [from]="s.from" [low]="bounds().low" [high]="bounds().high" />
        </div>
      }
      <div class="end">
        <dt>Prévision</dt>
        <dd class="num">{{ pct(why().prediction) }}</dd>
      </div>
    </dl>
  `,
  styles: `
    dl {
      display: grid;
      gap: 10px;
    }
    div {
      display: grid;
      grid-template-columns: minmax(0, 1fr) auto;
      gap: 2px 12px;
    }
    mtr-gap-bar {
      grid-column: 1 / -1;
    }
    dt {
      color: var(--k-text-2);
    }
    .end dd {
      font-weight: 600;
    }
    .end:last-child {
      padding-top: 10px;
      border-top: 1px dashed var(--k-line);
    }
  `,
})
export class ShareReasonsComponent {
  readonly why = input.required<AiShareExplanation>();
  protected readonly pct = (v: number) => signedPercent(v, 3);

  protected readonly steps = computed(() => {
    const e = this.why();
    let total = e.baseline;
    return [...e.variables]
      .sort((a, b) => Math.abs(b.contribution) - Math.abs(a.contribution))
      .map((v) => {
        const from = total;
        total += v.contribution;
        return { feature: v.feature, label: variableLabel(v.feature), contribution: v.contribution, from, text: points(v.contribution, 3) };
      });
  });
  protected readonly bounds = computed(() => barBounds([this.why().baseline, ...this.steps().map((s) => s.from + s.contribution)]));
}
