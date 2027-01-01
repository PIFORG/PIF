import { TestBed, type ComponentFixture } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi, beforeEach } from 'vitest';
import { MarketApi, PortfolioApi, type FxDesk, type FxQuote, type PortfolioSummary } from '../core/api/trading-api';
import { ApiError } from '../core/api/types';
import { rate, typedAmount } from './bank.controller';
import { BankPage } from './bank.page';
import { ENTRY_LABEL, movementText } from './trading-format';
import { FX_STATUS } from './rule-status';

describe('bank page helpers', () => {
  it('reads an amount typed the French way, and nothing else', () => {
    expect(typedAmount('1 000,5')).toBe(1000.5);
    expect(typedAmount('12.345')).toBe(12.345);
    for (const wrong of ['', '0', '-5', '1,2345', 'abc', '1e3']) expect(typedAmount(wrong)).toBeNull();
  });

  it("puts the bank's lines in French", () => {
    expect(movementText('Bought 10 SPY at 730.600 $')).toBe('Achat de 10 SPY à 730,600 $');
    expect(movementText('Sold 2 MC at 1,479.037 €').replace(/\s/g, ' ')).toBe('Vente de 2 MC à 1 479,037 €');
    expect(movementText('Bought 20 MC at 479.113 DT', 'EUR')).toBe('Achat de 20 MC à 479,113 €');
    expect(movementText('Dividende BIAT : 200 x 4.661 DT (détachement BVMT du 09/05/2022)')).toBe(
      'Dividende BIAT : 200 × 4,661 DT (détachement du 09/05/2022)',
    );
    expect(movementText('Change TND → USD · 1 USD = 2,97935 TND · BCT du 10/05/2019')).toBe(
      'Change TND → USD · 1 USD = 2,97935 TND · BCT du 10/05/2019',
    );
  });

  it('names every kind of movement the courtier can send', () => {
    for (const kind of [
      'DEPOSIT',
      'WITHDRAWAL',
      'BUY',
      'SELL',
      'DIVIDEND',
      'TAX_REFUND',
      'OPTION_TRADE',
      'OPTION_SETTLEMENT',
      'TURBO_TRADE',
      'FX_CONVERSION',
    ]) {
      expect((ENTRY_LABEL as Record<string, string>)[kind]).toBeTruthy();
    }
  });

  it('shows rates to five decimals and names each provenance', () => {
    expect(rate(3.13363)).toBe('3,13363');
    expect(FX_STATUS.MEASURED.label).toBe('Mesuré');
    expect(FX_STATUS.IMPOSED.label).toBe('Imposé');
    expect(FX_STATUS.DESIGN.label).toBe('Conception');
  });
});

function account(overrides: Partial<PortfolioSummary>): PortfolioSummary {
  return {
    id: 'tnd',
    name: 'Tunis',
    baseCurrency: 'TND',
    status: 'ACTIVE',
    version: 4,
    createdAt: '2026-11-01T09:00:00.000Z',
    asOf: '2026-11-09T10:00:00.000Z',
    valuationConvention: 'Mid',
    initialCapital: 100000,
    netContributions: 100000,
    cash: 100000,
    reservedCash: 0,
    availableCash: 100000,
    positionsValue: 0,
    equity: 100000,
    profit: 0,
    realizedPnl: 0,
    unrealizedPnl: 0,
    feesPaid: 0,
    spreadCost: 0,
    maxPositionWeightPct: 100,
    openOrders: 0,
    positions: [],
    ...overrides,
  };
}

const desk: FxDesk = {
  currency: 'TND',
  available: true,
  fixing: {
    date: '2026-12-22',
    source: 'Banque Centrale de Tunisie, cours moyens du marché interbancaire',
    pairs: [
      { pair: 'USD/TND', mid: 3.13363, bid: 3.13288, ask: 3.13438 },
      { pair: 'EUR/TND', mid: 3.31362, bid: 3.31287, ask: 3.31437 },
      { pair: 'EUR/USD', mid: 1.05744, bid: 1.05695, ask: 1.05793 },
    ],
  },
  conversions: [],
  rules: [
    { label: 'Cours de référence', value: 'Cours moyen BCT', status: 'MEASURED', source: 'BCT PL203130' },
    { label: 'Fourchette', value: '± 7,5 pips', status: 'IMPOSED', source: 'Circulaire BCT 2016-01, art. 17' },
    { label: 'Commission', value: '2 ‰', status: 'MEASURED', source: 'Tarif BTK 2025' },
    { label: 'Calendrier', value: 'Un cours par jour de jeu', status: 'DESIGN', source: 'Choix du modèle' },
  ],
};

const quote: FxQuote = {
  fromPortfolioId: 'tnd',
  toPortfolioId: 'usd',
  from: 'TND',
  to: 'USD',
  fixingDate: '2026-12-22',
  midRate: 1 / 3.13363,
  appliedRate: 1 / 3.13438,
  rateText: '1 USD = 3,13438 TND',
  debited: 1000,
  commission: 2,
  spreadCost: 0.076,
  credited: 318.404,
  availableCash: 100000,
};

async function settle<T>(fixture: ComponentFixture<T>) {
  for (let i = 0; i < 3; i += 1) {
    await new Promise((resolve) => setTimeout(resolve, 0));
    await fixture.whenStable();
  }
}

