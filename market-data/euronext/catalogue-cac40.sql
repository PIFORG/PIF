-- Catalogue négociable : les 40 actions du CAC 40 (composition du 23/12/2026), rejouées par EuronextReplay.
-- Insertion seule, idempotente (une action déjà présente n'est pas réécrite).
-- symbol : mnémonique Euronext ; provider_symbol : ISIN (clé du rejeu) ; secteur : super-secteur ICB.
-- ttf : siège social en France et capitalisation > 1 Md€ au 01/12/2025 (BOI-ANNX-000467, art. 235 ter ZD CGI).
-- pea : siège dans l'UE / l'EEE et soumis à l'impôt sur les sociétés (art. L221-31 CMF) ; vrai pour les 40.
WITH v(symbol, name, isin, mic, sector, ttf) AS (VALUES
  ('AC','Accor','FR0000120404','XPAR','Voyages et loisirs',true),
  ('AI','Air Liquide','FR0000120073','XPAR','Chimie',true),
  ('AIR','Airbus','NL0000235190','XPAR','Biens et services industriels',false),
  ('MT','ArcelorMittal','LU1598757687','XAMS','Ressources de base',false),
  ('CS','AXA','FR0000120628','XPAR','Assurance',true),
  ('BNP','BNP Paribas','FR0000131104','XPAR','Banques',true),
  ('EN','Bouygues','FR0000120503','XPAR','Construction et matériaux',true),
  ('BVI','Bureau Veritas','FR0006174348','XPAR','Biens et services industriels',true),
  ('CAP','Capgemini','FR0000125338','XPAR','Technologie',true),
  ('CA','Carrefour','FR0000120172','XPAR','Distribution de biens de consommation de base',true),
  ('ACA','Crédit Agricole','FR0000045072','XPAR','Banques',true),
  ('BN','Danone','FR0000120644','XPAR','Alimentation, boissons et tabac',true),
  ('DSY','Dassault Systèmes','FR0014003TT8','XPAR','Technologie',true),
  ('FGR','Eiffage','FR0000130452','XPAR','Construction et matériaux',true),
  ('ENGI','Engie','FR0010208488','XPAR','Services aux collectivités',true),
  ('EL','EssilorLuxottica','FR0000121667','XPAR','Santé',true),
  ('ERF','Eurofins Scientific','FR0014000MR3','XPAR','Santé',false),
  ('ENX','Euronext','NL0006294274','XPAR','Services financiers',false),
  ('RMS','Hermès International','FR0000052292','XPAR','Produits et services de consommation',true),
  ('KER','Kering','FR0000121485','XPAR','Produits et services de consommation',true),
  ('OR','L''Oréal','FR0000120321','XPAR','Produits et services de consommation',true),
  ('LR','Legrand','FR0010307819','XPAR','Biens et services industriels',true),
  ('MC','LVMH','FR0000121014','XPAR','Produits et services de consommation',true),
  ('ML','Michelin','FR001400AJ45','XPAR','Automobiles et équipementiers',true),
  ('ORA','Orange','FR0000133308','XPAR','Télécommunications',true),
  ('RI','Pernod Ricard','FR0000120693','XPAR','Alimentation, boissons et tabac',true),
  ('PUB','Publicis Groupe','FR0000130577','XPAR','Médias',true),
  ('RNO','Renault','FR0000131906','XPAR','Automobiles et équipementiers',true),
  ('SAF','Safran','FR0000073272','XPAR','Biens et services industriels',true),
  ('SGO','Saint-Gobain','FR0000125007','XPAR','Construction et matériaux',true),
  ('SAN','Sanofi','FR0000120578','XPAR','Santé',true),
  ('SU','Schneider Electric','FR0000121972','XPAR','Biens et services industriels',true),
  ('GLE','Société Générale','FR0000130809','XPAR','Banques',true),
  ('STLAP','Stellantis','NL00150001Q9','XPAR','Automobiles et équipementiers',false),
  ('STMPA','STMicroelectronics','NL0000226223','XPAR','Technologie',false),
  ('HO','Thales','FR0000121329','XPAR','Biens et services industriels',true),
  ('TTE','TotalEnergies','FR0000120271','XPAR','Énergie',true),
  ('URW','Unibail-Rodamco-Westfield','FR0013326246','XPAR','Immobilier',true),
  ('VIE','Veolia Environnement','FR0000124141','XPAR','Services aux collectivités',true),
  ('DG','Vinci','FR0000125486','XPAR','Construction et matériaux',true))
INSERT INTO market.instruments (id, symbol, name, asset_class, sector, quote_currency, status, price_decimals,
  quantity_decimals, lot_size, provider_id, provider_symbol, fictional, metadata, created_at, updated_at)
SELECT gen_random_uuid(), v.symbol, v.name, 'EQUITY', v.sector, 'EUR', 'ACTIVE', 3, 0, 1, 'EURONEXT_EOD', v.isin,
  false, jsonb_build_object('market','FR','isin',v.isin,'mic',v.mic,'group','CAC40','ttf',v.ttf,'pea',true,
    'sectorClassification','ICB (super-secteur)'),
  now(), now()
FROM v WHERE NOT EXISTS (SELECT 1 FROM market.instruments i WHERE i.provider_id = 'EURONEXT_EOD' AND i.provider_symbol = v.isin);
