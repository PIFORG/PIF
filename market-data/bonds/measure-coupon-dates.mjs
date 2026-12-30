/**
 * Mesure, sur les vraies transactions de la BVMT, la date de coupon des obligations d'État et le délai de règlement.
 *
 * Principe. La BVMT cote une obligation pied de coupon, en % du nominal (le CLOTURE de l'historique CMF), mais les
 * capitaux échangés sont des montants « coupon couru compris ». Pour une séance où la ligne n'a qu'un seul prix
 * (ouverture = clôture = plus bas = plus haut), chaque titre a coûté :
 *     capitaux / quantité = N × (prix % / 100) + N × taux × j / 365
 * où j est le nombre de jours entre le dernier coupon et la date de règlement (ministère des Finances : « nombre de
 * jours réels rapportés à une année de 365 jours, entre la date du précédent détachement et la date de règlement »).
 * D'où j, puis le dernier coupon = règlement − j. Le délai de règlement retenu est celui, de J+0 à J+3 séances, pour
 * lequel toutes les transactions d'une ligne désignent le même jour de coupon (jour et mois).
 *
 * Lignes : BTA (nominal 1 000 DT, taux dans le libellé) et catégories in fine de l'emprunt national (nominal 10 ou
 * 100 DT, mesuré). Lecture seule.
 *
 * Usage (racine du dépôt) : node market-data/bonds/measure-coupon-dates.mjs [--json]
 */
import path from 'node:path';
import { connectAllowedDb } from '../lib.mjs';

/** Coupon rate written in a line's name: « BTA 6,3% Dec 2023 », « BTA 7,50%Aout 2031 » → 0.063, 0.075. */
export function couponOf(name) {
  const m = String(name).match(/(\d{1,2}(?:[.,]\d{1,3})?)\s*%/);
  return m ? Number(m[1].replace(',', '.')) / 100 : null;
}

const MONTHS = { jan: 1, janv: 1, fev: 2, fevr: 2, 'fév': 2, mars: 3, mar: 3, avr: 4, avril: 4, mai: 5, juin: 6,
  juil: 7, juillet: 7, aout: 8, 'août': 8, sept: 9, sep: 9, oct: 10, nov: 11, dec: 12, 'déc': 12 };

/** Maturity month and year written in a BTA name: « BTA 7,75% Mars2036 » → { month: 3, year: 2036 }. */
export function maturityOf(name) {
  const m = String(name).toLowerCase().match(/%\s*([a-zéû]+)\.?\s*(\d{4})/);
  if (!m) return null;
  const month = MONTHS[m[1]] ?? MONTHS[m[1].slice(0, 4)] ?? MONTHS[m[1].slice(0, 3)];
  return month ? { month, year: Number(m[2]) } : null;
}

const DAY = 86_400_000;
const iso = (t) => new Date(t).toISOString().slice(0, 10);
const utc = (d) => Date.parse(`${d}T00:00:00Z`);

/**
 * From single-price trades [{ date, pct, qty, capital }], the sessions calendar (sorted ISO dates), the nominal and
 * the coupon: the implied previous-coupon day for each settlement lag. Returns { lag, couponMonthDay, spread, n } for
 * the lag whose implied coupon days agree best (spread = largest gap, in days, between them).
 */
export function inferCouponDate(trades, sessions, nominal, rate, lags = [0, 1, 2, 3]) {
  const index = new Map(sessions.map((d, i) => [d, i]));
  let best = null;
  for (const lag of lags) {
    const implied = [];
    for (const t of trades) {
      const i = index.get(t.date);
      if (i === undefined || i + lag >= sessions.length) continue;
      const settle = utc(sessions[i + lag]);
      const accrued = t.capital / t.qty - nominal * t.pct / 100;
      const days = accrued * 365 / (nominal * rate);
      if (!(days > -1 && days < 367)) continue;
      // day of year of the previous coupon, on a fixed non-leap calendar, so years compare
      const prev = new Date(settle - Math.round(days) * DAY);
      implied.push({ md: `${String(prev.getUTCMonth() + 1).padStart(2, '0')}-${String(prev.getUTCDate()).padStart(2, '0')}`,
        doy: Math.round((Date.UTC(2001, prev.getUTCMonth(), prev.getUTCDate()) - Date.UTC(2001, 0, 1)) / DAY),
        frac: Math.abs(days - Math.round(days)) });
    }
    if (implied.length === 0) continue;
    const counts = new Map();
    for (const x of implied) counts.set(x.md, (counts.get(x.md) ?? 0) + 1);
    const [md, n] = [...counts.entries()].sort((a, b) => b[1] - a[1])[0];
    const ref = implied.find((x) => x.md === md).doy;
    const gap = (a, b) => Math.min(Math.abs(a - b), 365 - Math.abs(a - b));
    const spread = Math.max(...implied.map((x) => gap(x.doy, ref)));
    const frac = Math.max(...implied.map((x) => x.frac));
    const cand = { lag, couponMonthDay: md, agree: n, n: implied.length, spread, frac };
    if (!best || cand.agree / cand.n > best.agree / best.n || (cand.agree / cand.n === best.agree / best.n && cand.spread < best.spread)) best = cand;
  }
  return best;
}

