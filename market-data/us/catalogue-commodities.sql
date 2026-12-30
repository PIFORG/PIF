-- Catalogue négociable : six fonds de matières premières cotés sur NYSE Arca, rejoués par UsReplay comme SPY
-- (séances Alpaca ALPACA_SIP_EOD, importées par ingest-alpaca.mjs, groupe COMMODITY).
-- Insertion seule, idempotente (un titre déjà présent n'est pas réécrit).
-- asset_class FUND : le joueur achète une part du fonds, pas la matière. Les six sont en Tier 1 du plan LULD
-- (« Appendix A: ETPs in Tier 1 », 01/07/2026) : bande de ± 5 %, celle du rejeu.
WITH v(symbol, name, sector, commodity, backing) AS (VALUES
  ('GLD', 'SPDR Gold Shares', 'Matières premières — métaux précieux', 'Or', 'Métal physique'),
  ('SLV', 'iShares Silver Trust', 'Matières premières — métaux précieux', 'Argent', 'Métal physique'),
  ('USO', 'United States Oil Fund', 'Matières premières — énergie', 'Pétrole brut (WTI)', 'Contrats à terme NYMEX'),
  ('UNG', 'United States Natural Gas Fund', 'Matières premières — énergie', 'Gaz naturel (Henry Hub)', 'Contrats à terme NYMEX'),
  ('CPER', 'United States Copper Index Fund', 'Matières premières — métaux industriels', 'Cuivre', 'Contrats à terme COMEX'),
  ('DBA', 'Invesco DB Agriculture Fund', 'Matières premières — agriculture', 'Panier agricole', 'Contrats à terme'))
INSERT INTO market.instruments (id, symbol, name, asset_class, sector, quote_currency, status, price_decimals,
  quantity_decimals, lot_size, provider_id, provider_symbol, fictional, metadata, created_at, updated_at)
SELECT gen_random_uuid(), v.symbol, v.name, 'FUND'::market.instrument_asset_class, v.sector, 'USD', 'ACTIVE', 2,
  0, 1, 'ALPACA_SIP_EOD', v.symbol, false,
  jsonb_build_object('market','US','exchange','NYSE Arca','group','COMMODITY','commodity',v.commodity,'backing',v.backing,
    'luldTier',1),
  now(), now()
FROM v WHERE NOT EXISTS (SELECT 1 FROM market.instruments i WHERE i.provider_id = 'ALPACA_SIP_EOD' AND i.provider_symbol = v.symbol)
  AND NOT EXISTS (SELECT 1 FROM market.instruments i WHERE i.symbol = v.symbol);
