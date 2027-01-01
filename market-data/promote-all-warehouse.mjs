/**
 * Promote every warehouse instrument that has validated bars into trading.instruments.
 * Unique symbols: ISIN / BV{code} / Yahoo trading_symbol. Indices = non-tradable (metadata).
 * Idempotent. base pif (schéma market) only. Does NOT re-import bars.
 *
 * BVMT quotation groups NOT promoted here (CMF history, `metadata.group`):
 *   - 21, bonds: they trade on their own rules (clean price in % of nominal, accrued interest), from the line's terms,
 *     so they enter the catalogue through market-data/bonds/catalogue-bonds.sql only;
 *   - 32 and 33, allotment and subscription rights: short-lived, never offered to players.
 */
import { connectAllowedDb } from './lib.mjs';

const INDEX_TRADING = new Set(['SPX', 'COMP', 'DJI', 'RUT', 'VIX']);
/** US / global 30-year close-only archive (us/ingest-archive-30y.mjs). */
const ARCHIVE = 'ARCHIVE_30Y';
const foreign = (row) => row.source_id === 'YAHOO' || row.source_id === ARCHIVE;

function tradingSymbol(row) {
  if (row.source_id === 'YAHOO' || row.source_id === 'STOOQ' || row.source_id === ARCHIVE) {
    return String(row.trading_symbol || row.source_symbol).replace(/[^A-Za-z0-9]/g, '').slice(0, 16).toUpperCase() || 'USX';
  }
  const src = String(row.source_symbol || '');
  if (/^TN[0-9A-Z]{10}$/i.test(src)) return src.toUpperCase().slice(0, 16);
  return ('BV' + src.replace(/[^A-Za-z0-9]/g, '')).slice(0, 16).toUpperCase();
}

function assetClass(row) {
  const a = String(row.asset_class || 'EQUITY').toUpperCase();
  if (a === 'ETF' || a === 'FUND') return 'FUND';
  if (a === 'INDEX') return 'EQUITY';
  if (a === 'CRYPTO') return 'FX';
  if (a === 'RATE') return 'BOND';
  if (['EQUITY', 'FUND', 'BOND', 'COMMODITY', 'FX'].includes(a)) return a;
  return 'EQUITY';
}

function isIndex(row, sym) {
  const a = String(row.asset_class || '').toUpperCase();
  if (a === 'INDEX' || a === 'RATE') return true;
  if (INDEX_TRADING.has(sym)) return true;
  if (String(row.source_symbol || '').startsWith('^')) return true;
  return false;
}

const client = await connectAllowedDb();
const { rows } = await client.query(`
  SELECT e.source_id, e.source_symbol, e.name, e.isin, e.currency, e.asset_class, e.trading_symbol, e.exchange,
         e.sector AS ext_sector, e.metadata AS ext_meta,
         COUNT(b.*)::int AS bars, MIN(b.session_date) AS min_d, MAX(b.session_date) AS max_d
  FROM market_instruments_ext e
  INNER JOIN market_price_bars b ON b.source_id = e.source_id AND b.source_symbol = e.source_symbol
  WHERE e.source_id IN ('CMF_BVMT_HIST', 'YAHOO', '${ARCHIVE}')
    AND NOT (e.source_id = 'CMF_BVMT_HIST' AND coalesce(e.metadata->>'group', '') IN ('21', '32', '33'))
  GROUP BY e.source_id, e.source_symbol, e.name, e.isin, e.currency, e.asset_class, e.trading_symbol, e.exchange,
           e.sector, e.metadata
  HAVING COUNT(b.*) >= 5
`);

const used = new Set();
/** symbol → provider of the instrument already holding it (re-runs update their own rows in place). */
const owner = new Map();
const existing = await client.query('SELECT symbol, provider_id, provider_symbol FROM instruments');
for (const r of existing.rows) {
  used.add(r.symbol);
  owner.set(r.symbol, r.provider_id + '|' + r.provider_symbol);
}
const clashes = [];

let inserted = 0;
let updated = 0;
let skipped = 0;
const promoted = [];

