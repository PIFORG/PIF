/**
 * Cours de change du dinar → base pif (schéma market) : les cours moyens du marché interbancaire tunisien publiés
 * chaque jour par la Banque Centrale de Tunisie, dollar et euro.
 *
 * Source : BCT, « Cours quotidiens des principales monnaies cotées sur le marché interbancaire » (série PL203130,
 * depuis le 02/01/2004, 5 décimales), export du tableau statistique
 *   https://www.bct.gov.tn/bct/siteprod/stat_mens_csv.jsp?pilote=PL203130&cat='0','V203130001','V203130002'&db=…&df=…
 * (le bouton « XLS » de la page tableau_statistique_q.jsp?params=PL203130 ; le fichier est un tableau HTML).
 * La BCT publie ces cours « à titre indicatif » (circulaire aux intermédiaires agréés n° 2016-01, art. 14) : ce sont
 * des cours moyens, ni acheteur ni vendeur ; la plateforme y ajoute la fourchette et la commission de la banque.
 *
 * Période : du 01/12/2017 au 22/12/2026, pour couvrir la première séance rejouée (02/01/2018) et la dernière. Les
 * jours où la BCT n'a pas publié de cours (« - » dans le tableau) sont laissés de côté.
 *
 * Deux étapes :
 *   1. --download : télécharge l'export dans data/raw/bct/ (aucune clé) ;
 *   2. sans option : lit ce fichier et affiche les comptes ; --apply écrit, en ajout seul : la source BCT, les séries
 *      USD_TND et EUR_TND (dinars pour une unité de devise) de market_macro_observations. Une série déjà présente
 *      n'est pas réécrite.
 *
 * Usage (racine du dépôt) : node market-data/fx/ingest-bct.mjs [--download] [--apply]
 */
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, projectRoot } from '../lib.mjs';

export const SOURCE_ID = 'BCT';
const DIR = path.join(projectRoot(), 'data', 'raw', 'bct');
const FILE = 'cours_moyens_usd_eur_20171201_20261222.html';
const FROM = '20171201';
const TO = '20261222';
/** BCT indicator code → series id, in the order of the export's columns. */
export const SERIES = [
  { code: 'V203130001', id: 'USD_TND', label: 'Dollar US' },
  { code: 'V203130002', id: 'EUR_TND', label: 'Euro' },
];

const text = (html) => html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, ' ').replace(/\s+/g, ' ').trim();

function rows(table) {
  return table.split(/<tr[^>]*>/).slice(1)
    .map((r) => r.split(/<td[^>]*>/).slice(1).map(text))
    .filter((cells) => cells.length > 0 && !(cells.length === 1 && cells[0] === ''));
}

/**
 * The export holds two tables side by side: the dates, then the values (one column per currency, row for row).
 * Returns [{ date: 'YYYY-MM-DD', USD_TND, EUR_TND }] for the days the BCT quoted both, and the days it did not.
 */
export function parseExport(html) {
  const tables = [...html.matchAll(/<table[^>]*>([\s\S]*?)<\/table>/g)].map((m) => m[1]);
  if (tables.length < 2) throw new Error('Export BCT : deux tableaux attendus (dates, cours).');
  const dates = rows(tables[0]).map((r) => r[0]).filter((d) => /^\d{2}\/\d{2}\/\d{4}$/.test(d));
  const header = SERIES.map((s) => s.label);
  const values = rows(tables[1]).filter((r) => r.join('|') !== header.join('|'));
  if (dates.length !== values.length) throw new Error(`Export BCT : ${dates.length} dates pour ${values.length} lignes de cours.`);
  const quoted = [];
  const missing = [];
  dates.forEach((d, i) => {
    const [dd, mm, yyyy] = d.split('/');
    const date = `${yyyy}-${mm}-${dd}`;
    const cells = values[i];
    if (cells.length !== SERIES.length) throw new Error(`Export BCT : ${d} a ${cells.length} cours.`);
    if (cells.every((c) => c === '-')) { missing.push(date); return; }
    const row = { date };
    SERIES.forEach((s, j) => {
      if (!/^\d+,\d+$/.test(cells[j])) throw new Error(`Export BCT : cours illisible le ${d} (${cells[j]}).`);
      row[s.id] = Number(cells[j].replace(',', '.'));
    });
    quoted.push(row);
  });
  return { quoted, missing };
}

async function download() {
  const q = new URLSearchParams({ pilote: 'PL203130', cat: ["'0'", ...SERIES.map((s) => `'${s.code}'`)].join(','), db: FROM, df: TO, la: '' });
  const res = await fetch(`https://www.bct.gov.tn/bct/siteprod/stat_mens_csv.jsp?${q}`, { headers: { 'User-Agent': 'Mozilla/5.0' } });
  if (!res.ok) throw new Error(`BCT : HTTP ${res.status}`);
  fs.mkdirSync(DIR, { recursive: true });
  fs.writeFileSync(path.join(DIR, FILE), Buffer.from(await res.arrayBuffer()));
  console.log(`BCT : ${FILE} téléchargé`);
}

async function main() {
  if (process.argv.includes('--download')) await download();
  const file = path.join(DIR, FILE);
  const { quoted, missing } = parseExport(fs.readFileSync(file, 'utf8'));
  console.log(JSON.stringify({
    quoted: quoted.length, missing: missing.length, first: quoted[0], last: quoted.at(-1),
  }, null, 1));
  if (!process.argv.includes('--apply')) return;

  const client = await connectAllowedDb();
  const report = [];
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market.market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ($1, 'Banque Centrale de Tunisie — cours moyens du marché interbancaire (dinar)', 'HTTP_HTML', 'TN',
               'Statistiques publiques de la BCT, publiées à titre indicatif (circulaire 2016-01, art. 14) ; usage pédagogique, source affichée.',
               'https://www.bct.gov.tn/bct/siteprod/tableau_statistique_q.jsp?params=PL203130')
       ON CONFLICT (id) DO NOTHING`, [SOURCE_ID]);
    for (const s of SERIES) {
      const present = await client.query(
        'SELECT count(*)::int AS n FROM market.market_macro_observations WHERE source_id = $1 AND series_id = $2',
        [SOURCE_ID, s.id]);
      if (present.rows[0].n > 0) { report.push({ series: s.id, skipped: present.rows[0].n }); continue; }
      const batch = await client.query(
        `INSERT INTO market.market_import_batches (source_id, source_path, status, rows_read, content_hash)
         VALUES ($1, $2, 'RUNNING', $3, $4) RETURNING id`,
        [SOURCE_ID, `data/raw/bct/${FILE}`, quoted.length + missing.length, fileSha256(file)]);
      const r = await client.query(
        `INSERT INTO market.market_macro_observations (source_id, series_id, obs_date, value_numeric, import_batch_id)
         SELECT $1, $2, x.d::date, x.v, $3 FROM UNNEST($4::text[], $5::numeric[]) AS x(d, v)`,
        [SOURCE_ID, s.id, batch.rows[0].id, quoted.map((q) => q.date), quoted.map((q) => q[s.id])]);
      await client.query(
        `UPDATE market.market_import_batches SET status = 'SUCCESS', finished_at = now(), rows_inserted = $2 WHERE id = $1`,
        [batch.rows[0].id, r.rowCount]);
      report.push({ series: s.id, inserted: r.rowCount });
    }
    await client.query('COMMIT');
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
