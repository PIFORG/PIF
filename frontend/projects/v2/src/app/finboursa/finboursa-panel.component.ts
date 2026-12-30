import { ChangeDetectionStrategy, Component, computed, effect, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd } from '@angular/router';
import { filter } from 'rxjs';
import type { EchoAlert } from '@pif/core/echo/echo-api';
import { EchoAvatar3dComponent } from '@pif/echo/echo-avatar-3d.component';
import { EchoPanelController, type EchoTurn } from '@pif/echo/echo-panel.controller';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { findSection, isTabActive } from '../shell/sections';
import { AnswerCardComponent } from './answer-card.component';
import { readable, reducedMotion } from './answer-text';

/** Finboursa in the kit's look: the robot at the corner of every page, and the panel where one talks to it. */
@Component({
  selector: 'mtr-finboursa',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AnswerCardComponent, EchoAvatar3dComponent, IconComponent],
  templateUrl: './finboursa-panel.component.html',
  styleUrl: './finboursa-panel.component.css',
})
export class FinboursaPanelComponent extends EchoPanelController {
  protected readonly readable = readable;
  /** Wider panel, for charts and simulators. */
  protected readonly wide = signal(false);
  protected readonly past = signal(false);
  /** Erasing everything is asked twice. */
  protected readonly erasing = signal(false);
  protected readonly bars = [0.45, 0.8, 1, 0.7, 0.4];

  private readonly moved = toSignal(this.router.events.pipe(filter((e) => e instanceof NavigationEnd)));

  /** The page as the new menu names it. */
  protected override readonly moduleLabel = computed(() => {
    this.moved();
    const path = this.ctx.path();
    const section = findSection(path);
    const tab = section?.tabs.find((t) => isTabActive(t, path));
    if (!section || !tab || section.tabs.length === 1) return section?.label ?? 'Espace investisseur';
    return `${section.label} › ${tab.label}`;
  });

  protected readonly state = computed(() => {
    if (this.voice.listen() === 'listening') return 'Je vous écoute';
    if (this.voice.listen() === 'transcribing') return "J'écris ce que vous avez dit";
    if (this.busy()) return 'Je calcule';
    if (this.voice.speaking()) return 'Je vous réponds';
    return 'À votre écoute';
  });

  constructor() {
    super();
    // A new question goes to the top of the conversation: its answer then unfolds under it, without moving.
    effect(() => {
      if (!this.turns().length) return;
      untracked(() => this.showAnswer());
    });
    // Leaving the conversation: what was read is shown at once on return, at the last question.
    effect(() => {
      if (this.open() && this.tab() === 'chat' && !this.past()) untracked(() => this.showAnswer());
      else this.turns.update((turns) => (turns.some((t) => t.answer && !t.past) ? turns.map((t) => (t.answer ? { ...t, past: true } : t)) : turns));
    });
  }

  protected override showAnswer(): void {
    window.setTimeout(() => {
      const log = this.log()?.nativeElement;
      const turn = log?.querySelector<HTMLElement>('.turn:last-of-type');
      if (log && turn) log.scrollTo?.({ top: turn.offsetTop - 12, behavior: reducedMotion() ? 'auto' : 'smooth' });
    }, 0);
  }

  protected togglePast(): void {
    this.past.update((v) => !v);
    if (this.past()) void this.loadHistory();
  }

  protected async reopen(id: string): Promise<void> {
    if (await this.openConversation(id)) {
      this.past.set(false);
      this.show('chat');
    }
  }

  protected startAgain(): void {
    this.newConversation();
    this.past.set(false);
    this.show('chat');
  }

  /** Puts a question back in the field, to change it. */
  protected edit(turn: EchoTurn): void {
    this.draft.set(readable(turn.question).replaceAll('\u00a0', ' '));
    this.input()?.nativeElement.focus();
  }

  /** The up arrow in an empty field brings back the last question, as in a terminal. */
  protected recall(event: Event): void {
    const last = this.turns().at(-1);
    if (this.draft() || !last) return;
    event.preventDefault();
    this.edit(last);
  }

  protected listen(turn: EchoTurn): void {
    const a = turn.answer;
    if (a) this.voice.say(readable(a.speech ?? a.answer), 'answer');
  }

  protected severityIcon(a: EchoAlert): 'info' | 'alert' {
    return a.severity === 'INFO' ? 'info' : 'alert';
  }

  protected when(iso: string): string {
    return new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }).format(new Date(iso));
  }
}
