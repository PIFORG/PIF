/**
 * US / global daily closes 1995–2025 from a local archive (3 CSV files):
 *   30_yr_symbols_data.csv   — SYMBOL, NAME, TYPE, FULL_NAME, UNIT
 *   30_yr_market_data.csv    — Date + one close column per NAME (wide format, blanks = no session)
 *   30_yr_financial_events.csv — DATE (YYYY-MM), FINANCIAL EVENT, CAUSE
 *
 * Close-only file: open/high/low/volume are stored NULL (never invented); quality_flag = 'CLOSE_ONLY'.
 * Writes market_data_sources / market_instruments_ext / market_price_bars / market_crisis_episodes.
 * Idempotent (upserts). base pif (schéma market) only.
 *
 * Usage: US30Y_SOURCE_ROOT="C:/Users/User/Downloads/archive (1)" node us/ingest-archive-30y.mjs
 */
import fs from 'node:fs';
import path from 'node:path';
import { connectAllowedDb, fileSha256, toMillimes } from '../lib.mjs';

export const SOURCE_ID = 'ARCHIVE_30Y';

/**
 * source SYMBOL → trading symbol, warehouse asset class, exchange, currency, market.
 * Index trading symbols reuse the ones crisis episodes already reference (SPX, DJI, VIX, COMP).
 */
