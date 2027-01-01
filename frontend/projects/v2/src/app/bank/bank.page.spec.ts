import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MarketApi, PortfolioApi, rememberPortfolio } from '@pif/core/api/trading-api';
import { ApiError } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { BankPage } from './bank.page';

/** Round test figures, not bank rates. */
const account = (id: string, baseCurrency: string, cash: number) => ({ id, name: id, baseCurrency, accountType: 'CTO', status: 'ACTIVE', version: 3, cash, availableCash: cash - 10, reservedCash: 10 });
const entry = (seq: number, kind: string, amount: number, balanceAfter: number, label = kind) => ({ seq, adviceId: `a${seq}`, kind, amount, balanceAfter, label, valueAt: '2026-12-01T10:00:00Z', recordedAt: '2026-12-01T10:00:00Z' });
const statement = {
  opened: true, currency: 'TND', balance: 600, portfolioCash: 600,
  entries: [entry(4, 'BUY', -300, 600, 'Bought 10 TN0000000001 at 30.000 DT'), entry(3, 'BUY', -200, 900), entry(2, 'DIVIDEND', 100, 1100), entry(1, 'DEPOSIT', 1000, 1000)],
};
const desk = {
  currency: 'TND', available: true, fixing: { date: '2020-01-02', source: 'BCT', pairs: [{ pair: 'USD/TND', mid: 3, bid: 2.9, ask: 3.1 }] },
  conversions: [{ id: 'c', direction: 'IN', from: 'USD', to: 'TND', debited: 10, commission: 0.02, credited: 28, fixingDate: '2020-01-01', occurredAt: '2026-12-01T10:00:00Z' }],
  rules: [{ label: 'Commission', value: '2 ‰', status: 'MEASURED', source: 'Tarif' }],
};
const quoted = {
  fromPortfolioId: 'dinars', toPortfolioId: 'dollars', from: 'TND', to: 'USD', fixingDate: '2020-01-02', midRate: 0.5, appliedRate: 0.49, rateText: '1 USD = 2,04 TND',
  debited: 100, commission: 0.2, spreadCost: 1, credited: 49, availableCash: 600, refusal: null as string | null,
};
const text = (el: Element | null) => el?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
/** A line of a list of figures: its label, then its value. */
const row = (el: Element | null) => [...(el?.children ?? [])].map(text).filter(Boolean).join(' ');

