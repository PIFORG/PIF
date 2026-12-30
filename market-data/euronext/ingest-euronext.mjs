/**
 * Cours de fin de séance d'Euronext Paris (CAC 40 et ses 40 valeurs) → base pif (schéma market).
 *
 * Source : téléchargements « Historical data » de live.euronext.com, un fichier par instrument, cours non ajustés
 * (adjusted=N) et ajustés des opérations sur titres (adjusted=Y), rangés dans data/raw/euronext/ avec la composition
 * de l'indice du 23/12/2026 (composition.txt : nom|ISIN|place). L'export gratuit d'Euronext couvre environ deux ans
 * (24/12/2024 → 22/12/2026), quelle que soit la date de début demandée.
 *
 * Ce qui est écrit :
 * - la source EURONEXT_EOD (une fois) ;
 * - 41 instruments dans market_instruments_ext : l'indice (asset_class INDEX) et les 40 actions (EQUITY, EUR), avec
 *   dans metadata : market FR, place (XPAR / XAMS), groupe CAC40, nombre moyen de transactions par séance en 2025 et
 *   classe de liquidité MiFID II qui en découle (règlement délégué (UE) 2017/588, annexe : seuils 10, 80, 600, 2 000,
 *   9 000), et les opérations sur titres lues dans le rapport cours ajusté / non ajusté (date, facteur) ;
 * - les séances, cours non ajustés (les prix réellement traités ; le rejeu appliquera les facteurs), en
 *   INSERT … ON CONFLICT DO NOTHING : aucune ligne existante n'est modifiée.
 *
 * Par défaut : simulation (comptes seulement). --apply écrit. Usage (racine du dépôt) :
 *   node market-data/euronext/ingest-euronext.mjs [--apply]
 */
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, projectRoot } from '../lib.mjs';

const SOURCE_ID = 'EURONEXT_EOD';
const DIR = path.join(projectRoot(), 'data', 'raw', 'euronext');
const INDEX = { name: 'CAC 40', isin: 'FR0003500008', mic: 'XPAR' };
const BANDS = [0, 10, 80, 600, 2_000, 9_000];

function load(file) {
  const lines = fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '').split(/\r?\n/);
  const head = lines.findIndex((l) => l.startsWith('Date;'));
  const rows = new Map();
  for (const l of lines.slice(head + 1)) {
    const p = l.split(';');
    if (p.length < 6 || !p[0]) continue;
    const [dd, mm, yy] = p[0].split('/');
    const num = (x) => (x === undefined || x === '' || x === '-' ? null : Number(x));
    rows.set(`${yy}-${mm}-${dd}`, { o: num(p[1]), h: num(p[2]), l: num(p[3]), c: num(p[5]), v: num(p[6]), n: num(p[7]), t: num(p[8]) });
  }
  return rows;
}

const millis = (x) => (x == null ? null : Math.round(x * 10_000)); // 0.0001 € (MarketProfile.FRANCE priceScale)

function band(adnt) {
  let b = 1;
  BANDS.forEach((lo, i) => { if (adnt >= lo) b = i + 1; });
  return b;
}

/** Corporate actions: the sessions where adjusted / unadjusted close changes; factor = new ratio / old ratio. */
function corporateActions(adjusted, raw) {
  const days = [...adjusted.keys()].filter((d) => raw.has(d) && raw.get(d).c).sort();
  const out = [];
  let previous = null;
  for (const d of days) {
    const ratio = adjusted.get(d).c / raw.get(d).c;
    if (previous !== null && Math.abs(ratio / previous - 1) > 1e-4) out.push({ date: d, factor: Number((previous / ratio).toFixed(6)) });
    previous = ratio;
  }
  return out;
}

