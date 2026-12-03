import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import '../../styles/lazy-stories';
import { describeApiError } from '../core/api/errors';
import { COMPETENCY_LABEL, LEVEL_LABEL } from '../core/api/learning-api';
import { StoriesApi, type Competency, type StorySummary } from '../core/api/stories-api';
import { FR } from '../core/i18n/fr';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { CHARACTER_NAME } from './story-characters';
import { StorySocialComponent } from './story-social.component';
import { formatClock, resumePosition } from './story-timeline';
import { StoryVideoPlayerComponent, type StoryProgressEvent } from './story-video-player.component';
import { episodesOf, fromStoryPosition, seriesDuration } from './story-videos';

/** Pause before the next story starts on its own once one has finished. */
const AUTO_ADVANCE_MS = 1400;
/** Minimum gap between two wheel-driven story changes. */
const WHEEL_COOLDOWN_MS = 700;

type StoryStatus = 'NEW' | 'IN_PROGRESS' | 'DONE';

function reducedMotionQuery(): MediaQueryList | null {
  return typeof window.matchMedia === 'function' ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;
}

/**
 * /stories: FinStories as Reels. "For you" rings, then each story's episodes as vertical posters. A poster opens its
 * episode full screen: swipe up / down (or the arrow keys, or the wheel) for the next / previous reel — the next
 * episode, then the next story — tap left / right to change episode, hold to pause, Escape to close. The like /
 * comment rail and the A/B vote live in StorySocialComponent. `?story=<slug>` opens that story directly. Only stories
 * that have their videos are listed.
 */
@Component({
  selector: 'mtr-story-feed-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ...WORKSPACE_PRIMITIVES, StoryVideoPlayerComponent, StorySocialComponent, IconComponent],
  host: { style: 'display: contents' },
  templateUrl: './story-feed.page.html',
})
export class StoryFeedPage {
  private readonly api = inject(StoriesApi);
  private readonly injector = inject(Injector);
  private readonly requested = toSignal(inject(ActivatedRoute).queryParamMap.pipe(map((params) => params.get('story'))), {
    initialValue: null,
  });
  private destroyed = false;
  protected readonly copy = FR.learn;
  /** The `?story=` slug already opened; progress updates must not reopen it. */
  private openedFromLink: string | null = null;
  private advanceTimer: ReturnType<typeof setTimeout> | null = null;
  private lastWheel = 0;
  private openerEl: HTMLElement | null = null;

  protected readonly stories = signal<StorySummary[] | null>(null);
  protected readonly weakest = signal<Competency | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly reducedMotion = signal(false);

  /** Index of the story open full screen, or null in the gallery. */
  protected readonly openIndex = signal<number | null>(null);
  /** Direction of the last story change, for the slide-in animation. */
  protected readonly direction = signal<'open' | 'next' | 'prev'>('open');
  /** Episode the open story starts on (0-based), or null to resume where the viewer stopped. */
  protected readonly startEpisode = signal<number | null>(null);
  /** The story details next to the player (desktop); secondary, so closed by default. */
  protected readonly infoOpen = signal(false);
  protected readonly openStory = computed(() => {
    const index = this.openIndex();
    const list = this.stories();
    return index === null || !list ? null : (list[index] ?? null);
  });

  private readonly closeButton = viewChild<ElementRef<HTMLButtonElement>>('closeButton');
  private readonly player = viewChild(StoryVideoPlayerComponent);

  /** Whether there is a reel before / after the one on screen, across the stories. */
  protected readonly canStepBack = computed(() => (this.openIndex() ?? 0) > 0 || (this.player()?.episodeIndex() ?? 0) > 0);
  protected readonly canStepOn = computed(() => {
    const list = this.stories();
    const index = this.openIndex();
    if (!list || index === null) return false;
    const player = this.player();
    return index < list.length - 1 || (!!player && player.episodeIndex() < player.episodeCount() - 1);
  });

  protected readonly characterName = CHARACTER_NAME;
  protected readonly levelLabel = LEVEL_LABEL;
  protected readonly competencyLabel = COMPETENCY_LABEL;
  protected readonly clock = formatClock;
  protected readonly episodesOf = episodesOf;

