-- BVMT reservation: an execution stopped by a dynamic threshold reserves the share for 10 minutes for this portfolio
-- (Règlement de parquet, art. 8.5.1.1 and annex). NULL when the execution did not cross a threshold.
ALTER TABLE platform.trading_executions ADD COLUMN reserved_until timestamp(3);
