-- Évaluation diagnostique d'onboarding (com.pif.api.onboarding). Migration additive : trois tables nouvelles, aucune
-- table existante modifiée, aucune écriture dans market.
--
-- Politique de compatibilité des comptes existants (Conception) : chaque compte présent au moment de la migration
-- reçoit la ligne LEGACY. Un compte LEGACY n'est jamais redirigé vers le diagnostic ; il garde son niveau déclaré
-- (users.experience_level) et peut passer l'évaluation quand il le veut. Un compte créé après la migration n'a pas de
-- ligne : il est PENDING jusqu'à son premier diagnostic terminé, ou DEFERRED s'il a choisi « Plus tard » (il n'est
-- alors plus redirigé). Aucun appel d'API n'est refusé pour autant : le parcours est une redirection de l'interface,
-- le serveur ne bloque rien.

-- Un état par compte : niveau initial diagnostiqué (écrit une seule fois), dernier diagnostic.
CREATE TABLE platform.user_onboarding (
    user_id               uuid PRIMARY KEY REFERENCES platform.users (id) ON DELETE CASCADE,
    status                text        NOT NULL CHECK (status IN ('LEGACY', 'PENDING', 'DEFERRED', 'COMPLETED')),
    initial_level         platform.experience_level,
    initial_assessment_id uuid,
    initial_assessed_at   timestamptz,
    last_assessment_id    uuid,
    last_assessed_at      timestamptz,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    -- le niveau initial existe dès qu'un diagnostic est terminé, et seulement alors
    CHECK ((status = 'COMPLETED') = (initial_level IS NOT NULL)),
    CHECK ((initial_level IS NULL) = (initial_assessment_id IS NULL AND initial_assessed_at IS NULL))
);

-- Le niveau initial ne se réécrit pas : un nouveau diagnostic change le niveau actuel (users.experience_level), pas
-- celui-ci.
CREATE FUNCTION platform.user_onboarding_keep_initial() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.initial_level IS NOT NULL AND (NEW.initial_level IS DISTINCT FROM OLD.initial_level
        OR NEW.initial_assessment_id IS DISTINCT FROM OLD.initial_assessment_id
        OR NEW.initial_assessed_at IS DISTINCT FROM OLD.initial_assessed_at) THEN
        RAISE EXCEPTION 'user_onboarding: le niveau initial diagnostiqué ne se modifie pas';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER user_onboarding_keep_initial BEFORE UPDATE ON platform.user_onboarding
    FOR EACH ROW EXECUTE FUNCTION platform.user_onboarding_keep_initial();

-- Une évaluation : méthode, avancement, puis le résultat calculé par le serveur (score, composantes, niveau, grille
-- appliquée). Le capital fictif de la méthode pratique n'existe que dans result : aucun portefeuille, aucune salle,
-- aucun PMF ni récompense.
CREATE TABLE platform.onboarding_assessments (
    id              uuid PRIMARY KEY,
    user_id         uuid        NOT NULL REFERENCES platform.users (id) ON DELETE CASCADE,
    method          text        NOT NULL CHECK (method IN ('PRACTICE', 'KNOWLEDGE')),
    content_version integer     NOT NULL CHECK (content_version >= 1),
    status          text        NOT NULL CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'ABANDONED')),
    answered        integer     NOT NULL DEFAULT 0 CHECK (answered >= 0),
    total_steps     integer     NOT NULL CHECK (total_steps >= 1),
    started_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    ended_at        timestamptz,
    score           integer     CHECK (score BETWEEN 0 AND 100),
    level           platform.experience_level,
    level_before    platform.experience_level,
    result          jsonb,
    CHECK (answered <= total_steps),
    CHECK ((status = 'IN_PROGRESS') = (ended_at IS NULL)),
    CHECK ((status = 'COMPLETED') = (score IS NOT NULL AND level IS NOT NULL AND result IS NOT NULL)),
    CHECK (status <> 'COMPLETED' OR answered = total_steps)
);
-- Une seule évaluation en cours par compte : deux démarrages simultanés (double clic, deux onglets) ne peuvent pas
-- en créer deux.
CREATE UNIQUE INDEX onboarding_assessments_one_active ON platform.onboarding_assessments (user_id)
    WHERE status = 'IN_PROGRESS';
CREATE INDEX onboarding_assessments_user_started ON platform.onboarding_assessments (user_id, started_at DESC);

-- Vérifiées en fin de transaction : quand un compte est supprimé, son état et ses évaluations partent ensemble.
-- Pas de SET NULL : le niveau initial ne se perd pas sans que l'état du compte soit supprimé avec lui.
ALTER TABLE platform.user_onboarding
    ADD CONSTRAINT user_onboarding_initial_fk FOREIGN KEY (initial_assessment_id)
        REFERENCES platform.onboarding_assessments (id) DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT user_onboarding_last_fk FOREIGN KEY (last_assessment_id)
        REFERENCES platform.onboarding_assessments (id) DEFERRABLE INITIALLY DEFERRED;

-- Une évaluation terminée ne se réécrit pas.
CREATE FUNCTION platform.onboarding_assessments_closed() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'IN_PROGRESS' THEN
        RAISE EXCEPTION 'onboarding_assessments: une évaluation terminée ou abandonnée ne se modifie pas';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER onboarding_assessments_closed BEFORE UPDATE ON platform.onboarding_assessments
    FOR EACH ROW EXECUTE FUNCTION platform.onboarding_assessments_closed();

-- Les réponses, dans l'ordre : une par étape, une par clé d'idempotence. Jamais réécrites (le rejeu d'une même
-- requête relit la ligne) ; supprimées seulement avec le compte (effacement RGPD, ON DELETE CASCADE).
CREATE TABLE platform.onboarding_answers (
    id              uuid PRIMARY KEY,
    assessment_id   uuid        NOT NULL REFERENCES platform.onboarding_assessments (id) ON DELETE CASCADE,
    step_index      integer     NOT NULL CHECK (step_index >= 0),
    step_key        text        NOT NULL CHECK (length(step_key) <= 40),
    payload         jsonb       NOT NULL,
    idempotency_key text        NOT NULL CHECK (length(idempotency_key) BETWEEN 8 AND 80),
    created_at      timestamptz NOT NULL,
    UNIQUE (assessment_id, step_index),
    UNIQUE (assessment_id, idempotency_key)
);
CREATE TRIGGER onboarding_answers_no_update BEFORE UPDATE ON platform.onboarding_answers
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();

-- Comptes existants : LEGACY (voir la politique en tête).
INSERT INTO platform.user_onboarding (user_id, status)
SELECT id, 'LEGACY' FROM platform.users;
