-- Cash dividends of BVMT shares (terrain), and their payment to portfolios (platform).
--
-- market.market_dividends: one row per detachment. amount_millimes is the gross dividend per share in the prices of
-- that date (before any later free-share attribution). method says how it was established:
--   BVMT_REFERENCE          the BVMT reference price of the ex-date (column OUVERTURE of the 2022-2025 files) is the
--                           previous close minus this amount, as published by S&P Global (stockanalysis.com);
--   BVMT_REFERENCE_SHIFTED  same, on a session 2 to 4 days after the S&P date (the BVMT date is kept);
--   SP_ADJUSTED             S&P amount, adjusted for the free-share attribution it reports after the date (2026: the
--                           files carry the real opening price, not the reference price);
--   SP_ADJUSTED_UNCONFIRMED S&P amount that the reference price does not confirm (attribution the same day).
CREATE TABLE market.market_dividends (
    source_symbol character varying(64) NOT NULL,
    ex_date date NOT NULL,
    amount_millimes bigint NOT NULL,
    method character varying(40) NOT NULL,
    source character varying(200) NOT NULL,
    CONSTRAINT market_dividends_pkey PRIMARY KEY (source_symbol, ex_date),
    CONSTRAINT market_dividends_amount_positive CHECK (amount_millimes > 0)
);

ALTER TYPE platform.cash_entry_type ADD VALUE 'DIVIDEND';

-- Game instant up to which dividends were paid to the portfolio; NULL = since its creation.
ALTER TABLE platform.trading_portfolios ADD COLUMN dividends_through timestamp(3) without time zone;
