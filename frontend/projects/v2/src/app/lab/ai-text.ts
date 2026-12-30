import type { AiModelCard } from '@pif/core/api/ai-api';
import { formatNumber } from '@pif/core/format/finance';
import { percent } from '../finboursa/answer-text';

/** The six variables of the models, as AiDataset computes them on the server. */
const VARIABLES: Record<string, { label: string }> = {
  rendement_1j: { label: 'Dernière séance' },
  rendement_5j: { label: 'Cinq dernières séances' },
  volatilite_10j: { label: 'Agitation du titre' },
  momentum_20j: { label: 'Tendance du mois' },
  ecart_moyenne_20j: { label: 'Écart à la moyenne du mois' },
  volume_relatif: { label: 'Volume échangé' },
};

export const variableLabel = (feature: string): string => VARIABLES[feature]?.label ?? feature;

export function variableValue(feature: string, value: number): string {
  if (feature === 'volume_relatif') return `× ${formatNumber(value, 2)}`;
  return feature === 'volatilite_10j' ? percent(value, 2) : signedPercent(value, 2);
}

export function signedPercent(ratio: number, digits = 2): string {
  // a value that rounds to zero has no sign
  const zero = Math.abs(ratio) * 100 < 0.5 * 10 ** -digits;
  return zero ? percent(0, digits) : `${ratio > 0 ? '+' : ''}${percent(ratio, digits)}`;
}

/** A plain number with a true minus sign. */
export function decimal(value: number, digits = 2): string {
  const zero = Math.abs(value) < 0.5 * 10 ** -digits;
  return `${value < 0 && !zero ? '\u2212' : ''}${formatNumber(Math.abs(value), digits)}`;
}

/** A difference between two percentages, in points. */
export function points(ratio: number, digits = 1): string {
  return signedPercent(ratio, digits).replace(/ ?%$/, ' pt');
}

/**
 * A signal counts when its daily rank correlation has t ≥ 3 (Harvey, Liu & Zhu 2016) and the model finds the right
 * direction more often than always answering the more frequent one.
 */
const SIGNIFICANT_T = 3;

export type Verdict = 'unjudged' | 'none' | 'weak' | 'modest';

export function verdictOf(card: AiModelCard): Verdict {
  const test = card.metrics.test;
  if (test.n === 0) return 'unjudged';
  const t = test.icT ?? 0;
  if ((test.r2OutOfSample ?? 0) <= 0 || t < 2) return 'none';
  return t >= SIGNIFICANT_T && (test.hitRate ?? 0) > (test.majorityHitRate ?? 1) ? 'modest' : 'weak';
}

export const VERDICTS: Record<Verdict, { title: string; text: string }> = {
  unjudged: {
    title: 'On ne sait pas encore',
    text: "Ce modèle est le premier de ce marché : aucune année passée ne permet de le juger. Ses prévisions sont montrées, mais rien ne dit qu'elles valent quelque chose.",
  },
  none: {
    title: 'Non, aucun signal',
    text: "Sur les années passées, le modèle ne fait pas mieux qu'une réponse sans calcul. C'est le résultat attendu sur un marché où l'information est vite dans les prix.",
  },
  weak: {
    title: 'Rien de solide',
    text: "Le modèle fait un peu mieux que le hasard, mais l'écart est trop petit pour s'y fier.",
  },
  modest: {
    title: 'Un peu',
    text: "Le signal est faible, mais mesurable sur les années passées. Il reste indicatif : un aller-retour coûte souvent plus que le gain attendu, comme le montre l'agent.",
  },
};
