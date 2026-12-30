import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BacktestApi, type BacktestMetrics, type BacktestResult } from '../core/api/backtest-api';
import { MarketApi, PortfolioApi, type InstrumentView } from '../core/api/trading-api';
import { ApiError } from '../core/api/types';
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

async function settle<T>(fixture: ComponentFixture<T>) {
  for (let i = 0; i < 3; i += 1) {
    await new Promise((resolve) => setTimeout(resolve, 0));
    await fixture.whenStable();
  }
}

describe('BacktestingPage', () => {
  let run: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    localStorage.clear();
    run = vi.fn().mockResolvedValue(result());
  });

  async function render() {
    TestBed.configureTestingModule({
      imports: [BacktestingPage],
      providers: [
        provideRouter([]),
        { provide: MarketApi, useValue: { instruments: vi.fn().mockResolvedValue({ instruments }) } },
        { provide: PortfolioApi, useValue: { list: vi.fn().mockResolvedValue({ portfolios: [] }) } },
        { provide: BacktestApi, useValue: { run, strategies: vi.fn().mockResolvedValue({ strategies: [], markets: periods, note: '' }) } },
      ],
    });
    const fixture = TestBed.createComponent(BacktestingPage);
    await settle(fixture);
    const root = fixture.nativeElement as HTMLElement;
    const click = async (label: string) => {
      [...root.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(label))!.click();
      await settle(fixture);
    };
    return { root, click };
  }

  it('offers only real replayed shares and runs on the chosen one', async () => {
    const { root, click } = await render();
    expect(root.querySelector('h1')?.textContent).toBe('Backtest');
    expect(root.textContent).not.toContain('Ancien titre');
    await click('Alpha');
    await click('Lancer');
    expect(run.mock.calls[0][0].symbols).toEqual(['ALPHA']);
    expect(root.textContent).toContain('Une hypothèse.');
  });

  it('surfaces a run error without inventing metrics', async () => {
    run.mockRejectedValue(new ApiError(503, 'Service unavailable.'));
    const { root, click } = await render();
    await click('Alpha');
    await click('Lancer');
    expect(root.textContent).toContain('Service unavailable.');
    expect(root.querySelector('.tr-metricGrid')).toBeNull();
  });
});
