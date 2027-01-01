import type { CashEntryView } from '../core/api/trading-api';
import { instrumentLabel } from '../shared/instrument-label/instrument-label';
import { describeApiError, hasErrorCode } from '../core/api/errors';
import { formatNumber, formatPercent } from '../core/format/finance';

/*
 * Trading formatting: amounts are exact to the thousandth (the millime of the dinar, the thousandth of the euro), so
 * they always show 3 decimals, followed by the portfolio's currency (DT for a dinar account, € for a euro account,
 * $ for a dollar account).
 */

export function currencyUnit(currency?: string | null): string {
  return currency === 'EUR' ? '€' : currency === 'USD' ? '$' : 'DT';
}

export function dt(value: number, currency?: string | null): string {
  return `${value < 0 ? '\u2212' : ''}${formatNumber(Math.abs(value), 3)} ${currencyUnit(currency)}`;
}

export function signedDt(value: number, currency?: string | null): string {
  if (value > 0) return `+${dt(value, currency)}`;
  return dt(value, currency);
}

export function price(value: number | null | undefined): string {
  return value === null || value === undefined ? '\u2014' : formatNumber(value, 3);
}

export function pct(value: number | null | undefined, signed = false): string {
  return value === null || value === undefined ? '\u2014' : formatPercent(value, { signed });
}

export function units(value: number): string {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(value);
}

export function shortTime(iso: string): string {
  return new Intl.DateTimeFormat('fr-FR', { hour: '2-digit', minute: '2-digit', second: '2-digit' }).format(new Date(iso));
}

export function dateTime(iso: string): string {
  return new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
}

const SECTOR_LABEL: Record<string, string> = {
  Banking: 'Secteur bancaire',
  Utilities: 'Services aux collectivités',
  'Fixed income': 'Obligations',
  Technology: 'Technologies',
  Telecom: 'Télécoms',
  'Consumer staples': 'Biens de consommation de base',
  Materials: 'Matériaux',
  Energy: 'Énergie',
  Currencies: 'Devises',
  Equity: 'Actions',
};

/** Libellé d'affichage. Les identifiants (secteurs, classes) restent inchangés. */
export function sectorLabel(sector: string): string {
  return SECTOR_LABEL[sector] ?? sector;
}

const ASSET_CLASS_LABEL: Record<string, string> = {
  EQUITY: 'Action',
  FUND: 'Fonds',
  BOND: 'Obligation',
  COMMODITY: 'Matière première',
  FX: 'Devise',
};

const ASSET_CLASS_LABEL_PLURAL: Record<string, string> = {
  EQUITY: 'Actions',
  FUND: 'Fonds',
  BOND: 'Obligations',
  COMMODITY: 'Matières premières',
  FX: 'Devises',
};

/** Libellé français d'une classe d'actif (singulier, pour une ligne instrument). */
export function assetClassLabel(assetClass: string): string {
  return ASSET_CLASS_LABEL[assetClass] ?? assetClass;
}

/** Libellé français pluriel (filtres, frais). */
export function assetClassLabelPlural(assetClass: string): string {
  return ASSET_CLASS_LABEL_PLURAL[assetClass] ?? assetClass;
}

/** What each movement of the cash account is. */
export const ENTRY_LABEL: Record<CashEntryView['type'], string> = {
  DEPOSIT: 'Dépôt',
  WITHDRAWAL: 'Retrait',
  BUY: 'Achat',
  SELL: 'Vente',
  DIVIDEND: 'Dividende ou coupon',
  TAX_REFUND: 'Remboursement de taxe',
  OPTION_TRADE: 'Option',
  OPTION_SETTLEMENT: 'Échéance d’option',
  TURBO_TRADE: 'Turbo',
  FX_CONVERSION: 'Change de devises',
};

/**
 * A movement as the server wrote it, with the share's name for its ISIN and the first entries' English put in French.
 * Those first entries all said « DT », even on an account in euros: with the account's currency, the right unit is
 * shown. The line itself is sealed and never rewritten.
 */
export function movementText(description: string, currency?: string | null): string {
  const text = currency ? description.replace(/^((?:Bought|Sold) .+) DT$/, (_, line: string) => `${line} ${currencyUnit(currency)}`) : description;
  return text
    .replace('(détachement BVMT du ', '(détachement du ') // entries written before markets were named by country
    .replace(/^(Bought|Sold) (\S+) (\S+) at (?=\d)/, (_, verb: string, quantity: string, symbol: string) =>
      `${verb === 'Bought' ? 'Achat' : 'Vente'} de ${quantity} ${symbol} à `)
    .replace(/\b(\d{1,3}(?:,\d{3})+|\d+)\.(\d+)\b/g, (_, whole: string, decimals: string) => `${whole.replaceAll(',', '\u202f')},${decimals}`)
    .replace(/(\d) x (?=\d)/g, '$1 × ')
    .replace(/\b[A-Z]{2}[A-Z0-9]{9}\d\b/g, (isin) => instrumentLabel(isin));
}

/** Explains a failed request in plain language; maps the "database migration not applied" case explicitly. */
export function describeTradingError(error: unknown, fallback: string): string {
  if (hasErrorCode(error, 'DATABASE_SCHEMA_OUTDATED')) {
    return "Le trading virtuel n'est pas encore activé sur ce serveur : la migration de la base de données n'a pas été appliquée.";
  }
  return describeApiError(error, fallback);
}
