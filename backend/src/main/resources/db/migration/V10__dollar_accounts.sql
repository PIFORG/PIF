-- Dollar accounts: a portfolio in USD trades the American markets (replayed sessions of the Dow Jones and SPY).
ALTER TABLE platform.trading_portfolios DROP CONSTRAINT trading_portfolios_currency;
ALTER TABLE platform.trading_portfolios ADD CONSTRAINT trading_portfolios_currency
    CHECK (base_currency IN ('TND', 'EUR', 'USD'));
