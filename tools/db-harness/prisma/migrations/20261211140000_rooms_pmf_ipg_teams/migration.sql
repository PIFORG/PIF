-- Rooms evolution: PMF convertible balance, team portfolio, decisions/votes, IPG snapshots.
-- Additive only. Apply on PIF_spring_test (or isolated dev DB). NEVER on production PIF without authorization.

-- Eligible PMF that can still fund capital (learning_points remains the lifetime mastery total).
ALTER TABLE market_room_members
  ADD COLUMN IF NOT EXISTS convertible_points INT NOT NULL DEFAULT 0;

-- Functional role inside a committee (distinct from HOST/PLAYER/FACILITATOR/SPECTATOR).
ALTER TABLE market_room_members
  ADD COLUMN IF NOT EXISTS function_role VARCHAR(24);

ALTER TABLE market_room_members
  DROP CONSTRAINT IF EXISTS market_room_members_function_role_chk;

ALTER TABLE market_room_members
  ADD CONSTRAINT market_room_members_function_role_chk
  CHECK (function_role IS NULL OR function_role IN (
    'ANALYST', 'TRADER', 'RISK_MANAGER', 'PORTFOLIO_MANAGER'
  ));

-- Backfill: existing unspent points remain convertible once.
UPDATE market_room_members
SET convertible_points = learning_points
WHERE convertible_points = 0 AND learning_points > 0;

-- Shared team portfolio per room (one collective book when team mode is on).
CREATE TABLE IF NOT EXISTS market_room_teams (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  room_id               UUID NOT NULL REFERENCES market_rooms(id) ON DELETE CASCADE,
  name                  TEXT NOT NULL DEFAULT 'Comité',
  portfolio_id          UUID NOT NULL REFERENCES trading_portfolios(id),
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (room_id)
);

ALTER TABLE market_room_members
  ADD COLUMN IF NOT EXISTS team_id UUID REFERENCES market_room_teams(id) ON DELETE SET NULL;

-- Committee proposals / votes / execution trail.
CREATE TABLE IF NOT EXISTS market_room_decisions (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  room_id               UUID NOT NULL REFERENCES market_rooms(id) ON DELETE CASCADE,
  team_id               UUID REFERENCES market_room_teams(id) ON DELETE CASCADE,
  proposer_member_id    UUID NOT NULL REFERENCES market_room_members(id) ON DELETE CASCADE,
  symbol                VARCHAR(40) NOT NULL,
  side                  VARCHAR(4) NOT NULL,
  order_type            VARCHAR(16) NOT NULL DEFAULT 'MARKET',
  quantity              INT NOT NULL,
  limit_price           NUMERIC(18, 6),
  rationale             TEXT NOT NULL,
  risk_note             TEXT,
  status                VARCHAR(16) NOT NULL DEFAULT 'PROPOSED',
  votes_for             INT NOT NULL DEFAULT 0,
  votes_against         INT NOT NULL DEFAULT 0,
  votes_required        INT NOT NULL DEFAULT 1,
  executed_order_id     UUID,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  resolved_at           TIMESTAMPTZ,
  CONSTRAINT market_room_decisions_side_chk CHECK (side IN ('BUY', 'SELL')),
  CONSTRAINT market_room_decisions_status_chk CHECK (status IN (
    'PROPOSED', 'APPROVED', 'REJECTED', 'EXECUTED', 'CANCELLED'
  ))
);

CREATE INDEX IF NOT EXISTS market_room_decisions_room_idx
  ON market_room_decisions (room_id, created_at DESC);

CREATE TABLE IF NOT EXISTS market_room_decision_votes (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  decision_id           UUID NOT NULL REFERENCES market_room_decisions(id) ON DELETE CASCADE,
  member_id             UUID NOT NULL REFERENCES market_room_members(id) ON DELETE CASCADE,
  vote                  VARCHAR(8) NOT NULL,
  note                  TEXT,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (decision_id, member_id),
  CONSTRAINT market_room_decision_votes_chk CHECK (vote IN ('FOR', 'AGAINST', 'ABSTAIN'))
);

-- Persisted IPG snapshots for debrief / ranking audit.
CREATE TABLE IF NOT EXISTS market_room_score_snapshots (
  id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  room_id               UUID NOT NULL REFERENCES market_rooms(id) ON DELETE CASCADE,
  member_id             UUID NOT NULL REFERENCES market_room_members(id) ON DELETE CASCADE,
  ipg                   NUMERIC(6, 2) NOT NULL,
  performance_score     NUMERIC(6, 2) NOT NULL,
  risk_score            NUMERIC(6, 2) NOT NULL,
  knowledge_score       NUMERIC(6, 2) NOT NULL,
  discipline_score      NUMERIC(6, 2) NOT NULL,
  cooperation_score     NUMERIC(6, 2) NOT NULL,
  trading_return_pct    NUMERIC(10, 4),
  explanation_json      JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS market_room_score_snapshots_room_idx
  ON market_room_score_snapshots (room_id, created_at DESC);
