/**
 * Nouvelles par société des 30 valeurs du Dow Jones et de SPY → base pif (schéma market, market_news_items_real).
 *
 * Source : API de nouvelles d'Alpaca (offre gratuite), interrogée titre par titre. Mesuré le 24/12/2026 : l'historique
 * gratuit commence le 29/04/2026 (rien avant), d'où la période. Chaque nouvelle est datée à la seconde (created_at) et
 * porte la liste des sociétés qu'elle cite.
 *
 * Ce qui est gardé : le titre, le lien, la date et les sociétés citées (titres et liens uniquement, comme le reste de
 * la table : le résumé et le corps ne sont pas recopiés). Le ton est calculé par le serveur sur le titre.
 *
 * Deux étapes :
 *   1. --download : télécharge les nouvelles de chaque symbole dans data/raw/alpaca-news/ ; les clés sont lues dans
 *      backend/.env (ALPACA_API_KEY_ID, ALPACA_API_SECRET_KEY) et ne sont jamais affichées.
 *   2. sans option : lit ces fichiers et affiche les comptes ; --apply écrit en ajout seul
 *      (INSERT … ON CONFLICT DO NOTHING, une nouvelle citant plusieurs sociétés n'est écrite qu'une fois).
 *
 * Usage (racine du dépôt) : node market-data/news/ingest-alpaca-news.mjs [--download [--only=GOOGL,…]] [--apply]
 */
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, projectRoot } from '../lib.mjs';
import { DJIA, INDEX_PROXY } from '../us/ingest-alpaca.mjs';

export const SOURCE_ID = 'ALPACA_NEWS';
const DIR = path.join(projectRoot(), 'data', 'raw', 'alpaca-news');
const START = '2026-04-01T00:00:00Z';
const END = '2026-12-23T00:00:00Z';
const SYMBOLS = [...Object.keys(DJIA), ...Object.keys(INDEX_PROXY)];
/** Alpaca files Alphabet's news under GOOG (class C share), none under GOOGL (class A, the one in the Dow). Mesuré le 24/12/2026. */
const QUERY = { GOOGL: 'GOOG' };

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

const pause = (ms) => new Promise((r) => setTimeout(r, ms));

async function fetchNews(symbol, headers) {
  const items = [];
  let token = null;
  do {
    const q = new URLSearchParams({ symbols: QUERY[symbol] ?? symbol, start: START, end: END, sort: 'asc', limit: '50' });
    if (token) q.set('page_token', token);
    const res = await fetch(`https://data.alpaca.markets/v1beta1/news?${q}`, { headers });
    if (res.status === 429) {
      await pause(5_000);
      continue;
    }
    if (!res.ok) throw new Error(`${symbol} : HTTP ${res.status}`);
    const body = await res.json();
    for (const n of body.news ?? []) {
      items.push({ id: n.id, created_at: n.created_at, headline: n.headline, url: n.url, source: n.source,
        symbols: n.symbols });
    }
    token = body.next_page_token;
    await pause(350); // l'offre gratuite autorise 200 requêtes par minute
  } while (token);
  return items;
}

async function download() {
  const headers = keys();
  fs.mkdirSync(DIR, { recursive: true });
  // --only=GOOGL,AAPL : ne retélécharger que ces symboles
  const only = process.argv.find((a) => a.startsWith('--only='))?.slice(7).split(',');
  for (const symbol of SYMBOLS.filter((s) => !only || only.includes(s))) {
    const items = await fetchNews(symbol, headers);
    fs.writeFileSync(path.join(DIR, `${symbol}.json`), JSON.stringify({ symbol, start: START, end: END, items }));
    console.log(`${symbol} : ${items.length} nouvelles`);
  }
}

async function main() {
  const apply = process.argv.includes('--apply');
  if (process.argv.includes('--download')) await download();
  const byId = new Map();
  const perSymbol = {};
  for (const symbol of SYMBOLS) {
    const file = path.join(DIR, `${symbol}.json`);
    const { items } = JSON.parse(fs.readFileSync(file, 'utf8'));
    perSymbol[symbol] = items.length;
    for (const n of items) {
      if (!n.headline || !n.created_at) continue;
      byId.set(String(n.id), n);
    }
  }
  const all = [...byId.values()].sort((a, b) => a.created_at.localeCompare(b.created_at));
  console.log(JSON.stringify({
    items: all.length, first: all[0]?.created_at, last: all.at(-1)?.created_at, perSymbol,
  }, null, 1));
  if (!apply) return;
  const client = await connectAllowedDb();
  try {
    await client.query('BEGIN');
    await client.query(
      `INSERT INTO market_data_sources (id, name, kind, market, license_note, homepage_url)
       VALUES ($1, 'Alpaca — nouvelles par société', 'NEWS', 'US', $2, 'https://docs.alpaca.markets/docs/news-api')
       ON CONFLICT (id) DO NOTHING`,
      [SOURCE_ID, 'Titres et liens uniquement — usage pédagogique, offre gratuite Alpaca.']);
    // empreinte du lot : SHA-256 des empreintes des fichiers, dans l'ordre des symboles
    const hash = crypto.createHash('sha256')
      .update(SYMBOLS.map((s) => fileSha256(path.join(DIR, `${s}.json`))).join(',')).digest('hex');
    await client.query(
      `INSERT INTO market_import_batches (source_id, source_path, content_hash, status) VALUES ($1, $2, $3, 'DONE')`,
      [SOURCE_ID, 'data/raw/alpaca-news', hash]);
    let written = 0;
    for (const n of all) {
      const r = await client.query(
        `INSERT INTO market_news_items_real
           (source_id, external_id, title, original_url, published_at, language, market, category, symbols, verification)
         VALUES ($1, $2, $3, $4, $5, 'en', 'US', 'COMPANY', $6, 'TITLE_LINK_ONLY')
         ON CONFLICT (source_id, external_id) DO NOTHING`,
        [SOURCE_ID, String(n.id), n.headline, n.url ?? null, n.created_at, n.symbols ?? []]);
      written += r.rowCount;
    }
    await client.query('COMMIT');
    console.log(`Écrit : ${written} nouvelles (${all.length - written} déjà présentes).`);
  } catch (e) {
    await client.query('ROLLBACK');
    throw e;
  } finally {
    await client.end();
  }
}

main().catch((e) => {
  console.error(e.message);
  process.exit(1);
});