  constructor() {
    const destroyRef = inject(DestroyRef);
    const query = reducedMotionQuery();
    if (query) {
      this.reducedMotion.set(query.matches);
      const onChange = (e: MediaQueryListEvent) => this.reducedMotion.set(e.matches);
      query.addEventListener('change', onChange);
      destroyRef.onDestroy(() => query.removeEventListener('change', onChange));
    }

    void this.load();
    destroyRef.onDestroy(() => {
      this.destroyed = true;
      this.clearAdvance();
      document.body.style.removeProperty('overflow');
    });

    // A story requested by link opens full screen once the feed is loaded.
    effect(() => {
      const requested = this.requested();
      const list = this.stories();
      if (!list || !requested || this.openedFromLink === requested) return;
      const index = list.findIndex((s) => s.slug === requested);
      if (index >= 0) {
        this.openedFromLink = requested;
        untracked(() => this.open(index));
      }
    });

    // The page behind the full-screen story does not scroll; focus moves into the story and back afterwards.
    effect(() => {
      const isOpen = this.openIndex() !== null;
      document.body.style.overflow = isOpen ? 'hidden' : '';
      if (isOpen) queueMicrotask(() => this.closeButton()?.nativeElement.focus());
    });
  }

  protected async load(): Promise<void> {
    this.error.set(null);
    try {
      const feed = await this.api.feed();
      if (this.destroyed) return;
      this.stories.set(feed.stories.filter((s) => episodesOf(s).length > 0));
      this.weakest.set(feed.weakestCompetency);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger les histoires financières.'));
    }
  }

  protected status(story: StorySummary): StoryStatus {
    if (story.progress.completed) return 'DONE';
    return story.progress.positionMs > 0 ? 'IN_PROGRESS' : 'NEW';
  }

  /** Share watched, for the progress bar and the ring. */
  protected watched(story: StorySummary): number {
    if (story.progress.completed) return 100;
    return Math.min(100, Math.max(0, (story.progress.positionMs / Math.max(1, story.durationMs)) * 100));
  }

  /** Running time of the whole series of episodes. */
  protected videoDuration(story: StorySummary): number {
    return seriesDuration(episodesOf(story));
  }

  /** Poster of the episode the viewer will start on. */
  protected poster(story: StorySummary): string {
    const episodes = episodesOf(story);
    return episodes[this.resumeEpisode(story)]?.poster || story.media.posterUrl || '';
  }

  /** Episode where playback resumes (0-based). */
  protected resumeEpisode(story: StorySummary): number {
    return fromStoryPosition(episodesOf(story), resumePosition(story.progress, story.durationMs), story.durationMs).index;
  }

  /** Share of one episode already watched, for its poster's progress line. */
  protected episodeWatched(story: StorySummary, index: number): number {
    if (story.progress.completed) return 100;
    if (story.progress.positionMs <= 0) return 0;
    const episodes = episodesOf(story);
    const at = fromStoryPosition(episodes, story.progress.positionMs, story.durationMs);
    if (index < at.index) return 100;
    if (index > at.index) return 0;
    return Math.min(100, (at.timeMs / Math.max(1, episodes[index]?.durationMs ?? 1)) * 100);
  }

  /** Plain-text notes under a story's title (no badges). */
  protected notes(story: StorySummary): string {
    const notes: string[] = [];
    if (story.recommended) notes.push('Pour votre compétence la plus faible');
    if (story.progress.updatedSinceLastWatch) notes.push('Mis à jour depuis votre visionnage');
    if (story.progress.watchedEarlierVersion) notes.push('Version antérieure vue');
    return notes.join(' · ');
  }

  /** Where playback resumes, in video time. */
  private resumeAt(story: StorySummary): number {
    const episodes = episodesOf(story);
    const at = fromStoryPosition(episodes, resumePosition(story.progress, story.durationMs), story.durationMs);
    return seriesDuration(episodes.slice(0, at.index)) + at.timeMs;
  }

