import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { LearningApi } from '@pif/core/api/learning-api';
import { MarketApi, PortfolioApi, rememberPortfolio, rememberedPortfolio, type EquityHistory, type InstrumentView } from '@pif/core/api/trading-api';
import { ApiError } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { HomePage } from './home.page';
import { boardOf } from '../shared/market-board';
import { gainSince, gainsByDay } from './home-figures';

/** Round test figures, not market data. */
const point = (at: string, equity: number, netContributions: number, current = false) => ({ at, equity, netContributions, current });
const history = {
  convention: '',
  points: [point('2026-12-01T10:00:00Z', 1000, 1000), point('2026-12-02T00:00:00Z', 1040, 1000), point('2026-12-03T00:00:00Z', 1100, 1000), point('2026-12-03T09:00:00Z', 1089, 1000, true)],
} as EquityHistory;
const account = (id: string, market: string, baseCurrency: string, profit: number) => ({ id, name: id, market, baseCurrency, accountType: 'CTO', equity: 1000 + profit, profit, availableCash: 500 });
const analytics = (derivativesValue?: number, positionsValue = 100) => ({ valuation: { derivativesValue, positionsValue }, risk: { valueAtRisk95: { value: 25, unavailableReason: null } } });
const share = (symbol: string, market: string, changePct: number | null, assetClass = 'EQUITY') =>
  ({ symbol, name: symbol, market, assetClass, changePct, quote: { mid: 10, replayedSession: '2020-01-02' } }) as unknown as InstrumentView;
const shares = [share('Alpha', 'TN', 2), share('Beta', 'TN', 0), share('Gamma', 'TN', -3), share('Delta', 'TN', null), share('Bon', 'TN', 9, 'BOND'), share('Epsilon', 'FR', 1)];
const learning = {
  unlockedLevel: 'STRATEGIST',
  stats: { missionsPassed: 1, playableMissions: 10 },
  activeSessions: [] as unknown[],
  recommendations: [{ slug: 'un', title: 'Mission un', reason: 'Pour la suite.' }, { slug: 'deux', title: 'Mission deux', reason: 'Pour la suite.' }],
};
const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

describe('home figures', () => {
  it('never counts a deposit as a gain', () => {
    const points = [point('2026-12-02T00:00:00Z', 1040, 1000), point('2026-12-02T09:00:00Z', 1550, 1500, true)];
    expect(gainSince([point('2026-12-01T10:00:00Z', 1000, 1000), ...points])).toEqual({ amount: 10, share: null, opening: false });
  });

  it('compares with the last end of day, or with the opening on the first day', () => {
    expect(gainSince(history.points)).toEqual({ amount: -11, share: -0.01, opening: false });
    expect(gainSince([history.points[0], history.points[3]])).toMatchObject({ amount: 89, opening: true });
    expect(gainSince(history.points.slice(0, 1))).toBeNull();
  });

  it('names an end of day by the day that ends', () => {
    expect(gainsByDay(history.points).map((d) => [d.label, d.gain])).toEqual([['Ouverture, 1 déc.', 0], ['Fin du 1 déc.', 40], ['Fin du 2 déc.', 100], ['Maintenant', 89]]);
  });

  it('counts the shares of one market only, without bonds nor shares that have no price', () => {
    expect(boardOf(shares, 'TN')).toMatchObject({ session: '2020-01-02', up: 1, flat: 1, down: 1, best: { symbol: 'Alpha' }, worst: { symbol: 'Gamma' } });
    expect(boardOf(shares, 'FR')).toMatchObject({ up: 1, down: 0, worst: null });
    expect(boardOf(shares, 'US')).toMatchObject({ session: null, up: 0, best: null });
  });
});

