import { Pipe, PipeTransform, signal } from '@angular/core';

/**
 * Display label of an instrument. BVMT shares without an official ticker in our data keep their ISIN as symbol
 * (TN0001000108); on screen they show their name (MONOPRIX) instead. The ISIN stays the key for the API and links.
 */
const ISIN = /^[A-Z]{2}[A-Z0-9]{9}[0-9]$/;

const names = signal<ReadonlyMap<string, string>>(new Map());

/** Records instrument names from any API response that lists instruments. */
export function rememberInstrumentNames(list: readonly { symbol: string; name?: string | null }[]): void {
  const known = names();
  if (list.every((i) => !i.name || known.get(i.symbol) === i.name)) return;
  const next = new Map(known);
  for (const i of list) if (i.name) next.set(i.symbol, i.name);
  names.set(next);
}

export function isIsinSymbol(symbol: string | null | undefined): boolean {
  return !!symbol && ISIN.test(symbol);
}

/** The name for an ISIN symbol (from {@code name} or the names seen so far), the symbol otherwise. */
export function instrumentLabel(symbol: string | null | undefined, name?: string | null): string {
  if (!symbol) return '';
  if (!ISIN.test(symbol)) return symbol;
  return name || names().get(symbol) || symbol;
}

/** {{ symbol | instrumentLabel }} or {{ symbol | instrumentLabel: name }}. Not pure: names may arrive later. */
@Pipe({ name: 'instrumentLabel', pure: false })
export class InstrumentLabelPipe implements PipeTransform {
  transform(symbol: string | null | undefined, name?: string | null): string {
    return instrumentLabel(symbol, name);
  }
}

/** {{ symbol | isIsin }}: true when the symbol is an ISIN, i.e. the label already is the name. */
@Pipe({ name: 'isIsin' })
export class IsIsinPipe implements PipeTransform {
  transform(symbol: string | null | undefined): boolean {
    return isIsinSymbol(symbol);
  }
}
