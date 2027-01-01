// Builds the pump-and-dump event set used by the Market Integrity tab of the Actuarial Lab.
//
// Input: the public log PD_logs_cleaned.txt of Hu et al. (SIGMOD 2023), GitHub repository
// Bayi-Hu/Pump-and-Dump-Detection-on-Cryptocurrency, Data/Telegram/Labeled/. Only Binance events in the BTC pair are
// kept (91 % of the lines). Several channels announce the same pump: rows on the same coin less than 60 minutes apart
// form one event, dated by the earliest announcement (tau). Channel identifiers are not kept, only their number.
//
// For each event, public Binance klines (no key):
//   - hourly bars from tau - 30 days to tau + 48 hours: closes and quote volumes (BTC), on a regular grid, null when
//     Binance has no bar (the CUSUM treats those hours as missing);
//   - minute bars from tau to tau + 60 minutes: opening price, average price paid in the first 5 minutes
//     (quote volume / base volume), highest price.
//
// The repository has no licence: the log and the derived file stay in market-data/crypto/data/ (git-ignored) and are
// not redistributed. Usage: node market-data/crypto/fetch-pump-events.mjs <PD_logs_cleaned.txt> [output.json.gz]
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { gzipSync } from 'node:zlib';

const HOUR = 3_600_000;
const MINUTE = 60_000;
const MERGE_WINDOW = 60 * MINUTE;
const BEFORE = 30 * 24 * HOUR;
const AFTER = 48 * HOUR;
const API = 'https://api.binance.com/api/v3/klines';
const PAUSE_MS = 120;

const [input, outputArg] = process.argv.slice(2);
if (!input) {
  console.error('usage: node fetch-pump-events.mjs <PD_logs_cleaned.txt> [output.json.gz]');
  process.exit(2);
}
const output = resolve(outputArg ?? 'market-data/crypto/data/pump-events.json.gz');

function events(text) {
  const rows = text.trim().split(/\r?\n/).slice(1).map((line) => line.split('\t'))
    .filter((c) => c.length >= 6 && c[3].toLowerCase() === 'binance' && c[4].toUpperCase() === 'BTC')
    .map(([channel, , coin, , , ts]) => ({ channel, coin: coin.trim().toUpperCase(), t: Date.parse(ts.replace(' ', 'T')) }))
    .filter((r) => Number.isFinite(r.t))
    .sort((a, b) => a.coin.localeCompare(b.coin) || a.t - b.t);
  const out = [];
  for (const r of rows) {
    const last = out.at(-1);
    if (last && last.coin === r.coin && r.t - last.lastT < MERGE_WINDOW) {
      last.channels.add(r.channel);
      last.lastT = r.t;
    } else {
      out.push({ coin: r.coin, tau: r.t, lastT: r.t, channels: new Set([r.channel]) });
    }
  }
  return out.sort((a, b) => a.tau - b.tau);
}

async function klines(symbol, interval, startTime, endTime, limit) {
  const url = `${API}?symbol=${symbol}&interval=${interval}&startTime=${startTime}&endTime=${endTime}&limit=${limit}`;
  for (let attempt = 0; attempt < 3; attempt++) {
    const res = await fetch(url);
    if (res.status === 429 || res.status === 418) {
      await new Promise((r) => setTimeout(r, 60_000));
      continue;
    }
    if (!res.ok) return null;
    return res.json();
  }
  return null;
}

const pause = () => new Promise((r) => setTimeout(r, PAUSE_MS));

async function enrich(e) {
  const symbol = `${e.coin}BTC`;
  const h0 = Math.floor(e.tau / HOUR) * HOUR - BEFORE;
  const hours = (BEFORE + AFTER) / HOUR;
  const hourly = await klines(symbol, '1h', h0, h0 + hours * HOUR - 1, 1000);
  await pause();
  const m0 = Math.floor(e.tau / MINUTE) * MINUTE;
  const minute = await klines(symbol, '1m', m0, m0 + 60 * MINUTE - 1, 60);
  await pause();
  const base = { coin: e.coin, tau: new Date(e.tau).toISOString(), channels: e.channels.size };
  if (!hourly?.length || !minute?.length) return { ...base, available: false };
  const close = Array(hours).fill(null);
  const quote = Array(hours).fill(null);
  for (const k of hourly) {
    const i = Math.round((k[0] - h0) / HOUR);
    if (i >= 0 && i < hours) {
      close[i] = Number(k[4]);
      quote[i] = Number(k[7]);
    }
  }
  const first5 = minute.filter((k) => k[0] < m0 + 5 * MINUTE);
  const baseVol = first5.reduce((s, k) => s + Number(k[5]), 0);
  const quoteVol = first5.reduce((s, k) => s + Number(k[7]), 0);
  return {
    ...base,
    available: true,
    hourly: { start: new Date(h0).toISOString(), close, quote },
    minute: {
      open: Number(minute[0][1]),
      vwap5: baseVol > 0 ? quoteVol / baseVol : null,
      peak: Math.max(...minute.map((k) => Number(k[2]))),
    },
  };
}

const list = events(readFileSync(input, 'utf8'));
console.log(`${list.length} events (Binance, BTC pair)`);
const result = [];
for (const [i, e] of list.entries()) {
  result.push(await enrich(e));
  if ((i + 1) % 50 === 0) console.log(`${i + 1}/${list.length}`);
}
const payload = {
  source: 'Hu et al. (SIGMOD 2023), PD_logs_cleaned.txt; Binance public klines',
  fetchedAt: new Date().toISOString(),
  mergeWindowMinutes: MERGE_WINDOW / MINUTE,
  events: result,
};
mkdirSync(dirname(output), { recursive: true });
writeFileSync(output, gzipSync(JSON.stringify(payload)));
console.log(`${result.filter((e) => e.available).length}/${result.length} with Binance bars -> ${output}`);
