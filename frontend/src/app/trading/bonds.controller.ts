import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import { MarketApi, type BondLine, type BondsPanel } from '../core/api/trading-api';
import { formatNumber } from '../core/format/finance';
import { frDate } from './options.controller';
import { FX_STATUS } from './rule-status';
import { describeTradingError } from './trading-format';

/** Dinars to the millime, French style; a dash when absent. */
export function dt3(value: number | null | undefined): string {
  return value === null || value === undefined ? '\u2014' : `${formatNumber(value, 3)} DT`;
}

/** A number with its digits, or a dash. */
export function num(value: number | null | undefined, digits = 2): string {
  return value === null || value === undefined ? '\u2014' : formatNumber(value, digits);
}

/** Quoted lines first, by maturity; then the others, by maturity. */
export function sortLines(lines: BondLine[]): BondLine[] {
  return [...lines].sort(
    (a, b) => Number(b.quoted) - Number(a.quoted) || a.maturity.localeCompare(b.maturity),
  );
}

/** The BTA lines at the replayed session and the rules of their model, without any display. */
@Directive()
export abstract class BondsController {
  protected readonly api = inject(MarketApi);

  protected readonly panel = signal<BondsPanel | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly lines = computed(() => sortLines(this.panel()?.lines ?? []));
  protected readonly quotedCount = computed(
    () => (this.panel()?.lines ?? []).filter((l) => l.quoted).length,
  );
  protected readonly status = FX_STATUS;
  protected readonly dt3 = dt3;
  protected readonly num = num;

  constructor() {
    void this.load();
    // The replayed session moves on while the page is open: the prices follow it.
    const timer = window.setInterval(() => void this.load(), 60_000);
    inject(DestroyRef).onDestroy(() => window.clearInterval(timer));
  }

  protected date(iso: string | undefined): string {
    return iso ? frDate(iso) : '\u2014';
  }

  private async load(): Promise<void> {
    try {
      this.panel.set(await this.api.bonds());
      this.error.set(null);
    } catch (err) {
      this.error.set(describeTradingError(err, 'Les BTA n\u2019ont pas pu être chargés.'));
    }
  }
}
