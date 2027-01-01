import type { EchoEvidence } from '@pif/core/echo/echo-api';
import { formatNumber } from '@pif/core/format/finance';
import { evidenceValue } from '@pif/echo/echo-format';
import { instrumentLabel } from '@pif/shared/instrument-label/instrument-label';
import { currencyUnit } from '@pif/trading/trading-format';

/** How Finboursa's answers are written on screen: names instead of ISINs, currency signs, French dates. */

const ISIN = /\b[A-Z]{2}[A-Z0-9]{9}[0-9]\b/g;
const CODE = /(\d) (TND|EUR|USD)\b/g;
const DAY = /\b(\d{4})-(\d{2})-(\d{2})\b/g;

/** Also puts in order the answers kept from older conversations. */
export function readable(text: string | null | undefined): string {
  return (text ?? '')
    .replace(ISIN, (isin) => instrumentLabel(isin))
    .replace(CODE, (_, digit: string, code: string) => `${digit} ${currencyUnit(code)}`)
    .replace(DAY, '$3/$2/$1')
    .replace(/(^|[\s(])-(?=\d)/g, '$1\u2212')
    .replace(/ (?=[?!:;»%])/g, '\u00a0'); // French punctuation never starts a line
}

export function amount(value: number, currency?: string | null): string {
  return `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 2)} ${currencyUnit(currency)}`;
}

export function signedAmount(value: number, currency?: string | null): string {
  return `${value > 0 ? '+' : ''}${amount(value, currency)}`;
}

export function percent(ratio: number, digits = 1): string {
  return `${ratio < 0 ? '\u2212' : ''}${formatNumber(Math.abs(ratio) * 100, digits)} %`;
}

const isCurrency = (unit: string | null) => !!unit && /^(TND|EUR|USD)$/.test(unit);
const num = (v: unknown): number | null => (typeof v === 'number' && Number.isFinite(v) ? v : null);

/** A figure of the answer, in words a player reads. Nothing is computed here: only the server's values. */
export function figure(e: EchoEvidence): string {
  const v = e.value;
  if (isCurrency(e.unit) && typeof v === 'number') return num(v) === null ? 'Indisponible' : amount(v, e.unit);
  if (v && typeof v === 'object' && !Array.isArray(v)) {
    const o = v as Record<string, unknown>;
    if ('before' in o && 'after' in o) {
      const side = (x: unknown) => figure({ ...e, value: x ?? null });
      return `${side(o['before'])} → ${side(o['after'])}`;
    }
    if (o['side'] === 'BUY' || o['side'] === 'SELL') {
      const at = o['executedAt'] ?? o['submittedAt'];
      return readable(
        [
          o['side'] === 'BUY' ? 'Achat' : 'Vente',
          `de ${formatNumber(num(o['quantity']) ?? 0, 0)}`,
          o['symbol'] ? instrumentLabel(String(o['symbol'])) : '',
          num(o['price']) === null ? '' : `à ${formatNumber(num(o['price'])!, 3)}`,
          at ? `le ${String(at).slice(0, 10)}` : '',
        ]
          .filter(Boolean)
          .join(' '),
      );
    }
    if ('factor' in o) {
      const c = num(o['contribution']);
      return `${o['factor']}${c === null ? '' : ` (${c > 0 ? '+' : ''}${percent(c)})`}`;
    }
    if ('score' in o && 'key' in o) return `${o['key']} : ${formatNumber(num(o['score']) ?? 0, 0)} / 100`;
    if ('step' in o) return `Étape ${o['step']}`;
  }
  return readable(evidenceValue(e));
}

/** The compared quantities, named in full. */
export const METRICS: Record<string, { label: string; kind: 'amount' | 'ratio' | 'count' | 'score' }> = {
  cash: { label: 'Liquidités', kind: 'amount' },
  equity: { label: 'Valeur du portefeuille', kind: 'amount' },
  largestWeight: { label: 'Poids de la plus grande ligne', kind: 'ratio' },
  effectiveHoldings: { label: 'Positions effectives (1/HHI)', kind: 'count' },
  value: { label: 'Résultat', kind: 'amount' },
  weight: { label: 'Poids', kind: 'ratio' },
  returnPct: { label: 'Performance', kind: 'ratio' },
  annualVol: { label: 'Volatilité annualisée', kind: 'ratio' },
  maxDrawdown: { label: 'Baisse maximale', kind: 'ratio' },
  score: { label: 'Score', kind: 'score' },
};

export function metric(key: string, value: number, currency?: string | null): string {
  switch (METRICS[key]?.kind) {
    case 'amount':
      return amount(value, currency);
    case 'ratio':
      return percent(value);
    case 'score':
      return `${formatNumber(value, 0)} / 100`;
    default:
      return formatNumber(value, 1);
  }
}

/** Asked by the device, or by the account (Paramètres, Profil). */
export function reducedMotion(): boolean {
  if (typeof window === 'undefined') return false;
  return document.documentElement.dataset['reduceMotion'] === 'true' || !!window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
}
