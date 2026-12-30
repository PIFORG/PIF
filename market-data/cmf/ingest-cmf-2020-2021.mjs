/**
 * Actions 2020-2021 des historiques CMF / BVMT → base pif (schéma market).
 *
 * Les fichiers histo_cotation_2020.txt et histo_cotation_2021.txt n'ont pas la mise en page de 2018-2019 :
 * en-tête « SEANCE GROUPE CODE VALEUR OUVERTURE CLOTURE PLUS_BAS PLUS_HAUT QUANTITE_NEGOCIEE NB_TRANSACTION
 * CAPITAUX [IND_RES] », point décimal, année sur 4 chiffres, codes BVMT à 6 chiffres en 2020 et ISIN en 2021,
 * lignes en double. ingest-cmf.mjs, écrit pour 2018-2019, n'en a lu que des obligations : les actions de ces deux
 * années (le krach COVID) manquaient à la base.
 *
 * Ce script lit ces deux fichiers (sans les modifier), garde les actions (groupes 11, 12, 13, 99), dédoublonne, puis :
 * - par défaut, simulation : compte ce qui serait ajouté, et les lignes déjà en base qui diffèrent du fichier ;
 * - --apply : AJOUTE les séances manquantes (INSERT … ON CONFLICT DO NOTHING) et les instruments manquants ;
 *   aucune ligne existante n'est modifiée ;
 * - --fix-misread : en plus, REMPLACE par les valeurs du fichier les lignes existantes de ces deux années qui en
 *   diffèrent (lignes mal lues par l'ancien import). À ne lancer qu'avec l'accord explicite de l'utilisateur et
 *   après une sauvegarde du schéma market.
 *
 * Usage (racine du dépôt) : node market-data/cmf/ingest-cmf-2020-2021.mjs [--apply] [--fix-misread]
 */
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, loadConfig, parseFrDate, toMillimes } from '../lib.mjs';

const SOURCE_ID = 'CMF_BVMT_HIST';
const EQUITY_GROUPS = new Set(['11', '12', '13', '99']);
const ROW = /^(\d{2}\/\d{2}\/\d{4})\s+(\d+)\s+(\S+)\s+(.+?)\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)\s+(\d+)\s+(\d+)\s+([\d.]+)/;

function parse(file) {
  const out = new Map();
  let lines = 0;
  for (const line of fs.readFileSync(file, 'latin1').split(/\r?\n/)) {
    lines++;
    const m = line.match(ROW);
    if (!m || !EQUITY_GROUPS.has(m[2])) continue;
    const date = parseFrDate(m[1]);
    const row = {
      source_symbol: m[3].trim(),
      name: m[4].trim(),
      group: m[2],
      session_date: date,
      open_millimes: toMillimes(m[5]),
      close_millimes: toMillimes(m[6]),
      low_millimes: toMillimes(m[7]),
      high_millimes: toMillimes(m[8]),
      volume: Number(m[9]),
      trade_count: Number(m[10]),
      turnover_millimes: toMillimes(m[11]),
    };
    const o = row.open_millimes;
    const h = row.high_millimes;
    const l = row.low_millimes;
    const c = row.close_millimes;
    row.quality_flag = c == null || c <= 0 ? 'REJECT_PRICE'
      : h < l || (h > 0 && (c > h || c < l || (o > 0 && (o > h || o < l)))) ? 'OHLC_INCONSISTENT' : 'OK';
    if (row.quality_flag === 'REJECT_PRICE') continue;
    out.set(`${row.source_symbol}|${date}`, row);
  }
  return { rows: [...out.values()], lines };
}

