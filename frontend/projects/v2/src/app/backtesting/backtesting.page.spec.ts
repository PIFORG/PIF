import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { BacktestApi, type BacktestMetrics, type BacktestResult } from '@pif/core/api/backtest-api';
import { MarketApi, PortfolioApi, rememberPortfolio, type InstrumentView } from '@pif/core/api/trading-api';
import { ApiError } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { BacktestingPage } from './backtesting.page';

/** Round test figures, not market data. */
const instrument = (symbol: string, name: string, market: string, over: Record<string, unknown> = {}) =>
  ({ symbol, name, market, currency: market === 'TN' ? 'TND' : market === 'FR' ? 'EUR' : 'USD', assetClass: 'EQUITY', sector: 'Santé', fictional: false, ...over }) as unknown as InstrumentView;
const instruments = [
  instrument('ALPHA', 'Alpha', 'TN'),
  instrument('ENERGIE', 'Énergie du Nord', 'TN', { sector: 'Pétrole et gaz' }),
  instrument('OLD', 'Ancien titre', 'TN', { fictional: true }),
  instrument('BTA', 'Bon du Trésor', 'TN', { assetClass: 'BOND' }),
  instrument('GAMMA', 'Gamma', 'US'),
];
const periods = [
  { market: 'TN', from: '2020-01-02', to: '2021-12-30', sessions: 500 },
  { market: 'US', from: '2020-02-03', to: '2020-12-30', sessions: 230 },
];
const measures = (totalReturn: number, over: Partial<BacktestMetrics> = {}): BacktestMetrics => ({
  sessions: 500,
  totalReturn,
  annualizedReturn: 0.05,
  volatility: 0.2,
  sharpe: 0.5,
  sharpeStandardError: 0.7,
  maxDrawdown: 0.3,
  sales: 2,
  winningSales: 1,
  ...over,
});
const result = (over: Partial<BacktestResult> = {}) =>
  ({
    assumptions: ['Une hypothèse.'],
    strategy: 'MA_CROSSOVER',
    symbols: ['ALPHA'],
    market: 'TN',
    currency: 'TND',
    start: '2020-01-02',
    end: '2021-12-30',
    initialCash: 100000,
    finalEquity: 110000,
    params: {},
    metrics: measures(0.1),
    reference: measures(0.25, { maxDrawdown: 0.4 }),
    fees: 12.5,
    impactCost: 3,
    dividends: 40,
    curve: [
      { date: '2020-01-02', equity: 100000, drawdown: 0, reference: 100000 },
      { date: '2021-12-30', equity: 110000, drawdown: 0, reference: 125000 },
    ],
    trades: [
      { date: '2020-01-03', symbol: 'ALPHA', side: 'BUY', quantity: 100, price: 10, fee: 2.5, impactCost: 1, gain: null },
      { date: '2020-02-03', symbol: 'ALPHA', side: 'SELL', quantity: 100, price: 9, fee: 2.25, impactCost: 1, gain: -104.75 },
    ],
    ...over,
  }) as BacktestResult;
const text = (el: Element | null | undefined) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';

