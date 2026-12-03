-- Carnet d'ordres multi-participants (CLOB prix-temps). Additif uniquement : aucune table existante modifiée.
-- A appliquer UNIQUEMENT sur les bases de test (ex. PIF_spring_test). NE PAS appliquer sur PIF sans autorisation.
-- Prix en millimes (entiers). Le reglement cash/positions passe par trading_portfolios / trading_positions
-- (Ledger existant), les ecritures de cash par portfolio_cash_entries.

CREATE TABLE IF NOT EXISTS order_book_orders (
  id                    UUID PRIMARY KEY,
  symbol                VARCHAR(40) NOT NULL,
  user_id               UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  portfolio_id          UUID NOT NULL REFERENCES trading_portfolios(id) ON DELETE CASCADE,
  side                  VARCHAR(4) NOT NULL,
  type                  VARCHAR(8) NOT NULL,
  limit_price_millimes  BIGINT,
  quantity              INTEGER NOT NULL,
  filled_quantity       INTEGER NOT NULL DEFAULT 0,
  status                VARCHAR(10) NOT NULL DEFAULT 'OPEN',
  status_reason         VARCHAR(200),
  created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT order_book_orders_side_chk CHECK (side IN ('BUY', 'SELL')),
  CONSTRAINT order_book_orders_type_chk CHECK (type IN ('MARKET', 'LIMIT')),
  CONSTRAINT order_book_orders_status_chk CHECK (status IN ('OPEN', 'PARTIAL', 'FILLED', 'CANCELLED')),
  CONSTRAINT order_book_orders_qty_chk CHECK (quantity > 0 AND filled_quantity >= 0 AND filled_quantity <= quantity),
  CONSTRAINT order_book_orders_limit_chk CHECK (
    (type = 'LIMIT' AND limit_price_millimes > 0) OR (type = 'MARKET' AND limit_price_millimes IS NULL))
);

-- Price-time priority scan of one side of one symbol's book.
CREATE INDEX IF NOT EXISTS order_book_orders_book_idx
  ON order_book_orders (symbol, side, limit_price_millimes, created_at);
-- A participant's own orders.
CREATE INDEX IF NOT EXISTS order_book_orders_user_idx ON order_book_orders (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS order_book_trades (
  id               UUID PRIMARY KEY,
  symbol           VARCHAR(40) NOT NULL,
  buy_order_id     UUID NOT NULL REFERENCES order_book_orders(id) ON DELETE CASCADE,
  sell_order_id    UUID NOT NULL REFERENCES order_book_orders(id) ON DELETE CASCADE,
  price_millimes   BIGINT NOT NULL,
  quantity         INTEGER NOT NULL,
  executed_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT order_book_trades_price_chk CHECK (price_millimes > 0),
  CONSTRAINT order_book_trades_qty_chk CHECK (quantity > 0)
);

CREATE INDEX IF NOT EXISTS order_book_trades_symbol_idx ON order_book_trades (symbol, executed_at DESC);
