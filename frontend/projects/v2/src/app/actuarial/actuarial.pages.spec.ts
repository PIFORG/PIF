import { type Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import hand from '@pif/actuarial/__fixtures__/reservingHand.json';
import { ActuarialApi, type AlmInput, type CapitalInput } from '@pif/core/api/actuarial-api';
import { chance, dt, dtShort, oneIn, signedDt } from './actuarial-text';
import { AlmPage } from './alm.page';
import { CapitalPage } from './capital.page';
import { HistogramComponent } from './histogram.component';
import { IntegrityPage } from './integrity.page';
import { ReservingPage } from './reserving.page';

/** Round test figures, not engine output. */
const text = (el: Element | null | undefined) => el?.textContent?.replace(/[\s\u00a0\u202f]+/g, ' ').trim() ?? '';
const plain = (s: string) => s.replace(/[\u00a0\u202f]/g, ' ');
const wait = (ms = 0) => new Promise((done) => setTimeout(done, ms));

async function open<T>(component: Type<T>, api: object) {
  TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: ActuarialApi, useValue: api }] });
  const page = TestBed.createComponent(component);
  const settle = async (ms = 0) => {
    await page.whenStable();
    await wait(ms);
    await page.whenStable();
  };
  await settle(350);
  const el = page.nativeElement as HTMLElement;
  const type = (selector: string, value: string) => {
    const input = el.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
  };
  const button = (label: string) => [...el.querySelectorAll('button')].find((b) => text(b) === label)!;
  return { el, settle, type, button };
}

describe('actuarial wording', () => {
  it('never rounds a possible event to zero, nor invents a sign', () => {
    expect(plain(chance(0.00002))).toBe('< 0,01 %');
    expect(plain(chance(0.99999))).toBe('> 99,99 %');
    expect(plain(oneIn(0.139, 'année'))).toBe('1 année sur 7');
    expect(oneIn(0, 'année')).toBe('jamais');
    expect(plain(signedDt(-839))).toBe('\u2212839 DT');
    expect(plain(signedDt(0))).toBe('0 DT');
    expect(plain(dtShort(1_250_000))).toBe('1,25 M DT');
    expect(dt(null)).toBe('\u2014');
  });
});

describe('histogram', () => {
  it('reads out a bar with the keyboard and colours the tail', async () => {
    const page = TestBed.createComponent(HistogramComponent);
    page.componentRef.setInput('from', 0);
    page.componentRef.setInput('binWidth', 100);
    page.componentRef.setInput('values', [0.5, 0.3, 0.2]);
    page.componentRef.setInput('tailFrom', 200);
    page.componentRef.setInput('summary', 'Pertes');
    await page.whenStable();
    const el = page.nativeElement as HTMLElement;
    expect(el.querySelectorAll('.bars .tail')).toHaveLength(1);
    const plot = el.querySelector('.plot')!;
    for (let i = 0; i < 2; i++) plot.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight' }));
    await page.whenStable();
    expect(text(el.querySelector('.tip'))).toContain('100 DT à 200 DT');
    expect(text(el.querySelector('.tip'))).toContain('Dépasser 200 DT : 20,00 %');
  });
});

describe('economic capital (new look)', () => {
  const answer = (body: CapitalInput) => ({
    modelVersion: 'x', convention: '', disclaimer: 'Pédagogique.', currency: 'TND', confidenceLevel: body.confidenceLevel, horizonYears: body.horizonYears,
    expectedLoss: 2500, valueAtRisk: 9500, tailValueAtRisk: 11_000, economicCapital: 7000, capitalToExpectedLoss: 2.8,
    sensitivities: [{ parameter: 'severity.mean', baseValue: 1000, shockedValue: 1100, capitalDelta: 700 }],
    histogram: { from: 0, binWidth: 1000, probabilities: [0.3, 0.3, 0.4] },
  });

  it('recomputes when a setting rests, and asks nothing for a value out of bounds', async () => {
    const economicCapital = vi.fn((body: CapitalInput) => Promise.resolve(answer(body)));
    const { el, settle, type } = await open(CapitalPage, { economicCapital });
    expect(text(el.querySelector('.big'))).toBe('7 000 DT');
    expect(economicCapital).toHaveBeenCalledTimes(1);

    type('#ca-horizon', '2');
    type('#ca-horizon', '4');
    await settle(350);
    expect(economicCapital).toHaveBeenCalledTimes(2);
    expect(economicCapital.mock.calls[1][0]).toMatchObject({ horizonYears: 4, frequency: { family: 'POISSON', policies: 50, years: 1 } });

    type('#ca-horizon', '20');
    await settle(350);
    expect(economicCapital).toHaveBeenCalledTimes(2);
    expect(text(el.querySelector('.k-error'))).toBe('Entre 0,25 et 10.');
  });
});

