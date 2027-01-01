export type MarketId = 'TN' | 'FR' | 'US';

export interface Place {
  id: MarketId;
  country: string;
  /** Name of the country in the map file. */
  atlasName: string;
  /** The country after "actions" or "négocier": "en Tunisie", "aux États-Unis". */
  at: string;
  currency: string;
  /** The account to open for it, as the portfolios page names it. */
  account: string;
  /** Position of its exchange, in degrees (north and east are positive). */
  lat: number;
  lon: number;
  /** What trades there besides shares, with its page. */
  extra: { label: string; href: string };
}

/** The three replayed markets. On screen a market is always named by its country. */
export const PLACES: Place[] = [
  {
    id: 'TN',
    country: 'Tunisie',
    atlasName: 'Tunisia',
    at: 'en Tunisie',
    currency: 'dinars',
    account: 'TND-CTO',
    lat: 36.81,
    lon: 10.18,
    extra: { label: 'Bons du Trésor (BTA)', href: '/bonds' },
  },
  {
    id: 'FR',
    country: 'France',
    atlasName: 'France',
    at: 'en France',
    currency: 'euros',
    account: 'EUR-CTO',
    lat: 48.86,
    lon: 2.35,
    extra: { label: 'Turbos CAC 40', href: '/turbos' },
  },
  {
    id: 'US',
    country: 'États-Unis',
    atlasName: 'United States of America',
    at: 'aux États-Unis',
    currency: 'dollars',
    account: 'USD-CTO',
    lat: 40.71,
    lon: -74.01,
    extra: { label: 'Options SPY', href: '/options' },
  },
];
