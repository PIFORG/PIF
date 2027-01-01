import { DestroyRef, Directive, HostListener, computed, inject, signal } from '@angular/core';
import { NewsApi, type NewsFeed } from '../../core/api/news-api';
import { describeApiError } from '../../core/api/errors';

interface WireItem {
  id: string;
  title: string;
  sector: string;
  provenance: string;
  pedagogical: boolean;
}

/** The scrolling headlines and the one opened. Each front has its own template. */
@Directive()
export abstract class NewsWireController {
  private readonly api = inject(NewsApi);
  private destroyed = false;
  private feed: NewsFeed | null = null;
  private userPaused = false;

  protected readonly items = signal<WireItem[]>([]);
  /** The administrator stopped the feed: an empty wire is then expected. */
  protected readonly stopped = signal(false);
  /** Scroll duration grows with the number of headlines, so the reading speed stays constant and calm. */
  protected readonly scrollSeconds = computed(() => Math.max(50, this.items().length * 8));
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly paused = signal(false);
  protected readonly reduceMotion = signal(false);
  protected readonly selected = signal<string | null>(null);
  protected readonly selectedItem = signal<{
    title: string;
    summary: string;
    sector: string;
    pedagogical: boolean;
    url: string | null;
  } | null>(null);

  constructor() {
    const destroyRef = inject(DestroyRef);
    destroyRef.onDestroy(() => (this.destroyed = true));

    try {
      const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
      this.reduceMotion.set(mq.matches);
      const onMq = () => this.reduceMotion.set(mq.matches);
      mq.addEventListener('change', onMq);
      destroyRef.onDestroy(() => mq.removeEventListener('change', onMq));
    } catch {
      // ignore
    }

    void this.refresh();
    const timer = window.setInterval(() => void this.refresh(), 120_000);
    destroyRef.onDestroy(() => window.clearInterval(timer));
  }

  protected select(id: string): void {
    const raw = this.feed?.items.find((i) => i.id === id);
    if (!raw) return;
    this.selected.set(id);
    this.selectedItem.set({
      title: raw.title,
      summary: raw.summary,
      sector: raw.sector,
      pedagogical: isPedagogical(raw.provenance),
      url: raw.originalUrl ?? null,
    });
    this.paused.set(true);
  }

  /** Close the detail panel: both signals drive the view, and the scroll resumes unless the user paused it. */
  protected close(): void {
    this.selected.set(null);
    this.selectedItem.set(null);
    if (!this.userPaused) this.paused.set(false);
  }

  @HostListener('document:keydown.escape')
  protected onEscape(): void {
    if (this.selectedItem()) this.close();
  }

  protected togglePause(): void {
    this.userPaused = !this.userPaused;
    this.paused.set(this.userPaused);
  }

  protected onHoverLeave(): void {
    if (!this.userPaused) this.paused.set(false);
  }

  protected onFocusOut(event: FocusEvent): void {
    const root = event.currentTarget as HTMLElement;
    const next = event.relatedTarget as Node | null;
    if (!next || !root.contains(next)) {
      if (!this.userPaused) this.paused.set(false);
    }
  }

  private async refresh(): Promise<void> {
    try {
      const feed = await this.api.feed();
      if (this.destroyed) return;
      this.feed = feed;
      this.stopped.set(feed.availability === 'PAUSED_BY_ADMIN');
      this.items.set(
        feed.items.map((i) => ({
          id: i.id,
          title: i.title,
          sector: i.sector || 'Marchés',
          provenance: i.provenance,
          pedagogical: isPedagogical(i.provenance) || isPedagogical(feed.source?.kind ?? feed.availability ?? ''),
        })),
      );
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Actualités indisponibles.'));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }
}

function isPedagogical(value: string): boolean {
  const v = value.toUpperCase();
  return v.includes('SYNTHETIC') || v.includes('PEDAGOGICAL') || v.includes('FICTIONAL') || v.includes('SIMUL');
}
