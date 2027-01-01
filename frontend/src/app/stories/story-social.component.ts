import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { hasErrorCode } from '../core/api/errors';
import { ApiError } from '../core/api/types';
import type { StoryCharacter } from '../core/api/learning-api';
import {
  StoriesApi,
  type StoryComment,
  type StoryVote,
  type StoryVoteCounts,
} from '../core/api/stories-api';
import { CHARACTER_NAME } from './story-characters';

const BODY_MAX = 500;

function relativeTime(iso: string, now = Date.now()): string {
  const ms = now - new Date(iso).getTime();
  if (!Number.isFinite(ms) || ms < 45_000) return "à l'instant";
  const min = Math.floor(ms / 60_000);
  if (min < 60) return `il y a ${min} min`;
  const h = Math.floor(min / 60);
  if (h < 24) return `il y a ${h} h`;
  const d = Math.floor(h / 24);
  return `il y a ${d} j`;
}

function formatCount(n: number): string {
  if (n < 1000) return String(n);
  const k = n / 1000;
  return `${k >= 10 ? Math.round(k) : k.toFixed(1).replace(/\.0$/, '').replace('.', ',')} k`;
}

/**
 * TikTok-style like / comment rail overlaid on the immersive FinStories stage,
 * with a glass bottom sheet for A/B votes and moderated comments.
 */
