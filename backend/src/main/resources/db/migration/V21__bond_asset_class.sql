-- Obligations : une classe à part, avec ses règles (prix pied de coupon en % du nominal, coupon couru, rendement).
-- Les lignes de l'historique CMF (groupe de cotation 21) étaient rangées en EQUITY ; elles sont reclassées par
-- market-data/bonds/catalogue-bonds.sql.
ALTER TYPE market.instrument_asset_class ADD VALUE IF NOT EXISTS 'BOND';
