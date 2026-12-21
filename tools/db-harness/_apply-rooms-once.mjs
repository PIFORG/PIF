/**
 * Legacy one-shot rooms base migration. Hard-refuses production database "PIF".
 * Prefer apply-rooms-pmf-ipg-isolated.mjs for the PMF/IPG additive migration.
 */
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { spawnSync } from 'child_process';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const ALLOWED = 'PIF_spring_test';
const url = (process.env.ISOLATED_DATABASE_URL || process.env.E2E_DATABASE_URL ||
  'postgresql://postgres:route@localhost:5433/PIF_spring_test').replace('?schema=public', '');

const psqlCandidates = [
  process.env.PSQL_PATH,
  'C:\\Program Files\\PostgreSQL\\17\\bin\\psql.exe',
  'C:\\Program Files\\PostgreSQL\\16\\bin\\psql.exe',
  'psql',
].filter(Boolean);

function runPsql(args) {
  for (const bin of psqlCandidates) {
    const r = spawnSync(bin, args, { encoding: 'utf8' });
    if (r.error && r.error.code === 'ENOENT') continue;
    return { bin, ...r };
  }
  throw new Error('psql not found');
}

const dbCheck = runPsql([url, '-tAc', 'SELECT current_database();']);
if (dbCheck.status !== 0) throw new Error(dbCheck.stderr || 'db check failed');
const db = (dbCheck.stdout || '').trim();
if (db === 'PIF' || db.toLowerCase() === 'pif') {
  throw new Error(`BLOCKED: refusing any write/migration on database "${db}"`);
}
if (db !== ALLOWED) {
  throw new Error(`Refusing database "${db}" — only ${ALLOWED} is allowed`);
}

const before = runPsql([url, '-tAc',
  "SELECT COUNT(*) FROM pg_tables WHERE schemaname='public' AND tablename='market_rooms';"]);
const hasRooms = Number((before.stdout || '0').trim()) > 0;
if (!hasRooms) {
  const sqlPath = path.join(root, 'tools/db-harness/prisma/migrations/20261120180000_market_rooms/migration.sql');
  const apply = runPsql([url, '-v', 'ON_ERROR_STOP=1', '-f', sqlPath]);
  if (apply.status !== 0) throw new Error(apply.stderr || 'migration failed');
}
const tables = runPsql([url, '-tAc',
  "SELECT tablename FROM pg_tables WHERE schemaname='public' AND tablename LIKE 'market_room%' ORDER BY 1;"]);
console.log(JSON.stringify({
  db,
  applied: !hasRooms,
  tables: (tables.stdout || '').trim().split(/\r?\n/).filter(Boolean),
}));
