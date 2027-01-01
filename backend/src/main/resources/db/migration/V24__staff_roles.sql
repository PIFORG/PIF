-- Staff roles separated by job (com.pif.api.security.StaffRole): the facilitator runs the game, the auditor reads the
-- journals; neither manages accounts. A new enum value cannot be used in the transaction that adds it: nothing here
-- uses it.
ALTER TYPE platform.user_role ADD VALUE IF NOT EXISTS 'GAME_MASTER';
ALTER TYPE platform.user_role ADD VALUE IF NOT EXISTS 'AUDITOR';
