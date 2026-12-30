import type { ReplayProgress } from './pro-terminal-chart.component';

export type ChartDataTone = 'close' | 'replay' | 'sim';

export interface ChartDataBadge {
  tone: ChartDataTone;
  label: string;
  detail: string;
}

export interface ChartDataContext {
  /** Replay speed ×N (N recorded sessions per second). */
  speed?: number;
  paused?: boolean;
  /** Instrument market from the API: TN (BVMT), US, INTL… Names where the recorded data comes from. */
  market?: string | null;
  /** ISO date of the last recorded close (CLOSE mode). */
  closeDate?: string | null;
  /** A BTA (asset class BOND) is priced on the official curve of each session, not on its rare trades. */
  assetClass?: string | null;
}

/** YYYY-MM-DD (or full ISO) → JJ/MM/AAAA; empty when absent. */
export function frDate(iso: string | null | undefined): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : '';
}

function realSource(market: string | null | undefined, assetClass?: string | null): string {
  if (assetClass === 'BOND') return 'courbe officielle des BTA';
  if (market === 'TN') return 'données tunisiennes réelles';
  if (market === 'US') return 'données US réelles';
  return 'données réelles';
}

/**
 * The label shown on the chart at all times. Real instruments: "CLÔTURE RÉELLE DU JJ/MM/AAAA" (static recorded
 * closes) or "REJEU HISTORIQUE ×N — données tunisiennes réelles" (the same recorded closes, unrolled faster than real
 * time, with the session date). Fictional instruments: "SIMULÉ". Returns null while the instrument is unknown.
 */
export function describeChartData(
  isReal: boolean | null,
  mode: 'REPLAY' | 'CLOSE',
  progress: ReplayProgress | null,
  ctx: ChartDataContext = {},
): ChartDataBadge | null {
  if (isReal === null) return null;
  if (!isReal) {
    return { tone: 'sim', label: 'SIMULÉ', detail: 'Instrument fictif · prix générés par le simulateur pédagogique' };
  }
  if (mode === 'CLOSE') {
    const day = frDate(ctx.closeDate);
    return {
      tone: 'close',
      label: day ? `CLÔTURE RÉELLE DU ${day}` : 'CLÔTURE RÉELLE',
      detail: `Clôtures journalières enregistrées (${realSource(ctx.market, ctx.assetClass)}) · pas un flux en direct`,
    };
  }
  const label = `REJEU HISTORIQUE ×${ctx.speed ?? 60} — ${realSource(ctx.market, ctx.assetClass)}`;
  if (!progress?.date) {
    return { tone: 'replay', label, detail: 'Chargement des séances enregistrées…' };
  }
  const session = `Séance du ${frDate(progress.date)} · ${progress.shown}/${progress.total}`;
  return {
    tone: 'replay',
    label,
    detail: progress.done
      ? `Fin du rejeu · dernière séance enregistrée : ${frDate(progress.date)}`
      : ctx.paused
        ? `En pause · ${session}`
        : session,
  };
}
