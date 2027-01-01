import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { StoriesApi, type StorySummary } from '../core/api/stories-api';
import { ApiError } from '../core/api/types';
import { StoryFeedPage } from './story-feed.page';

function summary(slug: string, overrides: Partial<StorySummary> = {}): StorySummary {
  return {
    slug,
    version: 1,
    title: `Story ${slug}`,
    character: 'ADAM',
    summary: 'Buy or wait?',
    competency: 'DIVERSIFICATION',
    level: 'ROOKIE',
    relatedMissionSlug: null,
    durationMs: 65_000,
    media: { videoUrl: `/videos/${slug}.mp4`, posterUrl: `/videos/${slug}.jpg`, format: 'VIDEO' },
    progress: { positionMs: 0, completed: false, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: false },
    ...overrides,
  };
}

describe('StoryFeed page', () => {
  let feed: ReturnType<typeof vi.fn>;
  let social: ReturnType<typeof vi.fn>;
  let query: BehaviorSubject<ReturnType<typeof convertToParamMap>>;

  async function settle<T>(fixture: ComponentFixture<T>) {
    for (let i = 0; i < 3; i += 1) {
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();
    }
  }

  async function render() {
    TestBed.configureTestingModule({
      imports: [StoryFeedPage],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { queryParamMap: query } },
        {
          provide: StoriesApi,
          useValue: {
            feed,
            story: vi.fn(() => new Promise(() => undefined)),
            progress: vi.fn(),
            social,
            toggleLike: vi.fn(),
            comments: vi.fn().mockResolvedValue({ comments: [] }),
            postComment: vi.fn(),
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(StoryFeedPage);
    await settle(fixture);
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  const viewer = (root: HTMLElement) => root.querySelector<HTMLElement>('.st-viewer[role="dialog"]');
  const plays = (root: HTMLElement) => Array.from(root.querySelectorAll<HTMLButtonElement>('button.st-seriesPlay'));
  const tiles = (root: HTMLElement) => Array.from(root.querySelectorAll<HTMLButtonElement>('button.st-tile'));
  const reel = (root: HTMLElement) => viewer(root)?.querySelector('.st-reelEp')?.textContent?.trim();
  const key = (el: HTMLElement, k: string) => el.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));

  beforeEach(() => {
    // jsdom has no media playback.
    vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue(undefined);
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined);
    query = new BehaviorSubject(convertToParamMap({}));
    feed = vi.fn().mockResolvedValue({
      weakestCompetency: 'DIVERSIFICATION',
      stories: [
        summary('first', {
          recommended: true,
          relatedMissionSlug: 'spread-the-risk',
          progress: { positionMs: 12_000, completed: false, reflection: null, updatedSinceLastWatch: true, watchedEarlierVersion: false },
        }),
        summary('second', { character: 'YOUSSEF', progress: { positionMs: 0, completed: true, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: true } }),
      ],
    });
    social = vi.fn().mockResolvedValue({
      likeCount: 0,
      likedByMe: false,
      comments: [],
      voteCounts: { A: 0, B: 0 },
      myVote: null,
    });
  });

  afterEach(() => {
    document.body.style.removeProperty('overflow');
    vi.restoreAllMocks();
  });

  it('shows "for you" rings and each story as a row of vertical episode posters, without badges', async () => {
    const { root } = await render();
    expect(root.querySelector('h1')?.textContent).toBe('Reels');

    const rings = Array.from(root.querySelectorAll<HTMLElement>('.st-ring'));
    expect(rings.map((r) => r.getAttribute('data-status'))).toEqual(['IN_PROGRESS', 'DONE']);
    expect(rings.map((r) => r.getAttribute('aria-label'))).toEqual(['Story first — Reprendre à 0:12', 'Story second — Revoir']);
    expect(rings[0].querySelector('img')?.getAttribute('src')).toBe('/videos/first.jpg');

    const series = Array.from(root.querySelectorAll<HTMLElement>('.st-series'));
    expect(series.map((s) => s.querySelector('h2')?.textContent)).toEqual(['Story first', 'Story second']);
    expect(series[0].querySelector('.st-seriesMeta')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'Adam · Diversification du portefeuille · 1 épisode · 1:05',
    );
    expect(series[0].querySelector('.st-seriesNote')?.textContent).toBe('Pour votre compétence la plus faible · Mis à jour depuis votre visionnage');
    expect(series[1].querySelector('.st-seriesNote')?.textContent).toBe('Version antérieure vue');
    expect(plays(root).map((b) => b.textContent?.trim())).toEqual(['Reprendre à 0:12', 'Revoir']);

    const [first] = tiles(root);
    expect(first.getAttribute('aria-label')).toBe('Épisode 1 sur 1 — Story first');
    expect(first.getAttribute('data-current')).toBe('true');
    expect(first.querySelector<HTMLImageElement>('.st-tileImg')?.getAttribute('src')).toBe('/videos/first.jpg');
    expect(first.querySelector<HTMLElement>('.st-tileProgress span')?.style.width).toMatch(/^18\.46/);

    // Plain text, no badge clusters or chips on the posters.
    expect(root.querySelectorAll('.badge').length).toBe(0);
    expect(root.querySelector('.st-transcript')?.textContent).toContain('Priorité : Diversification du portefeuille.');
    // Nothing plays until a reel is opened.
    expect(viewer(root)).toBeNull();
    expect(root.querySelector('video')).toBeNull();
  });

  it('lists only the stories that have their videos, with one poster per episode', async () => {
    feed.mockResolvedValue({
      weakestCompetency: null,
      stories: [
        summary('ines-harissa-challenge', { character: 'INES', durationMs: 120_000, media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
        summary('animated-only', { media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
      ],
    });
    const { root } = await render();
    expect(root.querySelectorAll('.st-series').length).toBe(1);
    expect(root.querySelector('.st-seriesMeta')?.textContent).toContain('4 épisodes · 7:06');
    const list = tiles(root);
    expect(list.map((t) => t.querySelector('img')?.getAttribute('src'))).toEqual([1, 2, 3, 4].map((n) => `stories/ines-harissa-challenge/ep${n}.jpg`));
    expect(list[1].getAttribute('aria-label')).toBe('Épisode 2 sur 4 : Qui t’a vendu tes actions ? — Story ines-harissa-challenge');
  });

  it('shows the Milan story with its Italian theme and market', async () => {
    feed.mockResolvedValue({
      weakestCompetency: null,
      stories: [
        summary('ines-piazza-affari', { character: 'INES', level: 'COMMANDER', media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
        summary('ines-harissa-challenge', { character: 'INES', media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
      ],
    });
    const { root } = await render();
    const [milan, tunis] = Array.from(root.querySelectorAll('.st-series'));
    expect(milan.getAttribute('data-theme')).toBe('milano');
    expect(milan.querySelector('.st-seriesPlace')?.textContent?.trim()).toBe('Bourse de Milan · Commandant risque');
    expect(root.querySelector('.st-ring')?.getAttribute('data-theme')).toBe('milano');
    expect(tunis.getAttribute('data-theme')).toBeNull();
    expect(tunis.querySelector('.st-seriesPlace')).toBeNull();
  });

  it('opens a story full screen with the rail, keeps the details secondary and closes with Escape', async () => {
    const { fixture, root } = await render();
    plays(root)[0].click();
    fixture.detectChanges();
    const dialog = viewer(root)!;
    expect(dialog.getAttribute('aria-modal')).toBe('true');
    expect(dialog.getAttribute('aria-label')).toBe('Histoire 1 sur 2 : Story first');
    expect(dialog.querySelector('.st-stage')?.getAttribute('data-immersive')).toBe('true');
    expect(dialog.querySelector('.st-stage')?.getAttribute('data-character')).toBe('ADAM');
    expect(dialog.querySelector('.st-status[role="status"]')?.textContent).toContain('Chargement de la vidéo…');
    expect(dialog.querySelector('video')?.getAttribute('src')).toBe('/videos/first.mp4');
    expect(dialog.querySelector('.st-rail')).not.toBeNull();
    expect(social).toHaveBeenCalledWith('first');
    expect(document.body.style.overflow).toBe('hidden');
    expect(root.querySelector('.st-cinemaShell')?.hasAttribute('inert')).toBe(true);

    // The details panel is collapsed until asked for.
    const toggle = dialog.querySelector<HTMLButtonElement>('.st-viewerInfoToggle')!;
    const info = dialog.querySelector<HTMLElement>('.st-viewerInfo')!;
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(info.hidden).toBe(true);
    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    expect(info.hidden).toBe(false);
    expect(info.querySelector('a.btn')?.getAttribute('href')).toBe('/learn/missions/spread-the-risk');

    // One episode per story here: the next reel is the next story.
    key(dialog, 'ArrowDown');
    fixture.detectChanges();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 2 sur 2 : Story second');
    expect(viewer(root)?.querySelector('.st-viewerStage')?.getAttribute('data-direction')).toBe('next');
    expect(viewer(root)?.querySelector<HTMLButtonElement>('button[aria-label="Reel suivant"]')?.disabled).toBe(true);
    key(viewer(root)!, 'ArrowDown');
    fixture.detectChanges();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 2 sur 2 : Story second');

    viewer(root)!.querySelector<HTMLButtonElement>('button[aria-label="Reel précédent"]')!.click();
    fixture.detectChanges();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 1 sur 2 : Story first');
    expect(viewer(root)?.querySelector('.st-viewerStage')?.getAttribute('data-direction')).toBe('prev');

    key(viewer(root)!, 'Escape');
    await settle(fixture);
    expect(viewer(root)).toBeNull();
    expect(document.activeElement).toBe(plays(root)[0]);
    expect(document.body.style.overflow).toBe('');
    expect(root.querySelector('.st-cinemaShell')?.hasAttribute('inert')).toBe(false);
  });

  it('opens the episode picked on its poster, then steps reel by reel across the stories', async () => {
    feed.mockResolvedValue({
      weakestCompetency: null,
      stories: [
        summary('ines-harissa-challenge', { character: 'INES', durationMs: 120_000, media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
        summary('ines-premiere-semaine', { character: 'INES', durationMs: 120_000, media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' } }),
      ],
    });
    const { fixture, root } = await render();
    tiles(root)[2].click();
    fixture.detectChanges();
    expect(reel(root)).toBe('Épisode 3/4 · La reprise');
    expect(viewer(root)?.querySelector<HTMLButtonElement>('button[aria-label="Reel précédent"]')?.disabled).toBe(false);

    key(viewer(root)!, 'ArrowDown');
    fixture.detectChanges();
    expect(reel(root)).toBe('Épisode 4/4 · Le 20 janvier');

    key(viewer(root)!, 'ArrowDown');
    fixture.detectChanges();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 2 sur 2 : Story ines-premiere-semaine');
    expect(reel(root)).toBe('Épisode 1/4 · La rumeur');

    // Back from the first episode: the previous story, on its last episode.
    key(viewer(root)!, 'ArrowUp');
    fixture.detectChanges();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 1 sur 2 : Story ines-harissa-challenge');
    expect(reel(root)).toBe('Épisode 4/4 · Le 20 janvier');

    // Typing a comment never changes reel.
    const typing = document.createElement('textarea');
    viewer(root)!.appendChild(typing);
    key(typing, 'ArrowDown');
    fixture.detectChanges();
    expect(reel(root)).toBe('Épisode 4/4 · Le 20 janvier');
  });

  it('starts the next story on its own once one has finished', async () => {
    const { fixture, root } = await render();
    plays(root)[0].click();
    fixture.detectChanges();
    vi.useFakeTimers();
    try {
      (fixture.componentInstance as unknown as { onFinished(): void }).onFinished();
      vi.advanceTimersByTime(1000);
      fixture.detectChanges();
      expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 1 sur 2 : Story first');
      vi.advanceTimersByTime(500);
      fixture.detectChanges();
      expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 2 sur 2 : Story second');
    } finally {
      vi.useRealTimers();
    }
  });

  it('opens the story requested by ?story= directly', async () => {
    query.next(convertToParamMap({ story: 'second' }));
    const { root } = await render();
    expect(viewer(root)?.getAttribute('aria-label')).toBe('Histoire 2 sur 2 : Story second');
  });

  it('shows an empty state when there are no stories', async () => {
    feed.mockResolvedValue({ weakestCompetency: null, stories: [] });
    const { root } = await render();
    expect(root.querySelector('.ws-emptyTitle')?.textContent).toBe('Aucune histoire pour le moment');
  });

  it('explains a failed feed and retries', async () => {
    feed.mockRejectedValueOnce(new ApiError(500, 'Stories are down.'));
    const { fixture, root } = await render();
    const error = root.querySelector('.ws-empty[data-tone="error"]');
    expect(error?.textContent).toContain('Histoires financières indisponibles');
    expect(error?.textContent).toContain('Stories are down.');
    (error?.querySelector('button') as HTMLButtonElement).click();
    await settle(fixture);
    expect(feed).toHaveBeenCalledTimes(2);
    expect(root.querySelectorAll('.st-series').length).toBe(2);
  });
});