describe('bank page (new look)', () => {
  const api = { list: vi.fn(), bank: vi.fn(), exchangeDesk: vi.fn(), exchangeQuote: vi.fn(), exchange: vi.fn() };

  beforeEach(() => {
    localStorage.clear();
    api.list.mockReset().mockResolvedValue({ portfolios: [account('dinars', 'TND', 600), account('dollars', 'USD', 50), account('autre', 'TND', 5)] });
    api.bank.mockReset().mockResolvedValue(statement);
    api.exchangeDesk.mockReset().mockResolvedValue(desk);
    api.exchangeQuote.mockReset().mockResolvedValue(quoted);
    api.exchange.mockReset().mockResolvedValue(quoted);
  });

  async function open() {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => ({ firstName: 'Ada', lastName: 'Test' }) } },
        { provide: PortfolioApi, useValue: api },
        { provide: MarketApi, useValue: { instruments: () => Promise.resolve({ instruments: [{ symbol: 'TN0000000001', name: 'Alpha' }] }) } },
      ],
    });
    const page = TestBed.createComponent(BankPage);
    const settle = async (ms = 0) => {
      await new Promise((done) => setTimeout(done, ms));
      await page.whenStable();
    };
    await settle();
    const el = page.nativeElement as HTMLElement;
    const button = (label: string) => [...el.querySelectorAll('button')].find((b) => text(b).includes(label))!;
    const type = async (value: string) => {
      const input = el.querySelector<HTMLInputElement>('#bq-amount')!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
      await settle(330);
    };
    return { el, button, settle, type };
  }

  it('shows the balance, its match with the courtier and where it comes from', async () => {
    const { el } = await open();
    expect(text(el.querySelector('.big'))).toBe('600,000 DT');
    expect(text(el.querySelector('.returns'))).toContain('Identiques');
    expect([...el.querySelectorAll('.flows > div')].map(row)).toEqual([
      'Dépôt 1 opération +1 000,000 DT',
      'Dividende ou coupon 1 opération +100,000 DT',
      'Achat 2 opérations −500,000 DT',
      'Solde 600,000 DT',
    ]);
    expect(text(el.querySelector('.k-table tbody tr'))).toContain('Achat de 10 Alpha à 30,000 DT');
  });

  it('says the gap, and the balance before the oldest line shown', async () => {
    api.bank.mockResolvedValue({ ...statement, portfolioCash: 599.999, entries: statement.entries.slice(0, 2) });
    const { el } = await open();
    expect(text(el.querySelector('.returns'))).toContain('Écart de 0,001 DT');
    expect(row(el.querySelector('.flows > div'))).toBe('Solde avant les 2 dernières opérations 1 100,000 DT');
  });

  it('opens the account chosen on another page, and lists its exchanges', async () => {
    rememberPortfolio('dollars');
    const { el, button, settle } = await open();
    expect(api.bank).toHaveBeenCalledWith('dollars');
    button('Changes de devises').click();
    await settle();
    expect(text(el.querySelector('.k-table tbody tr'))).toContain('USD → TND Entré sur ce compte');
  });

  it('quotes an amount typed with a comma, gives the whole cost, then converts at that fixing', async () => {
    const { el, button, settle, type } = await open();
    expect([...el.querySelectorAll('#bq-to option')].map(text)).toEqual(['dollars (USD)']);
    expect(text(el.querySelector('#bq-amount-hint'))).toBe('Disponible : 590,000 DT · réservé (ordres, puts vendus) : 10,000 DT');
    expect(button('Convertir').disabled).toBe(true);
    await type('100,0');
    expect(api.exchangeQuote).toHaveBeenCalledWith('dinars', 'dollars', 100);
    expect(text(el.querySelector('.fx'))).toContain('Coût total : 1,000 $, soit 2,00 % de la somme changée.');
    button('Convertir').click();
    await settle();
    await settle();
    expect(api.exchange).toHaveBeenCalledWith('dinars', { toPortfolioId: 'dollars', amount: 100, fixingDate: '2020-01-02', expectedVersion: 3 });
    expect(text(el.querySelector('[role="status"]'))).toBe('Change effectué : 100,000 DT débités, 49,000 $ crédités.');
    expect(api.bank).toHaveBeenCalledTimes(2);
  });

  it('says a refusal with the quote and does not let the player ask', async () => {
    api.exchangeQuote.mockResolvedValue({ ...quoted, refusal: 'Un retrait d’un PEA avant 5 ans entraîne sa clôture.' });
    const { el, button, type } = await open();
    await type('100');
    expect(text(el.querySelector('.fx [role="alert"]'))).toContain('avant 5 ans');
    expect(button('Convertir').disabled).toBe(true);
    await type('abc');
    expect(text(el.querySelector('#bq-amount-hint'))).toContain('Un montant positif');
    expect(el.querySelector('.quote')).toBeNull();
  });

  it('after a change of rate, brings the new quote and the new version of the account', async () => {
    api.exchange.mockRejectedValueOnce(new ApiError(409, 'Le cours du jour a changé.', 'FX_RATE_CHANGED'));
    const { el, button, settle, type } = await open();
    await type('100');
    api.list.mockResolvedValue({ portfolios: [{ ...account('dinars', 'TND', 600), version: 4 }, account('dollars', 'USD', 50)] });
    api.exchangeQuote.mockResolvedValue({ ...quoted, fixingDate: '2020-01-03', credited: 48 });
    button('Convertir').click();
    await settle();
    await settle();
    expect(text(el.querySelector('.fx [role="alert"]'))).toContain('Le cours du jour a changé. Le devis ci-dessus est à jour.');
    expect(row(el.querySelector('.quote .total'))).toBe('Vous recevez 48,000 $');
    button('Convertir').click();
    await settle();
    expect(api.exchange).toHaveBeenLastCalledWith('dinars', { toPortfolioId: 'dollars', amount: 100, fixingDate: '2020-01-03', expectedVersion: 4 });
  });

  it('says when the bank cannot be read, and tries again', async () => {
    api.bank.mockRejectedValueOnce(new ApiError(500, 'Panne.', 'INTERNAL'));
    const { el, button, settle } = await open();
    expect(text(el.querySelector('[role="alert"]'))).toContain('Panne.');
    button('Réessayer').click();
    await settle();
    expect(text(el.querySelector('.big'))).toBe('600,000 DT');
  });
});
