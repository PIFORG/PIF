-- Parrainage (com.pif.api.referral). Migration additive : deux tables nouvelles, aucune table existante modifiée.
--
-- Un code par compte, créé à la première demande. Un filleul a au plus un parrain, fixé à l'inscription. Le parrain
-- reçoit des points d'apprentissage quand son filleul a vérifié son adresse et terminé une première mission, dans la
-- limite d'un plafond. Ces points sont honorifiques : ni capital, ni PMF de salle, ni effet sur un classement.

CREATE TABLE platform.referral_codes (
    user_id    uuid PRIMARY KEY REFERENCES platform.users (id) ON DELETE CASCADE,
    -- 8 caractères sans I, O, 0 ni 1 (pas de confusion à la lecture)
    code       text        NOT NULL UNIQUE CHECK (code ~ '^[A-HJ-NP-Z2-9]{8}$'),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE platform.referrals (
    referee_id    uuid PRIMARY KEY REFERENCES platform.users (id) ON DELETE CASCADE,
    referrer_id   uuid        NOT NULL REFERENCES platform.users (id) ON DELETE CASCADE,
    created_at    timestamptz NOT NULL,
    qualified_at  timestamptz,
    reward_points integer     NOT NULL DEFAULT 0 CHECK (reward_points >= 0),
    CHECK (referrer_id <> referee_id),
    -- des points seulement pour un filleul qualifié ; un filleul qualifié au-delà du plafond en reçoit 0
    CHECK (reward_points = 0 OR qualified_at IS NOT NULL)
);
CREATE INDEX referrals_referrer ON platform.referrals (referrer_id, created_at DESC);

-- Une qualification ne se défait pas et ne se réécrit pas.
CREATE FUNCTION platform.referrals_qualified_once() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.qualified_at IS NOT NULL THEN
        RAISE EXCEPTION 'referrals: un parrainage qualifié ne se modifie pas';
    END IF;
    IF NEW.referrer_id IS DISTINCT FROM OLD.referrer_id OR NEW.referee_id IS DISTINCT FROM OLD.referee_id THEN
        RAISE EXCEPTION 'referrals: le parrain et le filleul ne se modifient pas';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER referrals_qualified_once BEFORE UPDATE ON platform.referrals
    FOR EACH ROW EXECUTE FUNCTION platform.referrals_qualified_once();
