/**
 * End-to-end check of the peer-to-peer order book (CLOB) against the running Spring API + PIF_spring_test.
 * Real accounts, no mocks. Usage (API on :3002):
 *   NODE_PATH=tools/market-data/node_modules node tools/e2e/order-book-clob.mjs
 * Refuses to run unless the database name ends with _test.
 */
import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../..');
const require = createRequire(path.join(ROOT, 'tools/market-data/package.json'));
const { Client } = require('pg');

const API = (process.env.E2E_API_URL || 'http://localhost:3002/api').replace(/\/$/, '');
const SYMBOL = process.env.E2E_BOOK_SYMBOL || 'TEK';
const PASSWORD = 'Book-E2E-' + crypto.randomBytes(6).toString('base64url') + '!1a';
const results = [];

function databaseUrl() {
  if (process.env.DATABASE_URL) return process.env.DATABASE_URL;
  const env = fs.readFileSync(path.join(ROOT, 'apps/api/.env'), 'utf8');
  const m = env.match(/^DATABASE_URL=(.+)$/m);
  if (!m) throw new Error('DATABASE_URL missing');
  return m[1].trim().replace(/^["']|["']$/g, '');
}

function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'OK  ' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`);
}

async function api(token, method, url, body) {
  const res = await fetch(API + url, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { json = { raw: text }; }
  return { status: res.status, json };
}

async function provision(db, label) {
  const email = `orderbook.${label}.${crypto.randomBytes(4).toString('hex')}@example.test`;
  const reg = await api(null, 'POST', '/auth/register', {
    firstName: 'Carnet', lastName: label, email, password: PASSWORD, passwordConfirmation: PASSWORD,
  });
  if (reg.status >= 300) throw new Error(`register ${label}: ${reg.status} ${JSON.stringify(reg.json)}`);
  await db.query(`UPDATE users SET email_verified = true, email_verified_at = now(), status = 'ACTIVE' WHERE email = $1`, [email]);
  const login = await api(null, 'POST', '/auth/login', { email, password: PASSWORD });
  if (login.status !== 200) throw new Error(`login ${label}: ${login.status}`);
  const token = login.json.accessToken;
  const pf = await api(token, 'POST', '/portfolios', { name: `Carnet ${label}`, initialCapital: 100000 });
  if (pf.status >= 300) throw new Error(`portfolio ${label}: ${pf.status} ${JSON.stringify(pf.json)}`);
  const portfolioId = pf.json.id ?? pf.json.portfolio?.id;
  return { label, email, token, portfolioId };
}

/** Gives the seller shares through the ordinary quote-driven desk (a real buy, not a DB write). */
async function deskBuy(acct, quantity) {
  const terms = { symbol: SYMBOL, side: 'BUY', type: 'MARKET', quantity };
  const preview = await api(acct.token, 'POST', `/portfolios/${acct.portfolioId}/orders/preview`, terms);
  if (preview.status !== 200) throw new Error(`preview: ${preview.status} ${JSON.stringify(preview.json)}`);
  const order = await api(acct.token, 'POST', `/portfolios/${acct.portfolioId}/orders`, {
    ...terms,
    clientOrderId: 'e2e' + crypto.randomBytes(6).toString('hex'),
    expectedVersion: preview.json.portfolioVersion,
    quoteAsOf: preview.json.quote?.asOf,
  });
  if (order.status >= 300) throw new Error(`desk order: ${order.status} ${JSON.stringify(order.json)}`);
}

async function balances(db, portfolioId) {
  const { rows } = await db.query(
    `SELECT p.cash_millimes::bigint AS cash,
            coalesce((SELECT tp.quantity FROM portfolio_positions tp JOIN instruments i ON i.id = tp.instrument_id
                      WHERE tp.portfolio_id = p.id AND i.symbol = $2), 0) AS qty
     FROM trading_portfolios p WHERE p.id = $1`,
    [portfolioId, SYMBOL],
  );
  return { cash: Number(rows[0].cash), qty: Number(rows[0].qty) };
}

const place = (a, body) => api(a.token, 'POST', `/orderbook/${SYMBOL}/orders`, { portfolioId: a.portfolioId, ...body });

/** Clears any resting orders left on the symbol by earlier runs so prices start from a known book. */
async function cleanBook(db) {
  await db.query(
    `UPDATE order_book_orders SET status = 'CANCELLED', status_reason = 'E2E reset', updated_at = now()
     WHERE symbol = $1 AND status IN ('OPEN', 'PARTIAL')`, [SYMBOL]);
}

async function main() {
  const db = new Client({ connectionString: databaseUrl().replace('?schema=public', '') });
  await db.connect();
  const name = (await db.query('SELECT current_database() AS d')).rows[0].d;
  check('db-guard (*_test)', name.endsWith('_test'), name);
  if (!name.endsWith('_test')) process.exit(1);
  await cleanBook(db);

  const seller = await provision(db, 'vendeur');
  const buyer = await provision(db, 'acheteur');
  const empty = await provision(db, 'sans-titres');
  await deskBuy(seller, 200);
  check('seller holds shares via the desk', (await balances(db, seller.portfolioId)).qty === 200);

  // 1) Two players meet at 10.000 → one trade at 10.000, both settled.
  const s0 = await balances(db, seller.portfolioId);
  const b0 = await balances(db, buyer.portfolioId);
  const ask = await place(seller, { side: 'SELL', type: 'LIMIT', quantity: 10, limitPrice: 10 });
  check('SELL LIMIT 10 @10.000 rests', ask.status === 200 && ask.json.restingQuantity === 10, ask.json?.message);
  const bid = await place(buyer, { side: 'BUY', type: 'LIMIT', quantity: 10, limitPrice: 10 });
  const t = bid.json?.trades?.[0];
  check('BUY LIMIT 10 @10.000 → 1 trade at 10.000', bid.status === 200 && bid.json.trades.length === 1
    && t.price === 10 && t.quantity === 10, bid.json?.message);
  const s1 = await balances(db, seller.portfolioId);
  const b1 = await balances(db, buyer.portfolioId);
  const fee = Math.round(t.fee * 1000);
  check('buyer cash −100 DT − fee, +10 shares', b1.cash === b0.cash - 100_000 - fee && b1.qty === b0.qty + 10,
    `${b0.cash}→${b1.cash}, fee ${fee}`);
  check('seller cash +100 DT − fee, −10 shares', s1.cash === s0.cash + 100_000 - fee && s1.qty === s0.qty - 10,
    `${s0.cash}→${s1.cash}`);

  // 2) Partial fill: BUY 100 against an ASK of 60 → 60 executed, 40 rest.
  await place(seller, { side: 'SELL', type: 'LIMIT', quantity: 60, limitPrice: 10 });
  const big = await place(buyer, { side: 'BUY', type: 'LIMIT', quantity: 100, limitPrice: 10 });
  check('BUY 100 vs ASK 60 → 60 executed, 40 resting', big.json?.executedQuantity === 60
    && big.json?.restingQuantity === 40 && big.json?.order?.status === 'PARTIAL', big.json?.message);
  const book = await api(buyer.token, 'GET', `/orderbook/${SYMBOL}`);
  const lvl = book.json?.bids?.find((b) => b.price === 10);
  check('book shows the 40 resting at 10.000 (bid side)', lvl?.quantity === 40 && book.json.asks.length === 0,
    JSON.stringify(book.json?.bids));
  check('own orders listed, user-filtered', book.json?.myOrders?.every((o) => o.symbol === SYMBOL)
    && book.json.myOrders.some((o) => o.id === big.json.order.id));
  const sellerView = await api(seller.token, 'GET', `/orderbook/${SYMBOL}`);
  check("seller cannot see the buyer's orders", !sellerView.json?.myOrders?.some((o) => o.id === big.json.order.id));

  // 3) Short selling refused.
  const short = await place(empty, { side: 'SELL', type: 'LIMIT', quantity: 1, limitPrice: 10 });
  check('SELL without holding → refused', short.status === 422 && short.json?.errorCode === 'INSUFFICIENT_POSITION',
    short.json?.message);

  // 4) Cancel the remainder.
  const cancel = await api(buyer.token, 'DELETE', `/orderbook/${SYMBOL}/orders/${big.json.order.id}`);
  check('cancel remainder', cancel.status === 200 && cancel.json?.order?.status === 'CANCELLED');
  const foreign = await api(seller.token, 'DELETE', `/orderbook/${SYMBOL}/orders/${ask.json.order.id}`);
  check('cannot cancel a filled order', foreign.status === 409);

  // 5) Live push: a BOOK_UPDATE arrives on the SSE stream after an order.
  const ac = new AbortController();
  const events = [];
  const stream = fetch(`${API}/orderbook/${SYMBOL}/stream`, {
    headers: { Authorization: `Bearer ${buyer.token}` }, signal: ac.signal,
  }).then(async (res) => {
    const reader = res.body.getReader();
    const dec = new TextDecoder();
    for (;;) {
      const { value, done } = await reader.read();
      if (done) break;
      events.push(dec.decode(value));
    }
  }).catch(() => {});
  await new Promise((r) => setTimeout(r, 500));
  await place(seller, { side: 'SELL', type: 'LIMIT', quantity: 5, limitPrice: 12 });
  await new Promise((r) => setTimeout(r, 800));
  ac.abort();
  await stream;
  check('SSE BOOK_UPDATE pushed', events.join('').includes('BOOK_UPDATE'));

  // 6) Concurrency: 20 buy orders race for one ask of 30 → exactly 30 traded, never more.
  await cleanBook(db);
  const race = await place(seller, { side: 'SELL', type: 'LIMIT', quantity: 30, limitPrice: 9 });
  const sBefore = await balances(db, seller.portfolioId);
  const buyers = [buyer, empty];
  const replies = await Promise.all(Array.from({ length: 20 }, (_, i) =>
    place(buyers[i % 2], { side: 'BUY', type: 'LIMIT', quantity: 4, limitPrice: 9 })));
  const ok = replies.filter((r) => r.status === 200).length;
  const executed = replies.reduce((n, r) => n + (r.json?.executedQuantity ?? 0), 0);
  const { rows } = await db.query(
    'SELECT coalesce(sum(quantity), 0)::int AS q FROM order_book_trades WHERE sell_order_id = $1', [race.json.order.id]);
  const sAfter = await balances(db, seller.portfolioId);
  check('20 concurrent buys: all answered', ok === 20, `${ok}/20 HTTP 200`);
  check('exactly 30 traded against the ask of 30 (no over-fill)', executed === 30 && rows[0].q === 30,
    `responses ${executed}, trades table ${rows[0].q}`);
  check('seller position decreased by exactly 30', sBefore.qty - sAfter.qty === 30);

  await cleanBook(db);
  await db.end();
  const failed = results.filter((r) => !r.ok).length;
  console.log(failed ? `\nORDER BOOK E2E FAILED — ${failed} check(s)` : `\nORDER BOOK E2E PASSED — ${results.length} checks`);
  process.exit(failed ? 1 : 0);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
