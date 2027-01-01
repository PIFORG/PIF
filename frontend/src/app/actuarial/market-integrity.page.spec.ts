import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ActuarialApi, type IntegrityMonitor, type IntegrityOverview, type IntegritySimulation, type MonitorPoint } from '../core/api/actuarial-api';
import { getButton, getText, settle, waitFor } from './actuarial-testing';
import { monitorChart } from './market-integrity.chart';
import { MarketIntegrityPage } from './market-integrity.page';

/** Fixtures shaped like the API responses; the figures are illustrative test data, not engine output. */
function point(hour: number, over: Partial<MonitorPoint> = {}): MonitorPoint {
  return { t: '2021-10-31T17:00:00Z', hour, ret: 0.01, z: 0.5, up: 0.2, down: 0, phase: hour < -72 ? 'ESTIMATION' : 'MONITORED', signal: false, volumeZ: 0.1, volumeSignal: false, ...over };
}

const points: MonitorPoint[] = [];
for (let h = -168; h < 48; h += 1) points.push(point(h));
points[points.findIndex((p) => p.hour === 0)] = point(0, { ret: 0.2, up: 6, signal: true, volumeSignal: true });
points[points.findIndex((p) => p.hour === -10)] = point(-10, { ret: null, z: null, phase: 'MISSING' });

const law = { measured: 380, withLoss: 330, lossShare: 0.87, meanRate: 0.144, cvRate: 0.85, family: 'GAMMA' as const, ksGamma: 0.047, ksLognormal: 0.086, probabilityAboveOne: 0.0002 };

const overview: IntegrityOverview = {
  loaded: true,
  source: 'test',
  fetchedAt: '2026-12-24T18:00:00Z',
  events: 433,
  withBars: 400,
  parameters: { k: 0.5, arl0Hours: 720, hReturns: 5.42, hVolumes: 4.74, estimationHours: 648, monitorFromHoursBefore: 72, requiredEstimation: 486, candidates: 200, testStart: '2021-05-10T00:00:00Z' },
  detection: { events: 400, evaluable: 400, early: 240, earlyInterval: { lower: 0.55, upper: 0.64 }, atPump: 296, atPumpInterval: { lower: 0.69, upper: 0.78 }, medianLeadHours: 37, chanceEarly: 0.18, controlEvaluable: 399, control: 191, controlInterval: { lower: 0.43, upper: 0.53 } },
  scenarios: [{ id: 'EZ-20211031', coin: 'EZ', tau: '2021-10-31T17:00:05Z', channels: 10, maxGain: 0.75, lossRate24h: 0.41 }],
  conventions: { var: 'VaR', tvar: 'TVaR', capital: 'max(0, VaR − E[S])' },
};

const monitor: IntegrityMonitor = {
  id: 'EZ-20211031',
  coin: 'EZ',
  tau: '2021-10-31T17:00:05Z',
  channels: 10,
  sufficient: true,
  estimation: { returns: { sufficient: true, count: 647, required: 486, mean: 0, sd: 0.015, h: 5.42 }, volumes: { sufficient: true, count: 648, required: 486, mean: -1, sd: 1, h: 4.74 } },
  earlySignalHoursBefore: null,
  signalAtPump: true,
  maxGain: 0.75,
  lossRate24h: 0.41,
  calibration: { referenceLambda: 0.74, lossLaw: law },
  points,
  signals: [],
};

const simulation: IntegritySimulation = {
  scenario: 'EZ-20211031',
  lossLaw: law,
  outcome: {
    lambdaPerYear: 0.74, thinnedLambda: 0.64, horizonYears: 1, expectedCount: 0.64, probabilityOfLoss: 0.47,
    expectedLoss: 918, analyticExpectedLoss: 919, meanInterval: { lower: 897, upper: 939 },
    risk: { level: 0.99, valueAtRisk: 6575, valueAtRiskInterval: { lower: 6357, upper: 6832 }, tailValueAtRisk: 8237, tailValueAtRiskInterval: { lower: 7912, upper: 8563 }, exactValueAtRisk: 6621, exactTailValueAtRisk: 8124, economicCapital: 5657 },
    histogram: { from: 0, binWidth: 100, counts: [10_000, 500, 250], above: 0 },
    simulations: 20_000,
    seed: 20_260_101,
  },
};

