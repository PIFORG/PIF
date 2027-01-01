import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { DomSanitizer } from '@angular/platform-browser';
import { NewsApi, type NewsFeed } from '@pif/core/api/news-api';
import { describeApiError } from '@pif/core/api/errors';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { NEWS_CHANNELS, type NewsChannel } from '@pif/trading/news-channels';
import { PAGE, ago, distinct, staleDays, subjectPicture, type Headline } from './news-list';

const REFRESH_MS = 60_000;

/** /markets/news: one live channel, and beside it six headlines with their picture. */
@Component({
  selector: 'mtr-news-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [IconComponent],
  templateUrl: './news.page.html',
  styleUrl: './news.page.css',
})
export class NewsPage {
  private readonly api = inject(NewsApi);
  private readonly sanitizer = inject(DomSanitizer);
  private destroyed = false;

  protected readonly channels = NEWS_CHANNELS;
  protected readonly channel = signal<NewsChannel>(NEWS_CHANNELS[0]);
  /** YouTube is contacted only once the player starts a channel. */
  protected readonly playing = signal(false);
  protected readonly player = computed(() =>
    this.sanitizer.bypassSecurityTrustResourceUrl(
      `https://www.youtube-nocookie.com/embed/live_stream?channel=${this.channel().channelId}&autoplay=1&playsinline=1&rel=0`,
    ),
  );

  /** What is on screen. A later reading waits in {@link latest}: nothing moves while the player reads. */
  private readonly feed = signal<NewsFeed | null>(null);
  private readonly latest = signal<NewsFeed | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly now = signal(Date.now());
  protected readonly page = signal(0);
  /** Photos that did not load: the picture of the subject takes their place. */
  protected readonly broken = signal<ReadonlySet<string>>(new Set());

  protected readonly ready = computed(() => this.feed() !== null);
  protected readonly paused = computed(() => this.latest()?.availability === 'PAUSED_BY_ADMIN');
  private readonly headlines = computed(() => distinct(this.feed()?.items ?? []));
  protected readonly pages = computed(() => Math.ceil(this.headlines().length / PAGE));
  protected readonly six = computed(() => this.headlines().slice(this.page() * PAGE, (this.page() + 1) * PAGE));
  protected readonly late = computed(() => staleDays(this.headlines(), this.now()));
  protected readonly waiting = computed(() => {
    const known = new Set(this.headlines().map((n) => n.id));
    return distinct(this.latest()?.items ?? []).filter((n) => !known.has(n.id)).length;
  });

  constructor() {
    void this.load();
    const timer = window.setInterval(() => {
      if (document.visibilityState === 'visible') void this.load();
    }, REFRESH_MS);
    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      window.clearInterval(timer);
    });
  }

  protected watch(channel: NewsChannel): void {
    this.channel.set(channel);
    this.playing.set(true);
  }

  protected showLatest(): void {
    this.feed.set(this.latest());
    this.page.set(0);
  }

  protected picture(n: Headline): string {
    return n.imageUrl && !this.broken().has(n.id) ? n.imageUrl : subjectPicture(n.title);
  }

  protected replacePicture(id: string): void {
    this.broken.update((ids) => new Set(ids).add(id));
  }

  protected when(iso: string): string {
    return ago(iso, this.now());
  }

  protected async load(): Promise<void> {
    try {
      const feed = await this.api.feed();
      if (this.destroyed) return;
      this.latest.set(feed);
      if (!this.ready()) this.showLatest();
      this.now.set(Date.now());
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, "Les actualités n'ont pas pu être lues."));
    }
  }
}
