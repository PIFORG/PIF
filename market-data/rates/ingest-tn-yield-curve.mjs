/**
 * Courbe des taux officielle de la place de Tunis → base pif (schéma market) : la courbe zéro-coupon des bons du
 * Trésor publiée chaque jour ouvré.
 *
 * Source : « courbe des taux de place », en ligne depuis le 06/03/2020 (historique depuis le 02/12/2019), publiée
 * par Tunisie Clearing, opérateur désigné par le Comité de supervision des courbes (Banque Centrale de Tunisie,
 * Conseil du Marché Financier, ministère des Finances, Tunisie Clearing) : https://www.tunisiayieldcurve.tn/public/
 * Modèle de Nelson-Siegel estimé sur les marchés primaire et secondaire des bons du Trésor (notes du CMF). La page
 * publique lit trois routes, les seules utilisées ici :
 *   - Yield/CurveGet?DATE_CURVE=AAAA-MM-JJ&ID_USER=0&IS_TEST=0 → la ou les courbes du jour ;
 *   - Yield/YieldCurve?ID_CURVE=n → 21 points : maturité (années, base exact/365), taux zéro-coupon actuariel
 *     (TAUX_ZC_ACTUARIEL_365), facteur d'actualisation (ZERO_COUPON), taux au pair (TAUX_IN_FINE), forward.
 *
 * Deux étapes :
 *   1. --download : un fichier JSON par jour publié dans data/raw/tn-yield-curve/ (reprend là où il s'est arrêté ;
 *      une requête à la fois) ;
 *   2. sans option : lit ces fichiers et affiche les comptes ; --apply écrit, en ajout seul, la source et les séries
 *      ZC_0D (un jour), ZC_01Y … ZC_20Y : taux zéro-coupon actuariels, base exact/365, en fraction (0,0769 = 7,69 %).
 *      Une série déjà présente n'est pas réécrite.
 *
 * Usage (racine du dépôt) : node market-data/rates/ingest-tn-yield-curve.mjs [--download] [--apply]
 */
import fs from 'node:fs';
import path from 'node:path';
import { createHash } from 'node:crypto';
import { connectAllowedDb, projectRoot } from '../lib.mjs';

export const SOURCE_ID = 'TN_YIELD_CURVE';
const BASE = 'https://www.tunisiayieldcurve.tn/service/api/Yield';
const DIR = path.join(projectRoot(), 'data', 'raw', 'tn-yield-curve');
const FROM = '2019-12-01';
const TO = '2026-12-24';

/** Series id of a curve point: the one-day point, then whole years. */
export function seriesId(maturity) {
  if (maturity < 0.5) return 'ZC_0D';
  const years = Math.round(maturity);
  if (Math.abs(maturity - years) > 1e-6) throw new Error(`Courbe : maturité inattendue ${maturity}.`);
  return `ZC_${String(years).padStart(2, '0')}Y`;
}

/**
 * The day's published production curve (several may exist when a curve was republished: the last one wins), or null.
 */
export function pickCurve(curves) {
  const published = curves.filter((c) => c.PUBLISHED === 1 && c.IS_PROD === 1 && c.IS_TEST === 0);
  if (published.length === 0) return null;
  return published.reduce((a, b) => (b.NUM_CURVE > a.NUM_CURVE ? b : a));
}

/**
 * Checks one day's points and returns [{ series, maturity, rate }]. The discount factor must agree with the rate:
 * ZERO_COUPON = (1 + r)^-t, so a misread column cannot slip through.
 */
export function parsePoints(date, points) {
  if (!Array.isArray(points) || points.length !== 21) throw new Error(`Courbe du ${date} : 21 points attendus, ${points?.length}.`);
  const out = points.map((p) => {
    const t = p.MATURITE;
    const r = p.TAUX_ZC_ACTUARIEL_365;
    if (!(t > 0) || !Number.isFinite(r) || r <= -0.05 || r >= 0.5) throw new Error(`Courbe du ${date} : point illisible.`);
    const df = (1 + r) ** -t;
    if (Math.abs(df - p.ZERO_COUPON) > 1e-6) throw new Error(`Courbe du ${date} : facteur ${p.ZERO_COUPON} ≠ (1+r)^-t ${df}.`);
    if (String(p.DATE_CT).slice(0, 10) !== date) throw new Error(`Courbe du ${date} : point daté du ${p.DATE_CT}.`);
    return { series: seriesId(t), maturity: t, rate: r };
  });
  if (new Set(out.map((p) => p.series)).size !== 21) throw new Error(`Courbe du ${date} : maturités en double.`);
  return out;
}

const day = (t) => new Date(t).toISOString().slice(0, 10);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function getJson(url) {
  for (let attempt = 1; ; attempt++) {
    try {
      const res = await fetch(url, { headers: { Accept: 'application/json', 'User-Agent': 'Mozilla/5.0' } });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      return await res.json();
    } catch (e) {
      if (attempt >= 3) throw new Error(`${url} : ${e.message}`);
      await sleep(2000 * attempt);
    }
  }
}

