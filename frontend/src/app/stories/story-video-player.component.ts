import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { StoriesApi, type StoryProgress, type StorySummary } from '../core/api/stories-api';
import { IconComponent } from '../shared/icon/icon.component';
import { CHARACTER_NAME } from './story-characters';
import { formatClock, resumePosition } from './story-timeline';
import { episodesOf, fromStoryPosition, seriesDuration, themeOf, toStoryPosition } from './story-videos';

/** Saves the position after this much watched video. */
const SAVE_EVERY_MS = 5000;
const HOLD_MS = 220;
const SWIPE_PX = 60;
/** Going back later than this into an episode restarts it; earlier, it opens the previous episode. */
const RESTART_MS = 3000;

export interface StoryProgressEvent {
  slug: string;
  progress: StoryProgress;
}

/**
 * Plays a FinStory as a series of 9:16 video episodes, like Reels: the episodes follow one another, tap left / right for
 * the previous / next episode, hold to pause, swipe up / down for the next / previous reel (past the last episode, the
 * feed moves to the next story). The voices and subtitles are in the videos. The position is saved on the story's own
 * timeline (see story-videos.ts).
 */
@Component({
  selector: 'div[mtr-story-video]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent],
  host: {
    class: 'st-stage st-cinemaStage',
    role: 'region',
    'aria-roledescription': "lecteur d'histoire",
    '[attr.data-character]': 'summary().character',
    '[attr.data-theme]': 'theme()',
    '[attr.data-immersive]': 'immersive() ? "true" : null',
    '[attr.data-holding]': 'holding() ? "true" : null',
    '[attr.data-dir]': 'dir()',
    '[attr.aria-label]': 'regionLabel()',
    '(keydown)': 'onKeydown($event)',
  },
  template: `
    <div class="st-segments" aria-hidden="true">
      @for (segment of segments(); track segment.n) {
        <span class="st-segment"><span [style.width.%]="segment.fill * 100"></span></span>
      }
    </div>

    <div class="st-topbar">
      @if (episode(); as ep) {
        <p class="st-reelCaption">
          <span class="st-reelSeries">{{ summary().title }}</span>
          <span class="st-reelEp">Épisode {{ ep.n }}/{{ episodes().length }}{{ ep.title ? ' · ' + ep.title : '' }}</span>
        </p>
      }
    </div>

    <!-- One video element per episode, so each reel slides in like the next one in a feed. -->
    @for (ep of current(); track ep.src) {
      <video
        #video
        class="st-video"
        [src]="ep.src"
        [poster]="ep.poster"
        [muted]="muted()"
        playsinline
        preload="auto"
        (loadedmetadata)="onLoaded()"
        (timeupdate)="onTime()"
        (ended)="onEnded()"
        (play)="playing.set(true)"
        (pause)="playing.set(false)"
        (waiting)="buffering.set(true)"
        (playing)="buffering.set(false)"
        (canplay)="buffering.set(false)"
        (error)="loadError.set(true)"
      ></video>
    }

    @if (immersive() && !ended()) {
      <!-- Story gestures: tap left / right, hold to pause, swipe up / down. The buttons below stay the accessible path. -->
      <div
        class="st-tapZones"
        aria-hidden="true"
        (pointerdown)="onPointerDown($event)"
        (pointerup)="onPointerUp($event)"
        (pointercancel)="onPointerCancel()"
        (pointerleave)="onPointerCancel()"
      >
        <span class="st-tapZone" data-side="prev"></span>
        <span class="st-tapZone" data-side="next"></span>
      </div>
      @if (holding()) {
        <div class="st-holdBadge" aria-hidden="true"><svg mtrIcon name="pause" [size]="14" /> En pause</div>
      }
    }

    @if (soundBlocked() && muted() && !ended()) {
      <button type="button" class="st-soundGate" (click)="toggleMute()"><svg mtrIcon name="volume" [size]="16" /> Activer le son</button>
    }

    @if (loadError()) {
      <div class="st-status" role="alert">
        <p>Cette vidéo n'a pas pu être chargée.</p>
        <button type="button" class="btn btn-secondary btn-sm" (click)="retry()">Réessayer</button>
      </div>
    } @else if (buffering() && wantsPlay() && !ended()) {
      <div class="st-status st-statusQuiet" role="status">
        <div class="st-spinner" aria-hidden="true"></div>
        <p>Chargement de la vidéo…</p>
      </div>
    }

    @if (ended()) {
      <div class="st-status">
        <p><strong>Fin de la série.</strong></p>
        <div class="st-endCard">
          @if (summary().relatedMissionSlug; as mission) {
            <a [routerLink]="['/learn/missions', mission]" class="btn btn-primary">S'entraîner dans le parcours</a>
          }
          @if (hasNext()) {
            <button type="button" class="btn btn-secondary" (click)="next.emit()">Histoire suivante</button>
          }
          <button type="button" class="btn btn-ghost" style="color: #fff" (click)="toggle()"><svg mtrIcon name="rewind" [size]="14" /> Revoir</button>
        </div>
      </div>
    }

    <div class="st-controls st-transport" role="toolbar" aria-label="Lecture de l'histoire">
      <div class="st-transportPrimary">
        <button type="button" class="st-transportBtn" (click)="previous()" aria-label="Épisode précédent">
          <svg mtrIcon name="chevron-left" [size]="18" />
        </button>
        <button
          type="button"
          class="st-transportBtn st-transportPlay"
          (click)="toggle()"
          [attr.aria-label]="playing() ? 'Pause' : ended() ? 'Rejouer' : 'Lecture'"
        >
          <svg mtrIcon [name]="playing() ? 'pause' : 'play'" [size]="18" />
          <span class="st-transportLabel">{{ playing() ? 'Pause' : ended() ? 'Rejouer' : 'Lire' }}</span>
        </button>
        <button type="button" class="st-transportBtn" (click)="forward()" [disabled]="isLast()" aria-label="Épisode suivant">
          <svg mtrIcon name="chevron-right" [size]="18" />
        </button>
      </div>
      <span class="st-time" aria-hidden="true"
        >{{ clock(elapsed()) }}<span class="st-timeTotal"> / {{ clock(total()) }}</span
        >{{ saveFailed() ? ' · non enregistré' : '' }}</span
      >
      <div class="st-transportSecondary">
        <button type="button" class="st-transportBtn" (click)="toggleMute()" [attr.aria-pressed]="!muted()" [attr.aria-label]="muted() ? 'Activer le son' : 'Couper le son'">
          <svg mtrIcon [name]="muted() ? 'volume-off' : 'volume'" [size]="18" />
          <span class="st-transportLabel">{{ muted() ? 'Activer le son' : 'Couper le son' }}</span>
        </button>
      </div>
    </div>
  `,
})
export class StoryVideoPlayerComponent {
  readonly summary = input.required<StorySummary>();
  readonly active = input.required<boolean>();
  /** Start playing as soon as the story is open (off with reduced motion: the viewer presses play). */
  readonly autoplay = input(true);
  /** Whether the end card offers the next story. */
  readonly hasNext = input(false);
  /** Full-screen story mode: tap, hold and swipe gestures. */
  readonly immersive = input(false);
  /** Episode to open (0-based), e.g. the poster the viewer picked; null resumes where the viewer stopped. */
  readonly startEpisode = input<number | null>(null);
  readonly next = output();
  /** A vertical swipe past either end of the series: up for the next story, down for the previous one. */
  readonly swipe = output<'up' | 'down'>();
  /** Emitted once when the last episode ends. */
  readonly finished = output();
  readonly progressSaved = output<StoryProgressEvent>();

