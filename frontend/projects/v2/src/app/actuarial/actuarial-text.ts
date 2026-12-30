import { percent } from '../finboursa/answer-text';
import { decimal } from '../lab/ai-text';

export { decimal };

const DASH = '\u2014';

/** Dinars; whole ones unless digits are asked for. */
export function dt(value: number | null | undefined, digits = 0): string {
  return value === null || value === undefined ? DASH : `${decimal(value, digits)}\u00a0DT`;
}

/** Dinars for a chart axis: « 1,25 M DT » above a million. */
export function dtShort(value: number): string {
  return Math.abs(value) >= 1e6 ? `${decimal(value / 1e6, 2)}\u00a0M\u00a0DT` : dt(value);
}

export function signedDt(value: number, digits = 0): string {
  return `${value > 0 ? '+' : ''}${dt(value, digits)}`;
}

export function rate(value: number | null | undefined, digits = 1): string {
  return value === null || value === undefined ? DASH : percent(value, digits);
}

/** A probability: a tiny one is given as a bound, never rounded to « 0,00 % ». */
export function chance(value: number | null | undefined, digits = 2): string {
  if (value === null || value === undefined) return DASH;
  if (value > 0 && value < 0.0001) return '< 0,01 %';
  if (value < 1 && value > 0.9999) return '> 99,99 %';
  return percent(value, digits);
}

/** « 1 année sur 8 »: how often something of this probability happens. */
export function oneIn(probability: number, unit: string): string {
  if (probability <= 0) return 'jamais';
  if (probability >= 0.5) return `${decimal(probability * 100, 0)}\u00a0${unit}s sur 100`;
  return `1\u00a0${unit} sur ${decimal(1 / probability, 0)}`;
}

export function shortDate(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-FR');
}
