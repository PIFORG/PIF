/**
 * Apply 20261211140000_rooms_pmf_ipg_teams on PIF_spring_test only.
 * Hard-refuses database name "PIF". Does not mutate production .env.
 */
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { spawnSync } from 'child_process';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '../..');
const ALLOWED = 'PIF_spring_test';
const url = (process.env.E2E_DATABASE_URL || process.env.ISOLATED_DATABASE_URL ||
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
  throw new Error('psql not found — set PSQL_PATH');
}

const dbCheck = runPsql([url, '-tAc', 'SELECT current_database();']);
if (dbCheck.status !== 0) throw new Error(dbCheck.stderr || 'cannot connect');
const db = (dbCheck.stdout || '').trim();
if (db === 'PIF' || db.toLowerCase() === 'pif') {
  throw new Error(`BLOCKED: refusing any write/migration on database "${db}"`);
}
if (db !== ALLOWED) {
  throw new Error(`Refusing database "${db}" — only ${ALLOWED} is allowed`);
}

const sqlPath = path.join(
  ROOT,
  'tools/db-harness/prisma/migrations/20261211140000_rooms_pmf_ipg_teams/migration.sql',
);
if (!fs.existsSync(sqlPath)) throw new Error('migration SQL missing: ' + sqlPath);

const apply = runPsql([url, '-v', 'ON_ERROR_STOP=1', '-f', sqlPath]);
if (apply.status !== 0) throw new Error(apply.stderr || apply.stdout || 'migration failed');

runPsql([url, '-c',
  `INSERT INTO _prisma_migrations
    (id, checksum, finished_at, migration_name, logs, rolled_back_at, started_at, applied_steps_count)
   SELECT gen_random_uuid()::text, 'manual-apply-isolated-rooms-pmf-ipg', NOW(),
          '20261211140000_rooms_pmf_ipg_teams', NULL, NULL, NOW(), 1
   WHERE NOT EXISTS (
     SELECT 1 FROM _prisma_migrations WHERE migration_name='20261211140000_rooms_pmf_ipg_teams'
   );`]);

const tables = runPsql([url, '-tAc',
  "SELECT tablename FROM pg_tables WHERE schemaname='public' AND tablename LIKE 'market_room%' ORDER BY 1;"]);
const cols = runPsql([url, '-tAc',
  "SELECT column_name FROM information_schema.columns WHERE table_name='market_room_members' AND column_name IN ('convertible_points','function_role','team_id') ORDER BY 1;"]);
const rooms = runPsql([url, '-tAc', 'SELECT COUNT(*) FROM market_rooms;']);

console.log(JSON.stringify({
  ok: true,
  db,
  tables: (tables.stdout || '').trim().split(/\r?\n/).filter(Boolean),
  memberColumns: (cols.stdout || '').trim().split(/\r?\n/).filter(Boolean),
  preexistingRooms: Number((rooms.stdout || '0').trim()),
}, null, 2));
