-- Price impact of each execution on a replayed BVMT share: the relative move of the marginal price its walk through
-- the latent book caused (signed, + for buys). It feeds the portfolio's footprint, which decays per Bucci et al.
-- (2019). NULL for executions without a latent book (fictional instruments, rooms quoting a stored close).
ALTER TABLE platform.trading_executions ADD COLUMN impact_ratio double precision;
