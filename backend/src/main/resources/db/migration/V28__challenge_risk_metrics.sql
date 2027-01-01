-- Défis classés au ratio de Sharpe (com.pif.api.challenges). Migration additive : une colonne facultative.
--
-- À la soumission, le serveur fige le résultat lu sur le compte du défi : Sharpe des rendements par séance hors apports,
-- rendement, volatilité, perte maximale, diversification, nombre de séances. La colonne score garde le Sharpe, qui sert
-- au classement ; metrics garde le détail affiché. Aucune ligne existante n'est modifiée.

ALTER TABLE platform.platform_challenge_entries ADD COLUMN metrics jsonb;
