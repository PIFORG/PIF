import { describe, expect, it } from 'vitest';
import { currencyUnit, dt, signedDt } from './trading-format';

describe('trading-format', () => {
  it('writes each account currency with its unit', () => {
    expect(currencyUnit('TND')).toBe('DT');
    expect(currencyUnit('EUR')).toBe('€');
    expect(currencyUnit('USD')).toBe('$');
    expect(currencyUnit(undefined)).toBe('DT');
  });

  it('keeps the thousandth and the sign', () => {
    expect(dt(4428.043, 'USD')).toMatch(/^4\s?428,043 \$$/);
    expect(signedDt(-23.174, 'USD')).toBe('\u221223,174 $');
    expect(signedDt(0.091, 'USD')).toBe('+0,091 $');
  });
});
