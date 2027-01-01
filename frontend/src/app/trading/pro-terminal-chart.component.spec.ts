import { describeChartData, frDate } from './chart-data-badge';
import {
  REPLAY_INTERVAL_MS,
  REPLAY_SPEEDS,
  replayIntervalForSpeed,
  buildCandles,
  buildFrames,
  ema,
  macd,
  replayBarsDue,
  replayProgressAt,
  rsiWilder,
  wma,
} from './pro-terminal-chart.component';

function series(n: number) {
  return Array.from({ length: n }, (_, i) => {
    const day = new Date(Date.UTC(2024, 0, 1 + i)).toISOString().slice(0, 10);
    const close = 10 + Math.sin(i / 3) + i * 0.05;
    return { at: `${day}T15:00:00.000Z`, mid: close, open: close - 0.1, high: close + 0.2, low: close - 0.3, close };
  });
}

describe('pro-terminal-chart replay', () => {
  it('builds frames whose overlays never look ahead (bar i only uses bars 0..i)', () => {
    const pts = series(60);
    const full = buildFrames(pts);
    const prefix = buildFrames(pts.slice(0, 40));
    for (let i = 0; i < 40; i++) {
      expect(full.candles[i]).toEqual(prefix.candles[i]);
      expect(full.wma[i]).toBe(prefix.wma[i]);
      expect(full.rsi[i]).toBe(prefix.rsi[i]);
      expect(full.macd[i]).toBe(prefix.macd[i]);
    }
  });

  it('reports the session date of the last drawn bar and when the replay is done', () => {
    const { candles } = buildFrames(series(5));
    expect(replayProgressAt(candles, 0)).toEqual({ shown: 0, total: 5, date: '', done: false });
    expect(replayProgressAt(candles, 2)).toMatchObject({ shown: 2, date: '2024-01-02', done: false });
    expect(replayProgressAt(candles, 99)).toMatchObject({ shown: 5, date: '2024-01-05', done: true });
  });

  it('plays about 60 recorded sessions per second (×60 label), whatever the frame rate', () => {
    expect(Math.round(1000 / REPLAY_INTERVAL_MS)).toBeGreaterThanOrEqual(60);
    // One second later ≈ 60 more bars, even if only a single (slow) frame ran in between.
    expect(replayBarsDue(30, 1000, REPLAY_INTERVAL_MS, 500)).toBe(30 + Math.floor(1000 / REPLAY_INTERVAL_MS));
    expect(replayBarsDue(30, 0, REPLAY_INTERVAL_MS, 500)).toBe(30);
    expect(replayBarsDue(30, 60_000, REPLAY_INTERVAL_MS, 500)).toBe(500);
  });

  it('offers ×1, ×10 and ×60 (N recorded sessions per second)', () => {
    expect([...REPLAY_SPEEDS]).toEqual([1, 10, 60]);
    expect(replayIntervalForSpeed(60)).toBe(REPLAY_INTERVAL_MS);
    expect(replayIntervalForSpeed(10)).toBe(100);
    expect(replayIntervalForSpeed(1)).toBe(1000);
    // ×1 for 3 s from a paused bar 120 → exactly 3 more sessions; ×10 → 30 more.
    expect(replayBarsDue(120, 3000, replayIntervalForSpeed(1), 5000)).toBe(123);
    expect(replayBarsDue(120, 3000, replayIntervalForSpeed(10), 5000)).toBe(150);
  });

  it('resumes from the paused session instead of jumping ahead (clock re-anchored on resume)', () => {
    // Paused at bar 200; on resume the anchor is the current bar and elapsed time restarts at 0.
    expect(replayBarsDue(200, 0, replayIntervalForSpeed(60), 5000)).toBe(200);
    expect(replayBarsDue(200, 160, replayIntervalForSpeed(60), 5000)).toBe(210);
  });
});

