import { describe, expect, it } from 'vitest';
import { frDate, pctOf, usd } from './options.controller';

describe('options page formatting', () => {
  it('quotes option prices to the cent, in dollars', () => {
    expect(usd(4.02)).toBe('4,02 $');
    expect(usd(-64.43)).toBe('\u221264,43 $');
    expect(usd(27000)).toMatch(/^27\s?000,00 \$$/);
    expect(usd(null)).toBe('\u2014');
  });

  it('writes replayed dates the French way and rates as percentages', () => {
    expect(frDate('2019-06-21')).toBe('21/06/2019');
    expect(pctOf(0.1591)).toMatch(/^15,91\s?%$/);
    expect(pctOf(undefined)).toBe('\u2014');
  });
});
