-- European, cash-settled options on SPY held by dollar portfolios (docs/CALIBRATION.md, « Options sur SPY »).
--
-- A contract is its expiry (game day of the American replay and replayed date), its right (C/P) and its strike in
-- thousandths of a dollar; 100 shares per contract. Quantities are signed: + bought, − sold (a short put is secured by
-- cash: strike × 100 per contract stays reserved while it is open).

CREATE TABLE platform.option_positions (
    portfolio_id uuid NOT NULL,
    expiry_day bigint NOT NULL,
    expiry_date date NOT NULL,
    option_right character(1) NOT NULL,
    strike_millimes bigint NOT NULL,
    quantity integer NOT NULL,
    -- premium of the open contracts: paid (> 0) for a long position, received (< 0) for a short one
    cost_millimes bigint NOT NULL,
    opened_at timestamp(3) without time zone NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    CONSTRAINT option_positions_pkey PRIMARY KEY (portfolio_id, expiry_day, option_right, strike_millimes),
    CONSTRAINT option_positions_right CHECK (option_right IN ('C', 'P')),
    CONSTRAINT option_positions_strike_positive CHECK (strike_millimes > 0),
    CONSTRAINT option_positions_quantity_nonzero CHECK (quantity <> 0),
    CONSTRAINT option_positions_portfolio_fkey FOREIGN KEY (portfolio_id)
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE
);

-- Every trade with the market maker, and every settlement at expiry (kind SETTLEMENT, quantity closing the position,
-- price = the payoff per share). The inputs of the model price are kept with the trade.
CREATE TABLE platform.option_trades (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    sequence integer NOT NULL,
    kind character varying(12) NOT NULL,
    contract character varying(24) NOT NULL,
    expiry_day bigint NOT NULL,
    expiry_date date NOT NULL,
    option_right character(1) NOT NULL,
    strike_millimes bigint NOT NULL,
    quantity integer NOT NULL,
    price_millimes bigint NOT NULL,
    premium_millimes bigint NOT NULL,
    fee_millimes bigint NOT NULL,
    sec_fee_millimes bigint NOT NULL,
    realized_pnl_millimes bigint NOT NULL,
    spot_millimes bigint NOT NULL,
    model_price_millimes bigint,
    sigma double precision,
    rate double precision,
    dividend_yield double precision,
    days double precision,
    client_order_id character varying(80),
    executed_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT option_trades_pkey PRIMARY KEY (id),
    CONSTRAINT option_trades_kind CHECK (kind IN ('BUY', 'SELL', 'SETTLEMENT')),
    CONSTRAINT option_trades_right CHECK (option_right IN ('C', 'P')),
    CONSTRAINT option_trades_quantity_nonzero CHECK (quantity <> 0),
    CONSTRAINT option_trades_amounts CHECK (price_millimes >= 0 AND fee_millimes >= 0 AND sec_fee_millimes >= 0),
    CONSTRAINT option_trades_portfolio_fkey FOREIGN KEY (portfolio_id)
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE UNIQUE INDEX option_trades_portfolio_sequence_key ON platform.option_trades (portfolio_id, sequence);
CREATE UNIQUE INDEX option_trades_portfolio_client_order_key ON platform.option_trades (portfolio_id, client_order_id)
    WHERE client_order_id IS NOT NULL;

ALTER TYPE platform.cash_entry_type ADD VALUE 'OPTION_TRADE';
ALTER TYPE platform.cash_entry_type ADD VALUE 'OPTION_SETTLEMENT';
