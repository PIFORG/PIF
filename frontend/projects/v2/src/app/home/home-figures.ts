import type { EquityHistory } from '@pif/core/api/trading-api';

type Point = EquityHistory['points'][number];

const gainOf = (p: Point) => p.equity - p.netContributions;

const DAY = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'short', timeZone: 'UTC' });

/** The account's gain at each end of day: its value less the money put in, so that a deposit is never a gain. */
export function gainsByDay(points: Point[]): { label: string; gain: number }[] {
  return points.map((p, i) => ({
    // the end of a day is midnight UTC, which already carries the next day's date
    label: p.current ? 'Maintenant' : i === 0 ? `Ouverture, ${DAY.format(new Date(p.at))}` : `Fin du ${DAY.format(new Date(Date.parse(p.at) - 1))}`,
    gain: gainOf(p),
  }));
}

/**
 * What the account has gained or lost since the last end of day (since it was opened, on its first day), deposits and
 * withdrawals left out. The share is given only when no money moved in between: it would otherwise compare two sums.
 */
export function gainSince(points: Point[]): { amount: number; share: number | null; opening: boolean } | null {
  const now = points[points.length - 1];
  const before = points[points.length - 2];
  if (!now?.current || !before) return null;
  const amount = gainOf(now) - gainOf(before);
  const steady = now.netContributions === before.netContributions;
  return { amount, share: steady && before.equity > 0 ? amount / before.equity : null, opening: points.length === 2 };
}