const norm = (s: string | null | undefined) => (s ?? '').replace(/[\u00a0\u202f]/g, ' ').replace(/\s+/g, ' ').trim();

let api: Record<string, ReturnType<typeof vi.fn>>;

describe('BankPage — currency exchange', () => {
  beforeEach(() => {
    localStorage.clear();
    api = {
      list: vi.fn().mockResolvedValue({
        portfolios: [account({}), account({ id: 'usd', name: 'New York', baseCurrency: 'USD', cash: 0 })],
      }),
      bank: vi.fn().mockResolvedValue({ opened: true, currency: 'TND', balance: 100000, entries: [], portfolioCash: 100000 }),
      exchangeDesk: vi.fn().mockResolvedValue(desk),
      exchangeQuote: vi.fn().mockResolvedValue(quote),
      exchange: vi.fn().mockResolvedValue({
        ...quote,
        conversion: { id: 'c1', direction: 'OUT' },
        portfolio: account({ version: 5 }),
      }),
    };
  });

  async function render() {
    TestBed.configureTestingModule({
      imports: [BankPage],
      providers: [provideRouter([]), { provide: PortfolioApi, useValue: api }, { provide: MarketApi, useValue: { instruments: () => Promise.reject(new Error('off')) } }],
    });
    const fixture = TestBed.createComponent(BankPage);
    await settle(fixture);
    return { fixture, root: fixture.nativeElement as HTMLElement };
  }

  it("shows the day's BCT rates with the bank's bid and ask, and where each rule comes from", async () => {
    const { root } = await render();
    expect(api['exchangeDesk']).toHaveBeenCalledWith('tnd');
    const rates = root.querySelector('.bk-fxRates');
    expect(norm(rates?.querySelector('caption')?.textContent)).toBe('Cours BCT du 22/12/2026 (jour rejoué)');
    const cells = Array.from(rates?.querySelectorAll('tbody tr:first-child td') ?? []).map((c) => norm(c.textContent));
    expect(cells).toEqual(['USD/TND', '3,13363', '3,13288', '3,13438']);
    const badges = Array.from(root.querySelectorAll<HTMLElement>('.bk-fxRules [data-status]'));
    expect(badges.map((b) => b.textContent?.trim())).toEqual(['Mesuré', 'Imposé', 'Mesuré', 'Conception']);
    expect(badges[1].className).toContain('badge-pending');
  });

  it('offers only the accounts in another currency, quotes the amount, then converts at the quoted fixing', async () => {
    const { fixture, root } = await render();
    const options = Array.from(root.querySelectorAll<HTMLOptionElement>('.bk-fxForm select option'));
    expect(options.map((o) => o.value)).toEqual(['usd']);
    const input = root.querySelector<HTMLInputElement>('.bk-fxForm input')!;
    input.value = '1000';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, 350));
    await settle(fixture);
    expect(api['exchangeQuote']).toHaveBeenCalledWith('tnd', 'usd', 1000);
    const shown = Object.fromEntries(
      Array.from(root.querySelectorAll('.bk-fxQuote div')).map((d) => [
        norm(d.querySelector('dt')?.textContent),
        norm(d.querySelector('dd')?.textContent),
      ]),
    );
    expect(shown['Cours appliqué']).toBe('1 USD = 3,13438 TND');
    expect(shown['Commission (2 ‰)']).toBe('2,000 DT');
    expect(shown['Vous recevez']).toBe('318,404 $');
    root.querySelector<HTMLButtonElement>('.bk-fxForm button')!.click();
    await settle(fixture);
    expect(api['exchange']).toHaveBeenCalledWith('tnd', {
      toPortfolioId: 'usd',
      amount: 1000,
      fixingDate: '2026-12-22',
      expectedVersion: 4,
    });
    expect(norm(root.querySelector('[role="status"]')?.textContent)).toBe(
      'Change effectué : 1 000,000 DT débités, 318,404 $ crédités.',
    );
  });

  it("says why the bank refuses, in the server's words", async () => {
    api['exchange'].mockRejectedValue(
      new ApiError(409, 'Le cours du jour a changé depuis votre devis : vérifiez le nouveau cours avant de confirmer.', 'FX_RATE_CHANGED'),
    );
    const { fixture, root } = await render();
    const input = root.querySelector<HTMLInputElement>('.bk-fxForm input')!;
    input.value = '1000';
    input.dispatchEvent(new Event('input'));
    await new Promise((resolve) => setTimeout(resolve, 350));
    await settle(fixture);
    api['exchangeQuote'].mockResolvedValue({ ...quote, fixingDate: '2026-12-23', credited: 317 });
    root.querySelector<HTMLButtonElement>('.bk-fxForm button')!.click();
    await settle(fixture);
    await settle(fixture);
    expect(root.querySelector('.bk-err')?.textContent).toContain('Le cours du jour a changé');
    expect(norm(root.querySelector('.bk-fxQuote')?.textContent)).toContain('317,000 $');
    expect(root.querySelector<HTMLButtonElement>('.bk-fxForm button')!.disabled).toBe(false);
  });

  it('without another currency, it says how to get one', async () => {
    api['list'].mockResolvedValue({ portfolios: [account({})] });
    const { root } = await render();
    expect(root.querySelector('.bk-fxForm')).toBeNull();
    expect(root.textContent).toContain('ouvrez un compte-titres dans une autre devise');
  });
});
