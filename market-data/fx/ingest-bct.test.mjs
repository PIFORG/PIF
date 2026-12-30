// node --test market-data/fx/ingest-bct.test.mjs  (no database, no network)
import test from 'node:test';
import assert from 'node:assert/strict';
import { parseExport, SERIES } from './ingest-bct.mjs';

const exportOf = (dates, values) => `<div><table border="1"><tr><td><table><thead><tr><td><b>Date/Indicateurs</b>
${dates.map((d) => `<tr><td style="padding:5px"> ${d} `).join('\n')}
</table></td><td><table><tr><td>Dollar US<td>Euro
${values.map((v) => `<tr><td> ${v[0]} <td> ${v[1]} `).join('\n')}
</table></td></tr></table></div>`;

test('the dollar and the euro, in the order of the export', () => {
  assert.deepEqual(SERIES.map((s) => s.id), ['USD_TND', 'EUR_TND']);
});

test('a date row is matched to the value row of the same rank, comma decimals read', () => {
  const { quoted, missing } = parseExport(exportOf(['04/12/2017', '22/12/2026'], [['2,48724', '2,93300'], ['3,13363', '3,31362']]));
  assert.deepEqual(quoted, [
    { date: '2017-12-04', USD_TND: 2.48724, EUR_TND: 2.933 },
    { date: '2026-12-22', USD_TND: 3.13363, EUR_TND: 3.31362 },
  ]);
  assert.deepEqual(missing, []);
});

test('a day the BCT did not quote ("-") is set aside, not read as zero', () => {
  const { quoted, missing } = parseExport(exportOf(['05/04/2018', '06/04/2018'], [['-', '-'], ['2,40000', '2,95000']]));
  assert.equal(quoted.length, 1);
  assert.deepEqual(missing, ['2018-04-05']);
});

test('a date without its values, or an unreadable value, stops the import', () => {
  assert.throws(() => parseExport(exportOf(['04/12/2017', '05/12/2017'], [['2,48724', '2,93300']])), /2 dates pour 1/);
  assert.throws(() => parseExport(exportOf(['04/12/2017'], [['2.48724', '2,93300']])), /illisible/);
});