async function download() {
  fs.mkdirSync(DIR, { recursive: true });
  let fetched = 0;
  let empty = 0;
  for (let t = Date.parse(FROM); t <= Date.parse(TO); t += 86_400_000) {
    const d = day(t);
    const wd = new Date(t).getUTCDay();
    if (wd === 0 || wd === 6) continue;
    const file = path.join(DIR, `curve_${d}.json`);
    if (fs.existsSync(file) || fs.existsSync(`${file}.none`)) continue;
    const curve = pickCurve(await getJson(`${BASE}/CurveGet?DATE_CURVE=${d}&ID_USER=0&IS_TEST=0`));
    if (!curve) { fs.writeFileSync(`${file}.none`, ''); empty++; await sleep(150); continue; }
    const points = await getJson(`${BASE}/YieldCurve?ID_CURVE=${curve.ID_CURVE}`);
    parsePoints(d, points);
    fs.writeFileSync(file, JSON.stringify({ date: d, curve, points }));
    fetched++;
    if (fetched % 100 === 0) console.log(`${d} : ${fetched} courbes`);
    await sleep(150);
  }
  console.log(`Courbe : ${fetched} jours téléchargés, ${empty} jours ouvrés sans courbe publiée`);
}

export function readAll(dir = DIR) {
  const days = fs.readdirSync(dir).filter((f) => /^curve_\d{4}-\d{2}-\d{2}\.json$/.test(f)).sort();
  return days.map((f) => {
    const raw = JSON.parse(fs.readFileSync(path.join(dir, f), 'utf8'));
    return { date: raw.date, idCurve: raw.curve.ID_CURVE, points: parsePoints(raw.date, raw.points) };
  });
}

async function main() {
  if (process.argv.includes('--download')) await download();
  const days = readAll();
  const hash = createHash('sha256');
  for (const d of days) hash.update(`${d.date}:${d.points.map((p) => p.rate).join(',')}\n`);
  const last = days.at(-1);
  console.log(JSON.stringify({
    days: days.length, first: days[0]?.date, last: last?.date,
    lastCurve: last && Object.fromEntries(last.points.filter((_, i) => i % 5 === 0 || i === 1).map((p) => [p.series, p.rate])),
  }, null, 1));
  if (!process.argv.includes('--apply')) return;

  const client = await connectAllowedDb();
  const report = [];
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market.market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ($1, 'Courbe des taux de place (Tunisie Clearing, Comité de supervision des courbes : BCT, CMF, ministère des Finances)',
               'HTTP_JSON', 'TN',
               'Courbe officielle publiée en accès public, sans compte ; usage pédagogique, source affichée.',
               'https://www.tunisiayieldcurve.tn/public/')
       ON CONFLICT (id) DO NOTHING`, [SOURCE_ID]);
    const series = days[0].points.map((p) => p.series);
    const batch = await client.query(
      `INSERT INTO market.market_import_batches (source_id, source_path, status, rows_read, content_hash)
       VALUES ($1, 'data/raw/tn-yield-curve/', 'RUNNING', $2, $3) RETURNING id`,
      [SOURCE_ID, days.length * series.length, hash.digest('hex')]);
    let inserted = 0;
    for (const s of series) {
      const present = await client.query(
        'SELECT count(*)::int AS n FROM market.market_macro_observations WHERE source_id = $1 AND series_id = $2',
        [SOURCE_ID, s]);
      if (present.rows[0].n > 0) { report.push({ series: s, skipped: present.rows[0].n }); continue; }
      const rows = days.map((d) => [d.date, d.points.find((p) => p.series === s).rate]);
      const r = await client.query(
        `INSERT INTO market.market_macro_observations (source_id, series_id, obs_date, value_numeric, import_batch_id)
         SELECT $1, $2, x.d::date, x.v, $3 FROM UNNEST($4::text[], $5::float8[]) AS x(d, v)`,
        [SOURCE_ID, s, batch.rows[0].id, rows.map((x) => x[0]), rows.map((x) => x[1])]);
      inserted += r.rowCount;
    }
    await client.query(
      `UPDATE market.market_import_batches SET status = 'SUCCESS', finished_at = now(), rows_inserted = $2 WHERE id = $1`,
      [batch.rows[0].id, inserted]);
    await client.query('COMMIT');
    report.push({ inserted });
  } catch (e) {
    await client.query('ROLLBACK').catch(() => {});
    throw e;
  } finally {
    await client.end();
  }
  console.log(JSON.stringify(report));
}

if (process.argv[1] && path.resolve(process.argv[1]) === path.resolve(new URL(import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1'))) {
  main().catch((e) => { console.error(e); process.exit(1); });
}