describe('asset and liability management (new look)', () => {
  const inputs: AlmInput = { discountRate: 0.05, rateShock: 0.01, assets: [{ year: 1, amount: 100 }, { year: 2, amount: 500 }], liabilities: [{ year: 1, amount: 200 }, { year: 2, amount: 300 }] };
  const side = (presentValue: number) => ({ presentValue, macaulayDuration: 1.8, modifiedDuration: 1.7, totalNominal: presentValue });
  const answer = (body: AlmInput) => ({
    modelVersion: 'x', convention: '', disclaimer: '', discountRate: body.discountRate, rateShock: body.rateShock, assets: side(550), liabilities: side(460), surplus: 90, durationGapYears: 0.1,
    surplusAfterRateShock: 85, liquidityGapYear1: -100, surplusPerPoint: -4,
    years: [{ year: 1, assets: 100, liabilities: 200, gap: -100, cumulative: -100 }],
    curve: [-0.01, 0, 0.01].map((shock) => ({ shock, assets: 550, liabilities: 460, surplus: 90 - 500 * shock })),
  });

  it('starts from the example, follows an edited amount and refuses a text', async () => {
    const alm = vi.fn((body: AlmInput) => Promise.resolve(answer(body)));
    const { el, settle, type, button } = await open(AlmPage, { alm, almDemo: () => Promise.resolve({ ...answer(inputs), inputs }) });
    await settle(350);
    expect(alm.mock.calls[0][0]).toEqual(inputs);
    expect(text(el.querySelector('.big'))).toBe('85 DT');
    expect(text(el)).toContain('au plus bas, 85 DT, quand le taux est à 6,00 %');

    type('.flows input', '1 250,5');
    await settle(350);
    expect(alm.mock.calls.at(-1)![0].assets[0]).toEqual({ year: 1, amount: 1250.5 });

    const calls = alm.mock.calls.length;
    type('.flows input', 'abc');
    await settle(350);
    expect(alm.mock.calls.length).toBe(calls);
    expect(text(el)).toContain('Un montant est à corriger');

    button("Revenir à l'exemple").click();
    await settle();
    expect(el.querySelector<HTMLInputElement>('.flows input')!.value).toBe('100');
  });
});

describe('claims reserving (new look)', () => {
  const catalogue = {
    modelVersion: 'x', currency: 'TND', limits: { minOrigins: 3, maxOrigins: 25, minFirstOrigin: 1950, maxFirstOrigin: 2100, maxAmount: 1e12, minFactor: 0.1, maxFactor: 100, minTail: 0.5, maxTail: 3, minLossRatio: 0.01, maxLossRatio: 5 },
    averages: ['VOLUME_WEIGHTED'], methods: [{ id: 'CHAIN_LADDER_PAID', label: 'Chain ladder (paiements)' }], examples: [{ id: 'hand', name: 'Triangle vérifié', description: 'Trois années.', provenance: 'FICTIONAL', ...hand.request }],
  };

  it('changes one amount of the triangle from its cell, and only that one', async () => {
    const analyzeReserving = vi.fn().mockResolvedValue({ results: hand.results, provenance: {} });
    const { el, settle, type, button } = await open(ReservingPage, { reservingExamples: () => Promise.resolve(catalogue), reservingRuns: () => Promise.resolve({ kept: 25, runs: [] }), analyzeReserving });
    await settle(700);
    expect(analyzeReserving).toHaveBeenCalled();
    const years = el.querySelector('[aria-label="Provisions par année d\'accident"]')!;
    expect(years.querySelectorAll('tbody tr')).toHaveLength(4);
    expect(text(el)).toContain('Comptes rapprochés');
    for (const [tab, shown] of [['Comparer les méthodes', 'paiements contre survenus'], ['Facteurs', 'Queue, ensuite'], ['Et si…', 'Un facteur à la fois']]) {
      button(tab).click();
      await settle();
      expect(text(el)).toContain(shown);
    }
    const cells = el.querySelectorAll<HTMLButtonElement>('.triangle td button');
    expect(cells).toHaveLength(6);
    cells[4].click();
    await settle();
    expect(text(el.querySelector('label[for="re-cell"]'))).toBe('Accidents de 2024, total après 2 ans');
    type('#re-cell', '200');
    await settle(900);
    expect(analyzeReserving.mock.calls.at(-1)![0].data.paid).toEqual([[100, 150, 165], [120, 200], [130]]);
  });
});

