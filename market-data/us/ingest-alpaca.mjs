/**
 * Séances journalières américaines (les 30 valeurs du Dow Jones, SPY et six fonds de matières premières) → base pif
 * (schéma market).
 *
 * Source : API de données d'Alpaca (offre gratuite « Basic »), barres journalières consolidées de toutes les bourses
 * américaines (flux SIP : CTA pour le NYSE, UTP pour le Nasdaq), disponibles depuis 2016 ; seules les 15 dernières
 * minutes sont refusées à l'offre gratuite, ce qui ne touche pas un historique de fin de séance.
 *
 * Univers : composition du Dow Jones au 23/12/2026 (Alphabet a remplacé Verizon le 29/06/2026, communiqué de S&P Dow
 * Jones Indices du 23/06/2026), plus SPY, le fonds qui suit le S&P 500 : il tient lieu d'indice pour les coupe-circuits
 * de marché (−7 / −13 / −20 % du S&P 500). La composition d'aujourd'hui est appliquée à toute la période, comme pour le
 * CAC 40.
 *
 * Deux étapes :
 *   1. --download : télécharge, pour chaque symbole pas encore téléchargé, les barres non ajustées (adjustment=raw, les prix réellement
 *      traités), ajustées des divisions (adjustment=split) et ajustées de tout, dividendes compris (adjustment=all,
 *      gardé pour les dividendes) dans data/raw/alpaca/ ; les clés sont lues dans backend/.env
 *      (ALPACA_API_KEY_ID, ALPACA_API_SECRET_KEY) et ne sont jamais affichées.
 *   2. sans option : lit ces fichiers et affiche les comptes ; --apply écrit, en ajout seul
 *      (INSERT … ON CONFLICT DO NOTHING).
 *
 * Matières premières : six fonds cotés sur NYSE Arca, un par famille (or GLD, argent SLV, pétrole USO, gaz naturel
 * UNG, cuivre CPER, panier agricole DBA). Le joueur achète une part du fonds, pas la matière : c'est ainsi qu'un
 * particulier s'expose aux matières premières sur un compte-titres ; les contrats à terme demandent un compte sur
 * marge et ne sont pas rejoués.
 *
 * Ce qui est écrit : la source ALPACA_SIP_EOD ; 37 instruments dans market_instruments_ext (30 actions EQUITY, SPY et
 * les six fonds en ETF), avec dans metadata : market US, place, groupe DJIA, INDEX_PROXY ou COMMODITY (et, pour un fonds
 * de matières premières, la matière et son support), divisions d'actions lues dans le rapport cours ajusté des
 * divisions / non ajusté (date, facteur) ; les séances non ajustées, prix en millièmes de dollar.
 *
 * Usage (racine du dépôt) : node market-data/us/ingest-alpaca.mjs [--download] [--apply]
 */
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, projectRoot } from '../lib.mjs';

export const SOURCE_ID = 'ALPACA_SIP_EOD';
const DIR = path.join(projectRoot(), 'data', 'raw', 'alpaca');
const START = '2018-01-01';
const END = '2026-12-22';
const COMPOSITION = '2026-12-23';

