import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import type { ObjectiveResult, ObjectiveStatus } from '@pif/core/api/learning-api';
import { OBJECTIVE_ICON, OBJECTIVE_TEXT } from '@pif/learning/learning-parts.components';
import { IconComponent } from '@pif/shared/icon/icon.component';

const TONE: Record<ObjectiveStatus, string | null> = { PENDING: null, ON_TRACK: 'pos', AT_RISK: 'amber', MET: 'pos', NOT_MET: 'neg', FAILED: 'neg' };

/** The goals of a mission with where each one stands. */
@Component({
  selector: 'ul[mtr-goals]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [IconComponent],
  template: `
    @for (o of goals(); track o.id) {
      <li [attr.data-tone]="tone[o.status]">
        <svg mtrIcon [name]="icon[o.status]" [size]="16" />
        <div>
          <strong>{{ o.label }}{{ o.required ? '' : ' (facultatif)' }}</strong>
          <p><span class="word">{{ text[o.status] }}.</span> {{ o.detail }}</p>
        </div>
      </li>
    }
  `,
  styles: `
    :host { display: grid; gap: 16px; margin: 0; padding: 16px 24px; list-style: none; }
    li { display: grid; grid-template-columns: 16px minmax(0, 1fr); gap: 12px; color: var(--k-text-3); }
    li > div { color: var(--k-text); }
    strong { font-weight: 500; }
    p { color: var(--k-text-2); font-size: 12px; }
    [data-tone='pos'] > svg, [data-tone='pos'] .word { color: var(--k-up); }
    [data-tone='neg'] > svg, [data-tone='neg'] .word { color: var(--k-down); }
    [data-tone='amber'] > svg, [data-tone='amber'] .word { color: var(--k-amber); }
    @media (max-width: 700px) { :host { padding-inline: 12px; } }
  `,
})
export class GoalsComponent {
  readonly goals = input.required<ObjectiveResult[]>();
  protected readonly icon = OBJECTIVE_ICON;
  protected readonly text = OBJECTIVE_TEXT;
  protected readonly tone = TONE;
}

export interface Bar {
  key: string;
  label: string;
  /** Out of 100; null when nothing could be judged. */
  value: number | null;
  text: string;
  note?: string;
}

/** Names with a value out of 100 and its bar. */
@Component({
  selector: 'ul[mtr-bars]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (b of rows(); track b.key) {
      <li>
        <span>{{ b.label }}</span>
        <span class="num">{{ b.text }}</span>
        <span class="bar" aria-hidden="true"><span [style.width.%]="b.width"></span></span>
        @if (b.note) {
          <span class="faint">{{ b.note }}</span>
        }
      </li>
    }
  `,
  styles: `
    :host { display: grid; gap: 16px; margin: 0; padding: 16px 24px; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 6px 12px; }
    .bar { grid-column: 1 / -1; height: 4px; border-radius: 4px; background: var(--k-field); }
    .bar span { display: block; height: 100%; border-radius: 4px; background: var(--k-blue); }
    .faint { grid-column: 1 / -1; }
    @media (max-width: 700px) { :host { padding-inline: 12px; } }
  `,
})
export class BarsComponent {
  readonly bars = input.required<Bar[]>();
  protected readonly rows = computed(() => this.bars().map((b) => ({ ...b, width: Math.max(0, Math.min(100, b.value ?? 0)) })));
}
