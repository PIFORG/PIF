-- Journal of what runs on its own (bank reconciliation, news import, retention purge, model loading at start-up):
-- one row per run, written when it ends, so the administrator sees what ran, when, how long, with what result.
-- A row is never rewritten (no UPDATE); old rows are removed by the retention purge only.
CREATE TABLE platform.job_runs (
    id            uuid PRIMARY KEY,
    job           text        NOT NULL,
    trigger       text        NOT NULL CHECK (trigger IN ('SCHEDULED', 'STARTUP', 'MANUAL')),
    actor_id      uuid        REFERENCES platform.users (id),
    started_at    timestamptz NOT NULL,
    finished_at   timestamptz NOT NULL CHECK (finished_at >= started_at),
    status        text        NOT NULL CHECK (status IN ('SUCCESS', 'PARTIAL', 'FAILURE', 'SKIPPED')),
    rows_read     bigint,
    rows_written  bigint,
    rows_rejected bigint,
    message       text        CHECK (length(message) <= 500),
    -- structured result a later check compares against (e.g. the audit chain's head); never personal data
    detail        jsonb,
    CHECK ((trigger = 'MANUAL') = (actor_id IS NOT NULL))
);
CREATE INDEX job_runs_job_finished ON platform.job_runs (job, finished_at DESC);

CREATE TRIGGER job_runs_no_update BEFORE UPDATE ON platform.job_runs
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
