import { describe, expect, it } from 'vitest';
import type { BondLine } from '../core/api/trading-api';
import { dt3, num, sortLines } from './bonds.controller';

function line(symbol: string, maturity: string, quoted: boolean): BondLine {
  return {
    symbol,
    name: symbol,
    couponRatePct: 7,
    maturity,
    accrualStart: null,
    tradableFrom: '2022-01-03',
    terms: 'OFFICIAL',
    termsSource: 'avis',
    quoted,
  };
}

describe('BondsPage helpers', () => {
  it('lists the quoted lines first, each group by maturity', () => {
    const sorted = sortLines([
      line('C', '2030-01-01', false),
      line('B', '2028-01-01', true),
      line('A', '2027-01-01', false),
      line('D', '2026-01-01', true),
    ]);
    expect(sorted.map((l) => l.symbol)).toEqual(['D', 'B', 'A', 'C']);
  });

  it('formats dinars to the millime and leaves a dash when absent', () => {
    expect(dt3(921.873)).toMatch(/^921,873\sDT$/);
    expect(dt3(null)).toBe('\u2014');
    expect(num(undefined)).toBe('\u2014');
    expect(num(3.2345, 2)).toBe('3,23');
  });
});
