import { describe, expect, it } from 'vitest';
import { DISTANCE_BANDS, brokerage, eur, initialStrikeOf, turboName } from './turbos.controller';

describe('turbos page', () => {
  it('quotes turbos to the cent, in euros', () => {
    expect(eur(1.37)).toMatch(/^1,37\s?\u20ac$/);
    expect(eur(-2)).toMatch(/^\u22122,00\s?\u20ac$/);
    expect(eur(undefined)).toBe('\u2014');
  });

  it('charges the broker as for shares: 0,25 %, at least 0,50 €, to the thousandth', () => {
    expect(brokerage(685, 25, 0.5)).toBe(1.713); // the backend's fee for 500 turbos at 1,37 €
    expect(brokerage(100, 25, 0.5)).toBe(0.5);
    expect(brokerage(0, 25, 0.5)).toBe(0);
  });

  it('names a product by its side and initial strike', () => {
    expect(initialStrikeOf('TCAC-C-356-8000')).toBe(8000);
    expect(turboName('PUT', 8400)).toMatch(/^Put BEST 8\s?400$/);
  });

  it('covers the whole issue, 1 % to 50 %, with bands that do not overlap', () => {
    expect(DISTANCE_BANDS[0].min).toBe(0);
    for (let i = 1; i < DISTANCE_BANDS.length; i++) expect(DISTANCE_BANDS[i].min).toBe(DISTANCE_BANDS[i - 1].max);
    expect(DISTANCE_BANDS[DISTANCE_BANDS.length - 1].max).toBeGreaterThanOrEqual(0.5);
  });
});
