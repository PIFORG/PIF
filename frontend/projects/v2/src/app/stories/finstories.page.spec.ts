import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { StoriesApi, type StorySummary } from '@pif/core/api/stories-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { of } from 'rxjs';
import { FinstoriesPage } from './finstories.page';

const story = (slug: string, over: Partial<StorySummary> = {}): StorySummary => ({
  slug,
  version: 1,
  title: slug,
  character: 'ADAM',
  summary: 'Acheter ou attendre ?',
  competency: 'DIVERSIFICATION',
  level: 'ROOKIE',
  relatedMissionSlug: null,
  durationMs: 65_000,
  media: { videoUrl: `/v/${slug}.mp4`, posterUrl: `/v/${slug}.jpg`, format: 'VIDEO' },
  progress: { positionMs: 0, completed: false, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: false },
  ...over,
});
const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

describe('FinStories (new look)', () => {
  const feed = vi.fn();

  async function open() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { queryParamMap: of(convertToParamMap({})) } },
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        {
          provide: StoriesApi,
          useValue: { feed, story: vi.fn(() => new Promise(() => undefined)), progress: vi.fn(), social: vi.fn(() => new Promise(() => undefined)), comments: vi.fn() },
        },
      ],
    });
    const fixture = TestBed.createComponent(FinstoriesPage);
    for (let i = 0; i < 4; i++) {
      await new Promise((resolve) => setTimeout(resolve, 0));
      await fixture.whenStable();
    }
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  it('says for each story what is invented and what is real', async () => {
    feed.mockResolvedValue({ weakestCompetency: null, stories: [story('ines-premiere-semaine'), story('ines-piazza-affari')] });
    const { root } = await open();
    const [first, milan] = [...root.querySelectorAll('.story')].map(text);
    expect(first).toContain('Personnages, entreprises et chiffres fictifs.');
    expect(milan).toContain('vraies séances de la Bourse de Milan');
  });

  it('gives Milan its colours and tells what is new, started or watched', async () => {
    feed.mockResolvedValue({
      weakestCompetency: 'DIVERSIFICATION',
      stories: [story('ines-piazza-affari', { character: 'INES' }), story('adam', { progress: { positionMs: 0, completed: true, reflection: null, updatedSinceLastWatch: false, watchedEarlierVersion: false } })],
    });
    const { root } = await open();
    const [milan, adam] = [...root.querySelectorAll('.story')];
    expect(milan.getAttribute('data-theme')).toBe('milano');
    expect(text(milan)).toContain('Bourse de Milan');
    expect(text(milan.querySelector('.chip'))).toBe('Nouveau');
    expect(adam.getAttribute('data-theme')).toBeNull();
    expect(text(adam.querySelector('.chip'))).toBe('Vu');
    expect(root.querySelectorAll('.ring')).toHaveLength(2);
    expect(text(root.querySelector('.priority'))).toContain('à travailler en premier');
    root.querySelector<HTMLButtonElement>('.ring')!.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(root.querySelector('[role="dialog"]')).toBeTruthy();
  });

  it('opens the reader over the gallery and closes it with Escape', async () => {
    feed.mockResolvedValue({ weakestCompetency: null, stories: [story('ines-premiere-semaine')] });
    const { fixture, root } = await open();
    root.querySelector<HTMLButtonElement>('.play')!.click();
    await fixture.whenStable();
    const dialog = root.querySelector('[role="dialog"]')!;
    expect(dialog).toBeTruthy();
    expect(root.querySelector('.gallery')!.hasAttribute('inert')).toBe(true);
    dialog.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    await fixture.whenStable();
    expect(root.querySelector('[role="dialog"]')).toBeNull();
  });
});
