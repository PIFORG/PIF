-- The security journal becomes append-only and chained (com.pif.api.audit.AuditChain).
--  * seq: the order of writing. Existing rows are numbered by date; they keep no link ("avant le chaînage").
--  * prev_link / link: HMAC-SHA256 of the previous link and of every column of the row, computed by the server with a
--    key that stays out of the database. Rewriting, removing or reordering a row breaks the links after it.
--  * no UPDATE, no TRUNCATE; DELETE only beyond the one-year retention (RetentionService, CNIL 2021-122), so the
--    oldest rows can be purged and nothing recent can be.
ALTER TABLE platform.audit_events ADD COLUMN seq bigint, ADD COLUMN prev_link text, ADD COLUMN link text;

WITH ordered AS (SELECT id, row_number() OVER (ORDER BY created_at, id) AS n FROM platform.audit_events)
UPDATE platform.audit_events a SET seq = ordered.n FROM ordered WHERE a.id = ordered.id;

CREATE SEQUENCE platform.audit_events_seq OWNED BY platform.audit_events.seq;
SELECT setval('platform.audit_events_seq', COALESCE((SELECT max(seq) FROM platform.audit_events), 0) + 1, false);
ALTER TABLE platform.audit_events
    ALTER COLUMN seq SET DEFAULT nextval('platform.audit_events_seq'),
    ALTER COLUMN seq SET NOT NULL,
    ADD CONSTRAINT audit_events_link_pair CHECK ((prev_link IS NULL) = (link IS NULL));
CREATE UNIQUE INDEX audit_events_seq_key ON platform.audit_events (seq);

CREATE FUNCTION platform.audit_events_retention_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.created_at < (now() AT TIME ZONE 'UTC') - interval '365 days' THEN
        RETURN OLD;
    END IF;
    RAISE EXCEPTION 'platform.audit_events: journal en ajout seul, suppression permise après un an seulement';
END $$;

CREATE TRIGGER audit_events_no_update BEFORE UPDATE ON platform.audit_events
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER audit_events_retention_delete BEFORE DELETE ON platform.audit_events
    FOR EACH ROW EXECUTE FUNCTION platform.audit_events_retention_only();
CREATE TRIGGER audit_events_no_truncate BEFORE TRUNCATE ON platform.audit_events
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();
