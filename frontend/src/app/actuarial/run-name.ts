import type { SimulationRunSummary } from '../core/api/actuarial-api';

export function runName(run: Pick<SimulationRunSummary, 'label' | 'seed'>): string {
  return run.label ? `« ${run.label} »` : `l'exécution de graine ${run.seed}`;
}
