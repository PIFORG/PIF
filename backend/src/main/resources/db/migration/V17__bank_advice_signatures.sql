-- Chaque avis du courtier porte un sceau : HMAC-SHA256 de tous ses champs, avec une clé partagée par le courtier
-- et la banque, gardée hors de la base (BANK_ADVICE_HMAC_KEY). La banque refuse un avis dont le sceau est faux et
-- garde le sceau avec la ligne, pour que le rapprochement puisse revérifier chaque ligne.
--
-- Les lignes déjà écrites n'ont pas de sceau : le relevé est en ajout seul, on ne les réécrit pas.
-- NOT VALID : la contrainte ne vérifie pas ces lignes anciennes, mais toute nouvelle ligne doit être scellée.
ALTER TABLE bank.entries ADD COLUMN signature character varying(64);
ALTER TABLE bank.entries ADD CONSTRAINT entries_signed CHECK (signature IS NOT NULL) NOT VALID;
