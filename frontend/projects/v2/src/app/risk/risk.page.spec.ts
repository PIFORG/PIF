import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MarketApi, PortfolioApi, rememberPortfolio } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { pnlBins } from '@pif/risk/risk.controller';
import { RiskPage } from './risk.page';

/** Round test figures, not market prices. */
const account = (id: string, baseCurrency: string) => ({ id, name: id, baseCurrency, accountType: 'CTO', equity: 1000, positions: [] });
const known = (value: number) => ({ value, unavailableReason: null, requirement: '' });
const unknown = { value: null, unavailableReason: 'Le compte a 1 jour complet.', requirement: '' };
/** Twenty results from −100 to +90: the VaR at 95 % is the second worst, −90. */
const pnl = Array.from({ length: 20 }, (_, i) => -100 + 10 * i);
const line = (symbol: string, basis: string, shockPct: number, impact: number) => ({ symbol, value: 500, shockPct, impact, basis });
const analytics = {
  valuation: {},
  allocation: { cash: { value: 100, weight: 0.1 }, byInstrument: [{ name: 'BBB', label: 'BBB', value: 900, weight: 0.9 }], bySector: [], byAssetClass: [] },
  concentration: { largestWeight: known(0.9), exposure: known(0.9), hhi: known(1), effectiveHoldings: known(1) },
  risk: {
    valueAtRisk95: known(90), expectedShortfall95: known(95), holdingsVolatilityDaily: known(0.01), observations: 20, realizedVolatilityDaily: unknown,
    realizedVolatilityAnnualized: unknown, maxDrawdown: known(0.05), simulatedPnl: pnl,
    drawdown: [0, 0.05, 0.02].map((value, i) => ({ at: `2023-05-0${i + 1}T00:00:00Z`, value })),
  },
  stress: [
    { id: 'worst-1', name: 'La pire séance', description: 'Le 01/01/2020', status: 'MEASURED', hypothetical: false, impact: -50, impactPct: -0.05, equityAfter: 950, breakdown: [line('BBB', 'OWN', -10, -50), line('OLD', 'UNKNOWN', 0, 0)] },
    { id: 'solvency-equity', name: 'Choc réglementaire', description: 'Règlement', status: 'IMPOSED', hypothetical: true, impact: -390, impactPct: -0.39, equityAfter: 610, breakdown: [line('BBB', 'RULE', -39, -390)] },
  ],
  riskContributions: { available: true, tailDays: 2, byInstrument: [{ symbol: 'BBB', value: 900, weight: 0.9, tailLossContribution: 105, shareOfTailLoss: 1.1 }, { symbol: 'HDG', value: 10, weight: 0.01, tailLossContribution: -10, shareOfTailLoss: -0.1 }] },
  diversification: { meanPairwiseCorrelation: -0.2, unavailableReason: null, pairs: 1 },
};
const text = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

describe('risk page (new look)', () => {
  const analyticsOf = vi.fn();
  const preTradeRisk = vi.fn();

  beforeEach(() => {
    localStorage.clear();
    analyticsOf.mockReset().mockResolvedValue(analytics);
    preTradeRisk.mockReset().mockResolvedValue({
      note: 'Calcul sans passer d’ordre.',
      evaluation: { rejection: null },
      current: { exposure: 0.9, largestWeight: 0.9 },
      proposed: { cash: 60, exposure: 0.94, largestWeight: 0.94, maxPositionWeightPct: 50, withinPositionLimit: false },
      delta: { cash: -40, exposure: 0.04, largestWeight: 0.04 },
    });
  });

  async function open() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        {
          provide: MarketApi,
          useValue: {
            instruments: () =>
              Promise.resolve({
                instruments: [
                  { symbol: 'AAA', name: 'Alpha', market: 'TN' },
                  { symbol: 'BBB', name: 'Beta', market: 'FR' },
                  { symbol: 'IDX', name: 'Indice', market: 'FR', tradable: false },
                  { symbol: 'CCC', name: 'Gamma', market: 'FR' },
                ],
              }),
          },
        },
        {
          provide: PortfolioApi,
          useValue: {
            list: () => Promise.resolve({ portfolios: [account('dinars', 'TND'), account('euros', 'EUR')] }),
            get: (id: string) => Promise.resolve(account(id, id === 'euros' ? 'EUR' : 'TND')),
            history: () => Promise.resolve({ convention: '', points: [] }),
            analytics: analyticsOf,
            preTradeRisk,
          },
        },
      ],
    });
    const page = TestBed.createComponent(RiskPage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (label: string) => [...el.querySelectorAll('button')].find((b) => text(b).includes(label))!;
    return { el, button, settle };
  }

  it('puts in the tail exactly the sessions the VaR leaves out', () => {
    const bins = pnlBins(pnl, 90);
    expect(bins.reduce((n, b) => n + b.count, 0)).toBe(20);
    expect(bins.filter((b) => b.tail).reduce((n, b) => n + b.count, 0)).toBe(2);
    expect(bins.some((b) => Math.abs(b.to + 90) < 1e-9)).toBe(true);
  });

  it('keeps a distribution readable when one session is extreme', () => {
    expect(pnlBins([-100000, ...pnl], 90).length).toBeLessThanOrEqual(40);
    expect(pnlBins([0, 0, 0], 0)).toEqual([]);
  });

  it('shows what can be lost in the currency of the account', async () => {
    rememberPortfolio('euros');
    const { el } = await open();
    expect(text(el.querySelector('.big'))).toBe('90,000 €');
    expect(text(el.querySelector('.spread .k-hint'))).toContain('les 2 pires séances sur 20');
    expect(text(el.querySelector('.metrics'))).toContain('Le compte a 1 jour complet.');
  });

  it('opens a shock line by line and says what is not counted', async () => {
    const { el, button, settle } = await open();
    expect(text(el.querySelector('.shockDetail'))).toContain('Pas encore coté : non compté');
    button('Choc réglementaire').click();
    await settle();
    expect(text(el.querySelector('.shock[aria-pressed="true"]'))).toContain('Imposé');
    expect(text(el.querySelector('.shockDetail tbody'))).toContain('−39,00 %');
  });

  it('shows a line that gains on the worst days, and a negative correlation', async () => {
    const { el } = await open();
    expect(text(el.querySelector('.weights'))).toContain('−10,00 %');
    expect(text(el.querySelector('aside'))).toContain('−0,20');
  });

  it('tests an order of the market of the account, held line first, without placing it', async () => {
    rememberPortfolio('euros');
    const { el, settle } = await open();
    expect([...el.querySelectorAll('#rk-symbol option')].map((o) => text(o))).toEqual(['Beta (BBB)', 'Gamma (CCC)']);
    el.querySelector('aside form')!.dispatchEvent(new Event('submit'));
    await settle();
    expect(preTradeRisk).toHaveBeenCalledWith('euros', { symbol: 'BBB', side: 'BUY', type: 'MARKET', quantity: 10 });
    expect(text(el.querySelector('.answer'))).toContain('−40,000 €');
    expect(text(el.querySelector('.answer'))).toContain('dépassée');
  });

  it('ignores the late figures of the account that is no longer shown', async () => {
    let late: (value: unknown) => void = () => undefined;
    analyticsOf.mockImplementationOnce(() => new Promise((done) => (late = done)));
    const { el, button, settle } = await open();
    button('euros').click();
    await settle();
    late({ ...analytics, risk: { ...analytics.risk, valueAtRisk95: known(77) } });
    await settle();
    expect(text(el.querySelector('.big'))).toBe('90,000 €');
  });
});
