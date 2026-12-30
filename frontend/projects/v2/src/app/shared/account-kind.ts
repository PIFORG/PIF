import type { PortfolioSummary } from '@pif/core/api/trading-api';

/** The market an account trades on, from its currency. */
export function accountPlace(p: PortfolioSummary): string {
  return p.baseCurrency === 'EUR' ? 'France' : p.baseCurrency === 'USD' ? 'États-Unis' : 'Tunisie';
}

/** What an account is, in a few words: its French tax wrapper and its market. */
export function accountKind(p: PortfolioSummary): string {
  return `${p.accountType === 'PEA' ? 'PEA' : 'Compte-titres'} · ${accountPlace(p)}`;
}