for (const row of rows) {
  let sym = tradingSymbol(row);
  const mine = owner.get(sym) === row.source_id + '|' + row.source_symbol;
  if (used.has(sym) && !mine && row.source_id === ARCHIVE) {
    // never rename a well-known ticker (SPX, AAPL…) silently
    clashes.push(sym);
    skipped++;
    continue;
  }
  if (used.has(sym) && !mine && !promoted.find((p) => p.symbol === sym)) {
    // collision with another new candidate: disambiguate
    const alt = (sym.slice(0, 12) + String(row.source_symbol).replace(/[^A-Za-z0-9]/g, '').slice(-4)).slice(0, 16);
    if (!used.has(alt)) sym = alt;
    else {
      skipped++;
      continue;
    }
  }
  const index = isIndex(row, sym);
  const ac = assetClass(row);
  const currency = (row.currency || (foreign(row) ? 'USD' : 'TND')).slice(0, 3);
  const extMeta = row.ext_meta || {};
  const archive = row.source_id === ARCHIVE;
  const rawClass = String(row.asset_class || '').toUpperCase();
  const sector = index ? 'Indice' : archive ? (row.ext_sector || 'International') : foreign(row) ? 'International' : 'BVMT';
  const meta = {
    // Archive: consultation only (charts, replay, crises) — portfolios are in TND and the engine has no FX
    // conversion, so a USD price must never be debited as TND.
    tradable: !index && !archive,
    kind: index ? (rawClass === 'RATE' ? 'RATE' : 'INDEX')
      : rawClass === 'CRYPTO' ? 'CRYPTO'
      : ac === 'FUND' ? 'ETF_OR_FUND' : ac,
    market: extMeta.market || (foreign(row) ? 'US' : 'TN'),
    ...(archive ? { unit: extMeta.unit, closeOnly: true, sourceType: extMeta.type } : {}),
    sourceId: row.source_id,
    sourceSymbol: row.source_symbol,
    bars: row.bars,
    minDate: row.min_d,
    maxDate: row.max_d,
    exchange: row.exchange || (foreign(row) ? 'US' : 'BVMT'),
  };
  const res = await client.query(
    `INSERT INTO instruments
      (id, symbol, name, asset_class, sector, quote_currency, status, price_decimals, quantity_decimals, lot_size,
       provider_id, provider_symbol, fictional, metadata, created_at, updated_at)
     VALUES (gen_random_uuid(), $1, $2, $3::instrument_asset_class, $4, $5, 'ACTIVE', 3, 0, 1,
             $6, $7, false, $8::jsonb, NOW(), NOW())
     ON CONFLICT (symbol) DO UPDATE SET
       name = EXCLUDED.name,
       asset_class = EXCLUDED.asset_class,
       sector = EXCLUDED.sector,
       quote_currency = EXCLUDED.quote_currency,
       provider_id = EXCLUDED.provider_id,
       provider_symbol = EXCLUDED.provider_symbol,
       fictional = false,
       metadata = EXCLUDED.metadata,
       updated_at = NOW()
     RETURNING (xmax = 0) AS inserted`,
    [sym, String(row.name || sym).slice(0, 120), ac, sector, currency, row.source_id, row.source_symbol, JSON.stringify(meta)],
  );
  if (res.rows[0]?.inserted) inserted++;
  else updated++;
  used.add(sym);
  promoted.push({ symbol: sym, source: row.source_symbol, sourceId: row.source_id, tradable: meta.tradable, bars: row.bars });
}

const counts = await client.query(`
  SELECT fictional, COUNT(*)::int n FROM instruments GROUP BY 1 ORDER BY 1`);
console.log(JSON.stringify({
  ok: true,
  candidates: rows.length,
  inserted,
  updated,
  skipped,
  clashes,
  instrumentsByFictional: counts.rows,
  sample: promoted.slice(0, 8),
  tradable: promoted.filter((p) => p.tradable).length,
  browseOnly: promoted.filter((p) => !p.tradable).length,
}, null, 2));
await client.end();