@Component({
  selector: 'mtr-story-social',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  template: `
    <aside
      class="st-rail"
      [attr.aria-label]="'Réactions · ' + characterName()"
      (wheel)="stop($event)"
    >
      <button
        type="button"
        class="st-railBtn"
        [attr.data-liked]="liked() ? 'true' : null"
        [attr.data-pop]="heartPop() ? 'true' : null"
        [attr.aria-pressed]="liked()"
        [attr.aria-label]="liked() ? 'Retirer le j’aime' : 'J’aime'"
        [disabled]="likeBusy()"
        (click)="onToggleLike()"
      >
        <svg class="st-heart" viewBox="0 0 24 24" width="28" height="28" aria-hidden="true" focusable="false">
          <path
            [attr.fill]="liked() ? 'currentColor' : 'none'"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linecap="round"
            stroke-linejoin="round"
            d="M12 20.2l-1.45-1.32C5.4 14.1 2 11.05 2 7.5 2 4.74 4.24 2.5 7 2.5c1.74 0 3.41.81 4.5 2.09C12.59 3.31 14.26 2.5 16 2.5c2.76 0 5 2.24 5 5 0 3.55-3.4 6.6-8.55 11.38L12 20.2z"
          />
        </svg>
      </button>
      <span class="st-railCount" aria-live="polite">{{ formatCount(likeCount()) }}</span>

      <button
        type="button"
        class="st-railBtn"
        #commentsButton
        aria-label="Ouvrir les commentaires"
        [attr.aria-expanded]="sheetOpen()"
        (click)="openSheet()"
      >
        <svg viewBox="0 0 24 24" width="24" height="24" fill="none" aria-hidden="true" focusable="false">
          <path
            d="M5 5.5h14a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5H10l-4.2 3.2V16.5H5A1.5 1.5 0 0 1 3.5 15V7A1.5 1.5 0 0 1 5 5.5z"
            stroke="currentColor"
            stroke-width="1.8"
            stroke-linejoin="round"
          />
        </svg>
      </button>
      <span class="st-railCount">{{ formatCount(commentCount()) }}</span>
    </aside>

    @if (sheetOpen()) {
      <button
        type="button"
        class="st-sheetScrim"
        tabindex="-1"
        aria-label="Fermer les commentaires"
        (click)="closeSheet()"
        (pointerdown)="stop($event)"
      ></button>
      <section
        #sheet
        class="st-sheet"
        role="dialog"
        aria-modal="true"
        aria-labelledby="st-sheet-title"
        tabindex="-1"
        (keydown)="onSheetKey($event)"
        (pointerdown)="stop($event)"
        (pointerup)="stop($event)"
        (click)="stop($event)"
        (touchstart)="stop($event)"
        (wheel)="stop($event)"
      >
        <div class="st-sheetHandle" aria-hidden="true"></div>
        <header class="st-sheetHead">
          <h2 id="st-sheet-title">Commentaires <span class="st-sheetCount">{{ commentCount() }}</span></h2>
          <button type="button" class="st-sheetClose" aria-label="Fermer les commentaires" (click)="closeSheet()">
            <svg viewBox="0 0 20 20" width="18" height="18" fill="none" aria-hidden="true">
              <path d="M5 5l10 10M15 5L5 15" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />
            </svg>
          </button>
        </header>

        <p class="st-voteAsk" id="st-vote-ask">Quel chemin auriez-vous pris ?</p>
        <div class="st-voteSeg" role="group" aria-labelledby="st-vote-ask">
          <button
            type="button"
            class="st-votePill"
            data-vote="A"
            [attr.aria-pressed]="selectedVote() === 'A'"
            [attr.data-on]="selectedVote() === 'A' ? 'true' : null"
            (click)="selectVote('A')"
          >
            <span class="st-voteLetter" aria-hidden="true">A</span>
            <span>Vote A</span>
          </button>
          <button
            type="button"
            class="st-votePill"
            data-vote="B"
            [attr.aria-pressed]="selectedVote() === 'B'"
            [attr.data-on]="selectedVote() === 'B' ? 'true' : null"
            (click)="selectVote('B')"
          >
            <span class="st-voteLetter" aria-hidden="true">B</span>
            <span>Vote B</span>
          </button>
        </div>

        <div class="st-tally" role="group" aria-label="Répartition des votes A et B">
          <div class="st-tallyTrack" aria-hidden="true">
            <span class="st-tallyA" [style.width.%]="pctA()"></span>
            <span class="st-tallyB" [style.width.%]="pctB()"></span>
          </div>
          <p class="st-tallyLabels">
            <span data-vote="A">A · {{ pctA() }} %</span>
            <span class="st-tallyMeta">{{ voteTotal() === 0 ? 'Aucun vote pour l’instant' : voteTotal() + ' vote' + (voteTotal() === 1 ? '' : 's') }}</span>
            <span data-vote="B">B · {{ pctB() }} %</span>
          </p>
        </div>

        <div class="st-commentList" role="list">
          @if (loading()) {
            <p class="st-commentEmpty">Chargement…</p>
          } @else if (comments().length === 0) {
            <p class="st-commentEmpty">Soyez le premier à commenter — et à voter A ou B.</p>
          } @else {
            @for (c of comments(); track c.id) {
              <article class="st-comment" role="listitem">
                <div class="st-commentTop">
                  <span class="st-commentAuthor">{{ c.authorFirstName }}</span>
                  @if (c.vote) {
                    <span class="st-voteChip" [attr.data-vote]="c.vote">{{ c.vote }}</span>
                  }
                  <time class="st-commentTime" [attr.datetime]="c.createdAt">{{ relTime(c.createdAt) }}</time>
                </div>
                <p class="st-commentBody">{{ c.body }}</p>
              </article>
            }
          }
        </div>

        <form class="st-composer" (submit)="onSubmit($event)">
          @if (composerError(); as err) {
            <p class="st-composerMsg" data-tone="error" role="alert">{{ err }}</p>
          }
          @if (composerHint(); as hint) {
            <p class="st-composerMsg" data-tone="info" role="status"><strong>En modération</strong> — {{ hint }}</p>
          }
          @if (selectedVote(); as vote) {
            <p class="st-composerVote" [attr.data-vote]="vote">Votre vote {{ vote }} sera envoyé avec ce commentaire.</p>
          }
          <label class="sr-only" for="st-comment-input">Votre commentaire</label>
          <textarea
            #composer
            id="st-comment-input"
            class="st-composerInput"
            rows="2"
            [attr.maxlength]="bodyMax"
            [value]="draft()"
            [disabled]="posting()"
            placeholder="Écrire un commentaire…"
            (input)="onDraft($event)"
            (keydown.enter)="onEnter($event)"
          ></textarea>
          <div class="st-composerBar">
            <span class="st-composerCount" [attr.data-warn]="draft().length > bodyMax - 40 ? 'true' : null">
              {{ draft().length }}/{{ bodyMax }}
            </span>
            <button
              type="submit"
              class="st-composerSend"
              [disabled]="posting() || !canPost()"
              aria-label="Envoyer le commentaire"
            >
              Envoyer
            </button>
          </div>
        </form>
      </section>
    }
  `,
})
export class StorySocialComponent {
  private readonly api = inject(StoriesApi);
  private readonly destroyRef = inject(DestroyRef);

  readonly slug = input.required<string>();
  /** Character of the story, named in the rail's label. */
  readonly character = input<StoryCharacter>('INES');

  protected readonly bodyMax = BODY_MAX;
  protected readonly formatCount = formatCount;
  protected readonly relTime = relativeTime;