  private readonly api = inject(StoriesApi);
  private readonly videoRef = viewChild<ElementRef<HTMLVideoElement>>('video');

  protected readonly episodes = computed(() => episodesOf(this.summary()));
  protected readonly theme = computed(() => themeOf(this.summary().slug)?.id ?? null);
  protected readonly index = signal(0);
  protected readonly episode = computed(() => this.episodes()[this.index()] ?? null);
  protected readonly current = computed(() => {
    const ep = this.episode();
    return ep ? [ep] : [];
  });
  /** The episode on screen, for the feed's previous / next reel buttons. */
  readonly episodeIndex = this.index.asReadonly();
  /** Set once the story is opened, so the feed can read it before the inputs are bound. */
  private readonly count = signal(0);
  readonly episodeCount = this.count.asReadonly();
  /** Direction of the last episode change, for the slide-in of the next reel. */
  protected readonly dir = signal<'next' | 'prev' | null>(null);
  /** Milliseconds into the current episode. */
  protected readonly time = signal(0);
  protected readonly playing = signal(false);
  protected readonly ended = signal(false);
  protected readonly muted = signal(false);
  /** The browser refused to start the video with sound: it plays muted until the viewer turns the sound on. */
  protected readonly soundBlocked = signal(false);
  protected readonly holding = signal(false);
  protected readonly buffering = signal(true);
  protected readonly loadError = signal(false);
  protected readonly saveFailed = signal(false);
  protected readonly wantsPlay = signal(false);

