// node --test market-data/us/ingest-alpaca.test.mjs  (no database, no network)
import test from 'node:test';
import assert from 'node:assert/strict';
import { byDate, confirmedActions, corporateActions, sessionDate, DJIA, INDEX_PROXY } from './ingest-alpaca.mjs';

test('universe: the 30 shares of the Dow Jones (Alphabet in, Verizon out) and SPY', () => {
  assert.equal(Object.keys(DJIA).length, 30);
  assert.ok(DJIA.GOOGL && !DJIA.VZ);
  assert.deepEqual(Object.keys(INDEX_PROXY), ['SPY']);
});

test('a daily bar is dated by its New York session, summer and winter', () => {
  assert.equal(sessionDate('2024-06-10T04:00:00Z'), '2024-06-10');
  assert.equal(sessionDate('2024-12-10T05:00:00Z'), '2024-12-10');
});

test("a split shows as a step in the adjusted / raw ratio: Nvidia's 10-for-1 of 10/06/2024", () => {
  const raw = byDate([
    { t: '2024-06-06T04:00:00Z', c: 1209.98 }, { t: '2024-06-07T04:00:00Z', c: 1208.88 },
    { t: '2024-06-10T04:00:00Z', c: 121.79 }, { t: '2024-06-11T04:00:00Z', c: 120.91 },
  ]);
  const adjusted = byDate([
    { t: '2024-06-06T04:00:00Z', c: 120.998 }, { t: '2024-06-07T04:00:00Z', c: 120.888 },
    { t: '2024-06-10T04:00:00Z', c: 121.79 }, { t: '2024-06-11T04:00:00Z', c: 120.91 },
  ]);
  assert.deepEqual(corporateActions(adjusted, raw), [{ date: '2024-06-10', factor: 0.1 }]);
});

test('an adjustment the traded prices never show is rejected: Honeywell ×2 on 29/06/2026', () => {
  const closes = [227.42, 231.24, 232.21, 227.8, 223.9, 221.75, 229.86];
  const opens = [223.82, 227.77, 229.53, 240.645, 231.35, 227.31, 222.28];
  const dates = ['2026-06-24', '2026-06-25', '2026-06-26', '2026-06-29', '2026-06-30', '2026-07-01', '2026-07-02'];
  const raw = byDate(dates.map((d, i) => ({ t: `${d}T04:00:00Z`, o: opens[i], c: closes[i] })));
  const { kept, rejected } = confirmedActions(raw, [{ date: '2026-06-29', factor: 2 }]);
  assert.equal(kept.length, 0);
  assert.equal(rejected[0].date, '2026-06-29');
});
