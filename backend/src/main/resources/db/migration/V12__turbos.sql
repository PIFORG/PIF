-- Turbos infinis BEST on the CAC 40 held by euro portfolios (docs/CALIBRATION.md, « Turbos sur le CAC 40 »).
--
-- A product is its side (C call, P put), the game day of its issue (and the replayed date) and its initial strike in
-- thousandths of a point, on the issuer's 5-point grid; its strike then moves each session with the financing cost and
-- the index's dividends, a pure function of these three. Parity 100 turbos per point; long positions only.

CREATE TABLE platform.turbo_positions (
    portfolio_id uuid NOT NULL,
    product character varying(24) NOT NULL,
    side character(1) NOT NULL,
    issue_day bigint NOT NULL,
    issue_date date NOT NULL,
    initial_strike_millimes bigint NOT NULL,
    quantity integer NOT NULL,
    -- what the open turbos cost, at their average price (fees apart)
    cost_millimes bigint NOT NULL,
    -- last 10 % threshold of loss notified (article 62 § 2 of Delegated Regulation (EU) 2017/565), 0 to 10
    alerted_threshold integer NOT NULL DEFAULT 0,
    opened_at timestamp(3) without time zone NOT NULL,
    updated_at timestamp(3) without time zone NOT NULL,
    CONSTRAINT turbo_positions_pkey PRIMARY KEY (portfolio_id, product),
    CONSTRAINT turbo_positions_side CHECK (side IN ('C', 'P')),
    CONSTRAINT turbo_positions_strike_positive CHECK (initial_strike_millimes > 0),
    CONSTRAINT turbo_positions_quantity_positive CHECK (quantity > 0 AND cost_millimes >= 0),
    CONSTRAINT turbo_positions_alerted CHECK (alerted_threshold BETWEEN 0 AND 10),
    CONSTRAINT turbo_positions_portfolio_fkey FOREIGN KEY (portfolio_id)
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE
);

-- Every trade with the issuer (bought at the ask, sold at the bid) and every knock-out (kind KNOCK_OUT, at 0).
-- Quantities are signed: + bought, − sold or knocked out. The index and strike of the moment are kept with it.
CREATE TABLE platform.turbo_trades (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    sequence integer NOT NULL,
    kind character varying(12) NOT NULL,
    product character varying(24) NOT NULL,
    side character(1) NOT NULL,
    issue_day bigint NOT NULL,
    issue_date date NOT NULL,
    initial_strike_millimes bigint NOT NULL,
    quantity integer NOT NULL,
    price_millimes bigint NOT NULL,
    amount_millimes bigint NOT NULL,
    fee_millimes bigint NOT NULL,
    realized_pnl_millimes bigint NOT NULL,
    index_millimes bigint NOT NULL,
    strike_millimes bigint NOT NULL,
    gap_millimes bigint,
    financing_rate double precision,
    client_order_id character varying(80),
    executed_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT turbo_trades_pkey PRIMARY KEY (id),
    CONSTRAINT turbo_trades_kind CHECK (kind IN ('BUY', 'SELL', 'KNOCK_OUT')),
    CONSTRAINT turbo_trades_side CHECK (side IN ('C', 'P')),
    CONSTRAINT turbo_trades_quantity_nonzero CHECK (quantity <> 0),
    CONSTRAINT turbo_trades_amounts CHECK (price_millimes >= 0 AND amount_millimes >= 0 AND fee_millimes >= 0),
    CONSTRAINT turbo_trades_portfolio_fkey FOREIGN KEY (portfolio_id)
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE UNIQUE INDEX turbo_trades_portfolio_sequence_key ON platform.turbo_trades (portfolio_id, sequence);
CREATE UNIQUE INDEX turbo_trades_portfolio_client_order_key ON platform.turbo_trades (portfolio_id, client_order_id)
    WHERE client_order_id IS NOT NULL;

-- The notices of article 62 § 2: a position's value per turbo fell by a multiple of 10 % of its initial value.
CREATE TABLE platform.turbo_alerts (
    id uuid NOT NULL,
    portfolio_id uuid NOT NULL,
    product character varying(24) NOT NULL,
    threshold integer NOT NULL,
    initial_millimes bigint NOT NULL,
    value_millimes bigint NOT NULL,
    index_millimes bigint NOT NULL,
    crossed_at timestamp(3) without time zone NOT NULL,
    created_at timestamp(3) without time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT turbo_alerts_pkey PRIMARY KEY (id),
    CONSTRAINT turbo_alerts_threshold CHECK (threshold BETWEEN 1 AND 10),
    CONSTRAINT turbo_alerts_portfolio_fkey FOREIGN KEY (portfolio_id)
        REFERENCES platform.trading_portfolios(id) ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE INDEX turbo_alerts_portfolio_idx ON platform.turbo_alerts (portfolio_id, crossed_at);

ALTER TYPE platform.cash_entry_type ADD VALUE 'TURBO_TRADE';
