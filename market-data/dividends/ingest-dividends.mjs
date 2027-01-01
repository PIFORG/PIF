// Loads dividends/bvmt-dividends.csv into market.market_dividends (insert or update by (source_symbol, ex_date)).
// The table is created by the backend migration V4; run the backend once before this script.
//
// How the CSV was built (see docs/CALIBRATION.md, "Dividendes"):
//  - ex-dates and amounts per share: S&P Global Market Intelligence, as published on stockanalysis.com
//    (/quote/bvmt/<ticker>/dividend/), for the 85 shares replayed since 2022;
//  - gross amount in the prices of the date: 2022-2025, previous close − BVMT reference price of the ex-date
//    (column OUVERTURE of the BVMT files), accepted when it equals the S&P amount or that amount × (n+1)/n
//    (a later free-share attribution); 2026, S&P amount × the attribution S&P reports after the date.
//  - shares S&P does not cover: the dividend per share published by ilboursa (/marches/societe/<ticker>),
//    dated and measured by the same BVMT reference-price gap (column source names it).
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { connectAllowedDb } from '../lib.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const SOURCE = 'S&P Global Market Intelligence via stockanalysis.com; montant brut contrôlé sur le cours de référence BVMT';
const lines = fs.readFileSync(path.join(here, 'bvmt-dividends.csv'), 'utf8').trim().split(/\r?\n/);
const header = lines.shift().split(';');
const col = (name) => header.indexOf(name);

const client = await connectAllowedDb();
let written = 0;
try {
  await client.query('BEGIN');
  for (const line of lines) {
    const f = line.split(';');
    const amount = Number(f[col('amount_millimes')]);
    if (!Number.isInteger(amount) || amount <= 0) throw new Error(`Bad amount: ${line}`);
    await client.query(
      `INSERT INTO market.market_dividends (source_symbol, ex_date, amount_millimes, method, source)
       VALUES ($1, $2, $3, $4, $5)
       ON CONFLICT (source_symbol, ex_date) DO UPDATE
       SET amount_millimes = EXCLUDED.amount_millimes, method = EXCLUDED.method, source = EXCLUDED.source`,
      [f[col('source_symbol')], f[col('ex_date')], amount, f[col('method')], f[col('source')] || SOURCE],
    );
    written++;
  }
  await client.query('COMMIT');
} catch (e) {
  await client.query('ROLLBACK');
  throw e;
} finally {
  const n = (await client.query('SELECT count(*)::int n FROM market.market_dividends')).rows[0].n;
  console.log(JSON.stringify({ written, rows: n }));
  await client.end();
}
