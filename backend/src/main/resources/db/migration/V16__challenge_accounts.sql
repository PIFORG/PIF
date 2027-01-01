-- A challenge score is read by the server from a dedicated account, never typed by the player. Each entry points to
-- the account the server opened when the player joined.
ALTER TABLE platform.platform_challenge_entries
  ADD COLUMN account_id uuid REFERENCES platform.trading_portfolios(id) ON DELETE SET NULL;
