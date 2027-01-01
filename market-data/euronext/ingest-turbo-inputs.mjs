// Loads the inputs of the CAC 40 turbos into the market schema (insert only):
//  - ECB €STR (euro short-term rate, volume-weighted trimmed mean, % a year), one value per TARGET2 business day:
//    the reference rate of the issuer's financing cost;
//  - the CAC 40 GR (gross total return, QS0011131834) daily close: with the CAC 40 price index already in base, it
//    gives the index's dividend points, D(t) = P(t-1)·GR(t)/GR(t-1) − P(t).
//
// The files are downloaded beforehand into one folder, passed as the only argument:
//   ESTR.csv   https://data-api.ecb.europa.eu/service/data/EST/B.EU000A2X2A25.WT?format=csvdata&startPeriod=2024-10-01
//   PX1GR.csv  https://live.euronext.com/en/ajax/AwlHistoricalPrice/getFullDownloadAjax/QS0011131834-XPAR
//              ?format=csv&decimal_separator=.&date_form=d/m/Y&adjusted=N&startdate=2018-01-01&enddate=2026-12-22
// Euronext's free export covers the same two years as the CAC 40 (24/12/2024 → 22/12/2026).
// Nothing is updated: a series already present is left as it is.
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256 } from '../lib.mjs';

const dir = process.argv[2];
if (!dir || !fs.existsSync(dir)) throw new Error('Usage: node ingest-turbo-inputs.mjs <folder with the downloaded files>');

/** ECB SDMX csvdata: a header line, then one line per observation (TIME_PERIOD, OBS_VALUE columns). */
export function parseEcb(text) {
  const lines = text.trim().split(/\r?\n/);
  const head = lines[0].split(',');
  const t = head.indexOf('TIME_PERIOD');
  const v = head.indexOf('OBS_VALUE');
  if (t < 0 || v < 0) throw new Error('ECB file without TIME_PERIOD / OBS_VALUE');
  return lines.slice(1).map((line) => {
    const cells = line.split(',');
    const value = Number(cells[v]);
    if (!/^\d{4}-\d{2}-\d{2}$/.test(cells[t]) || !Number.isFinite(value)) throw new Error(`Bad €STR line: ${line}`);
    return { date: cells[t], value };
  });
}

/** Euronext « Historical data » export: 4 header lines, then Date (dd/mm/yyyy);Open;High;Low;Last;Close;… */
export function parseEuronext(text) {
  const rows = [];
  for (const line of text.replace(/^\uFEFF/, '').split(/\r?\n/)) {
    const cells = line.split(';');
    if (!/^\d\d\/\d\d\/\d{4}$/.test(cells[0])) continue;
    const [d, m, y] = cells[0].split('/');
    const value = Number(cells[5]);
    if (!(value > 0)) throw new Error(`Bad Euronext close: ${line}`);
    rows.push({ date: `${y}-${m}-${d}`, value });
  }
  return rows.sort((a, b) => a.date.localeCompare(b.date));
}

async function loadSeries(client, sourceId, seriesId, file, rows) {
  const present = await client.query(
    'SELECT count(*)::int AS n FROM market.market_macro_observations WHERE source_id = $1 AND series_id = $2',
    [sourceId, seriesId],
  );
  if (present.rows[0].n > 0) return { seriesId, skipped: present.rows[0].n };
  const batch = await client.query(
    `INSERT INTO market.market_import_batches (source_id, source_path, status, rows_read, content_hash)
     VALUES ($1, $2, 'RUNNING', $3, $4) RETURNING id`,
    [sourceId, path.basename(file), rows.length, fileSha256(file)],
  );
  const id = batch.rows[0].id;
  for (const r of rows) {
    await client.query(
      `INSERT INTO market.market_macro_observations (source_id, series_id, obs_date, value_numeric, import_batch_id)
       VALUES ($1, $2, $3, $4, $5)`,
      [sourceId, seriesId, r.date, r.value, id],
    );
  }
  await client.query(
    `UPDATE market.market_import_batches SET status = 'SUCCESS', finished_at = now(), rows_inserted = $2 WHERE id = $1`,
    [id, rows.length],
  );
  return { seriesId, inserted: rows.length, first: rows[0]?.date, last: rows.at(-1)?.date };
}

{
  const estrFile = path.join(dir, 'ESTR.csv');
  const grFile = path.join(dir, 'PX1GR.csv');
  const estr = parseEcb(fs.readFileSync(estrFile, 'utf8'));
  const gr = parseEuronext(fs.readFileSync(grFile, 'utf8'));
  const client = await connectAllowedDb();
  const report = [];
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market.market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ('ECB', 'Banque centrale européenne — €STR (taux à court terme de l''euro)', 'HTTP_CSV', 'EU',
               'Données publiques du portail de données de la BCE, réutilisation libre avec mention de la source.',
               'https://data.ecb.europa.eu/data/datasets/EST/EST.B.EU000A2X2A25.WT')
       ON CONFLICT (id) DO NOTHING`,
    );
    report.push(await loadSeries(client, 'ECB', 'ESTR', estrFile, estr));
    report.push(await loadSeries(client, 'EURONEXT_EOD', 'CAC40_GR', grFile, gr));
    await client.query('COMMIT');
  } catch (e) {
    await client.query('ROLLBACK');
    throw e;
  } finally {
    await client.end();
  }
  console.log(JSON.stringify(report, null, 2));
}
