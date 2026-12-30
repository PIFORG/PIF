-- The operator closes and reopens a whole market (Tunis, Paris, New York), as the Bourse fixes its session
-- (BVMT règlement général art. 87) and suspends the market on a risk (loi 94-117 art. 68). Each decision is an event,
-- with its reason and its author; the state of a market at an instant is the last event before it. Append-only: a
-- closure is undone by a reopening, never by rewriting history, so the notice shown to players stays true.
CREATE TABLE platform.market_session_events (
    id          uuid PRIMARY KEY,
    market      text        NOT NULL CHECK (market IN ('TN', 'FR', 'US')),
    action      text        NOT NULL CHECK (action IN ('CLOSE', 'OPEN')),
    reason      text        NOT NULL CHECK (length(btrim(reason)) BETWEEN 5 AND 500),
    actor_id    uuid        NOT NULL REFERENCES platform.users (id),
    occurred_at timestamptz NOT NULL
);
CREATE INDEX market_session_events_market_at ON platform.market_session_events (market, occurred_at);

CREATE TRIGGER market_session_events_append_only BEFORE UPDATE OR DELETE ON platform.market_session_events
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER market_session_events_no_truncate BEFORE TRUNCATE ON platform.market_session_events
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();