let api: { integrityOverview: ReturnType<typeof vi.fn>; integrityScenario: ReturnType<typeof vi.fn>; integritySimulate: ReturnType<typeof vi.fn> };

async function render() {
  TestBed.configureTestingModule({ imports: [MarketIntegrityPage], providers: [provideRouter([]), { provide: ActuarialApi, useValue: api }] });
  const fixture = TestBed.createComponent(MarketIntegrityPage);
  const root = fixture.nativeElement as HTMLElement;
  await settle(fixture);
  return { fixture, root };
}

describe('monitorChart', () => {
  it('shades the estimation window and missing hours, and breaks the line on a missing return', () => {
    const c = monitorChart(points, 5.42);
    expect(c.bands.map((b) => b.kind)).toEqual(['ESTIMATION', 'MISSING']);
    expect(c.bands[0].x).toBe(0);
    expect((c.returnPath.match(/M/g) ?? []).length).toBe(2);
    expect(c.signals.map((s) => [s.series, s.hour])).toEqual([['RETURN', 0], ['VOLUME', 0]]);
  });

  it('places the threshold inside the statistic panel and τ on the pump hour', () => {
    const c = monitorChart(points, 5.42);
    expect(c.thresholdY).toBeGreaterThan(0);
    expect(c.thresholdY).toBeLessThan(c.statHeight);
    expect(c.pumpX).toBeCloseTo((168 / (points.length - 1)) * c.width, 6);
    expect(c.ticks.find((t) => t.label === 'τ')?.major).toBe(true);
  });
});

describe('MarketIntegrityPage', () => {
  beforeEach(() => {
    api = {
      integrityOverview: vi.fn().mockResolvedValue(overview),
      integrityScenario: vi.fn().mockResolvedValue(monitor),
      integritySimulate: vi.fn().mockResolvedValue(simulation),
    };
  });

  it('loads the latest scenario and shows the measured detection rates with the control window', async () => {
    const { fixture, root } = await render();
    await waitFor(fixture, () => getText(root, 'Fenêtre témoin (j − 14 à j − 11)'));
    expect(api.integrityScenario).toHaveBeenCalledWith('EZ-20211031');
    expect(root.textContent).toContain('anomalie statistique');
    expect(root.textContent).not.toMatch(/fraude détectée/i);
    expect(root.querySelector('.mi-chart')).not.toBeNull();
  });

  it('sends the parameters to the server and shows mean loss, VaR, TVaR and capital', async () => {
    const { fixture, root } = await render();
    await waitFor(fixture, () => expect(getButton(root, 'Lancer la simulation').disabled).toBe(false));
    getButton(root, 'Lancer la simulation').click();
    await waitFor(fixture, () => getText(root, 'Capital indicatif'));
    expect(api.integritySimulate).toHaveBeenCalledWith('EZ-20211031', { exposure: 10_000, horizonMonths: 12, simulations: 20_000, confidence: 0.99, seed: 20_260_101, lambda: null });
    expect(root.textContent).toContain('VaR 99 %');
    expect(root.textContent).toContain('Exacte (Panjer)');
  });

  it('says the event set is missing instead of inventing data', async () => {
    api.integrityOverview.mockResolvedValue({ loaded: false, instruction: 'node market-data/crypto/fetch-pump-events.mjs' });
    const { fixture, root } = await render();
    await waitFor(fixture, () => getText(root, 'Événements non chargés'));
    expect(api.integrityScenario).not.toHaveBeenCalled();
    expect(root.querySelector('.mi-chart')).toBeNull();
  });
});
