import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NewsApi } from '@pif/core/api/news-api';
import { MarketApi, PortfolioApi, rememberPortfolio, rememberedPortfolio, type InstrumentView, type PriceHistory } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { listOf, search, sessionLabels, sortBy } from './market-list';
import { MarketsPage } from './markets.page';
import { MarketRulesPage } from './rules.page';

/** Round test figures, not market data. */
const share = (name: string, market: string, currency: string, changePct: number | null, over: Record<string, unknown> = {}) =>
  ({
    symbol: name.toUpperCase(),
    name,
    market,
    currency,
    assetClass: 'EQUITY',
    sector: 'Santé',
    changePct,
    previousClose: 10,
    fees: { feeBps: 25, minFee: 0.5 },
    quote: changePct === null ? null : { mid: 10, bid: 9.9, ask: 10.1, spreadBps: 200, phase: 'CONTINUOUS', replayedSession: '2020-01-02' },
    ...over,
  }) as unknown as InstrumentView;
const shares = [
  share('Énergie du Nord', 'TN', 'TND', 2, { sector: 'Pétrole et gaz' }),
  share('Alpha', 'TN', 'TND', -1),
  share('Muet', 'TN', 'TND', null),
  share('Bon', 'TN', 'TND', 9, { assetClass: 'BOND' }),
  share('Beta', 'FR', 'EUR', 1),
  share('Gamma', 'US', 'USD', 3),
  share('Panier', 'US', 'USD', 4, { assetClass: 'FUND', quote: { mid: 10, bid: 9.9, ask: 10.1, spreadBps: 0.3, phase: 'CONTINUOUS', replayedSession: '2020-01-02' } }),
];
const history = (symbol: string, range = '1M') => ({ symbol, range, points: [{ at: '2026-12-01T00:00:00Z', mid: 10 }, { at: '2026-12-02T00:00:00Z', mid: 11 }] }) as PriceHistory;
const names = (list: InstrumentView[]) => list.map((i) => i.name);
const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

describe('market list', () => {
  it('shows one market at a time, and what is followed on all of them', () => {
    expect(names(listOf(shares, 'shares', 'TN', new Set()))).toEqual(['Énergie du Nord', 'Alpha', 'Muet']);
    expect(names(listOf(shares, 'funds', 'US', new Set()))).toEqual(['Panier']);
    expect(names(listOf(shares, 'watched', 'TN', new Set(['BETA', 'ALPHA'])))).toEqual(['Alpha', 'Beta']);
  });

  it('finds a name or a sector without its accents', () => {
    expect(names(search(shares, 'energie', null))).toEqual(['Énergie du Nord']);
    expect(names(search(shares, 'petrole', null))).toEqual(['Énergie du Nord']);
    expect(names(search(shares, 'a', 'Pétrole et gaz'))).toEqual(['Énergie du Nord']);
  });

  it('keeps a share without a price at the end, both ways', () => {
    const tunis = shares.slice(0, 3);
    expect(names(sortBy(tunis, { key: 'change', way: -1 }))).toEqual(['Énergie du Nord', 'Alpha', 'Muet']);
    expect(names(sortBy(tunis, { key: 'change', way: 1 }))).toEqual(['Alpha', 'Énergie du Nord', 'Muet']);
    expect(names(sortBy(tunis, { key: 'name', way: 1 }))).toEqual(['Alpha', 'Énergie du Nord', 'Muet']);
  });

  it('names a session by its distance to now, not by a date that is not the one replayed', () => {
    expect(sessionLabels(history('A'))).toEqual(['Il y a 1 séance', 'Maintenant']);
    expect(sessionLabels(history('A', '1D'))[0]).toMatch(/^Hier, \d\d:\d\d$/);
  });
});