async function main() {
  const client = await connectAllowedDb();
  try {
    await client.query('SET default_transaction_read_only = on');
    const sessions = (await client.query(
      `SELECT DISTINCT session_date::text AS d FROM market.market_price_bars WHERE source_id = 'CMF_BVMT_HIST' ORDER BY 1`)).rows.map((r) => r.d);
    const lines = (await client.query(
      `SELECT e.source_symbol, e.isin, btrim(e.name, '" ') AS name FROM market.market_instruments_ext e
       WHERE e.source_id = 'CMF_BVMT_HIST' AND e.metadata->>'group' = '21'
         AND (e.name ILIKE '%BTA%' OR e.name ~* '(E ?NAT|ENT[0-9]|EN [0-9])')`)).rows;
    const out = [];
    for (const l of lines) {
      const rate = couponOf(l.name);
      if (!rate) continue;
      const trades = (await client.query(
        `SELECT session_date::text AS date, close_millimes / 1000.0 AS pct, volume AS qty, turnover_millimes / 1000.0 AS capital
         FROM market.market_price_bars WHERE source_id = 'CMF_BVMT_HIST' AND source_symbol = $1 AND volume > 0
           AND turnover_millimes > 0 AND open_millimes = close_millimes AND low_millimes = close_millimes
           AND high_millimes = close_millimes ORDER BY session_date`, [l.source_symbol])).rows
        .map((t) => ({ ...t, pct: Number(t.pct), qty: Number(t.qty), capital: Number(t.capital) }));
      if (trades.length === 0) { out.push({ ...l, rate, trades: 0 }); continue; }
      // nominal: the one that puts the price per bond within a coupon of the clean price
      const unit = trades[0].capital / trades[0].qty;
      const nominal = [1000, 100, 10].find((n) => {
        const acc = unit - n * trades[0].pct / 100;
        return acc >= -0.01 * n && acc <= n * rate * 1.01;
      }) ?? null;
        out.push({ ...l, rate, nominal, tradeRows: trades, trades: trades.length, maturity: maturityOf(l.name) });
    }
    // 1. The settlement lag, measured once for the market: on the fixed-rate, in-fine lines with at least two
    //    single-price trades, the lag for which a line's trades all point to the same coupon day.
    const fixedInFine = (x) => x.nominal && x.rate >= 0.04 && !/APP|AP\b|T\+/i.test(x.name);
    const votes = { 0: 0, 1: 0, 2: 0, 3: 0 };
    const candidates = out.filter((x) => fixedInFine(x) && x.trades >= 2);
    for (const x of candidates) {
      for (const lag of [0, 1, 2, 3]) {
        const r = inferCouponDate(x.tradeRows, sessions, x.nominal, x.rate, [lag]);
        if (r && r.agree === r.n && r.spread === 0) votes[lag]++;
      }
    }
    const lag = Number(Object.entries(votes).sort((a, b) => b[1] - a[1])[0][0]);
    // 2. Each line's coupon day at that lag.
    for (const x of out) {
      if (!x.nominal || !fixedInFine(x)) continue;
      Object.assign(x, inferCouponDate(x.tradeRows, sessions, x.nominal, x.rate, [lag]));
    }
    for (const x of out) delete x.tradeRows;
    out.lagVotes = { lines: candidates.length, votes, lag };
    if (process.argv.includes('--json')) { console.log(JSON.stringify({ settlement: out.lagVotes, lines: out }, null, 1)); return; }
    const measured = out.filter((x) => x.agree && x.agree === x.n && x.spread === 0);
    console.log(JSON.stringify({ lines: out.length, withTrades: out.filter((x) => x.trades > 0).length,
      settlement: out.lagVotes, measured: measured.length }, null, 1));
    for (const x of out.filter((y) => y.trades > 0 && y.couponMonthDay)) {
      console.log([x.isin ?? x.source_symbol, x.name.padEnd(22), x.nominal, x.rate, x.trades, `J+${x.lag}`, x.couponMonthDay,
        `${x.agree}/${x.n}`, `±${x.spread}j`, x.frac?.toFixed(3)].join(' | '));
    }
  } finally {
    await client.end();
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === path.resolve(new URL(import.meta.url).pathname.replace(/^\/([A-Z]:)/, '$1'))) {
  main().catch((e) => { console.error(e); process.exit(1); });
}