/** Dow Jones Industrial Average at 23/12/2026: symbol → [name, listing exchange]. */
export const DJIA = {
  MMM: ['3M', 'NYSE'], GOOGL: ['Alphabet', 'Nasdaq'], AMZN: ['Amazon', 'Nasdaq'], AXP: ['American Express', 'NYSE'],
  AMGN: ['Amgen', 'Nasdaq'], AAPL: ['Apple', 'Nasdaq'], BA: ['Boeing', 'NYSE'], CAT: ['Caterpillar', 'NYSE'],
  CVX: ['Chevron', 'NYSE'], CSCO: ['Cisco', 'Nasdaq'], KO: ['Coca-Cola', 'NYSE'], DIS: ['Disney', 'NYSE'],
  GS: ['Goldman Sachs', 'NYSE'], HD: ['Home Depot', 'NYSE'], HON: ['Honeywell', 'Nasdaq'], IBM: ['IBM', 'NYSE'],
  JNJ: ['Johnson & Johnson', 'NYSE'], JPM: ['JPMorgan Chase', 'NYSE'], MCD: ["McDonald's", 'NYSE'],
  MRK: ['Merck', 'NYSE'], MSFT: ['Microsoft', 'Nasdaq'], NKE: ['Nike', 'NYSE'], NVDA: ['Nvidia', 'Nasdaq'],
  PG: ['Procter & Gamble', 'NYSE'], CRM: ['Salesforce', 'NYSE'], SHW: ['Sherwin-Williams', 'NYSE'],
  TRV: ['Travelers', 'NYSE'], UNH: ['UnitedHealth', 'NYSE'], V: ['Visa', 'NYSE'], WMT: ['Walmart', 'Nasdaq'],
};
export const INDEX_PROXY = { SPY: ['SPDR S&P 500 ETF Trust', 'NYSE Arca'] };
/**
 * Commodities, through the funds listed in New York that hold them: one per family (precious metals, energy,
 * industrial metal, agriculture). Gold and silver are held as metal in vaults; oil, gas, copper and the agricultural
 * basket through futures rolled by the fund. symbol → [name, listing exchange, commodity, backing].
 */
export const COMMODITIES = {
  GLD: ['SPDR Gold Shares', 'NYSE Arca', 'Or', 'Métal physique'],
  SLV: ['iShares Silver Trust', 'NYSE Arca', 'Argent', 'Métal physique'],
  USO: ['United States Oil Fund', 'NYSE Arca', 'Pétrole brut (WTI)', 'Contrats à terme NYMEX'],
  UNG: ['United States Natural Gas Fund', 'NYSE Arca', 'Gaz naturel (Henry Hub)', 'Contrats à terme NYMEX'],
  CPER: ['United States Copper Index Fund', 'NYSE Arca', 'Cuivre', 'Contrats à terme COMEX'],
  DBA: ['Invesco DB Agriculture Fund', 'NYSE Arca', 'Panier agricole', 'Contrats à terme (blé, maïs, soja, sucre, café, cacao, bétail…)'],
};

const millis = (x) => (x == null ? null : Math.round(x * 1000)); // millièmes de dollar, l'unité de la plateforme

/** Session date (New York) of an Alpaca daily bar, whose timestamp is midnight in New York. */
export function sessionDate(t) {
  return new Date(t).toLocaleDateString('en-CA', { timeZone: 'America/New_York' });
}

/** Alpaca bars [{t,o,h,l,c,v,n,vw}] → Map(date → bar). */
export function byDate(bars) {
  const rows = new Map();
  for (const b of bars) rows.set(sessionDate(b.t), b);
  return rows;
}

/**
 * Splits: the sessions where split-adjusted / raw close changes; factor = new ratio / old ratio. Alpaca rounds the
 * adjusted prices to the cent, which moves the ratio by up to ~0.01 %; a split moves it by a third at least (3 for 2),
 * so a step under 0.5 % is rounding, not a split.
 */
export function corporateActions(adjusted, raw, tolerance = 0.005) {
  const days = [...adjusted.keys()].filter((d) => raw.has(d) && raw.get(d).c).sort();
  const out = [];
  let previous = null;
  for (const d of days) {
    const ratio = adjusted.get(d).c / raw.get(d).c;
    if (previous !== null && Math.abs(ratio / previous - 1) > tolerance) out.push({ date: d, factor: Number((previous / ratio).toFixed(6)) });
    previous = ratio;
  }
  return out;
}

/**
 * Keeps an action only if the prices really traded show it: the opening gap ln(open_d / close_d−1) must match
 * ln(factor) within 3 daily standard deviations of the share (log close-to-close returns, action days left out).
 * Alpaca's adjusted series can carry an adjustment the market never saw (Honeywell ×2 on 29/06/2026, while the raw
 * price went from 232.21 $ to an open at 240.65 $); replaying it would invent a crash of 50 %.
 */
