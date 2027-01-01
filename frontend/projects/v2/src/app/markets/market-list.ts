import type { InstrumentView, PriceHistory } from '@pif/core/api/trading-api';
import type { MarketId } from '../market-choice/places';

export type ListTab = 'shares' | 'funds' | 'watched';
export type SortKey = 'name' | 'change' | 'spread';
export interface Sort {
  key: SortKey;
  /** 1: smallest first, -1: largest first. */
  way: 1 | -1;
}

const collator = new Intl.Collator('fr', { sensitivity: 'base', numeric: true });
/** Lower case without accents: « energie » finds « Énergie ». */
const plain = (text: string) => text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** What a tab holds: one market's shares or funds, or everything the player follows on the three markets. */
export function listOf(instruments: InstrumentView[], tab: ListTab, market: MarketId, watched: ReadonlySet<string>): InstrumentView[] {
  if (tab === 'watched') return instruments.filter((i) => watched.has(i.symbol));
  return instruments.filter((i) => i.market === market && i.assetClass === (tab === 'funds' ? 'FUND' : 'EQUITY'));
}

export function search(instruments: InstrumentView[], query: string, sector: string | null): InstrumentView[] {
  const text = plain(query.trim());
  return instruments.filter((i) => (sector === null || i.sector === sector) && (!text || [i.name, i.symbol, i.sector].some((v) => plain(v).includes(text))));
}

/** A share without a price stays at the end, whichever way the list is sorted. */
export function sortBy(instruments: InstrumentView[], sort: Sort): InstrumentView[] {
  const value = (i: InstrumentView) => (sort.key === 'change' ? i.changePct : (i.quote?.spreadBps ?? null));
  return [...instruments].sort((a, b) => {
    if (sort.key === 'name') return sort.way * collator.compare(a.name, b.name);
    const x = value(a);
    const y = value(b);
    if (x === null || y === null) return x === y ? collator.compare(a.name, b.name) : x === null ? 1 : -1;
    return sort.way * (x - y) || collator.compare(a.name, b.name);
  });
}

/** One point of the chart per session: named by its distance to now, because the replayed dates are not today's. */
export function sessionLabels(history: PriceHistory): string[] {
  const last = history.points.length - 1;
  if (history.range === '1D') {
    const time = new Intl.DateTimeFormat('fr-FR', { hour: '2-digit', minute: '2-digit' });
    const today = new Date(history.points[last]?.at).toDateString();
    return history.points.map((p, i) => {
      const at = new Date(p.at);
      return i === last ? 'Maintenant' : `${at.toDateString() === today ? '' : 'Hier, '}${time.format(at)}`;
    });
  }
  return history.points.map((_, i) => (i === last ? 'Maintenant' : `Il y a ${last - i} séance${last - i > 1 ? 's' : ''}`));
}
