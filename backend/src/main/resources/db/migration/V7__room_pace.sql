-- Pace of a room replaying BVMT sessions: real minutes per replayed session (null = the desk's pace, 1 440).
ALTER TABLE platform.market_rooms ADD COLUMN sim_session_minutes integer;
