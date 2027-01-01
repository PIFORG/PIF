-- Le relevé de la banque devient une chaîne : chaque ligne porte un maillon, HMAC-SHA256 de la ligne et du maillon
-- précédent du même compte, avec une clé propre à la banque gardée hors de la base (BANK_LEDGER_KEY). Supprimer,
-- réordonner ou réécrire une ligne casse tous les maillons suivants, et le rapprochement le voit.
--
-- Les lignes déjà écrites n'ont pas de maillon : le relevé est en ajout seul, on ne les réécrit pas. Le premier
-- maillon d'un compte est calculé en rejouant ses lignes anciennes : il les couvre donc aussi.
-- NOT VALID : la contrainte ne vérifie pas les lignes anciennes, mais toute nouvelle ligne doit porter son maillon.
ALTER TABLE bank.entries ADD COLUMN chain character varying(64);
ALTER TABLE bank.entries ADD CONSTRAINT entries_chained CHECK (chain IS NOT NULL) NOT VALID;