describe('backtest page (new look)', () => {
  const api = { strategies: vi.fn(), run: vi.fn() };
  const portfolios = { list: vi.fn() };

  beforeEach(() => {
    localStorage.clear();
    api.strategies.mockReset().mockResolvedValue({ strategies: [], markets: periods, note: '' });
    api.run.mockReset().mockResolvedValue(result());
    portfolios.list.mockReset().mockResolvedValue({ portfolios: [{ id: 'dollars', name: 'Dollars', market: 'US' }] });
  });

  async function open(query: Record<string, string> = {}) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(query) } } },
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: MarketApi, useValue: { instruments: vi.fn().mockResolvedValue({ instruments }) } },
        { provide: PortfolioApi, useValue: portfolios },
        { provide: BacktestApi, useValue: api },
      ],
    });
    const fixture = TestBed.createComponent(BacktestingPage);
    const root = fixture.nativeElement as HTMLElement;
    const settle = async () => {
      for (let i = 0; i < 4; i++) {
        fixture.detectChanges();
        await fixture.whenStable();
      }
    };
    await settle();
    const button = (label: string) => [...root.querySelectorAll('button')].find((b) => text(b).startsWith(label));
    const click = async (label: string) => {
      button(label)!.click();
      await settle();
    };
    const type = async (selector: string, value: string, event = 'input') => {
      const field = root.querySelector(selector) as HTMLInputElement;
      field.value = value;
      field.dispatchEvent(new Event(event));
      await settle();
    };
    return { root, click, type, button, choices: () => [...root.querySelectorAll('.choice')].map(text), taken: () => [...root.querySelectorAll('.taken li > span')].map(text) };
  }

  it('offers the shares of one market, without the old fictional ones nor the bonds', async () => {
    const page = await open();
    expect(page.choices()).toEqual(['AlphaSanté', 'Énergie du NordPétrole et gaz']);
    await page.type('#bt-search', 'petrole');
    expect(page.choices()).toEqual(['Énergie du NordPétrole et gaz']);
    await page.click('États-Unis');
    expect(page.choices()).toEqual(['GammaSanté']);
    expect((page.root.querySelector('#bt-from') as HTMLInputElement).value).toBe('2020-02-03');
  });

  it('opens on the market of the account in use, or on the share asked for', async () => {
    rememberPortfolio('dollars');
    expect((await open()).choices()).toEqual(['GammaSanté']);
    TestBed.resetTestingModule();
    expect((await open({ symbol: 'ALPHA', strategy: 'MA_CROSSOVER' })).taken()).toEqual(['Alpha']);
  });

  it('says what is missing instead of running', async () => {
    const page = await open();
    expect(page.button('Lancer')!.disabled).toBe(true);
    expect(text(page.root)).toContain('Choisissez au moins un titre.');
    await page.click('Rééquilibrage');
    await page.click('Alpha');
    expect(text(page.root)).toContain('Choisissez au moins deux titres');
    await page.click('Énergie du Nord');
    expect(page.button('Lancer')!.disabled).toBe(false);
    await page.type('#bt-from', '2022-05-01', 'change');
    expect(page.button('Lancer')!.disabled).toBe(true);
    await page.type('#bt-from', '2020-01-02', 'change');
    await page.type('#bt-cash', '10');
    expect(text(page.root)).toContain('Le capital va de');
  });

  it('tests one share at a time for the averages, with a published rule', async () => {
    const page = await open();
    await page.click('Croisement');
    await page.click('Alpha');
    expect(page.choices()).toEqual([]);
    await page.type('#bt-search', 'nord');
    await page.click('Énergie du Nord');
    expect(page.taken()).toEqual(['Énergie du Nord']);
    await page.type('#bt-rule', '2', 'change');
    await page.click('Lancer');
    expect(api.run).toHaveBeenCalledWith({
      strategy: 'MA_CROSSOVER',
      symbols: ['ENERGIE'],
      start: '2020-01-02T00:00:00.000Z',
      end: '2021-12-30T00:00:00.000Z',
      params: { shortPeriod: 5, longPeriod: 150 },
      initialCash: 100000,
    });
  });

  it('compares with holding the same share, and says when luck may explain the result', async () => {
    const page = await open({ symbol: 'ALPHA' });
    await page.click('Lancer');
    const shown = text(page.root);
    expect(shown).toContain('il valait mieux garder le même titre sans rien faire');
    expect(shown).toContain('0,50 ± 1,37');
    expect(shown).toContain("le hasard peut l'expliquer");
    expect(shown).toContain('1 sur 2');
    expect(shown).toContain('Une hypothèse.');
    expect(page.root.querySelectorAll('.wide tbody tr').length).toBe(2);
  });

  it('warns when the settings no longer match the result shown', async () => {
    const page = await open({ symbol: 'ALPHA' });
    await page.click('Lancer');
    expect(page.root.querySelector('.stale')).toBeNull();
    await page.type('#bt-cash', '5000');
    expect(page.root.querySelector('.stale')).not.toBeNull();
  });

  it('does not annualise less than a year, and needs no reference for buying and holding', async () => {
    api.run.mockResolvedValue(
      result({ strategy: 'BUY_AND_HOLD', reference: null, metrics: measures(0.1, { annualizedReturn: null, sales: 0, winningSales: 0 }) }),
    );
    const page = await open({ symbol: 'ALPHA' });
    await page.click('Lancer');
    expect(text(page.root)).toContain("Moins d'un an de séances");
    expect(page.root.querySelector('.verdict')).toBeNull();
    expect(text(page.root)).not.toContain('Ventes gagnantes');
  });

  it('shows the reason of a refusal and no figure', async () => {
    api.run.mockRejectedValue(new ApiError(400, 'Pas assez de séances déjà rejouées.'));
    const page = await open({ symbol: 'ALPHA' });
    await page.click('Lancer');
    expect(text(page.root.querySelector('.k-error'))).toContain('Pas assez de séances');
    expect(page.root.querySelector('.metrics')).toBeNull();
  });
});
