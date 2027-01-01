import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { reducedMotion } from './answer-text';

const TICK_MS = 30;
/** The longest answer is fully written after this time: the animation must never make one wait. */
const LONGEST_MS = 1_500;

/**
 * Writes an answer word by word. The whole text is given at once to screen readers; a click shows it all, and with
 * prefers-reduced-motion there is no animation.
 */
@Component({
  selector: 'mtr-reveal-text',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (writing()) {
      <span class="sr-only">{{ text() }}</span>
      <span aria-hidden="true" class="part" (click)="finish()">{{ part() }}<i class="caret"></i></span>
    } @else {
      {{ text() }}
    }
  `,
  styles: `
    :host { display: block; font-size: 15px; line-height: 23px; white-space: pre-line; }
    .part { cursor: pointer; }
    .caret {
      display: inline-block;
      width: 7px;
      height: 15px;
      margin-left: 3px;
      vertical-align: -2px;
      border-radius: 1px;
      background: var(--k-cyan);
    }
  `,
})
export class RevealTextComponent {
  readonly text = input.required<string>();
  readonly animate = input(false);
  readonly done = output<void>();

  private readonly words = computed(() => this.text().split(/(?<=\s)/));
  private readonly shown = signal(0);
  protected readonly writing = signal(false);
  protected readonly part = computed(() => this.words().slice(0, this.shown()).join(''));

  constructor() {
    effect((onCleanup) => {
      const words = this.words();
      if (!untracked(this.animate) || reducedMotion()) {
        this.writing.set(false);
        this.done.emit();
        return;
      }
      const step = Math.max(1, Math.ceil(words.length / (LONGEST_MS / TICK_MS)));
      this.shown.set(step);
      this.writing.set(true);
      const timer = window.setInterval(() => {
        if (!untracked(this.writing)) return window.clearInterval(timer);
        this.shown.update((n) => n + step);
        if (untracked(this.shown) >= words.length) this.finish();
      }, TICK_MS);
      onCleanup(() => window.clearInterval(timer));
    });
  }

  protected finish(): void {
    if (!this.writing()) return;
    this.writing.set(false);
    this.done.emit();
  }
}
