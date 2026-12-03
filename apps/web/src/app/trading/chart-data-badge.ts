import type { ReplayProgress } from './pro-terminal-chart.component';

export type ChartDataTone = 'close' | 'replay' | 'sim';

export interface ChartDataBadge {
  tone: ChartDataTone;
  label: string;
  detail: string;
}

/**
 * The label shown on the chart at all times. Real instruments: "CLÔTURE RÉELLE" (static recorded closes) or
 * "REJEU HISTORIQUE ×60" (the same recorded closes, unrolled faster than real time, with the session date).
 * Fictional instruments: "SIMULÉ". Returns null while the instrument is unknown.
 */
export function describeChartData(
  isReal: boolean | null,
  mode: 'REPLAY' | 'CLOSE',
  progress: ReplayProgress | null,
): ChartDataBadge | null {
  if (isReal === null) return null;
  if (!isReal) {
    return { tone: 'sim', label: 'SIMULÉ', detail: 'Instrument fictif · prix générés par le simulateur pédagogique' };
  }
  if (mode === 'CLOSE') {
    return { tone: 'close', label: 'CLÔTURE RÉELLE', detail: 'Clôtures journalières enregistrées · pas un flux en direct' };
  }
  if (!progress?.date) {
    return { tone: 'replay', label: 'REJEU HISTORIQUE ×60', detail: 'Chargement des séances enregistrées…' };
  }
  return {
    tone: 'replay',
    label: 'REJEU HISTORIQUE ×60',
    detail: progress.done
      ? `Fin du rejeu · dernière séance enregistrée : ${progress.date}`
      : `Séance du ${progress.date} · ${progress.shown}/${progress.total}`,
  };
}
