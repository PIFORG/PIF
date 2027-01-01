import { describe, expect, it } from 'vitest';
import { inAssetClass } from './trading-api';

describe('inAssetClass', () => {
  it('finds a commodity fund among the funds and among the commodities', () => {
    const gold = { assetClass: 'FUND' as const, exposure: 'COMMODITY' as const };
    expect(inAssetClass(gold, 'FUND')).toBe(true);
    expect(inAssetClass(gold, 'COMMODITY')).toBe(true);
    expect(inAssetClass(gold, 'EQUITY')).toBe(false);
  });

  it('keeps a share or an index fund in its own class only', () => {
    expect(inAssetClass({ assetClass: 'EQUITY', exposure: 'EQUITY' }, 'COMMODITY')).toBe(false);
    expect(inAssetClass({ assetClass: 'FUND' }, 'FUND')).toBe(true);
    expect(inAssetClass({ assetClass: 'FUND' }, 'COMMODITY')).toBe(false);
  });
});