  protected callToAction(story: StorySummary): string {
    const status = this.status(story);
    if (status === 'DONE') return 'Revoir';
    if (status === 'IN_PROGRESS') return `Reprendre à ${formatClock(this.resumeAt(story))}`;
    return 'Regarder';
  }

  // ---------------------------------------------------------------- full-screen viewer

  protected open(index: number, opener?: EventTarget | null, episode: number | null = null): void {
    const list = this.stories();
    if (!list || index < 0 || index >= list.length) return;
    if (opener instanceof HTMLElement) this.openerEl = opener;
    this.clearAdvance();
    this.direction.set('open');
    this.startEpisode.set(episode);
    this.openIndex.set(index);
  }

  protected close(): void {
    this.clearAdvance();
    this.openIndex.set(null);
    const opener = this.openerEl;
    this.openerEl = null;
    // After the render that lifts `inert` from the gallery, or the focus would be refused.
    afterNextRender(() => opener?.focus(), { injector: this.injector });
  }

  /**
   * Moves to the neighbouring story; stays put at either end. The story opens on `episode` (its last one when stepping
   * back reel by reel), or where the viewer stopped.
   */
  protected go(delta: number, episode: number | null = null): void {
    const index = this.openIndex();
    const list = this.stories();
    if (index === null || !list) return;
    const target = index + delta;
    if (target < 0 || target >= list.length) return;
    this.clearAdvance();
    this.direction.set(delta > 0 ? 'next' : 'prev');
    this.startEpisode.set(episode);
    this.openIndex.set(target);
  }

  /** Next / previous reel: the next episode of the story on screen, then the neighbouring story. */
  protected step(delta: 1 | -1): void {
    if (this.player()?.step(delta)) return;
    this.toNeighbour(delta);
  }

  protected onSwipe(direction: 'up' | 'down'): void {
    this.toNeighbour(direction === 'up' ? 1 : -1);
  }

  private toNeighbour(delta: 1 | -1): void {
    const list = this.stories();
    const index = this.openIndex();
    if (delta > 0 || !list || index === null || index === 0) {
      this.go(delta);
      return;
    }
    this.go(delta, Math.max(0, episodesOf(list[index - 1]).length - 1));
  }

  protected toggleInfo(): void {
    this.infoOpen.update((open) => !open);
  }

  /** The next story starts on its own, like a story feed; the last one keeps its end card. */
  protected onFinished(): void {
    const index = this.openIndex();
    const list = this.stories();
    if (index === null || !list || index >= list.length - 1) return;
    this.clearAdvance();
    this.advanceTimer = setTimeout(() => {
      this.advanceTimer = null;
      if (this.openIndex() === index) this.go(1);
    }, AUTO_ADVANCE_MS);
  }

  protected onViewerKey(e: KeyboardEvent): void {
    // Typing a comment never changes reel.
    if (e.target instanceof Element && e.target.closest('textarea, input, .st-sheet')) return;
    if (e.key === 'Escape') this.close();
    else if (e.key === 'ArrowDown') this.step(1);
    else if (e.key === 'ArrowUp') this.step(-1);
    else if (e.key === 'PageDown') this.go(1);
    else if (e.key === 'PageUp') this.go(-1);
    else return;
    e.preventDefault();
  }

  protected onWheel(e: WheelEvent): void {
    // The side panel and the comments scroll on their own; only the reel area changes reel.
    if (e.target instanceof Element && e.target.closest('.st-viewerInfo, .st-sheet')) return;
    if (Math.abs(e.deltaY) < 30) return;
    const now = Date.now();
    if (now - this.lastWheel < WHEEL_COOLDOWN_MS) return;
    this.lastWheel = now;
    this.step(e.deltaY > 0 ? 1 : -1);
  }

  private clearAdvance(): void {
    if (this.advanceTimer) {
      clearTimeout(this.advanceTimer);
      this.advanceTimer = null;
    }
  }

  protected onProgress({ slug, progress }: StoryProgressEvent): void {
    this.stories.update((list) => list?.map((s) => (s.slug === slug ? { ...s, progress } : s)) ?? list);
  }
}