describe('chart data badge', () => {
  it('always names what is on screen', () => {
    expect(describeChartData(null, 'REPLAY', null)).toBeNull();
    expect(describeChartData(false, 'REPLAY', null)?.label).toBe('SIMULÉ');
    expect(describeChartData(true, 'CLOSE', null)?.label).toBe('CLÔTURE RÉELLE');
    const replay = describeChartData(true, 'REPLAY', { shown: 3, total: 10, date: '2020-03-23', done: false });
    expect(replay?.label).toBe('REJEU HISTORIQUE ×60 — données réelles');
    expect(replay?.detail).toContain('23/03/2020');
  });

  it('names the BVMT source, the speed, the pause and the close date', () => {
    const p = { shown: 3, total: 10, date: '2020-03-23', done: false };
    const bvmt = describeChartData(true, 'REPLAY', p, { market: 'TN', speed: 60 });
    expect(bvmt?.label).toBe('REJEU HISTORIQUE ×60 — données tunisiennes réelles');
    expect(bvmt?.detail).toBe('Séance du 23/03/2020 · 3/10');
    expect(describeChartData(true, 'REPLAY', p, { market: 'TN', speed: 10 })?.label).toContain('×10');
    expect(describeChartData(true, 'REPLAY', p, { market: 'US' })?.label).toContain('données US réelles');
    expect(describeChartData(true, 'REPLAY', p, { market: 'TN', assetClass: 'BOND' })?.label).toContain(
      'courbe officielle des BTA',
    );
    expect(describeChartData(true, 'REPLAY', p, { paused: true })?.detail).toMatch(/^En pause/);
    const close = describeChartData(true, 'CLOSE', null, { market: 'TN', closeDate: '2026-10-29T15:00:00.000Z' });
    expect(close?.label).toBe('CLÔTURE RÉELLE DU 29/10/2026');
    expect(frDate('')).toBe('');
  });

  it('never labels a fictional instrument as a replay of real data', () => {
    const b = describeChartData(false, 'REPLAY', { shown: 3, total: 10, date: '2020-03-23', done: false });
    expect(b?.tone).toBe('sim');
  });
});

describe('pro-terminal-chart indicators', () => {
  it('synthesizes OHLC from mid when warehouse OHLC is absent', () => {
    const candles = buildCandles([
      { at: '2026-01-01T15:00:00.000Z', mid: 10 },
      { at: '2026-01-02T15:00:00.000Z', mid: 11 },
      { at: '2026-01-03T15:00:00.000Z', mid: 10.5 },
    ]);
    expect(candles).toHaveLength(3);
    expect(candles[0]).toMatchObject({ open: 10, close: 10, high: 10, low: 10 });
    expect(candles[1]).toMatchObject({ open: 10, close: 11, high: 11, low: 10 });
    expect(candles[2]).toMatchObject({ open: 11, close: 10.5, high: 11, low: 10.5 });
  });

  it('keeps warehouse OHLC when present', () => {
    const candles = buildCandles([
      { at: '2026-01-01T15:00:00.000Z', mid: 10.2, open: 10, high: 10.5, low: 9.8, close: 10.2 },
    ]);
    expect(candles[0]).toMatchObject({ open: 10, high: 10.5, low: 9.8, close: 10.2 });
  });

  it('anchors on the real close when open/high/low are 0 (illiquid BVMT line)', () => {
    const candles = buildCandles([
      { at: '2026-01-01T15:00:00.000Z', mid: 2.59, open: 0, high: 0, low: 0, close: 2.59 },
      { at: '2026-01-02T15:00:00.000Z', mid: 2.62, open: 0, high: 0, low: 0, close: 2.62 },
    ]);
    // Must NOT draw a candle from zero: anchor on the close; the next bar opens at the previous close.
    expect(candles[0]).toMatchObject({ open: 2.59, high: 2.59, low: 2.59, close: 2.59 });
    expect(candles[1]).toMatchObject({ open: 2.59, high: 2.62, low: 2.59, close: 2.62 });
  });

  it('computes WMA / EMA / RSI / MACD with warm-up nulls', () => {
    // MACD(12,26) + signal EMA(9) needs ≥ 26 + 9 − 1 defined points.
    const closes = Array.from({ length: 40 }, (_, i) => i + 1);
    expect(wma(closes, 9)[7]).toBeNull();
    expect(wma(closes, 9)[8]).not.toBeNull();
    expect(ema(closes, 9)[8]).not.toBeNull();
    expect(rsiWilder(closes, 14)[14]).not.toBeNull();
    const m = macd(closes);
    expect(m.macd[25]).not.toBeNull();
    expect(m.signal.some((v) => v != null)).toBe(true);
    expect(m.histogram.some((v) => v != null)).toBe(true);
  });
});
