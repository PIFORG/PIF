-- Rollback 20261211140000_rooms_pmf_ipg_teams
-- ONLY for PIF_spring_test. Never run on PIF.

BEGIN;

-- Drop dependent tables first
DROP TABLE IF EXISTS market_room_decision_votes CASCADE;
DROP TABLE IF EXISTS market_room_decisions CASCADE;
DROP TABLE IF EXISTS market_room_score_snapshots CASCADE;

-- Detach team refs then drop teams
ALTER TABLE IF EXISTS market_room_members DROP COLUMN IF EXISTS team_id;
DROP TABLE IF EXISTS market_room_teams CASCADE;

-- Drop additive member columns + check
ALTER TABLE IF EXISTS market_room_members DROP CONSTRAINT IF EXISTS market_room_members_function_role_chk;
ALTER TABLE IF EXISTS market_room_members DROP COLUMN IF EXISTS function_role;
ALTER TABLE IF EXISTS market_room_members DROP COLUMN IF EXISTS convertible_points;

-- Remove migration history row for this additive migration only
DELETE FROM _prisma_migrations WHERE migration_name = '20261211140000_rooms_pmf_ipg_teams';

COMMIT;
