import { buildCandles, ema, macd, rsiWilder, wma } from './pro-terminal-chart.component';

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
