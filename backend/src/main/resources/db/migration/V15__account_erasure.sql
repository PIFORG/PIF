-- Account erasure is done at once (loi 2004-63 art. 40 ; RGPD art. 17): the status says so. The account row stays as
-- an anonymous shell because the money journal (append-only) points to it. PENDING_DELETION is no longer used.
ALTER TYPE platform.user_status ADD VALUE IF NOT EXISTS 'DELETED';