describe('home page (new look)', () => {
  const portfolios = { list: vi.fn(), analytics: vi.fn(), history: vi.fn() };
  const market = { instruments: vi.fn(), watchlist: vi.fn() };
  const learn = { profile: vi.fn() };
  let user: Record<string, unknown>;

  beforeEach(() => {
    localStorage.clear();
    user = { firstName: 'Ada', lastName: 'Test', role: 'INVESTOR', emailVerified: true, mfaEnabled: true };
    portfolios.list.mockReset().mockResolvedValue({ portfolios: [account('dinars', 'TN', 'TND', 89), account('dollars', 'US', 'USD', -5)] });
    portfolios.analytics.mockReset().mockResolvedValue(analytics());
    portfolios.history.mockReset().mockResolvedValue(history);
    market.instruments.mockReset().mockResolvedValue({ instruments: shares, closedMarkets: [] });
    market.watchlist.mockReset().mockResolvedValue({ items: [] });
    learn.profile.mockReset().mockResolvedValue(learning);
  });

  async function open() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => user } },
        { provide: PortfolioApi, useValue: portfolios },
        { provide: MarketApi, useValue: market },
        { provide: LearningApi, useValue: learn },
      ],
    });
    vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const page = TestBed.createComponent(HomePage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    await settle();
    const el = page.nativeElement as HTMLElement;
    const card = (title: string) => [...el.querySelectorAll('section')].find((s) => text(s.querySelector('h2')).includes(title));
    return { el, card, settle };
  }

  it('shows each account in its currency, and the day of the chosen one', async () => {
    const { el } = await open();
    expect([...el.querySelectorAll('.account strong')].map(text)).toEqual(['1 089,000 DT', '995,000 $']);
    expect(text(el.querySelector('.big'))).toBe('−11,000 DT');
    expect(text(el.querySelector('.head'))).toContain('−1,00 %');
    expect(text(el.querySelector('.returns'))).toContain('25,000 DT');
  });

  it('opens the account chosen on another page, and drops a late answer for the one left', async () => {
    rememberPortfolio('dollars');
    let late: (h: EquityHistory) => void = () => undefined;
    portfolios.history.mockImplementation((id: string) => (id === 'dollars' ? new Promise((done) => (late = done)) : Promise.resolve(history)));
    portfolios.analytics.mockImplementation((id: string) => Promise.resolve(analytics(id === 'dollars' ? -300 : undefined)));
    const { el, settle } = await open();
    expect(el.querySelector('[aria-pressed="true"] .name')?.textContent).toBe('dollars');
    el.querySelector<HTMLButtonElement>('.account')!.click();
    await settle();
    late({ ...history, points: [point('2026-12-01T10:00:00Z', 1, 1), point('2026-12-01T11:00:00Z', 9, 1, true)] });
    await settle();
    expect(text(el.querySelector('.big'))).toBe('−11,000 DT');
    expect(rememberedPortfolio()).toBe('dinars');
  });

  it('gives no loss figure to an account that only holds cash', async () => {
    portfolios.analytics.mockResolvedValue(analytics(undefined, 0));
    const { el } = await open();
    expect(text(el.querySelector('.returns'))).toContain('Aucune');
  });

  it('stands the three markets, brings the right account to the desk, offers to open the missing one', async () => {
    market.instruments.mockResolvedValue({ instruments: shares, closedMarkets: [{ market: 'FR', open: false, closedAt: '', reason: '' }] });
    const { el } = await open();
    const [tunis, paris, newYork] = [...el.querySelectorAll('.markets li')];
    expect(text(tunis)).toContain('Séance du 02/01/2020');
    expect([...tunis.querySelectorAll('.breadth p span')].map(text)).toEqual(['1 en hausse', '1 stable', '1 en baisse']);
    expect(text(tunis.querySelector('.extremes'))).toBe('Alpha+2,00 %Gamma−3,00 %');
    expect(text(paris)).toContain("Fermé par l'opérateur");
    expect(paris.querySelector('a')?.getAttribute('href')).toBe('/portfolios?compte=EUR-CTO');
    expect(text(newYork)).toContain('Pas encore de cours.');
    newYork.querySelector('a')!.click();
    expect(rememberedPortfolio()).toBe('dollars');
  });

  it('gives one next mission, the one under way first', async () => {
    const first = await open();
    expect(text(first.card('Votre parcours'))).toContain('1 mission réussie sur 10');
    expect(first.el.querySelectorAll('.mission')).toHaveLength(1);
    expect(first.el.querySelector('.mission a')?.getAttribute('href')).toBe('/learn/missions/un');
    TestBed.resetTestingModule();
    learn.profile.mockResolvedValue({ ...learning, activeSessions: [{ id: 's7', kind: 'MISSION', missionTitle: 'Mission sept', currentStep: 4 }] });
    const { el } = await open();
    expect([...el.querySelector('.mission')!.children].map(text)).toEqual(['Mission sept', 'Continuer']);
    expect(el.querySelector('.mission a')?.getAttribute('href')).toBe('/learn/sessions/s7');
  });

  it('lists only what is left to do, and nothing when all is done', async () => {
    const done = await open();
    expect(done.card('À faire')).toBeUndefined();
    TestBed.resetTestingModule();
    user = { ...user, role: 'ADMIN', mfaEnabled: false };
    const { card } = await open();
    expect(text(card('À faire'))).toContain('double vérification');
    expect(text(card('À faire'))).not.toContain('e-mail');
  });

  it('shows the followed shares when there are some', async () => {
    market.watchlist.mockResolvedValue({ items: [{ addedAt: '', instrument: shares[0] }, { addedAt: '', instrument: shares[5] }] });
    const { card } = await open();
    const rows = [...card('Titres suivis')!.querySelectorAll('li')];
    expect(rows[0].querySelector('a')?.getAttribute('href')).toBe('/trading?symbol=Alpha');
    // no account in Paris: nothing to open the desk with
    expect(rows[1].querySelector('a')).toBeNull();
  });

  it('guides a newcomer without any account', async () => {
    portfolios.list.mockResolvedValue({ portfolios: [] });
    const { el, card } = await open();
    expect(card('Commencez par ouvrir un compte')).toBeDefined();
    expect(portfolios.history).not.toHaveBeenCalled();
    expect(el.querySelectorAll('.markets li')).toHaveLength(3);
  });

  it('keeps the rest of the page when one part cannot be read', async () => {
    market.instruments.mockRejectedValueOnce(new ApiError(500, 'Marchés en panne.', 'INTERNAL'));
    learn.profile.mockRejectedValue(new ApiError(500, 'Parcours en panne.', 'INTERNAL'));
    const { el, card, settle } = await open();
    expect(text(el.querySelector('.big'))).toBe('−11,000 DT');
    expect(text(card('Votre parcours'))).toContain('Parcours en panne.');
    expect(text(card('Les trois marchés'))).toContain('Marchés en panne.');
    card('Les trois marchés')!.querySelector('button')!.click();
    await settle();
    expect(el.querySelectorAll('.markets li')).toHaveLength(3);
  });
});
