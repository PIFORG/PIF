import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { OptionsApi, PortfolioApi, type OptionQuote } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { OptionsPage } from './options.page';

/** Round test figures, not market prices. */
const quote = (right: 'CALL' | 'PUT', strike: number): OptionQuote => ({
  contract: `TEST-${right}-${strike}`, right, strike, expiry: '2019-06-21', bid: 9, ask: 11, mid: 10, halfSpread: 1, delta: 0.5, gamma: 0.01,
  vega: 0.1, theta: -0.1, rho: 0.1, sigma: 0.2, days: 10, tradable: true, closedReason: null, asOf: '2019-06-11T15:00:00Z',
});
const account = (id: string, baseCurrency: string) => ({ id, name: id, baseCurrency, status: 'ACTIVE', version: 7, equity: 1000, availableCash: 1000 });
const chain = (id: string) => ({
  session: '2019-06-11',
  spot: { symbol: 'SPY', price: 101, asOf: '2019-06-11T15:00:00Z', phase: null },
  inputs: { eve: '2019-06-10', vix9d: 20, vix: 20, vix3m: 20, ivToVix: 1, dtb3: 2, rate: 0.02, dividends12m: 2, eveClose: 100, dividendYield: 0.02, commissionPerContract: 1 },
  expiries: [{ expiry: '2019-06-21', days: 10, sigma: 0.2, rows: [95, 100, 105].map((strike) => ({ strike, call: quote('CALL', strike), put: quote('PUT', strike) })) }],
  positions: [],
  portfolio: account(id, 'USD'),
});

describe('options page (new look)', () => {
  const trade = vi.fn();
  const chainOf = vi.fn();
  let list: ReturnType<typeof account>[];

  beforeEach(() => {
    localStorage.clear();
    trade.mockReset().mockResolvedValue({ trade: { kind: 'SELL', quantity: -2, contract: 'TEST-PUT-100', price: 9, fee: 2, secFee: 0 } });
    chainOf.mockReset().mockImplementation((id: string) => Promise.resolve(chain(id)));
    list = [account('dinars', 'TND'), account('dollars', 'USD')];
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: PortfolioApi, useValue: { list: () => Promise.resolve({ portfolios: list }) } },
        { provide: OptionsApi, useValue: { chain: chainOf, book: () => Promise.resolve({ positions: [], trades: [] }), trade } },
      ],
    });
  });

  async function open() {
    const page = TestBed.createComponent(OptionsPage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (text: string) => [...el.querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? b.textContent)?.includes(text))!;
    return { el, button, settle, page };
  }

  it('reads the chain of the dollar account and marks the strike closest to SPY', async () => {
    const { el } = await open();
    expect(chainOf).toHaveBeenCalledWith('dollars');
    expect(el.querySelector('.atm .strike')?.textContent).toBe('100');
    expect(el.querySelectorAll('.chain tbody tr')).toHaveLength(3);
  });

  it('sells at the bid, says what stays reserved and sends the order as shown', async () => {
    const { el, button, settle } = await open();
    button('Vendre le put 100').click();
    await settle();
    const input = el.querySelector<HTMLInputElement>('#op-quantity')!;
    input.value = '1000';
    input.dispatchEvent(new Event('input'));
    input.dispatchEvent(new Event('change'));
    expect(input.value).toBe('100');
    input.value = '2';
    input.dispatchEvent(new Event('input'));
    await settle();
    const text = el.querySelector('.ticket')!.textContent!.replace(/\s/g, ' ');
    expect(text).toContain('1 800,00 $'); // 9 × 100 × 2
    expect(text).toContain('20 000,00 $ resteront réservés'); // 100 × 100 × 2
    button('Vendre 2 contrats').click();
    await settle();
    expect(trade).toHaveBeenCalledWith('dollars', expect.objectContaining({ contract: 'TEST-PUT-100', side: 'SELL', quantity: 2, expectedVersion: 7 }));
    expect(el.querySelector('[role=status]')?.textContent).toContain('Vendu 2');
  });

  it('asks for a dollar account when there is none', async () => {
    list = [account('dinars', 'TND')];
    const { el } = await open();
    expect(el.textContent).toContain('Il faut un compte en dollars');
    expect(chainOf).not.toHaveBeenCalled();
  });

  it('ignores the late answer of an account that is no longer selected', async () => {
    list = [account('first', 'USD'), account('second', 'USD')];
    let late: (value: unknown) => void = () => undefined;
    chainOf.mockImplementationOnce(() => new Promise((done) => (late = done)));
    const { el, settle } = await open();
    const select = el.querySelector<HTMLSelectElement>('#op-portfolio')!;
    select.value = 'second';
    select.dispatchEvent(new Event('change'));
    await settle();
    late({ ...chain('first'), session: '2020-01-02' });
    await settle();
    expect(el.textContent).toContain('11/06/2019');
    expect(el.textContent).not.toContain('02/01/2020');
  });
});