  protected readonly liked = signal(false);
  protected readonly likeCount = signal(0);
  protected readonly comments = signal<StoryComment[]>([]);
  protected readonly voteCounts = signal<StoryVoteCounts>({ A: 0, B: 0 });
  protected readonly myVote = signal<StoryVote | null>(null);
  protected readonly selectedVote = signal<StoryVote | null>(null);
  protected readonly sheetOpen = signal(false);
  protected readonly loading = signal(false);
  protected readonly likeBusy = signal(false);
  protected readonly posting = signal(false);
  protected readonly draft = signal('');
  protected readonly composerError = signal<string | null>(null);
  protected readonly composerHint = signal<string | null>(null);
  protected readonly heartPop = signal(false);

  private readonly sheetEl = viewChild<ElementRef<HTMLElement>>('sheet');
  private readonly composerEl = viewChild<ElementRef<HTMLTextAreaElement>>('composer');
  private readonly commentsButton = viewChild<ElementRef<HTMLButtonElement>>('commentsButton');
  private popTimer: ReturnType<typeof setTimeout> | null = null;
  private hintTimer: ReturnType<typeof setTimeout> | null = null;
  private loadedSlug: string | null = null;
  private destroyed = false;

  protected readonly characterName = computed(() => CHARACTER_NAME[this.character()]);
  protected readonly commentCount = computed(() => this.comments().length);
  protected readonly voteTotal = computed(() => this.voteCounts().A + this.voteCounts().B);
  protected readonly pctA = computed(() => {
    const t = this.voteTotal();
    if (t === 0) return 0;
    return Math.round((this.voteCounts().A / t) * 100);
  });
  protected readonly pctB = computed(() => {
    const t = this.voteTotal();
    if (t === 0) return 0;
    return 100 - this.pctA();
  });
  protected readonly canPost = computed(() => this.draft().trim().length > 0 && this.draft().trim().length <= BODY_MAX);

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.destroyed = true;
      if (this.popTimer) clearTimeout(this.popTimer);
      if (this.hintTimer) clearTimeout(this.hintTimer);
    });

    effect(() => {
      const slug = this.slug();
      untracked(() => void this.bootstrap(slug));
    });

    effect((onCleanup) => {
      if (!this.sheetOpen()) return;
      const onDocKey = (e: KeyboardEvent) => {
        if (e.key !== 'Escape') return;
        e.preventDefault();
        e.stopPropagation();
        this.closeSheet();
      };
      document.addEventListener('keydown', onDocKey, true);
      onCleanup(() => document.removeEventListener('keydown', onDocKey, true));
      void Promise.resolve().then(() => {
        if (!this.sheetOpen()) return;
        this.sheetEl()?.nativeElement.focus({ preventScroll: true });
      });
    });
  }

  protected stop(e: Event): void {
    e.stopPropagation();
  }

  protected selectVote(vote: StoryVote): void {
    this.selectedVote.update((v) => (v === vote ? null : vote));
  }

  protected openSheet(): void {
    this.sheetOpen.set(true);
    this.composerError.set(null);
    void this.refreshComments();
  }

  protected closeSheet(): void {
    this.sheetOpen.set(false);
    this.composerError.set(null);
    // Focus goes back to the button that opened the sheet.
    this.commentsButton()?.nativeElement.focus({ preventScroll: true });
  }

  protected onSheetKey(e: KeyboardEvent): void {
    if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      this.closeSheet();
      return;
    }
    if (e.key !== 'Tab') return;
    const root = this.sheetEl()?.nativeElement;
    if (!root) return;
    const focusable = Array.from(
      root.querySelectorAll<HTMLElement>('button:not([disabled]), textarea:not([disabled])'),
    );
    if (focusable.length === 0) return;
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    const active = document.activeElement as HTMLElement | null;
    if (e.shiftKey && active === first) {
      e.preventDefault();
      last.focus();
    } else if (!e.shiftKey && active === last) {
      e.preventDefault();
      first.focus();
    }
  }

  protected onDraft(e: Event): void {
    const value = (e.target as HTMLTextAreaElement).value.slice(0, BODY_MAX);
    this.draft.set(value);
    this.composerError.set(null);
  }

  protected onEnter(e: Event): void {
    const ke = e as KeyboardEvent;
    if (ke.shiftKey) return;
    ke.preventDefault();
    void this.submitComment();
  }

  protected onSubmit(e: Event): void {
    e.preventDefault();
    void this.submitComment();
  }

  protected async onToggleLike(): Promise<void> {
    if (this.likeBusy()) return;
    this.likeBusy.set(true);
    const prevLiked = this.liked();
    const prevCount = this.likeCount();
    this.liked.set(!prevLiked);
    this.likeCount.set(Math.max(0, prevCount + (prevLiked ? -1 : 1)));
    this.pulseHeart();
    try {
      const res = await this.api.toggleLike(this.slug());
      if (this.destroyed) return;
      this.liked.set(res.liked);
      this.likeCount.set(res.likeCount);
    } catch {
      if (this.destroyed) return;
      this.liked.set(prevLiked);
      this.likeCount.set(prevCount);
    } finally {
      if (!this.destroyed) this.likeBusy.set(false);
    }
  }

  private async bootstrap(slug: string): Promise<void> {
    if (this.loadedSlug === slug) return;
    this.loadedSlug = slug;
    this.sheetOpen.set(false);
    this.draft.set('');
    this.composerError.set(null);
    this.composerHint.set(null);
    this.loading.set(true);
    try {
      const social = await this.api.social(slug);
      if (this.destroyed || this.loadedSlug !== slug) return;
      this.applySocial(social);
    } catch {
      if (this.destroyed || this.loadedSlug !== slug) return;
      this.liked.set(false);
      this.likeCount.set(0);
      this.comments.set([]);
      this.voteCounts.set({ A: 0, B: 0 });
      this.myVote.set(null);
      this.selectedVote.set(null);
    } finally {
      if (!this.destroyed && this.loadedSlug === slug) this.loading.set(false);
    }
  }

  private applySocial(social: {
    likeCount: number;
    likedByMe: boolean;
    comments: StoryComment[];
    voteCounts: StoryVoteCounts;
    myVote: StoryVote | null;
  }): void {
    this.liked.set(social.likedByMe);
    this.likeCount.set(social.likeCount);
    this.comments.set(social.comments);
    this.voteCounts.set({ A: social.voteCounts.A ?? 0, B: social.voteCounts.B ?? 0 });
    this.myVote.set(social.myVote);
    this.selectedVote.set(social.myVote);
  }

  private async refreshComments(): Promise<void> {
    try {
      const { comments } = await this.api.comments(this.slug());
      if (!this.destroyed) this.comments.set(comments);
    } catch {
      // Keep the bootstrap list.
    }
  }

  private async submitComment(): Promise<void> {
    const body = this.draft().trim();
    if (!body || body.length > BODY_MAX || this.posting()) return;
    this.posting.set(true);
    this.composerError.set(null);
    this.composerHint.set(null);
    const vote = this.selectedVote() ?? undefined;
    try {
      const res = await this.api.postComment(this.slug(), vote ? { body, vote } : { body });
      if (this.destroyed) return;
      if (res.status === 'FLAGGED') {
        // Hidden until a moderator approves it; the API explains why.
        this.composerHint.set(res.message || 'Votre commentaire sera visible après validation.');
        this.draft.set('');
        this.scheduleHintClear();
        if (vote) {
          this.myVote.set(vote);
          this.voteCounts.update((c) => ({
            A: c.A + (vote === 'A' ? 1 : 0),
            B: c.B + (vote === 'B' ? 1 : 0),
          }));
        }
      } else {
        this.draft.set('');
        this.comments.update((list) => [
          {
            id: res.id,
            body: res.body,
            vote: res.vote,
            createdAt: res.createdAt,
            authorFirstName: res.authorFirstName,
          },
          ...list,
        ]);
        if (res.vote === 'A' || res.vote === 'B') {
          this.myVote.set(res.vote);
          this.voteCounts.update((c) => ({
            A: c.A + (res.vote === 'A' ? 1 : 0),
            B: c.B + (res.vote === 'B' ? 1 : 0),
          }));
        }
      }
    } catch (err) {
      if (this.destroyed) return;
      if (hasErrorCode(err, 'COMMENT_REJECTED')) {
        // The draft stays so it can be reworded.
        this.composerError.set(
          err instanceof ApiError && err.message
            ? err.message
            : 'Ce commentaire a été rejeté car il contient un langage inapproprié.',
        );
      } else {
        this.composerError.set('Impossible d’envoyer. Réessayez.');
      }
    } finally {
      if (!this.destroyed) {
        this.posting.set(false);
        queueMicrotask(() => this.composerEl()?.nativeElement.focus());
      }
    }
  }

  private pulseHeart(): void {
    this.heartPop.set(true);
    if (this.popTimer) clearTimeout(this.popTimer);
    this.popTimer = setTimeout(() => {
      this.heartPop.set(false);
      this.popTimer = null;
    }, 420);
  }

  private scheduleHintClear(): void {
    if (this.hintTimer) clearTimeout(this.hintTimer);
    this.hintTimer = setTimeout(() => {
      this.composerHint.set(null);
      this.hintTimer = null;
    }, 8000);
  }
}
