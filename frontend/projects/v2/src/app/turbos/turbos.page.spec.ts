import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { PortfolioApi, TurbosApi, type TurboQuote } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { TurbosPage } from './turbos.page';

/** Round test figures, not market prices. */
const quote = (side: 'CALL' | 'PUT', strike: number, distance: number, more: Partial<TurboQuote> = {}): TurboQuote => ({
  product: `TCAC-${side[0]}-1-${strike}`, side, issueDate: '2019-06-11', initialStrike: strike, strike, index: 1000, distance, intrinsic: 1, gap: 0,
  mid: 1, bid: 1, ask: 2, leverage: 5, financingRate: 0.02, tradable: true, closedReason: null, knockedOutAt: null, asOf: '2019-06-11T15:00:00Z', ...more,
});
const account = (id: string, baseCurrency: string, accountType = 'CTO') => ({
  id, name: id, baseCurrency, accountType, status: 'ACTIVE', version: 7, equity: 1000, availableCash: 1000,
});
const old = quote('CALL', 900, 0.1, { product: 'TCAC-C-0-900', issueDate: '2019-06-10' });
const range = (id: string, side: 'CALL' | 'PUT') => ({
  session: '2019-06-11', side, index: 1000, open: 1000, asOf: '',
  rules: { parity: 100, spread: 0.01, grid: 20, minDistance: 0.01, maxDistance: 0.5, margin: 0.02, estr: 0, feeBps: 25, minFee: 0.5 },
  products: side === 'CALL' ? [quote('CALL', 980, 0.02), quote('CALL', 990, 0, { knockedOutAt: 'x' }), quote('CALL', 950, 0.05)] : [quote('PUT', 1020, 0.02)],
  positions: [{ product: old.product, side: 'CALL', quantity: 40, averagePrice: 1, cost: 40, marketValue: 40, unrealizedPnl: 0, change: 0, alertedThreshold: 0, openedAt: '', quote: old }],
  portfolio: account(id, 'EUR'),
});

describe('turbos page (new look)', () => {
  const trade = vi.fn();
  const rangeOf = vi.fn();
  let list: ReturnType<typeof account>[];

  beforeEach(() => {
    localStorage.clear();
    trade.mockReset().mockResolvedValue({ trade: { kind: 'BUY', side: 'CALL', quantity: 300, product: 'TCAC-C-1-980', price: 2, fee: 1.5 } });
    rangeOf.mockReset().mockImplementation((id: string, side: 'CALL' | 'PUT') => Promise.resolve(range(id, side)));
    list = [account('pea', 'EUR', 'PEA'), account('titres', 'EUR')];
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: PortfolioApi, useValue: { list: () => Promise.resolve({ portfolios: list }) } },
        { provide: TurbosApi, useValue: { range: rangeOf, book: () => Promise.resolve({ positions: [], trades: [], alerts: [] }), trade } },
      ],
    });
  });

  async function open() {
    const page = TestBed.createComponent(TurbosPage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (text: string) =>
      [...el.querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? b.textContent)?.replace(/\s/g, ' ').includes(text))!;
    return { el, button, settle };
  }

  it('uses the ordinary securities account, never the PEA', async () => {
    await open();
    expect(rangeOf).toHaveBeenCalledWith('titres', 'CALL');
    expect(rangeOf).not.toHaveBeenCalledWith('pea', expect.anything());
  });

  it('lists the chosen distance and does not sell a knocked-out turbo', async () => {
    const { el, button, settle } = await open();
    expect(el.querySelectorAll('.chain tbody tr')).toHaveLength(2);
    expect(button('Acheter Call BEST 990').disabled).toBe(true);
    button('3 à 10 %').click();
    await settle();
    expect(el.querySelector('.chain tbody .strike')?.textContent).toBe('950');
  });

  it('warns of the total loss, shows the full debit and sends the order as shown', async () => {
    const { el, button, settle } = await open();
    button('Acheter Call BEST 980').click();
    await settle();
    const input = el.querySelector<HTMLInputElement>('#tb-quantity')!;
    input.value = '300';
    input.dispatchEvent(new Event('input'));
    await settle();
    const text = el.querySelector('.ticket')!.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('descend à 980,00 points');
    expect(text).toContain('601,50 €'); // 2 × 300 + 0,25 %
    expect(button('Vente').disabled).toBe(true); // nothing held on this one
    button('Acheter 300 turbos').click();
    await settle();
    expect(trade).toHaveBeenCalledWith('titres', expect.objectContaining({ product: 'TCAC-C-1-980', side: 'BUY', quantity: 300, expectedVersion: 7 }));
  });

  it('sells back what is held, and an older turbo cannot be bought again', async () => {
    const { el, button, settle } = await open();
    [...el.querySelectorAll<HTMLButtonElement>('.k-pill')][0].click();
    await settle();
    expect(el.querySelector<HTMLInputElement>('#tb-quantity')!.value).toBe('40');
    expect(button('Achat').disabled).toBe(true);
    expect(button('Vendre 40 turbos')).toBeTruthy();
  });

  it('ignores the late answer of the side that is no longer shown', async () => {
    const { el, button, settle } = await open();
    let late: (value: unknown) => void = () => undefined;
    rangeOf.mockImplementationOnce(() => new Promise((done) => (late = done)));
    button('Put').click();
    button('Call').click();
    await settle();
    late(range('titres', 'PUT'));
    await settle();
    expect(el.querySelector('.chain tbody .strike')?.textContent).toBe('980');
  });
});
