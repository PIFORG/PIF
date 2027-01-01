-- Currency exchange between a holder's cash accounts (TND, EUR, USD), done by the bank at the BCT average interbank
-- rate of the game day, with the bank's spread and commission (com.pif.api.bank.ForeignExchange).
-- A conversion is two cash movements, one on each account, booked in the same transaction as this record.
ALTER TYPE platform.cash_entry_type ADD VALUE 'FX_CONVERSION';

-- The exchange advice (avis d'opéré de change): what was converted, at which rate, for what cost.
CREATE TABLE platform.fx_conversions (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    from_portfolio_id uuid NOT NULL
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE,
    to_portfolio_id uuid NOT NULL
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE,
    from_currency character varying(3) NOT NULL,
    to_currency character varying(3) NOT NULL,
    debited_millimes bigint NOT NULL,
    commission_millimes bigint NOT NULL,
    credited_millimes bigint NOT NULL,
    mid_rate numeric(18, 10) NOT NULL,
    applied_rate numeric(18, 10) NOT NULL,
    fixing_date date NOT NULL,
    occurred_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone NOT NULL,
    CONSTRAINT fx_conversions_currencies CHECK (from_currency IN ('TND', 'EUR', 'USD')
        AND to_currency IN ('TND', 'EUR', 'USD') AND from_currency <> to_currency),
    CONSTRAINT fx_conversions_accounts CHECK (from_portfolio_id <> to_portfolio_id),
    CONSTRAINT fx_conversions_amounts CHECK (debited_millimes > 0 AND commission_millimes >= 0
        AND credited_millimes > 0 AND commission_millimes < debited_millimes),
    CONSTRAINT fx_conversions_rates CHECK (mid_rate > 0 AND applied_rate > 0 AND applied_rate <= mid_rate)
);
CREATE INDEX fx_conversions_from ON platform.fx_conversions (from_portfolio_id, occurred_at DESC);
CREATE INDEX fx_conversions_to ON platform.fx_conversions (to_portfolio_id, occurred_at DESC);
