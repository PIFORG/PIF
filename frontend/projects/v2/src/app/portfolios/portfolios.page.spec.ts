import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PortfolioApi, rememberPortfolio } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { movementText } from '@pif/trading/trading-format';
import { PortfoliosPage } from './portfolios.page';

/** Round test figures, not market prices. */
const account = (id: string, baseCurrency: string) => ({
  id, name: id, baseCurrency, accountType: 'CTO', status: 'ACTIVE', version: 4, asOf: '2023-05-30T10:00:00Z', equity: 1100, profit: 100, netContributions: 1000,
  cash: 100, availableCash: 100, reservedCash: 0, positionsValue: 1000, feesPaid: 1, positions: [],
});
const known = (value: number) => ({ value, unavailableReason: null, requirement: '' });
const unknown = { value: null, unavailableReason: 'Moins de 20 observations.', requirement: '' };
const analytics = {
  valuation: { liquidationValue: 1090, spreadCost: 2 },
  reconciliation: { description: '', equity: 1100, netContributions: 1000, profit: 100, realizedPnl: 40, unrealizedPnl: 60, difference: 0, cashMatchesLedger: true },
  allocation: { cash: { value: 100, weight: 0.1 }, byInstrument: [], bySector: [], byAssetClass: [] },
  concentration: { largestWeight: known(0.5), exposure: known(0.9), hhi: known(1), effectiveHoldings: known(2) },
  performance: { profit: known(100), timeWeightedReturn: known(0.1), moneyWeightedReturn: unknown, completeDays: 3 },
  risk: {
    valueAtRisk95: unknown, expectedShortfall95: unknown, holdingsVolatilityDaily: unknown, observations: 3, realizedVolatilityDaily: unknown,
    realizedVolatilityAnnualized: unknown, maxDrawdown: known(-0.05),
  },
  stress: [],
};
const entry = { id: 'e', type: 'TURBO_TRADE', amount: -50, balanceAfter: 100, executionId: null, description: 'Achat de turbos', occurredAt: '2023-05-30T10:00:00Z' };
const text = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ') ?? '';

describe('portfolios page (new look)', () => {
  const cashFlow = vi.fn();
  const create = vi.fn();
  const analyticsOf = vi.fn();
  let list: ReturnType<typeof account>[];

  beforeEach(() => {
    localStorage.clear();
    cashFlow.mockReset().mockImplementation((id: string) => Promise.resolve({ ...account(id, 'EUR'), version: 5 }));
    create.mockReset().mockResolvedValue(account('neuf', 'USD'));
    analyticsOf.mockReset().mockResolvedValue(analytics);
    list = [account('dinars', 'TND'), account('euros', 'EUR')];
  });

  async function open(compte?: string) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(compte ? { compte } : {}) } } },
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        {
          provide: PortfolioApi,
          useValue: {
            list: () => Promise.resolve({ portfolios: list }),
            get: (id: string) => Promise.resolve([...list, account('neuf', 'USD')].find((p) => p.id === id)),
            analytics: analyticsOf,
            history: () => Promise.resolve({ convention: '', points: [] }),
            orders: () => Promise.resolve({ orders: [] }),
            executions: () => Promise.resolve({ executions: [] }),
            cashEntries: () => Promise.resolve({ entries: [entry] }),
            cashFlow,
            create,
          },
        },
      ],
    });
    const page = TestBed.createComponent(PortfoliosPage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (label: string) => [...el.querySelectorAll('button')].find((b) => text(b).includes(label))!;
    const type = async (id: string, value: string) => {
      const input = el.querySelector<HTMLInputElement>(id)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await settle();
    };
    return { el, button, settle, type };
  }

  it('reopens the account used last, and shows each one in its own currency', async () => {
    rememberPortfolio('euros');
    const { el } = await open();
    expect(text(el.querySelector('.account[aria-pressed="true"]'))).toContain('1 100,000 €');
    expect(text(el.querySelector('.account'))).toContain('1 100,000 DT');
    expect(text(el.querySelector('.big'))).toBe('1 100,000 €');
  });

  it('says why a figure cannot be computed, never a silent zero', async () => {
    const { el } = await open();
    expect(text(el.querySelector('.metrics'))).toContain('Pas encore calculable');
    expect(text(el.querySelector('.metrics'))).toContain('Moins de 20 observations.');
  });

  it('names every movement of money, turbos included', async () => {
    const { el, button, settle } = await open();
    button("Mouvements d'argent").click();
    await settle();
    expect(text(el.querySelector('.k-table tbody th'))).toBe('Turbo');
  });

  it('puts the first English entries in French', () => {
    expect(movementText('Bought 30 SPY at 280.400 $')).toBe('Achat de 30 SPY à 280,400 $');
    expect(movementText('Retrait virtuel')).toBe('Retrait virtuel');
  });

  it('pays money in, in the currency of the account', async () => {
    rememberPortfolio('euros');
    const { el, settle, type } = await open();
    await type('#pf-amount', '500');
    el.querySelector('mtr-cash-flow form')!.dispatchEvent(new Event('submit'));
    await settle();
    expect(cashFlow).toHaveBeenCalledWith('euros', { type: 'DEPOSIT', amount: 500, expectedVersion: 4 });
    expect(text(el.querySelector('[role="status"]'))).toContain('500,000 €');
  });

  it('opens the account another page asked for', async () => {
    const { el, settle, type } = await open('USD-CTO');
    expect(el.querySelector<HTMLInputElement>('input[type="radio"]:checked')?.value).toBe('USD-CTO');
    await type('#pf-name', 'New York');
    el.querySelector('mtr-create-account form')!.dispatchEvent(new Event('submit'));
    await settle();
    expect(create).toHaveBeenCalledWith({ name: 'New York', initialCapital: 100000, currency: 'USD', accountType: 'CTO' });
    expect(text(el.querySelector('.account[aria-pressed="true"]'))).toContain('neuf');
  });

  it('ignores the late figures of the account that is no longer shown', async () => {
    let late: (value: unknown) => void = () => undefined;
    analyticsOf.mockImplementationOnce(() => new Promise((done) => (late = done)));
    const { el, button, settle } = await open();
    button('euros').click();
    await settle();
    late({ ...analytics, performance: { ...analytics.performance, timeWeightedReturn: known(0.99) } });
    await settle();
    expect(text(el.querySelector('.returns'))).not.toContain('99');
  });
});
