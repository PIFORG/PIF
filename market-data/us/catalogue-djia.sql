-- Catalogue négociable : les 30 actions du Dow Jones (composition du 23/12/2026) et SPY, rejouées par UsReplay.
-- Insertion seule, idempotente (un titre déjà présent n'est pas réécrit).
-- symbol = provider_symbol : le ticker (clé du rejeu) ; secteur : secteur GICS.
-- SPY est un fonds (asset_class FUND) : il suit le S&P 500, l'indice des coupe-circuits de marché.
WITH v(symbol, name, exchange, sector, asset_class, grp) AS (VALUES
  ('MMM','3M','NYSE','Industrie','EQUITY','DJIA'),
  ('GOOGL','Alphabet','Nasdaq','Services de communication','EQUITY','DJIA'),
  ('AMZN','Amazon','Nasdaq','Consommation discrétionnaire','EQUITY','DJIA'),
  ('AXP','American Express','NYSE','Finance','EQUITY','DJIA'),
  ('AMGN','Amgen','Nasdaq','Santé','EQUITY','DJIA'),
  ('AAPL','Apple','Nasdaq','Technologies de l''information','EQUITY','DJIA'),
  ('BA','Boeing','NYSE','Industrie','EQUITY','DJIA'),
  ('CAT','Caterpillar','NYSE','Industrie','EQUITY','DJIA'),
  ('CVX','Chevron','NYSE','Énergie','EQUITY','DJIA'),
  ('CSCO','Cisco','Nasdaq','Technologies de l''information','EQUITY','DJIA'),
  ('KO','Coca-Cola','NYSE','Biens de consommation de base','EQUITY','DJIA'),
  ('DIS','Disney','NYSE','Services de communication','EQUITY','DJIA'),
  ('GS','Goldman Sachs','NYSE','Finance','EQUITY','DJIA'),
  ('HD','Home Depot','NYSE','Consommation discrétionnaire','EQUITY','DJIA'),
  ('HON','Honeywell','Nasdaq','Industrie','EQUITY','DJIA'),
  ('IBM','IBM','NYSE','Technologies de l''information','EQUITY','DJIA'),
  ('JNJ','Johnson & Johnson','NYSE','Santé','EQUITY','DJIA'),
  ('JPM','JPMorgan Chase','NYSE','Finance','EQUITY','DJIA'),
  ('MCD','McDonald''s','NYSE','Consommation discrétionnaire','EQUITY','DJIA'),
  ('MRK','Merck','NYSE','Santé','EQUITY','DJIA'),
  ('MSFT','Microsoft','Nasdaq','Technologies de l''information','EQUITY','DJIA'),
  ('NKE','Nike','NYSE','Consommation discrétionnaire','EQUITY','DJIA'),
  ('NVDA','Nvidia','Nasdaq','Technologies de l''information','EQUITY','DJIA'),
  ('PG','Procter & Gamble','NYSE','Biens de consommation de base','EQUITY','DJIA'),
  ('CRM','Salesforce','NYSE','Technologies de l''information','EQUITY','DJIA'),
  ('SHW','Sherwin-Williams','NYSE','Matériaux','EQUITY','DJIA'),
  ('TRV','Travelers','NYSE','Finance','EQUITY','DJIA'),
  ('UNH','UnitedHealth','NYSE','Santé','EQUITY','DJIA'),
  ('V','Visa','NYSE','Finance','EQUITY','DJIA'),
  ('WMT','Walmart','Nasdaq','Biens de consommation de base','EQUITY','DJIA'),
  ('SPY','SPDR S&P 500 ETF Trust','NYSE Arca','Fonds indiciel (S&P 500)','FUND','INDEX_PROXY'))
INSERT INTO market.instruments (id, symbol, name, asset_class, sector, quote_currency, status, price_decimals,
  quantity_decimals, lot_size, provider_id, provider_symbol, fictional, metadata, created_at, updated_at)
SELECT gen_random_uuid(), v.symbol, v.name, v.asset_class::market.instrument_asset_class, v.sector, 'USD', 'ACTIVE', 2,
  0, 1, 'ALPACA_SIP_EOD', v.symbol, false,
  jsonb_build_object('market','US','exchange',v.exchange,'group',v.grp,'sectorClassification','GICS'),
  now(), now()
FROM v WHERE NOT EXISTS (SELECT 1 FROM market.instruments i WHERE i.provider_id = 'ALPACA_SIP_EOD' AND i.provider_symbol = v.symbol)
  AND NOT EXISTS (SELECT 1 FROM market.instruments i WHERE i.symbol = v.symbol);