export const UNIVERSE = {
  '^GDAXI': { t: 'DAX', a: 'INDEX', x: 'XETRA', c: 'EUR', m: 'INTL' },
  '^DJI': { t: 'DJI', a: 'INDEX', x: 'NYSE', c: 'USD', m: 'US' },
  '^FTSE': { t: 'FTSE', a: 'INDEX', x: 'LSE', c: 'GBP', m: 'INTL' },
  '^HSI': { t: 'HSI', a: 'INDEX', x: 'HKEX', c: 'HKD', m: 'INTL' },
  '^IXIC': { t: 'COMP', a: 'INDEX', x: 'NASDAQ', c: 'USD', m: 'US' },
  '^NYA': { t: 'NYA', a: 'INDEX', x: 'NYSE', c: 'USD', m: 'US' },
  '^GSPC': { t: 'SPX', a: 'INDEX', x: 'NYSE', c: 'USD', m: 'US' },
  '^VIX': { t: 'VIX', a: 'INDEX', x: 'CBOE', c: 'USD', m: 'US' },
  AMZN: { t: 'AMZN', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  AAPL: { t: 'AAPL', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  'BRK-B': { t: 'BRKB', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  AVGO: { t: 'AVGO', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  XOM: { t: 'XOM', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  GE: { t: 'GE', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  GOOGL: { t: 'GOOGL', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  IBM: { t: 'IBM', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  JPM: { t: 'JPM', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  MA: { t: 'MA', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  META: { t: 'META', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  MSFT: { t: 'MSFT', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  NVDA: { t: 'NVDA', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  TSLA: { t: 'TSLA', a: 'EQUITY', x: 'NASDAQ', c: 'USD', m: 'US' },
  WMT: { t: 'WMT', a: 'EQUITY', x: 'NYSE', c: 'USD', m: 'US' },
  NUGT: { t: 'NUGT', a: 'ETF', x: 'NYSE', c: 'USD', m: 'US' },
  SPY: { t: 'SPY', a: 'ETF', x: 'NYSE', c: 'USD', m: 'US' },
  FSENX: { t: 'FSENX', a: 'FUND', x: 'NASDAQ', c: 'USD', m: 'US' },
  FBGRX: { t: 'FBGRX', a: 'FUND', x: 'NASDAQ', c: 'USD', m: 'US' },
  'BTC-USD': { t: 'BTCUSD', a: 'CRYPTO', x: 'CRYPTO', c: 'USD', m: 'US' },
  'ETH-USD': { t: 'ETHUSD', a: 'CRYPTO', x: 'CRYPTO', c: 'USD', m: 'US' },
  '^XDE': { t: 'XDE', a: 'FX', x: 'NASDAQ', c: 'USD', m: 'US' },
  '^XDN': { t: 'XDN', a: 'FX', x: 'NASDAQ', c: 'USD', m: 'US' },
  'DX-Y.NYB': { t: 'DXY', a: 'FX', x: 'ICE', c: 'USD', m: 'US' },
  'CC=F': { t: 'COCOA', a: 'COMMODITY', x: 'ICE', c: 'GBP', m: 'US' },
  'KC=F': { t: 'COFFEE', a: 'COMMODITY', x: 'ICE', c: 'USD', m: 'US' },
  'ZC=F': { t: 'CORN', a: 'COMMODITY', x: 'CBOT', c: 'USD', m: 'US' },
  'CT=F': { t: 'COTTON', a: 'COMMODITY', x: 'ICE', c: 'USD', m: 'US' },
  'LE=F': { t: 'CATTLE', a: 'COMMODITY', x: 'CME', c: 'USD', m: 'US' },
  'OJ=F': { t: 'OJUICE', a: 'COMMODITY', x: 'ICE', c: 'USD', m: 'US' },
  'ZL=F': { t: 'ZL', a: 'COMMODITY', x: 'CBOT', c: 'USD', m: 'US' },
  'SB=F': { t: 'SUGAR', a: 'COMMODITY', x: 'ICE', c: 'USD', m: 'US' },
  'ZW=F': { t: 'WHEAT', a: 'COMMODITY', x: 'CBOT', c: 'USD', m: 'US' },
  'BZ=F': { t: 'BRENT', a: 'COMMODITY', x: 'ICE', c: 'USD', m: 'US' },
  'CL=F': { t: 'WTI', a: 'COMMODITY', x: 'NYMEX', c: 'USD', m: 'US' },
  'EH=F': { t: 'ETHANOL', a: 'COMMODITY', x: 'CBOT', c: 'USD', m: 'US' },
  'HO=F': { t: 'HEATOIL', a: 'COMMODITY', x: 'NYMEX', c: 'USD', m: 'US' },
  'NG=F': { t: 'NATGAS', a: 'COMMODITY', x: 'NYMEX', c: 'USD', m: 'US' },
  'ALI=F': { t: 'ALUMINUM', a: 'COMMODITY', x: 'COMEX', c: 'USD', m: 'US' },
  'HG=F': { t: 'COPPER', a: 'COMMODITY', x: 'COMEX', c: 'USD', m: 'US' },
  'GC=F': { t: 'GOLD', a: 'COMMODITY', x: 'COMEX', c: 'USD', m: 'US' },
  'PA=F': { t: 'PALLADIUM', a: 'COMMODITY', x: 'NYMEX', c: 'USD', m: 'US' },
  'PL=F': { t: 'PLATINUM', a: 'COMMODITY', x: 'NYMEX', c: 'USD', m: 'US' },
  'SI=F': { t: 'SILVER', a: 'COMMODITY', x: 'COMEX', c: 'USD', m: 'US' },
  '^IRX': { t: 'IRX', a: 'RATE', x: 'CBOE', c: 'USD', m: 'US' },
  '^FVX': { t: 'FVX', a: 'RATE', x: 'CBOE', c: 'USD', m: 'US' },
  '^TNX': { t: 'TNX', a: 'RATE', x: 'CBOE', c: 'USD', m: 'US' },
  '^TYX': { t: 'TYX', a: 'RATE', x: 'CBOE', c: 'USD', m: 'US' },
};

/**
 * Events of the archive not already covered by the curated episodes (GFC_2008, COVID_2020, BEAR_2022).
 * The file only gives the trigger month: the window is that month + the next two, stated in the summary.
 */
const EVENT_IDS = {
  'Asian Financial Crisis': { id: 'EVT_ASIA_1997', fr: 'Crise financière asiatique 1997' },
  'Russian Financial Crisis': { id: 'EVT_RUSSIA_1998', fr: 'Crise financière russe 1998' },
  'Dot Com Bubble Burst': { id: 'EVT_DOTCOM_2000', fr: 'Éclatement de la bulle Internet 2000' },
  'European Sovereign Debt Crisis': { id: 'EVT_EU_DEBT_2010', fr: 'Crise de la dette souveraine européenne 2010' },
  'Chinese Stock Market Crash': { id: 'EVT_CHINA_2015', fr: 'Krach boursier chinois 2015' },
  'Brexit Shock': { id: 'EVT_BREXIT_2016', fr: 'Choc du Brexit 2016' },
  'Meme Stock Mania': { id: 'EVT_MEME_2021', fr: 'Frénésie des « meme stocks » 2021' },
  'Trump Tariffs': { id: 'EVT_TARIFFS_2025', fr: 'Droits de douane américains 2025' },
};

/** Minimal CSV line splitter (the archive has no quoted fields containing commas). */
export function splitCsv(line) {
  return line.replace(/\r$/, '').split(',');
}

export function parseSymbols(text) {
  const lines = text.split(/\n/).filter((l) => l.trim());
  return lines.slice(1).map((l) => {
    const f = splitCsv(l);
    return { symbol: f[0].trim(), name: f[1].trim(), type: f[2].trim(), fullName: f[3].trim(), unit: (f[4] || '').trim() };
  });
}

/**
 * Wide → long: { name → [{ d, close }] }, skipping blanks and non-numeric cells. Negative values are REAL and kept
 * (WTI −37.63 on 2020-04-20, negative 13-week T-bill yields in March 2020).
 */
export function parseWide(text) {
  const lines = text.split(/\n/).filter((l) => l.trim());
  const header = splitCsv(lines[0]).map((h) => h.trim());
  const series = new Map(header.slice(1).map((h) => [h, []]));
  let rejected = 0;
  for (const line of lines.slice(1)) {
    const f = splitCsv(line);
    const d = f[0].trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      rejected++;
      continue;
    }
    for (let i = 1; i < header.length; i++) {
      const raw = (f[i] ?? '').trim();
      if (!raw) continue;
      const close = toMillimes(raw);
      if (close == null) {
        rejected++;
        continue;
      }
      series.get(header[i]).push({ d, close });
    }
  }
  return { series, rejected };
}

function lastDayOfMonth(y, m) {
  return new Date(Date.UTC(y, m, 0)).toISOString().slice(0, 10);
}

function parseEvents(text) {
  return text.split(/\n/).filter((l) => l.trim()).slice(1).map((l) => {
    const line = l.replace(/\r$/, '');
    const a = line.indexOf(',');
    const b = line.indexOf(',', a + 1);
    return { month: line.slice(0, a), title: line.slice(a + 1, b), cause: line.slice(b + 1).replace(/"/g, "'") };
  });
}

async function main() {
  const root = process.env.US30Y_SOURCE_ROOT || process.argv[2];
  if (!root) throw new Error('Set US30Y_SOURCE_ROOT (folder with the 30_yr_*.csv files)');
  const file = (n) => path.join(root, n);
  const symbols = parseSymbols(fs.readFileSync(file('30_yr_symbols_data.csv'), 'utf8'));
  const marketPath = file('30_yr_market_data.csv');
  const { series, rejected } = parseWide(fs.readFileSync(marketPath, 'utf8'));
  const events = parseEvents(fs.readFileSync(file('30_yr_financial_events.csv'), 'utf8'));

  const unknown = symbols.filter((s) => !UNIVERSE[s.symbol]).map((s) => s.symbol);
  if (unknown.length) throw new Error('Unmapped symbols: ' + unknown.join(', '));

  const client = await connectAllowedDb();
  // Bars are read by source_symbol alone: refuse any clash with another source's symbols.
  const clash = await client.query(
    `SELECT DISTINCT source_symbol FROM market_instruments_ext WHERE source_id <> $1 AND source_symbol = ANY($2)`,
    [SOURCE_ID, symbols.map((s) => s.symbol)],
  );
  if (clash.rows.length) throw new Error('source_symbol clash: ' + clash.rows.map((r) => r.source_symbol).join(', '));

  await client.query(
    `INSERT INTO market_data_sources (id, name, kind, market, license_note, homepage_url)
     VALUES ($1, 'Archive 30 ans — marchés US et mondiaux (clôtures journalières 1995–2025)', 'FILE_BULK', 'US',
       'Fichier CSV fourni localement (30_yr_market_data.csv) ; clôtures seulement. Usage pédagogique — vérifier la licence avant toute redistribution.',
       NULL)
     ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, license_note = EXCLUDED.license_note`,
    [SOURCE_ID],
  );
  const batch = await client.query(
    `INSERT INTO market_import_batches (source_id, source_path, status, content_hash)
     VALUES ($1, $2, 'RUNNING', $3) RETURNING id`,
    [SOURCE_ID, marketPath, fileSha256(marketPath)],
  );
  const batchId = batch.rows[0].id;
  let read = 0, inserted = 0, updated = 0;
  const coverage = [];
  try {
    for (const s of symbols) {
      const u = UNIVERSE[s.symbol];
      const bars = series.get(s.name);
      if (!bars) throw new Error(`No column "${s.name}" for ${s.symbol}`);
      read += bars.length;
      await client.query(
        `INSERT INTO market_instruments_ext
           (source_id, source_symbol, name, exchange, currency, asset_class, sector, trading_symbol, metadata)
         VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9::jsonb)
         ON CONFLICT (source_id, source_symbol) DO UPDATE SET
           name = EXCLUDED.name, exchange = EXCLUDED.exchange, currency = EXCLUDED.currency,
           asset_class = EXCLUDED.asset_class, sector = EXCLUDED.sector, trading_symbol = EXCLUDED.trading_symbol,
           metadata = EXCLUDED.metadata, updated_at = NOW()`,
        [SOURCE_ID, s.symbol, s.fullName || s.name, u.x, u.c, u.a, s.type, u.t,
          JSON.stringify({ market: u.m, unit: s.unit, type: s.type, shortName: s.name, closeOnly: true })],
      );
      for (let i = 0; i < bars.length; i += 2000) {
        const chunk = bars.slice(i, i + 2000);
        const res = await client.query(
          `INSERT INTO market_price_bars AS b
             (source_id, source_symbol, session_date, open_millimes, high_millimes, low_millimes, close_millimes,
              volume, quality_flag, import_batch_id)
           SELECT $1, $2, x.d::date, NULL, NULL, NULL, x.c, NULL, 'CLOSE_ONLY', $3
           FROM UNNEST($4::text[], $5::bigint[]) AS x(d, c)
           ON CONFLICT (source_id, source_symbol, session_date) DO UPDATE SET
             close_millimes = EXCLUDED.close_millimes, quality_flag = EXCLUDED.quality_flag,
             import_batch_id = EXCLUDED.import_batch_id
           RETURNING (xmax = 0) AS inserted`,
          [SOURCE_ID, s.symbol, batchId, chunk.map((b) => b.d), chunk.map((b) => b.close)],
        );
        for (const r of res.rows) r.inserted ? inserted++ : updated++;
      }
      coverage.push({ symbol: s.symbol, trading: u.t, bars: bars.length, from: bars[0]?.d, to: bars.at(-1)?.d });
    }

    let episodes = 0;
    for (const e of events) {
      const meta = EVENT_IDS[e.title];
      if (!meta) continue; // already a curated episode
      const [y, m] = e.month.split('-').map(Number);
      const start = `${e.month}-01`;
      const end = lastDayOfMonth(y, m + 2);
      await client.query(
        `INSERT INTO market_crisis_episodes (id, title_fr, start_date, end_date, summary_fr, references_json, instruments_hint)
         VALUES ($1,$2,$3::date,$4::date,$5,'[]'::jsonb,$6::jsonb)
         ON CONFLICT (id) DO UPDATE SET title_fr = EXCLUDED.title_fr, start_date = EXCLUDED.start_date,
           end_date = EXCLUDED.end_date, summary_fr = EXCLUDED.summary_fr, instruments_hint = EXCLUDED.instruments_hint`,
        [meta.id, meta.fr, start, end,
          `${e.cause}. Source : archive 30 ans (« ${e.title} », ${e.month}). Le fichier ne donne que le mois de `
            + 'déclenchement : la fenêtre affichée couvre ce mois et les deux suivants.',
          JSON.stringify(['SPX', 'VIX', 'DJI'])],
      );
      episodes++;
    }

    await client.query(
      `UPDATE market_import_batches SET finished_at = NOW(), status = 'SUCCESS', rows_read = $2, rows_inserted = $3,
         rows_updated = $4, rows_rejected = $5, quality_json = $6::jsonb WHERE id = $1`,
      [batchId, read, inserted, updated, rejected, JSON.stringify({ closeOnly: true, symbols: symbols.length, episodes })],
    );
    console.log(JSON.stringify({ ok: true, source: SOURCE_ID, symbols: symbols.length, read, inserted, updated,
      rejected, episodes, coverage }, null, 2));
  } catch (e) {
    await client.query(`UPDATE market_import_batches SET finished_at = NOW(), status = 'FAILED', error_log = $2 WHERE id = $1`,
      [batchId, String(e.stack || e)]);
    throw e;
  } finally {
    await client.end();
  }
}

if (import.meta.url === `file:///${process.argv[1].replace(/\\/g, '/')}` || process.argv[1]?.endsWith('ingest-archive-30y.mjs')) {
  main().catch((e) => {
    console.error(e);
    process.exit(1);
  });
}
