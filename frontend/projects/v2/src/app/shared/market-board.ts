import type { InstrumentView } from '@pif/core/api/trading-api';

export interface Board {
  /** The session being replayed. */
  session: string | null;
  up: number;
  flat: number;
  down: number;
  best: InstrumentView | null;
  worst: InstrumentView | null;
}

/** How a market's shares stand against the previous close: how many rise and fall, the largest rise and fall. */
export function boardOf(instruments: InstrumentView[], market: string): Board {
  const shares = instruments.filter((i) => i.market === market && i.assetClass === 'EQUITY' && i.changePct !== null);
  const sorted = [...shares].sort((a, b) => (b.changePct as number) - (a.changePct as number));
  const best = sorted[0];
  const worst = sorted[sorted.length - 1];
  return {
    session: shares.find((i) => i.quote?.replayedSession)?.quote?.replayedSession ?? null,
    up: shares.filter((i) => (i.changePct as number) > 0).length,
    flat: shares.filter((i) => i.changePct === 0).length,
    down: shares.filter((i) => (i.changePct as number) < 0).length,
    best: best && (best.changePct as number) > 0 ? best : null,
    worst: worst && (worst.changePct as number) < 0 ? worst : null,
  };
}