describe('manipulation risk (new look)', () => {
  const law = { measured: 380, withLoss: 330, lossShare: 0.87, meanRate: 0.144, cvRate: 0.85, family: 'GAMMA', ksGamma: 0.047, ksLognormal: 0.086, probabilityAboveOne: 0 };
  const points = Array.from({ length: 121 }, (_, i) => {
    const hour = i - 96;
    return { t: '', hour, ret: hour === 0 ? 0.2 : 0.01, z: 0, up: hour === 0 ? 6 : 0.2, down: 0, phase: hour < -72 ? 'ESTIMATION' : 'MONITORED', signal: hour === 0, volumeZ: 0, volumeSignal: false };
  });
  const series = { sufficient: true, count: 600, required: 486, mean: 0, sd: 0.01, h: 5 };
  const scenario = { id: 'EZ', coin: 'EZ', tau: '2021-10-31T17:00:05Z', channels: 10, maxGain: 0.75, lossRate24h: 0.41 };
  const overview = {
    loaded: true, source: '', events: 433, withBars: 400, parameters: { hReturns: 5.42, hVolumes: 4.74, monitorFromHoursBefore: 72 },
    detection: { evaluable: 400, early: 240, atPump: 296, controlEvaluable: 400, control: 192 }, scenarios: [scenario], conventions: { var: 'VaR', tvar: 'TVaR', capital: '' },
  };
  const outcome = {
    horizonYears: 1, probabilityOfLoss: 0.47, expectedLoss: 918, analyticExpectedLoss: 919, simulations: 100, histogram: { from: 0, binWidth: 100, counts: [90, 10], above: 0 },
    risk: { level: 0.99, valueAtRisk: 6575, tailValueAtRisk: 8237, exactValueAtRisk: 6621, economicCapital: 5657 },
  };

  it('tells at each hour what the monitoring knew, and never says fraud', async () => {
    const integritySimulate = vi.fn().mockResolvedValue({ scenario: 'EZ', lossLaw: law, outcome });
    const { el, settle, type } = await open(IntegrityPage, {
      integrityOverview: () => Promise.resolve(overview),
      integrityScenario: () => Promise.resolve({ ...scenario, sufficient: true, estimation: { returns: series, volumes: series }, earlySignalHoursBefore: null, signalAtPump: true, calibration: { referenceLambda: 0.74, lossLaw: law }, points, signals: [] }),
      integritySimulate,
    });
    await settle(600);
    expect(text(el.querySelector('.head .big'))).toBe("Alerte à l'heure du pump");
    expect(integritySimulate).toHaveBeenCalledTimes(1);

    type('.chart input[type="range"]', '90');
    await settle();
    expect(text(el.querySelector('.head .big'))).toBe('Aucune alerte');
    type('.chart input[type="range"]', '3');
    await settle();
    expect(text(el.querySelector('.head .big'))).toBe('On mesure le comportement habituel');

    type('#mi-exposure', '50000');
    await settle(600);
    expect(integritySimulate.mock.calls.at(-1)![1]).toMatchObject({ exposure: 50_000 });
    type('#mi-exposure', '');
    await settle(600);
    expect(integritySimulate).toHaveBeenCalledTimes(2);
    expect(text(el).toLowerCase()).not.toContain('fraude');
  });
});
