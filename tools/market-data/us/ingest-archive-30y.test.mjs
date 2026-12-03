// node --test tools/market-data/us/ingest-archive-30y.test.mjs  (no database needed)
import test from 'node:test';
import assert from 'node:assert/strict';
import { parseSymbols, parseWide, UNIVERSE } from './ingest-archive-30y.mjs';

const SYMBOLS = `SYMBOL,NAME,TYPE,FULL_NAME,UNIT,information
^GSPC,S&P500,Market Index,S&P500,Index Points
CL=F,Crude Oil-WTI,Commodity: Energy,Crude Oil WTI Futures,USD per Barrel\r
^IRX,T-Bill 13 Week,U.S. Treasury Bonds,Treasury Bill 13 Week,Yield Percentage,T-bills mature in 1 year or less
`;

const WIDE = `Date,S&P500,Crude Oil-WTI,T-Bill 13 Week
2020-04-17,2874.56,18.27,0.11
2020-04-18,,,
2020-04-20,2823.16,-37.63,0.1
2020-04-21,2736.56,10.01,n/a
bad-date,1,1,1
`;

test('symbols file: CRLF and the optional 6th column are tolerated', () => {
  const s = parseSymbols(SYMBOLS);
  assert.equal(s.length, 3);
  assert.deepEqual(s[1], { symbol: 'CL=F', name: 'Crude Oil-WTI', type: 'Commodity: Energy',
    fullName: 'Crude Oil WTI Futures', unit: 'USD per Barrel' });
  assert.equal(s[2].unit, 'Yield Percentage');
});

test('wide → long: blanks skipped, prices in millimes, real negative closes kept', () => {
  const { series, rejected } = parseWide(WIDE);
  assert.deepEqual(series.get('S&P500'), [
    { d: '2020-04-17', close: 2874560 }, { d: '2020-04-20', close: 2823160 }, { d: '2020-04-21', close: 2736560 },
  ]);
  // WTI really settled at −37.63 USD on 2020-04-20: it must not be dropped or "fixed".
  assert.deepEqual(series.get('Crude Oil-WTI').map((b) => b.close), [18270, -37630, 10010]);
  assert.equal(series.get('T-Bill 13 Week').length, 2);
  assert.equal(rejected, 2); // 'n/a' cell + malformed date row
});

test('every archive symbol has a unique trading symbol', () => {
  const trading = Object.values(UNIVERSE).map((u) => u.t);
  assert.equal(new Set(trading).size, trading.length);
  for (const t of trading) assert.match(t, /^[A-Z0-9]{1,16}$/);
  assert.equal(UNIVERSE['^GSPC'].t, 'SPX'); // crisis episodes reference SPX / DJI / VIX
  assert.equal(UNIVERSE['^DJI'].t, 'DJI');
  assert.equal(UNIVERSE['^VIX'].t, 'VIX');
});
