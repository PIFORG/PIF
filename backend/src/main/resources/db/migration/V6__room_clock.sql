-- Clock of a room replaying BVMT sessions: the game instant reached at the last anchoring (start of an episode
-- session) and the real instant of that anchoring. Room time = anchor + (now − anchored_at), the desk's pace.
-- NULL for rooms that do not replay BVMT sessions.
ALTER TABLE platform.market_rooms ADD COLUMN sim_clock_anchor timestamp with time zone;
ALTER TABLE platform.market_rooms ADD COLUMN sim_clock_anchored_at timestamp with time zone;
