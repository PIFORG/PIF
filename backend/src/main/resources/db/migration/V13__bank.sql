-- La banque du joueur (cahier des charges : « le système de la banque est simplement consulté et informé
-- des transactions sur le portefeuille »).
--
-- Un compte espèces par compte-titres, tenu par la banque dans son propre schéma. Le courtier (le schéma
-- platform) ne le modifie jamais : il consulte la banque avant qu'un montant sorte et lui envoie un avis
-- pour chaque mouvement. Pas de clé étrangère vers platform : la banque est un système externe, elle ne
-- connaît le compte-titres que par sa référence.

CREATE SCHEMA bank;

CREATE TABLE bank.accounts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    portfolio_id uuid NOT NULL UNIQUE,           -- référence du compte-titres chez le courtier
    holder_id uuid NOT NULL,                     -- titulaire
    currency character varying(3) NOT NULL,
    opened_at timestamp(3) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT accounts_currency CHECK (currency IN ('TND', 'EUR', 'USD'))
);

-- Le relevé : une ligne par avis reçu, jamais modifiée ni supprimée. Montants en millièmes de la devise.
CREATE TABLE bank.entries (
    account_id uuid NOT NULL REFERENCES bank.accounts (id),
    seq integer NOT NULL,
    advice_id uuid NOT NULL UNIQUE,              -- identifiant de l'avis : un avis reçu deux fois ne compte qu'une fois
    kind character varying(24) NOT NULL,
    amount_millimes bigint NOT NULL,
    balance_after_millimes bigint NOT NULL,
    label character varying(160) NOT NULL,
    value_at timestamp(3) without time zone NOT NULL,   -- date de l'opération sur l'horloge du jeu
    recorded_at timestamp(3) without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (account_id, seq),
    CONSTRAINT entries_seq CHECK (seq >= 1),
    CONSTRAINT entries_no_overdraft CHECK (balance_after_millimes >= 0)
);

-- Reprise de l'existant : chaque mouvement déjà passé devient un avis, dans l'ordre du journal du courtier.
-- Le solde de la banque est recalculé par elle-même (somme des montants), pas recopié.
INSERT INTO bank.accounts (portfolio_id, holder_id, currency, opened_at)
SELECT p.id, p.user_id, p.base_currency, p.created_at
FROM platform.trading_portfolios p
WHERE EXISTS (SELECT 1 FROM platform.portfolio_cash_entries c WHERE c.portfolio_id = p.id);

INSERT INTO bank.entries (account_id, seq, advice_id, kind, amount_millimes, balance_after_millimes, label, value_at,
    recorded_at)
SELECT a.id,
       row_number() OVER w,
       c.id,
       c.type::text,
       c.amount_millimes,
       sum(c.amount_millimes) OVER w,
       c.description,
       c.occurred_at,
       c.created_at
FROM platform.portfolio_cash_entries c
JOIN bank.accounts a ON a.portfolio_id = c.portfolio_id
WINDOW w AS (PARTITION BY c.portfolio_id ORDER BY c.sequence);

-- Côté courtier : le solde après opération est la somme des montants dans l'ordre du journal. Deux lignes
-- écrites à l'échéance d'options portaient un solde intermédiaire faux (le total final était juste).
UPDATE platform.portfolio_cash_entries c
SET balance_after_millimes = r.running
FROM (SELECT id, sum(amount_millimes) OVER (PARTITION BY portfolio_id ORDER BY sequence) AS running
      FROM platform.portfolio_cash_entries) r
WHERE r.id = c.id AND c.balance_after_millimes <> r.running;

-- Supprimer une exécution ne doit pas effacer le mouvement d'argent qui l'a réglée.
ALTER TABLE platform.portfolio_cash_entries DROP CONSTRAINT portfolio_cash_entries_execution_id_fkey;
ALTER TABLE platform.portfolio_cash_entries ADD CONSTRAINT portfolio_cash_entries_execution_id_fkey
    FOREIGN KEY (execution_id) REFERENCES platform.trading_executions (id) ON UPDATE CASCADE ON DELETE RESTRICT;

-- ---------------------------------------------------------------- garde-fous dans la base

-- Une ligne de relevé doit suivre la précédente : numéro suivant et solde = solde précédent + montant.
-- Même une écriture SQL directe ne peut donc pas fabriquer un solde.
CREATE FUNCTION bank.check_entry() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    prev_seq integer;
    prev_balance bigint;
BEGIN
    SELECT seq, balance_after_millimes INTO prev_seq, prev_balance
    FROM bank.entries WHERE account_id = NEW.account_id ORDER BY seq DESC LIMIT 1;
    IF NEW.seq <> coalesce(prev_seq, 0) + 1 THEN
        RAISE EXCEPTION 'bank: écriture hors séquence (attendu %, reçu %)', coalesce(prev_seq, 0) + 1, NEW.seq;
    END IF;
    IF NEW.balance_after_millimes <> coalesce(prev_balance, 0) + NEW.amount_millimes THEN
        RAISE EXCEPTION 'bank: solde incohérent (attendu %, reçu %)',
            coalesce(prev_balance, 0) + NEW.amount_millimes, NEW.balance_after_millimes;
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER entries_follow BEFORE INSERT ON bank.entries FOR EACH ROW EXECUTE FUNCTION bank.check_entry();

-- On ne modifie jamais un mouvement : une erreur se corrige par un mouvement inverse.
CREATE FUNCTION bank.append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '%: journal en ajout seul, % interdit', TG_TABLE_SCHEMA || '.' || TG_TABLE_NAME, TG_OP;
END $$;

CREATE TRIGGER entries_append_only BEFORE UPDATE OR DELETE ON bank.entries
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER entries_no_truncate BEFORE TRUNCATE ON bank.entries
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER accounts_append_only BEFORE UPDATE OR DELETE ON bank.accounts
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER accounts_no_truncate BEFORE TRUNCATE ON bank.accounts
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();

-- Le journal des mouvements du courtier suit la même règle.
CREATE TRIGGER cash_entries_append_only BEFORE UPDATE OR DELETE ON platform.portfolio_cash_entries
    FOR EACH ROW EXECUTE FUNCTION bank.append_only();
CREATE TRIGGER cash_entries_no_truncate BEFORE TRUNCATE ON platform.portfolio_cash_entries
    FOR EACH STATEMENT EXECUTE FUNCTION bank.append_only();
