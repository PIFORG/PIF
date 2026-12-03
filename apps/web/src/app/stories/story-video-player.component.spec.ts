import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { StoriesApi, type StorySummary } from '../core/api/stories-api';
import { StoryVideoPlayerComponent } from './story-video-player.component';

const summary = (overrides: Partial<StorySummary> = {}): StorySummary => ({
  slug: 'ines-harissa-challenge',
  version: 1,
  title: 'Harissa Challenge',
  character: 'INES',
  summary: 'Inès vs Malek.',
  competency: 'DIVERSIFICATION',
  level: 'ROOKIE',
  relatedMissionSlug: 'diversification-challenge',
  durationMs: 120_000,
  media: { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' },
  progress: { positionMs: 0, completed: false, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: false },
  ...overrides,
});

describe('StoryVideoPlayer', () => {
  let progress: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    vi.spyOn(HTMLMediaElement.prototype, 'play').mockResolvedValue(undefined);
    vi.spyOn(HTMLMediaElement.prototype, 'pause').mockImplementation(() => undefined);
    progress = vi.fn().mockResolvedValue({
      slug: 'ines-harissa-challenge',
      durationMs: 120_000,
      positionMs: 0,
      completed: false,
      reflection: null,
      updatedSinceLastWatch: false,
      watchedEarlierVersion: false,
    });
  });

  afterEach(() => vi.restoreAllMocks());

  function render(story: StorySummary) {
    TestBed.configureTestingModule({
      imports: [StoryVideoPlayerComponent],
      providers: [provideRouter([]), { provide: StoriesApi, useValue: { progress } }],
    });
    const fixture = TestBed.createComponent(StoryVideoPlayerComponent);
    fixture.componentRef.setInput('summary', story);
    fixture.componentRef.setInput('active', true);
    fixture.componentRef.setInput('immersive', true);
    fixture.detectChanges();
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  const video = (root: HTMLElement) => root.querySelector('video')!;
  const reels = (root: HTMLElement) => [root.querySelector('.st-reelEp')?.textContent?.trim()];

  it('plays the series from the first episode and moves between episodes', () => {
    const { fixture, root } = render(summary());
    expect(root.querySelector('.st-reelSeries')?.textContent).toBe('Harissa Challenge');
    expect(reels(root)).toEqual(['Épisode 1/4 · Le challenge']);
    expect(video(root).getAttribute('src')).toBe('stories/ines-harissa-challenge/ep1.mp4');
    expect(video(root).getAttribute('poster')).toBe('stories/ines-harissa-challenge/ep1.jpg');
    expect(root.querySelectorAll('.st-segment').length).toBe(4);
    expect(HTMLMediaElement.prototype.play).toHaveBeenCalled();

    root.querySelector<HTMLButtonElement>('button[aria-label="Épisode suivant"]')!.click();
    fixture.detectChanges();
    expect(reels(root)[0]).toBe('Épisode 2/4 · Qui t’a vendu tes actions ?');
    expect(video(root).getAttribute('src')).toBe('stories/ines-harissa-challenge/ep2.mp4');

    root.querySelector<HTMLButtonElement>('button[aria-label="Épisode précédent"]')!.click();
    fixture.detectChanges();
    expect(reels(root)[0]).toBe('Épisode 1/4 · Le challenge');
  });

  it('resumes in the episode where the viewer stopped', () => {
    // Half of the story timeline is past episodes 1 and 2 (215.3 s of 426.3 s of video).
    const { root } = render(summary({ progress: { positionMs: 61_000, completed: false, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: false } }));
    expect(reels(root)[0]).toBe('Épisode 3/4 · La reprise');
  });

  it('chains the episodes, then shows the end card and saves the story as finished', async () => {
    const { fixture, root } = render(summary());
    const finished = vi.fn();
    fixture.componentInstance.finished.subscribe(finished);
    for (let i = 0; i < 3; i++) {
      video(root).dispatchEvent(new Event('ended'));
      fixture.detectChanges();
    }
    expect(reels(root)[0]).toBe('Épisode 4/4 · Le 20 janvier');
    video(root).dispatchEvent(new Event('ended'));
    fixture.detectChanges();
    await fixture.whenStable();
    expect(root.querySelector('.st-status')?.textContent).toContain('Fin de la série.');
    expect(root.querySelector('.st-endCard a')?.getAttribute('href')).toBe('/learn/missions/diversification-challenge');
    expect(finished).toHaveBeenCalledTimes(1);
    expect(progress).toHaveBeenLastCalledWith('ines-harissa-challenge', 120_000, true);
  });

  it('opens the episode picked in the feed from its beginning', () => {
    TestBed.configureTestingModule({
      imports: [StoryVideoPlayerComponent],
      providers: [provideRouter([]), { provide: StoriesApi, useValue: { progress } }],
    });
    const fixture = TestBed.createComponent(StoryVideoPlayerComponent);
    fixture.componentRef.setInput('summary', summary());
    fixture.componentRef.setInput('active', true);
    fixture.componentRef.setInput('immersive', true);
    fixture.componentRef.setInput('startEpisode', 3);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(reels(root)[0]).toBe('Épisode 4/4 · Le 20 janvier');
    expect(video(root).getAttribute('src')).toBe('stories/ines-harissa-challenge/ep4.mp4');
  });

  it('steps reel by reel inside the series and hands over at either end', () => {
    const { fixture, root } = render(summary());
    const player = fixture.componentInstance;
    const swipes: string[] = [];
    player.swipe.subscribe((d) => swipes.push(d));

    expect(player.step(-1)).toBe(false);
    expect(player.step(1)).toBe(true);
    fixture.detectChanges();
    expect(reels(root)[0]).toBe('Épisode 2/4 · Qui t’a vendu tes actions ?');
    expect((fixture.nativeElement as HTMLElement).getAttribute('data-dir')).toBe('next');

    // A swipe up on the tap zones moves to the next reel; past the last episode it goes to the feed.
    const zones = root.querySelector<HTMLElement>('.st-tapZones')!;
    const swipeUp = () => {
      zones.dispatchEvent(new MouseEvent('pointerdown', { clientX: 100, clientY: 400, bubbles: true }));
      zones.dispatchEvent(new MouseEvent('pointerup', { clientX: 100, clientY: 200, bubbles: true }));
      fixture.detectChanges();
    };
    swipeUp();
    swipeUp();
    expect(reels(root)[0]).toBe('Épisode 4/4 · Le 20 janvier');
    expect(swipes).toEqual([]);
    swipeUp();
    expect(swipes).toEqual(['up']);
  });

  it('turns the sound off and on', () => {
    const { fixture, root } = render(summary());
    const mute = root.querySelector<HTMLButtonElement>('button[aria-label="Couper le son"]')!;
    mute.click();
    fixture.detectChanges();
    expect(video(root).muted).toBe(true);
    expect(root.querySelector('button[aria-label="Activer le son"]')).not.toBeNull();
  });
});