async function main() {
  const apply = process.argv.includes('--apply');
  const composition = fs.readFileSync(path.join(DIR, 'composition.txt'), 'utf8').trim().split(/\r?\n/)
    .map((l) => { const [name, isin, mic] = l.split('|'); return { name, isin, mic }; });
  const instruments = [];
  const index = load(path.join(DIR, 'PX1.csv'));
  instruments.push({ ...INDEX, assetClass: 'INDEX', rows: index, file: 'PX1.csv', meta: { market: 'FR', mic: INDEX.mic, group: 'INDEX', priceScale: 10_000 } });
  for (const c of composition) {
    const raw = load(path.join(DIR, `${c.isin}_N.csv`));
    const adjusted = load(path.join(DIR, `${c.isin}_Y.csv`));
    const n2025 = [...raw.entries()].filter(([d, r]) => d.startsWith('2025') && r.n != null).map(([, r]) => r.n);
    const adnt = n2025.length ? n2025.reduce((a, b) => a + b, 0) / n2025.length : 0;
    instruments.push({
      ...c, assetClass: 'EQUITY', rows: raw, file: `${c.isin}_N.csv`,
      meta: {
        market: 'FR', mic: c.mic, group: 'CAC40', priceScale: 10_000, adnt2025: Math.round(adnt), mifidBand: band(adnt),
        corporateActions: corporateActions(adjusted, raw), composition: '2026-12-23',
      },
    });
  }
  const sessions = instruments.reduce((a, i) => a + i.rows.size, 0);
  console.log(JSON.stringify({ instruments: instruments.length, sessions,
    bands: instruments.filter((i) => i.meta.mifidBand).reduce((m, i) => ({ ...m, [i.meta.mifidBand]: (m[i.meta.mifidBand] || 0) + 1 }), {}),
    corporateActions: instruments.flatMap((i) => (i.meta.corporateActions || []).map((a) => `${i.name} ${a.date} ×${a.factor}`)) }, null, 1));
  if (!apply) return;

  const client = await connectAllowedDb();
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ($1, 'Euronext — Historical data (cours de fin de séance)', 'HTTP_CSV', 'FR',
               'Données différées d''Euronext, téléchargées depuis live.euronext.com : usage interne et pédagogique, source affichée ; toute redistribution relève d''une licence Euronext.',
               'https://live.euronext.com/')
       ON CONFLICT (id) DO NOTHING`, [SOURCE_ID]);
    let inserted = 0;
    let newInstruments = 0;
    for (const ins of instruments) {
      const file = path.join(DIR, ins.file);
      const r = await client.query(
        `INSERT INTO market_instruments_ext (source_id, source_symbol, isin, name, exchange, currency, asset_class, trading_symbol, metadata)
         VALUES ($1, $2, $2, $3, $4, 'EUR', $5, $6, $7::jsonb) ON CONFLICT (source_id, source_symbol) DO NOTHING`,
        [SOURCE_ID, ins.isin, ins.name, ins.mic === 'XAMS' ? 'Euronext Amsterdam' : 'Euronext Paris', ins.assetClass,
          ins.name.replace(/[^A-Z0-9]+/gi, '').slice(0, 16).toUpperCase(), JSON.stringify(ins.meta)]);
      newInstruments += r.rowCount;
      const batch = await client.query(
        `INSERT INTO market_import_batches (source_id, source_path, content_hash, status) VALUES ($1, $2, $3, 'RUNNING') RETURNING id`,
        [SOURCE_ID, `data/raw/euronext/${ins.file}`, fileSha256(file)]);
      const days = [...ins.rows.keys()].sort();
      const col = (f) => days.map((d) => f(ins.rows.get(d)));
      const res = await client.query(
        `INSERT INTO market_price_bars (source_id, source_symbol, session_date, open_millimes, high_millimes, low_millimes,
           close_millimes, volume, turnover_millimes, trade_count, quality_flag, import_batch_id)
         SELECT $1, $2, x.d::date, x.o, x.h, x.l, x.c, x.v, x.t, x.n, 'OK', $3
         FROM UNNEST($4::text[], $5::bigint[], $6::bigint[], $7::bigint[], $8::bigint[], $9::bigint[], $10::bigint[], $11::int[])
           AS x(d, o, h, l, c, v, t, n)
         ON CONFLICT (source_id, source_symbol, session_date) DO NOTHING`,
        [SOURCE_ID, ins.isin, batch.rows[0].id, days, col((r) => millis(r.o)), col((r) => millis(r.h)), col((r) => millis(r.l)),
          col((r) => millis(r.c)), col((r) => (r.v == null ? null : Math.round(r.v))), col((r) => millis(r.t)),
          col((r) => (r.n == null ? null : Math.round(r.n)))]);
      inserted += res.rowCount;
      await client.query(`UPDATE market_import_batches SET status = 'SUCCESS', finished_at = NOW(), rows_read = $2, rows_inserted = $3 WHERE id = $1`,
        [batch.rows[0].id, days.length, res.rowCount]);
    }
    await client.query('COMMIT');
    console.log(JSON.stringify({ newInstruments, inserted }));
  } catch (e) {
    await client.query('ROLLBACK').catch(() => {});
    throw e;
  } finally {
    await client.end();
  }
}

main().catch((e) => { console.error(e); process.exit(1); });
