// Loads the inputs of the SPY option pricer into the market schema (insert only):
//  - Cboe volatility indices VIX (30 days), VIX9D (9 days) and VIX3M (3 months), daily close;
//  - FRED DTB3, the 3-month Treasury bill secondary market rate (discount basis, %);
//  - SPY cash dividends (amount per share, thousandths of a dollar, on the ex-date).
//
// The files are downloaded beforehand into one folder, passed as the only argument:
//   VIX_History.csv, VIX9D_History.csv, VIX3M_History.csv
//       https://cdn.cboe.com/api/global/us_indices/daily_prices/<NAME>_History.csv
//   DTB3.csv       https://fred.stlouisfed.org/graph/fredgraph.csv?id=DTB3
//   spy_dividends.json
//       https://data.alpaca.markets/v1/corporate-actions?symbols=SPY&types=cash_dividend&start=2016-01-01&end=2026-12-31
// Two ex-dates are absent from Alpaca and taken from public dividend tables (see MISSING_DIVIDENDS); the other
// rows were checked against the same tables (equal to the 4th or 5th decimal).
//
// Only observations from 2017-01-01 are kept: the first replayed session is 2018-01-02, and q needs the 12 months
// before it. Nothing is updated: a series already present is left as it is.
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256 } from '../lib.mjs';

const FROM = '2017-01-01';
const CBOE = ['VIX', 'VIX9D', 'VIX3M'];
const MISSING_DIVIDENDS = [
  { exDate: '2018-06-15', rate: 1.2456, method: 'DIGRIN', source: 'digrin.com, SPY dividend table (4 decimals)' },
  {
    exDate: '2026-12-18',
    rate: 2.33653,
    method: 'SP_STOCKANALYSIS',
    source: 'S&P Global Market Intelligence via stockanalysis.com (/etf/spy/dividend/)',
  },
];

const dir = process.argv[2];
if (!dir || !fs.existsSync(dir)) throw new Error('Usage: node ingest-options-inputs.mjs <folder with the downloaded files>');

/** Cboe history: DATE (MM/DD/YYYY), OPEN, HIGH, LOW, CLOSE. */
export function parseCboe(text) {
  const rows = [];
  for (const line of text.trim().split(/\r?\n/).slice(1)) {
    const [date, , , , close] = line.split(',');
    const [m, d, y] = date.split('/');
    const value = Number(close);
    if (!(value > 0)) throw new Error(`Bad Cboe close: ${line}`);
    rows.push({ date: `${y}-${m.padStart(2, '0')}-${d.padStart(2, '0')}`, value });
  }
  return rows;
}

/** FRED graph CSV: observation_date, value; "." or empty marks a day without observation (bond market closed). */
export function parseFred(text) {
  const rows = [];
  for (const line of text.trim().split(/\r?\n/).slice(1)) {
    const [date, raw] = line.split(',');
    if (raw === undefined || raw.trim() === '' || raw.trim() === '.') continue;
    const value = Number(raw);
    if (!Number.isFinite(value)) throw new Error(`Bad FRED value: ${line}`);
    rows.push({ date, value });
  }
  return rows;
}

async function batch(client, sourceId, file, rowsRead) {
  const r = await client.query(
    `INSERT INTO market.market_import_batches (source_id, source_path, status, rows_read, content_hash)
     VALUES ($1, $2, 'RUNNING', $3, $4) RETURNING id`,
    [sourceId, path.basename(file), rowsRead, fileSha256(file)],
  );
  return r.rows[0].id;
}

async function finish(client, id, inserted) {
  await client.query(
    `UPDATE market.market_import_batches SET status = 'SUCCESS', finished_at = now(), rows_inserted = $2 WHERE id = $1`,
    [id, inserted],
  );
}

async function loadSeries(client, sourceId, seriesId, file, rows) {
  const present = await client.query(
    'SELECT count(*)::int AS n FROM market.market_macro_observations WHERE source_id = $1 AND series_id = $2',
    [sourceId, seriesId],
  );
  if (present.rows[0].n > 0) return { seriesId, skipped: present.rows[0].n };
  const kept = rows.filter((r) => r.date >= FROM);
  const id = await batch(client, sourceId, file, rows.length);
  for (const r of kept) {
    await client.query(
      `INSERT INTO market.market_macro_observations (source_id, series_id, obs_date, value_numeric, import_batch_id)
       VALUES ($1, $2, $3, $4, $5)`,
      [sourceId, seriesId, r.date, r.value, id],
    );
  }
  await finish(client, id, kept.length);
  return { seriesId, inserted: kept.length, first: kept[0]?.date, last: kept.at(-1)?.date };
}

const client = await connectAllowedDb();
const report = [];
try {
  await client.query('BEGIN');
  await client.query(
    `INSERT INTO market.market_data_sources (id, name, kind, market, license_note, homepage_url)
     VALUES ('CBOE', 'Cboe — historique des indices de volatilité (VIX, VIX9D, VIX3M)', 'HTTP_CSV', 'US',
             'Fichiers publics de Cboe Global Markets, téléchargement libre ; usage pédagogique, source affichée.',
             'https://www.cboe.com/tradable_products/vix/vix_historical_data/')
     ON CONFLICT (id) DO NOTHING`,
  );
  for (const name of CBOE) {
    const file = path.join(dir, `${name}_History.csv`);
    report.push(await loadSeries(client, 'CBOE', name, file, parseCboe(fs.readFileSync(file, 'utf8'))));
  }
  const fred = path.join(dir, 'DTB3.csv');
  report.push(await loadSeries(client, 'FRED', 'DTB3', fred, parseFred(fs.readFileSync(fred, 'utf8'))));

  const divFile = path.join(dir, 'spy_dividends.json');
  const alpaca = JSON.parse(fs.readFileSync(divFile, 'utf8')).corporate_actions.cash_dividends
    .filter((d) => d.symbol === 'SPY' && !d.special && !d.foreign)
    .map((d) => ({ exDate: d.ex_date, rate: d.rate, method: 'ALPACA_CORPORATE_ACTIONS',
      source: 'Alpaca Market Data, corporate actions (cash_dividend)' }));
  const dividends = [...alpaca, ...MISSING_DIVIDENDS.filter((m) => !alpaca.some((a) => a.exDate === m.exDate))]
    .filter((d) => d.exDate >= FROM)
    .sort((a, b) => a.exDate.localeCompare(b.exDate));
  let divInserted = 0;
  for (const d of dividends) {
    const amount = Math.round(d.rate * 1000);
    if (!(amount > 0)) throw new Error(`Bad dividend: ${JSON.stringify(d)}`);
    const r = await client.query(
      `INSERT INTO market.market_dividends (source_symbol, ex_date, amount_millimes, method, source)
       VALUES ('SPY', $1, $2, $3, $4) ON CONFLICT (source_symbol, ex_date) DO NOTHING`,
      [d.exDate, amount, d.method, d.source],
    );
    divInserted += r.rowCount;
  }
  report.push({ seriesId: 'SPY dividends', inserted: divInserted, read: dividends.length });
  await client.query('COMMIT');
} catch (e) {
  await client.query('ROLLBACK');
  throw e;
} finally {
  await client.end();
}
console.log(JSON.stringify(report, null, 2));