async function main() {
  const apply = process.argv.includes('--apply');
  const fix = process.argv.includes('--fix-misread');
  const root = process.env.CMF_SOURCE_ROOT || loadConfig().cmfSourceRoot;
  const files = ['2020', '2021'].map((y) => path.join(root, `histo_cotation_${y}`, `histo_cotation_${y}.txt`));
  const client = await connectAllowedDb();
  try {
    await client.query('SET search_path = market, platform');
    for (const file of files) {
      const { rows, lines } = parse(file);
      const symbols = [...new Set(rows.map((r) => r.source_symbol))];
      const existing = await client.query(
        `SELECT source_symbol, session_date::text d, open_millimes o, high_millimes h, low_millimes l, close_millimes c,
                volume v, trade_count n
         FROM market_price_bars WHERE source_id = $1 AND source_symbol = ANY($2) AND session_date BETWEEN $3 AND $4`,
        [SOURCE_ID, symbols, `${path.basename(file).slice(15, 19)}-01-01`, `${path.basename(file).slice(15, 19)}-12-31`]);
      const have = new Map(existing.rows.map((r) => [`${r.source_symbol}|${r.d}`, r]));
      const missing = rows.filter((r) => !have.has(`${r.source_symbol}|${r.session_date}`));
      const differ = rows.filter((r) => {
        const e = have.get(`${r.source_symbol}|${r.session_date}`);
        return e && (Number(e.c) !== r.close_millimes || Number(e.h) !== r.high_millimes || Number(e.v) !== r.volume);
      });
      const known = await client.query(
        'SELECT source_symbol FROM market_instruments_ext WHERE source_id = $1 AND source_symbol = ANY($2)', [SOURCE_ID, symbols]);
      const knownSet = new Set(known.rows.map((r) => r.source_symbol));
      const newInstruments = symbols.filter((s) => !knownSet.has(s));
      console.log(JSON.stringify({
        file: path.basename(file), lines, equityRows: rows.length, equities: symbols.length,
        sessions: new Set(rows.map((r) => r.session_date)).size, missingRows: missing.length,
        existingRowsThatDiffer: differ.length, differingSymbols: [...new Set(differ.map((r) => r.source_symbol))],
        newInstruments: newInstruments.length,
      }));
      if (!apply) continue;

      await client.query('BEGIN');
      const batch = await client.query(
        `INSERT INTO market_import_batches (source_id, source_path, content_hash, status)
         VALUES ($1,$2,$3,'RUNNING') RETURNING id`, [SOURCE_ID, file, fileSha256(file)]);
      const batchId = batch.rows[0].id;
      for (const s of newInstruments) {
        const r = rows.find((x) => x.source_symbol === s);
        await client.query(
          `INSERT INTO market_instruments_ext
             (source_id, source_symbol, isin, name, exchange, currency, asset_class, trading_symbol, metadata)
           VALUES ($1,$2,$3,$4,'BVMT','TND','EQUITY',$5,$6::jsonb)
           ON CONFLICT (source_id, source_symbol) DO NOTHING`,
          [SOURCE_ID, s, /^TN/.test(s) ? s : null, r.name, s.slice(0, 16), JSON.stringify({ group: r.group })]);
      }
      let inserted = 0;
      for (let i = 0; i < missing.length; i += 1000) {
        const part = missing.slice(i, i + 1000);
        const col = (k) => part.map((r) => r[k]);
        const res = await client.query(
          `INSERT INTO market_price_bars
             (source_id, source_symbol, session_date, open_millimes, high_millimes, low_millimes, close_millimes,
              volume, turnover_millimes, trade_count, quality_flag, import_batch_id)
           SELECT $1, x.s, x.d::date, x.o, x.h, x.l, x.c, x.v, x.t, x.n, x.q, $2
           FROM UNNEST($3::text[], $4::text[], $5::bigint[], $6::bigint[], $7::bigint[], $8::bigint[], $9::bigint[],
                       $10::bigint[], $11::int[], $12::text[]) AS x(s, d, o, h, l, c, v, t, n, q)
           ON CONFLICT (source_id, source_symbol, session_date) DO NOTHING`,
          [SOURCE_ID, batchId, col('source_symbol'), col('session_date'), col('open_millimes'), col('high_millimes'),
            col('low_millimes'), col('close_millimes'), col('volume'), col('turnover_millimes'), col('trade_count'),
            col('quality_flag')]);
        inserted += res.rowCount;
      }
      let fixed = 0;
      if (fix) {
        for (const r of differ) {
          const res = await client.query(
            `UPDATE market_price_bars SET open_millimes = $4, high_millimes = $5, low_millimes = $6,
               close_millimes = $7, volume = $8, turnover_millimes = $9, trade_count = $10, quality_flag = $11,
               import_batch_id = $12
             WHERE source_id = $1 AND source_symbol = $2 AND session_date = $3::date`,
            [SOURCE_ID, r.source_symbol, r.session_date, r.open_millimes, r.high_millimes, r.low_millimes,
              r.close_millimes, r.volume, r.turnover_millimes, r.trade_count, r.quality_flag, batchId]);
          fixed += res.rowCount;
        }
      }
      await client.query(
        `UPDATE market_import_batches SET status = 'DONE', finished_at = NOW(), rows_read = $2, rows_inserted = $3, rows_updated = $4 WHERE id = $1`, [batchId, lines, inserted, fixed]);
      await client.query('COMMIT');
      console.log(JSON.stringify({ file: path.basename(file), inserted, fixed, newInstruments: newInstruments.length }));
    }
  } catch (e) {
    await client.query('ROLLBACK').catch(() => {});
    throw e;
  } finally {
    await client.end();
  }
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
