import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MarketApi, PortfolioApi, type BondLine } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { BondsPage } from './bonds.page';
import { priceMove } from './price-move';

/** Round test figures, not market prices. */
const line = (symbol: string, more: Partial<BondLine> = {}): BondLine => ({
  symbol, name: `Ligne ${symbol}`, couponRatePct: 6, maturity: '2027-01-01', accrualStart: null, tradableFrom: '2020-01-01', terms: 'OFFICIAL',
  termsSource: 'avis', quoted: true, cleanPct: 95, accrued: 20, dirty: 970, bid: 969, ask: 971, yieldPct: 8, modifiedDuration: 3, convexity: 12,
  nextCoupon: '2024-01-01', nextCouponAmount: 60, outstanding: 1000, ...more,
});
const position = { symbol: 'B', name: 'B', assetClass: 'BOND', quantity: 5, averageCost: 970, marketValue: 4850, unrealizedPnl: 0 };
const account = (id: string, baseCurrency: string) => ({
  id, name: id, baseCurrency, status: 'ACTIVE', version: 3, equity: 10_000, availableCash: 5_000, positions: id === 'dinars' ? [position] : [],
});
const text = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ') ?? '';

describe('bonds page (new look)', () => {
  const preview = vi.fn();
  const submit = vi.fn();
  let portfolios: ReturnType<typeof account>[];

  beforeEach(() => {
    localStorage.clear();
    preview.mockReset().mockResolvedValue({
      rejection: null, warnings: [], referencePrice: 971, executesNow: true, fillableNow: 2, portfolioVersion: 3,
      estimate: { notional: 1942, fee: 1, total: 1943 }, quote: { bid: 969, ask: 971, asOf: '2023-05-29T10:00:00Z', validUntil: '2999-01-01T00:00:00Z' },
    });
    submit.mockReset().mockReturnValue(new Promise(() => undefined));
    portfolios = [account('euros', 'EUR'), account('dinars', 'TND')];
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: PortfolioApi, useValue: { list: () => Promise.resolve({ portfolios }), preview, submit } },
        {
          provide: MarketApi,
          useValue: {
            bonds: () => Promise.resolve({ session: '2023-05-29', lines: [line('A'), line('B'), line('C', { quoted: false, reason: 'Pas encore ouverte.' })], rules: [] }),
            instruments: () => Promise.resolve({ instruments: ['A', 'B', 'C', 'SFBT'].map((symbol) => ({ symbol, name: symbol, lotSize: 1, assetClass: symbol === 'SFBT' ? 'EQUITY' : 'BOND' })) }),
          },
        },
      ],
    });
  });

  async function open() {
    const page = TestBed.createComponent(BondsPage);
    const settle = async () => {
      await new Promise((done) => setTimeout(done));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (label: string) =>
      [...el.querySelectorAll('button')].find((b) => (b.getAttribute('aria-label') ?? text(b)).replace(/\s/g, ' ').includes(label))!;
    return { el, button, settle };
  }

  it('trades from a dinar account only, and lists the quoted lines', async () => {
    const { el, button, settle } = await open();
    expect([...el.querySelectorAll('#bd-account option')].map((o) => o.textContent)).toEqual(['dinars']);
    expect(el.querySelectorAll('.chain tbody tr')).toHaveLength(2);
    button('Lignes non cotées (1)').click();
    await settle();
    expect(text(el.querySelector('.k-table'))).toContain('Pas encore ouverte.');
  });

  it('prepares a purchase at the market, checked by the server before anything is sent', async () => {
    const { el, button, settle } = await open();
    button('Acheter Ligne A').click();
    await settle();
    expect([...el.querySelectorAll('#kt-symbol option')]).toHaveLength(2); // quoted lines, no share
    expect(el.querySelectorAll('#kt-type option')).toHaveLength(1);
    const input = el.querySelector<HTMLInputElement>('#kt-quantity')!;
    input.value = '2';
    input.dispatchEvent(new Event('input'));
    await settle();
    button("Aperçu de l'ordre").click();
    await settle();
    expect(preview).toHaveBeenCalledWith('dinars', { symbol: 'A', side: 'BUY', type: 'MARKET', quantity: 2 });
    expect(submit).not.toHaveBeenCalled();
    expect(text(el.querySelector('mtr-desk-ticket'))).toContain('1 943,000 DT');
  });

  it('prepares the sale of a whole position and explains its price', async () => {
    const { el, button, settle } = await open();
    button('Vendre Ligne B').click();
    await settle();
    expect(el.querySelector<HTMLInputElement>('#kt-quantity')!.value).toBe('5');
    expect(el.querySelector('.k-side[data-side="SELL"]')?.getAttribute('aria-pressed')).toBe('true');
    const why = text(el.querySelector('.why'));
    expect(why).toContain('950,000 DT'); // 95 % of 1 000
    expect(why).toContain('970,000 DT'); // + 20 accrued
  });

  it('sends a player without a dinar account to open one', async () => {
    portfolios = [account('euros', 'EUR')];
    const { el, button, settle } = await open();
    button('Acheter Ligne A').click();
    await settle();
    expect(el.querySelector('mtr-desk-ticket')).toBeNull();
    expect(el.querySelector('a[href="/portfolios?compte=TND-CTO"]')).not.toBeNull();
  });

  it('gives the price move of a zero-coupon bond to the second order', () => {
    // Five years at 8 %: D = 5 / 1.08, C = 30 / 1.08^2; exact move for +1 point: (1.08 / 1.09)^5 - 1.
    const exact = 100 * ((1.08 / 1.09) ** 5 - 1);
    expect(priceMove(5 / 1.08, 30 / 1.08 ** 2, 1)).toBeCloseTo(exact, 2);
    expect(priceMove(5 / 1.08, 30 / 1.08 ** 2, -1)).toBeGreaterThan(-exact);
  });
});
