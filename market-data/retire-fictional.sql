-- Suspend the seven teaching tickers of the first version (provider pif-simulated-v1): the game replays real sessions.
-- Idempotent: only rows still ACTIVE are touched. Backup taken before: backups/pif_market_20261224_165202_*.dump
UPDATE market.instruments
SET status = 'HALTED',
    metadata = coalesce(metadata, '{}'::jsonb)
      || jsonb_build_object('tradable', false,
                            'retired', 'Ancien titre fictif, suspendu le 24/12/2026 : le jeu rejoue des séances réelles.')
WHERE provider_id = 'pif-simulated-v1' AND status = 'ACTIVE';
