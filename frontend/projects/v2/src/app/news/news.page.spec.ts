import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NewsApi } from '@pif/core/api/news-api';
import { ago, distinct, staleDays, subjectPicture, type Headline } from './news-list';
import { NewsPage } from './news.page';

const NOW = new Date(2026, 11, 30, 14, 0).getTime();
const item = (id: string, title: string, minutesAgo: number, more: Partial<Headline> = {}) =>
  ({ id, title, summary: `Titre original (en) : ${id}`, sector: 'Reuters', publishedAt: new Date(NOW - minutesAgo * 60_000).toISOString(), originalUrl: `https://example.test/${id}`, ...more }) as Headline;
const text = (el: Element | null | undefined) => (el?.textContent ?? '').replace(/\s+/g, ' ').trim();

describe('headlines', () => {
  it('keeps one line per title, newest first', () => {
    expect(distinct([item('a', 'Un', 50), item('b', 'Deux', 5), item('c', 'Un', 10)]).map((n) => n.id)).toEqual(['b', 'c']);
  });

  it('finds the picture of the subject in the title', () => {
    const names = ['Le baril de pétrole recule', 'Nvidia dévoile une puce', 'La Fed laisse ses taux inchangés', 'Un président élu au Chili', 'Rachat du groupe Kering', 'Wall Street ouvre en hausse'].map(subjectPicture);
    expect(names).toEqual(['energie', 'technologie', 'banque', 'monde', 'entreprise', 'bourse'].map((n) => `/news/${n}.jpg`));
  });

  it('says how long ago', () => {
    const at = (minutes: number) => ago(item('a', 'x', minutes).publishedAt, NOW);
    expect([at(0), at(5), at(125), at(24 * 60), at(3 * 24 * 60)]).toEqual(["à l'instant", 'il y a 5 min', 'il y a 2 h', 'il y a 1 jour', 'il y a 3 jours']);
  });

  it('says when the feed has fallen behind', () => {
    expect(staleDays([item('a', 'Un', 60)], NOW)).toBe(0);
    expect(staleDays([item('a', 'Un', 26 * 24 * 60)], NOW)).toBe(26);
  });
});

describe('live news page', () => {
  const api = { feed: vi.fn() };

  async function open(items: Headline[], availability = 'WAREHOUSE_FR') {
    api.feed.mockReset().mockResolvedValue({ items, availability, limitations: [] });
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: NewsApi, useValue: api }] });
    const fixture = TestBed.createComponent(NewsPage);
    const root = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let i = 0; i < 3; i++) {
        fixture.detectChanges();
        await fixture.whenStable();
      }
    };
    await settle();
    return { fixture, root, settle };
  }

  it('contacts no video site until a channel is started, then plays only that one', async () => {
    const { root, settle } = await open([item('a', 'Un', 5)]);
    expect(root.querySelector('iframe')).toBeNull();
    [...root.querySelectorAll<HTMLButtonElement>('.channels button')].find((b) => text(b).startsWith('CNBC'))!.click();
    await settle();
    expect(root.querySelectorAll('iframe')).toHaveLength(1);
    expect(root.querySelector('iframe')!.src).toContain('https://www.youtube-nocookie.com/embed/live_stream?channel=UCvJJ_dzjViJCoLf5uKUTwoA');
    expect(text(root.querySelector('h2'))).toBe('CNBC');
  });

  it('shows six headlines, then the next ones in their place', async () => {
    const { root, settle } = await open(Array.from({ length: 8 }, (_, i) => item(`n${i}`, `Titre ${i}`, i)));
    const titles = () => [...root.querySelectorAll('.wire h3')].map(text);
    expect(titles()).toHaveLength(6);
    [...root.querySelectorAll<HTMLButtonElement>('.turn button')].at(-1)!.click();
    await settle();
    expect(titles()).toEqual(['Titre 6', 'Titre 7']);
  });

  it('announces what arrives without moving what is being read', async () => {
    const { fixture, root, settle } = await open([item('a', 'Un', 5)]);
    api.feed.mockResolvedValue({ items: [item('b', 'Deux', 1), item('a', 'Un', 5)], availability: 'WAREHOUSE_FR', limitations: [] });
    await (fixture.componentInstance as unknown as { load(): Promise<void> }).load();
    await settle();
    const titles = () => [...root.querySelectorAll('.wire h3')].map(text);
    expect(titles()).toEqual(['Un']);
    expect(text(root.querySelector('.fresh'))).toBe('1 nouvelle dépêche');
    root.querySelector<HTMLButtonElement>('.fresh')!.click();
    await settle();
    expect(titles()).toEqual(['Deux', 'Un']);
  });

  it('asks for the photo without saying where the player comes from, and shows one of the subject when it fails', async () => {
    const { root, settle } = await open([item('a', 'La Fed attend', 5, { imageUrl: 'https://i.test/a.jpg' }), item('b', 'Le pétrole monte', 9)]);
    const src = () => [...root.querySelectorAll<HTMLImageElement>('.wire img')].map((i) => i.getAttribute('src'));
    expect(src()).toEqual(['https://i.test/a.jpg', '/news/energie.jpg']);
    const img = root.querySelector<HTMLImageElement>('.wire img')!;
    expect(img.getAttribute('referrerpolicy')).toBe('no-referrer');
    img.dispatchEvent(new Event('error'));
    await settle();
    expect(src()[0]).toBe('/news/banque.jpg');
  });

  it('says when the administrator stopped the feed', async () => {
    const { root } = await open([], 'PAUSED_BY_ADMIN');
    expect(text(root.querySelector('.wire'))).toContain('en pause');
  });
});
