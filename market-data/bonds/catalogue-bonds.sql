-- Catalogue obligataire de Tunis. Idempotent ; à lancer après la migration V21 (valeur BOND du type) et après une
-- sauvegarde du schéma market.
--
-- 1. Reclassement de l'existant. L'historique CMF range les obligations dans le groupe de cotation 21, les droits
--    d'attribution et de souscription dans les groupes 32 et 33. Une ancienne promotion les avait toutes mises en
--    « actions » actives. Elles deviennent :
--      - groupe 21 : classe BOND, suspendues, non négociables ; une ligne n'est rouverte qu'avec ses caractéristiques
--        (partie 2) ;
--      - groupes 32 et 33 : suspendus, non négociables (droits de courte durée, jamais proposés aux joueurs).
--    Rien n'est supprimé. Aucun joueur ne détient ni n'a d'ordre sur ces lignes (vérifié avant le reclassement).

UPDATE market.market_instruments_ext e SET asset_class = 'BOND', updated_at = now()
WHERE e.source_id = 'CMF_BVMT_HIST' AND e.metadata->>'group' = '21' AND e.asset_class <> 'BOND';

UPDATE market.market_instruments_ext e SET asset_class = 'RIGHT', updated_at = now()
WHERE e.source_id = 'CMF_BVMT_HIST' AND e.metadata->>'group' IN ('32', '33') AND e.asset_class <> 'RIGHT';

UPDATE market.instruments i
SET asset_class = 'BOND', status = 'HALTED',
    metadata = coalesce(i.metadata, '{}'::jsonb) || jsonb_build_object('kind', 'BOND', 'tradable', false),
    updated_at = now()
FROM market.market_instruments_ext e
WHERE e.source_id = 'CMF_BVMT_HIST' AND e.metadata->>'group' = '21'
  AND i.provider_id = e.source_id AND i.provider_symbol = e.source_symbol
  AND i.asset_class = 'EQUITY';

UPDATE market.instruments i
SET status = 'HALTED',
    metadata = coalesce(i.metadata, '{}'::jsonb) || jsonb_build_object('kind', 'RIGHT', 'tradable', false),
    updated_at = now()
FROM market.market_instruments_ext e
WHERE e.source_id = 'CMF_BVMT_HIST' AND e.metadata->>'group' IN ('32', '33')
  AND i.provider_id = e.source_id AND i.provider_symbol = e.source_symbol
  AND (i.status <> 'HALTED' OR coalesce(i.metadata->>'kind', '') <> 'RIGHT');
