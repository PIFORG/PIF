-- Account type of a portfolio. CTO: ordinary securities account (compte-titres), any currency. PEA: French plan
-- d'épargne en actions (art. L221-30 s. CMF), in euros only.
ALTER TABLE platform.trading_portfolios ADD COLUMN account_type character varying(3) DEFAULT 'CTO' NOT NULL;
ALTER TABLE platform.trading_portfolios ADD CONSTRAINT trading_portfolios_account_type
    CHECK (account_type IN ('CTO', 'PEA'));
ALTER TABLE platform.trading_portfolios ADD CONSTRAINT trading_portfolios_pea_in_euros
    CHECK (account_type <> 'PEA' OR base_currency = 'EUR');
ALTER TABLE platform.trading_portfolios ADD CONSTRAINT trading_portfolios_currency
    CHECK (base_currency IN ('TND', 'EUR'));