  protected readonly clock = formatClock;
  protected readonly total = computed(() => seriesDuration(this.episodes()));
  protected readonly elapsed = computed(() => seriesDuration(this.episodes().slice(0, this.index())) + this.time());
  protected readonly isLast = computed(() => this.index() >= this.episodes().length - 1);
  protected readonly segments = computed(() =>
    this.episodes().map((e, i) => ({
      n: e.n,
      fill: i < this.index() || (i === this.index() && this.ended()) ? 1 : i > this.index() ? 0 : Math.min(1, this.time() / Math.max(1, e.durationMs)),
    })),
  );
  protected readonly regionLabel = computed(
    () =>
      `${this.summary().title} (${CHARACTER_NAME[this.summary().character]}). K pour lecture ou pause, flèches pour changer d'épisode, M pour le son.`,
  );

  private pendingSeekMs: number | null = null;
  private savedAt = 0;
  private savedElapsed = 0;
  private initialised = false;
  private destroyed = false;
  private pointer: { x: number; y: number; wasPlaying: boolean } | null = null;
  private holdTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    // A video element removed from the page stops on its own.
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      if (this.holdTimer) clearTimeout(this.holdTimer);
    });

    // The first play attempt, as soon as the video element exists (later ones follow each loaded episode).
    effect(() => {
      if (this.videoRef()) untracked(() => this.tryPlay());
    });

    // Opening the story starts where the viewer stopped; leaving it pauses and saves.
    effect(() => {
      const active = this.active();
      untracked(() => {
        if (active) {
          if (!this.initialised) this.resume();
          this.wantsPlay.set(this.autoplay());
          this.tryPlay();
        } else if (this.initialised) {
          this.wantsPlay.set(false);
          this.media()?.pause?.();
          void this.save();
        }
      });
    });
  }

  private media(): HTMLVideoElement | null {
    return this.videoRef()?.nativeElement ?? null;
  }

  private resume(): void {
    this.initialised = true;
    const story = this.summary();
    const start = resumePosition(story.progress, story.durationMs);
    const resumed = fromStoryPosition(this.episodes(), start, story.durationMs);
    const picked = this.startEpisode();
    // A picked episode starts from its beginning, unless it is the one the viewer stopped in.
    const at =
      picked === null || picked === resumed.index
        ? resumed
        : { index: Math.max(0, Math.min(this.episodes().length - 1, picked)), timeMs: 0 };
    this.count.set(this.episodes().length);
    this.index.set(at.index);
    this.time.set(at.timeMs);
    this.pendingSeekMs = at.timeMs;
    this.savedAt = start;
    this.savedElapsed = this.elapsed();
  }

  private tryPlay(): void {
    const video = this.media();
    if (!video || !this.wantsPlay() || this.ended() || typeof video.play !== 'function') return;
    let attempt: Promise<void> | undefined;
    try {
      attempt = video.play();
    } catch {
      return;
    }
    attempt?.catch((err: unknown) => {
      if (this.destroyed || (err as { name?: string } | null)?.name !== 'NotAllowedError' || video.muted) return;
      // No user gesture reached the page (a deep link): start muted and offer the sound.
      this.muted.set(true);
      video.muted = true;
      this.soundBlocked.set(true);
      video.play().catch(() => this.playing.set(false));
    });
  }

  protected onLoaded(): void {
    const video = this.media();
    if (!video) return;
    this.loadError.set(false);
    if (this.pendingSeekMs !== null) {
      if (this.pendingSeekMs > 0) video.currentTime = this.pendingSeekMs / 1000;
      this.pendingSeekMs = null;
    }
    this.tryPlay();
  }

  protected onTime(): void {
    const video = this.media();
    if (!video || this.pendingSeekMs !== null) return;
    this.time.set(video.currentTime * 1000);
    if (Math.abs(this.elapsed() - this.savedElapsed) >= SAVE_EVERY_MS) void this.save();
  }

  protected onEnded(): void {
    if (!this.isLast()) {
      this.step(1);
      return;
    }
    this.time.set(this.episode()?.durationMs ?? 0);
    this.ended.set(true);
    this.playing.set(false);
    this.wantsPlay.set(false);
    void this.save(true);
    this.finished.emit();
  }

  private openEpisode(index: number): void {
    const target = Math.max(0, Math.min(this.episodes().length - 1, index));
    this.ended.set(false);
    this.wantsPlay.set(true);
    this.time.set(0);
    if (target === this.index()) {
      const video = this.media();
      if (video) video.currentTime = 0;
      this.tryPlay();
      return;
    }
    this.pendingSeekMs = 0;
    this.buffering.set(true);
    this.index.set(target);
    void this.save();
  }

  private async save(completed = false): Promise<void> {
    const story = this.summary();
    const at = completed ? story.durationMs : toStoryPosition(this.episodes(), this.index(), this.time(), story.durationMs);
    this.savedElapsed = this.elapsed();
    if (!completed && Math.abs(at - this.savedAt) < 250) return;
    this.savedAt = at;
    try {
      const res = await this.api.progress(story.slug, at, completed || undefined);
      if (this.destroyed) return;
      this.saveFailed.set(false);
      this.progressSaved.emit({
        slug: story.slug,
        progress: {
          positionMs: res.positionMs,
          completed: res.completed,
          reflection: res.reflection,
          updatedSinceLastWatch: res.updatedSinceLastWatch,
          watchedEarlierVersion: res.watchedEarlierVersion,
        },
      });
    } catch {
      if (!this.destroyed) this.saveFailed.set(true);
    }
  }

  // ---------------------------------------------------------------- controls

  protected toggle(): void {
    if (this.ended()) {
      this.openEpisode(0);
      return;
    }
    const video = this.media();
    if (this.playing()) {
      this.wantsPlay.set(false);
      video?.pause?.();
      void this.save();
    } else {
      this.wantsPlay.set(true);
      this.tryPlay();
    }
  }

  protected previous(): void {
    if (this.time() > RESTART_MS || this.index() === 0) this.openEpisode(this.index());
    else this.step(-1);
  }

  protected forward(): void {
    if (!this.isLast()) this.step(1);
  }

  /**
   * Next / previous reel inside the series (the vertical swipe of the feed). Returns false at either end of the
   * series, so the feed moves on to the neighbouring story.
   */
  step(delta: 1 | -1): boolean {
    const target = this.index() + delta;
    if (target < 0 || target >= this.episodes().length) return false;
    this.dir.set(delta > 0 ? 'next' : 'prev');
    this.openEpisode(target);
    return true;
  }

  protected toggleMute(): void {
    const next = !this.muted();
    this.muted.set(next);
    this.soundBlocked.set(false);
    const video = this.media();
    if (video) video.muted = next;
  }

  protected retry(): void {
    this.loadError.set(false);
    this.pendingSeekMs = this.time();
    this.media()?.load?.();
  }

  // ---------------------------------------------------------------- story gestures

  protected onPointerDown(e: PointerEvent): void {
    this.pointer = { x: e.clientX, y: e.clientY, wasPlaying: this.playing() };
    if (this.holdTimer) clearTimeout(this.holdTimer);
    this.holdTimer = setTimeout(() => {
      this.holdTimer = null;
      if (!this.pointer) return;
      this.holding.set(true);
      if (this.playing()) this.media()?.pause?.();
    }, HOLD_MS);
  }

  protected onPointerUp(e: PointerEvent): void {
    const start = this.pointer;
    this.pointer = null;
    if (this.holdTimer) {
      clearTimeout(this.holdTimer);
      this.holdTimer = null;
    }
    if (!start) return;
    const dx = e.clientX - start.x;
    const dy = e.clientY - start.y;
    if (Math.abs(dy) > SWIPE_PX && Math.abs(dy) > Math.abs(dx)) {
      this.releaseHold(start.wasPlaying);
      // Swipe up: next reel (the next episode, then the next story); swipe down: the previous one.
      if (!this.step(dy < 0 ? 1 : -1)) this.swipe.emit(dy < 0 ? 'up' : 'down');
      return;
    }
    if (this.holding()) {
      this.releaseHold(start.wasPlaying);
      return;
    }
    // A tap: left third goes back an episode, the rest goes forward.
    const box = (e.currentTarget as HTMLElement | null)?.getBoundingClientRect();
    const left = box ? e.clientX - box.left < box.width / 3 : false;
    if (left) this.previous();
    else this.forward();
  }

  protected onPointerCancel(): void {
    if (this.holdTimer) {
      clearTimeout(this.holdTimer);
      this.holdTimer = null;
    }
    const start = this.pointer;
    this.pointer = null;
    if (start && this.holding()) this.releaseHold(start.wasPlaying);
  }

  private releaseHold(resume: boolean): void {
    this.holding.set(false);
    if (resume && !this.ended()) this.tryPlay();
  }

  /** Shortcuts work while any control inside the player has focus. */
  protected onKeydown(e: KeyboardEvent): void {
    const key = e.key.toLowerCase();
    const onButton = e.target instanceof HTMLButtonElement || e.target instanceof HTMLAnchorElement;
    if (key === 'k' || (key === ' ' && !onButton)) this.toggle();
    else if (key === 'arrowleft') this.previous();
    else if (key === 'arrowright') this.forward();
    else if (key === 'm') this.toggleMute();
    else return;
    e.preventDefault();
  }
}