export function confirmedActions(raw, actions) {
  const days = [...raw.keys()].sort();
  const actionDays = new Set(actions.map((a) => a.date));
  const r = [];
  for (let i = 1; i < days.length; i++) {
    if (!actionDays.has(days[i])) r.push(Math.log(raw.get(days[i]).c / raw.get(days[i - 1]).c));
  }
  const mean = r.reduce((x, y) => x + y, 0) / r.length;
  const sigma = Math.sqrt(r.reduce((x, y) => x + (y - mean) ** 2, 0) / (r.length - 1));
  const kept = [];
  const rejected = [];
  for (const a of actions) {
    const i = days.indexOf(a.date);
    const gap = i > 0 ? Math.log(raw.get(days[i]).o / raw.get(days[i - 1]).c) : NaN;
    const miss = Math.abs(gap - Math.log(a.factor));
    (miss <= 3 * sigma ? kept : rejected).push({ ...a, gap: Number(Math.exp(gap).toFixed(6)), sigma: Number(sigma.toFixed(5)) });
  }
  return { kept, rejected };
}

function keys() {
  const text = fs.readFileSync(path.join(projectRoot(), 'backend', '.env'), 'utf8');
  const get = (k) => {
    const m = text.match(new RegExp(`^${k}=(.+)$`, 'm'));
    return m ? m[1].trim().replace(/^["']|["']$/g, '') : null;
  };
  const id = get('ALPACA_API_KEY_ID');
  const secret = get('ALPACA_API_SECRET_KEY');
  if (!id || !secret) throw new Error('ALPACA_API_KEY_ID et ALPACA_API_SECRET_KEY manquent dans backend/.env');
  return { 'APCA-API-KEY-ID': id, 'APCA-API-SECRET-KEY': secret };
}

async function fetchBars(symbol, adjustment, headers) {
  const bars = [];
  let token = null;
  do {
    const q = new URLSearchParams({ timeframe: '1Day', start: START, end: END, adjustment, feed: 'sip', limit: '10000' });
    if (token) q.set('page_token', token);
    const res = await fetch(`https://data.alpaca.markets/v2/stocks/${symbol}/bars?${q}`, { headers });
    if (!res.ok) throw new Error(`${symbol} ${adjustment} : HTTP ${res.status} ${(await res.text()).slice(0, 200)}`);
    const body = await res.json();
    bars.push(...(body.bars || []));
    token = body.next_page_token;
  } while (token);
  return bars;
}

async function download() {
  const headers = keys();
  fs.mkdirSync(DIR, { recursive: true });
  for (const symbol of [...Object.keys(DJIA), ...Object.keys(INDEX_PROXY), ...Object.keys(COMMODITIES)]) {
    for (const adjustment of ['raw', 'split', 'all']) {
      if (fs.existsSync(path.join(DIR, `${symbol}_${adjustment}.json`))) continue; // already downloaded: kept as it is
      const bars = await fetchBars(symbol, adjustment, headers);
      fs.writeFileSync(path.join(DIR, `${symbol}_${adjustment}.json`), JSON.stringify({ symbol, adjustment, feed: 'sip', start: START, end: END, bars }));
      console.log(`${symbol} ${adjustment} : ${bars.length} séances`);
    }
  }
}

function load(symbol, adjustment) {
  return byDate(JSON.parse(fs.readFileSync(path.join(DIR, `${symbol}_${adjustment}.json`), 'utf8')).bars);
}

async function main() {
  const apply = process.argv.includes('--apply');
  if (process.argv.includes('--download')) await download();
  const instruments = [];
  for (const [table, group, assetClass] of [[DJIA, 'DJIA', 'EQUITY'], [INDEX_PROXY, 'INDEX_PROXY', 'ETF'],
    [COMMODITIES, 'COMMODITY', 'ETF']]) {
    for (const [symbol, [name, exchange, commodity, backing]] of Object.entries(table)) {
      const raw = load(symbol, 'raw');
      const adjusted = load(symbol, 'split');
      instruments.push({
        symbol, name, exchange, assetClass, rows: raw, file: `${symbol}_raw.json`,
        meta: (() => {
          const { kept, rejected } = confirmedActions(raw, corporateActions(adjusted, raw));
          return { market: 'US', exchange, group, ...(commodity ? { commodity, backing } : {}), priceScale: 1_000, feed: 'sip', composition: COMPOSITION,
            corporateActions: kept.map(({ date, factor }) => ({ date, factor })), rejectedCorporateActions: rejected };
        })(),
      });
    }
  }
  const all = instruments.flatMap((i) => [...i.rows.keys()]).sort();
  console.log(JSON.stringify({
    instruments: instruments.length, sessions: instruments.reduce((a, i) => a + i.rows.size, 0),
    first: all[0], last: all[all.length - 1],
    corporateActions: instruments.flatMap((i) => i.meta.corporateActions.map((a) => `${i.symbol} ${a.date} ×${a.factor}`)),
    rejected: instruments.flatMap((i) => i.meta.rejectedCorporateActions.map((a) => `${i.symbol} ${a.date} ×${a.factor} (saut réel ×${a.gap}, σ ${a.sigma})`)),
  }, null, 1));
  if (!apply) return;

  const client = await connectAllowedDb();
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ($1, 'Alpaca Market Data — barres journalières consolidées (SIP)', 'API', 'US',
               'Offre gratuite d''Alpaca (compte paper) : usage interne et pédagogique, source affichée ; données des plans CTA et UTP.',
               'https://docs.alpaca.markets/us/docs/about-market-data-api')
       ON CONFLICT (id) DO NOTHING`, [SOURCE_ID]);
    let inserted = 0;
    let newInstruments = 0;
    for (const ins of instruments) {
      const r = await client.query(
        `INSERT INTO market_instruments_ext (source_id, source_symbol, name, exchange, currency, asset_class, trading_symbol, metadata)
         VALUES ($1, $2, $3, $4, 'USD', $5, $2, $6::jsonb) ON CONFLICT (source_id, source_symbol) DO NOTHING`,
        [SOURCE_ID, ins.symbol, ins.name, ins.exchange, ins.assetClass, JSON.stringify(ins.meta)]);
      newInstruments += r.rowCount;
      const batch = await client.query(
        `INSERT INTO market_import_batches (source_id, source_path, content_hash, status) VALUES ($1, $2, $3, 'RUNNING') RETURNING id`,
        [SOURCE_ID, `data/raw/alpaca/${ins.file}`, fileSha256(path.join(DIR, ins.file))]);
      const days = [...ins.rows.keys()].sort();
      const col = (f) => days.map((d) => f(ins.rows.get(d)));
      const res = await client.query(
        `INSERT INTO market_price_bars (source_id, source_symbol, session_date, open_millimes, high_millimes, low_millimes,
           close_millimes, volume, turnover_millimes, trade_count, quality_flag, import_batch_id)
         SELECT $1, $2, x.d::date, x.o, x.h, x.l, x.c, x.v, x.t, x.n, 'OK', $3
         FROM UNNEST($4::text[], $5::bigint[], $6::bigint[], $7::bigint[], $8::bigint[], $9::bigint[], $10::bigint[], $11::int[])
           AS x(d, o, h, l, c, v, t, n)
         ON CONFLICT (source_id, source_symbol, session_date) DO NOTHING`,
        [SOURCE_ID, ins.symbol, batch.rows[0].id, days, col((b) => millis(b.o)), col((b) => millis(b.h)),
          col((b) => millis(b.l)), col((b) => millis(b.c)), col((b) => (b.v == null ? null : Math.round(b.v))),
          col((b) => (b.vw == null || b.v == null ? null : millis(b.vw * b.v))), col((b) => (b.n == null ? null : b.n))]);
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

if (process.argv[1] && path.resolve(process.argv[1]) === path.resolve(new URL(import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1'))) {
  main().catch((e) => { console.error(e.message); process.exit(1); });
}