describe('markets page (new look)', () => {
  const market = { instruments: vi.fn(), watchlist: vi.fn(), watch: vi.fn(), unwatch: vi.fn(), history: vi.fn(), fundamentals: vi.fn(), rules: vi.fn(), status: vi.fn() };
  const portfolios = { list: vi.fn() };
  const news = { feed: vi.fn() };

  beforeEach(() => {
    localStorage.clear();
    market.instruments.mockReset().mockResolvedValue({ instruments: shares, closedMarkets: [] });
    market.status.mockReset().mockResolvedValue({ replay: { session: '2020-01-02', position: 5, sessions: 40, loop: 2 } });
    market.watchlist.mockReset().mockResolvedValue({ items: [] });
    market.watch.mockReset().mockImplementation((symbol: string) => Promise.resolve({ items: [{ instrument: { symbol } }] }));
    market.unwatch.mockReset().mockResolvedValue({ items: [] });
    market.history.mockReset().mockImplementation((symbol: string, range: string) => Promise.resolve(history(symbol, range)));
    market.fundamentals.mockReset().mockResolvedValue({ fiscalYear: null, statements: {}, ratios: {}, provenance: { description: '' } });
    portfolios.list.mockReset().mockResolvedValue({ portfolios: [{ id: 'dinars', name: 'Dinars', market: 'TN' }, { id: 'euros', name: 'Euros', market: 'FR' }] });
    news.feed.mockReset().mockResolvedValue({ availability: 'AVAILABLE', items: [] });
  });

  function setUp() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: MarketApi, useValue: market },
        { provide: PortfolioApi, useValue: portfolios },
        { provide: NewsApi, useValue: news },
      ],
    });
  }

  async function open() {
    setUp();
    const fixture = TestBed.createComponent(MarketsPage);
    const root = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let i = 0; i < 4; i++) {
        fixture.detectChanges();
        await fixture.whenStable();
      }
    };
    await settle();
    const click = async (el: Element | null | undefined) => {
      (el as HTMLElement).click();
      await settle();
    };
    return { fixture, root, settle, click, listed: () => [...root.querySelectorAll('.pick')].map(text), cards: () => [...root.querySelectorAll('.account')] };
  }

  it('opens on the market of the account in use, in one currency', async () => {
    rememberPortfolio('euros');
    const { root, listed } = await open();
    expect(listed()).toEqual(['Beta']);
    expect(text(root.querySelector('.list'))).toContain('€');
    expect(text(root.querySelector('.list'))).not.toContain('DT');
  });

  it('shows the share clicked and reads its curve', async () => {
    const { root, click, listed } = await open();
    expect(listed()).toEqual(['Alpha', 'Énergie du Nord', 'Muet']);
    await click(root.querySelectorAll('.pick')[1]);
    expect(text(root.querySelector('.sheet h2'))).toBe('Énergie du Nord');
    expect(market.history).toHaveBeenLastCalledWith('ÉNERGIE DU NORD', '1M');
    await click(root.querySelectorAll('.periods button')[3]);
    expect(market.history).toHaveBeenLastCalledWith('ÉNERGIE DU NORD', '6M');
  });

  it('does not let a late curve replace that of the share now shown', async () => {
    let answer!: (h: PriceHistory) => void;
    market.history.mockImplementationOnce(() => new Promise((resolve) => (answer = resolve)));
    const { root, click, settle } = await open();
    await click(root.querySelectorAll('.pick')[1]);
    answer({ ...history('ALPHA'), points: [] });
    await settle();
    expect(text(root.querySelector('.curve'))).toContain('+10,00');
  });

  it('trades with the account of the market of the share', async () => {
    const { root, click, cards } = await open();
    const go = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await click(cards()[1]);
    await click(root.querySelector('.act .k-cta'));
    expect(rememberedPortfolio()).toBe('euros');
    expect(go).toHaveBeenCalledWith(['/trading'], { queryParams: { symbol: 'BETA' } });
  });

  it('offers to open an account when the player has none on that market', async () => {
    const { root, click, cards } = await open();
    await click(cards()[2]);
    expect(root.querySelector('.act .k-cta')).toBeNull();
    expect(root.querySelector('.act a')?.getAttribute('href')).toBe('/portfolios?compte=USD-CTO');
  });

  it('asks for published accounts on the shares of Tunis only', async () => {
    const { click, cards } = await open();
    expect(market.fundamentals).toHaveBeenCalledWith('ALPHA');
    market.fundamentals.mockClear();
    await click(cards()[1]);
    await click(cards()[2]);
    expect(market.fundamentals).not.toHaveBeenCalled();
  });

  it('follows and stops following a share, and says when it could not', async () => {
    const { root, click } = await open();
    await click(root.querySelector('.list .star'));
    expect(market.watch).toHaveBeenCalledWith('ALPHA');
    expect(root.querySelector('.list .star')?.getAttribute('aria-pressed')).toBe('true');
    await click(root.querySelector('.list .star'));
    expect(market.unwatch).toHaveBeenCalledWith('ALPHA');
    market.watch.mockRejectedValueOnce(new Error('non'));
    await click(root.querySelector('.list .star'));
    expect(text(root.querySelector('[role=alert]'))).toContain("n'a pas pu être changée");
  });

  it('never rounds a real gap down to nothing', async () => {
    const { root, click, cards } = await open();
    await click(cards()[2]);
    await click([...root.querySelectorAll('.k-tabs button')].find((b) => text(b).startsWith('Fonds')));
    expect(text(root.querySelector('.list tbody tr'))).toContain('< 0,01 %');
  });

  it('says where the replay of Tunis stands, and nothing for the other markets', async () => {
    const { root, fixture } = await open();
    expect(text(root.querySelector('[aria-labelledby="mk-source"]'))).toContain('5 sur 40');
    expect(text(root.querySelector('[aria-labelledby="mk-source"]'))).toContain('2e');
    [...root.querySelectorAll<HTMLButtonElement>('.account')].find((b) => text(b).includes('France'))!.click();
    await fixture.whenStable();
    expect(root.querySelector('[aria-labelledby="mk-source"]')).toBeNull();
  });

  it('says a market is closed by the operator', async () => {
    market.instruments.mockResolvedValue({ instruments: shares, closedMarkets: [{ market: 'TN', reason: 'essai' }] });
    const { root } = await open();
    expect(text(root.querySelector('[role=status]'))).toContain('Motif : essai');
  });

  it('tells the failure of the prices and reads them again', async () => {
    market.instruments.mockRejectedValueOnce(new Error('non'));
    const { root, click, listed } = await open();
    await click(root.querySelector('[role=alert] button'));
    expect(root.querySelector('[role=alert]')).toBeNull();
    expect(listed()).toHaveLength(3);
  });

  it('compares the rules of the three markets, or shows one alone', async () => {
    const cell = (rule: string, status: string) => ({ rule, status, game: 'jeu', source: 'texte' });
    market.rules.mockResolvedValue({
      markets: [{ id: 'TN', name: 'T', data: '' }, { id: 'FR', name: 'F', data: '' }, { id: 'US', name: 'U', data: '' }],
      rows: [{ id: 'pas', topic: 'Pas', tn: cell('règle tn', 'APPLIED'), fr: cell('règle fr', 'APPLIED'), us: cell('règle us', 'NOT_APPLIED') }],
    });
    setUp();
    const fixture = TestBed.createComponent(MarketRulesPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelectorAll('tbody td')).toHaveLength(3);
    expect([...root.querySelectorAll('.tally li')].map((li) => text(li).replace(' ', ''))).toEqual(['Appliqué2', 'Nonsimulé1']);
    ([...root.querySelectorAll('.k-tabs button')][3] as HTMLElement).click();
    fixture.detectChanges();
    expect([...root.querySelectorAll('tbody td')].map((td) => text(td.querySelector('p')))).toEqual(['règle us']);
  });
});
