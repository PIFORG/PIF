import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import { MarketApi, type InstrumentView, type MarketSnapshot } from '../../core/api/trading-api';
import { describeApiError } from '../../core/api/errors';

export interface PulseItem {
  symbol: string;
  label: string;
  mid: number | null;
  changePct: number | null;
  decimals: number;
  currency: string;
}

/** The scrolling prices: which shares, when they are read again, when the scroll stops. Each front has its own template. */
@Directive()
export abstract class MarketPulseController {
  private readonly api = inject(MarketApi);
  private destroyed = false;
  private userPaused = false;

  protected readonly items = signal<PulseItem[]>([]);
  protected readonly asOf = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly paused = signal(false);
  protected readonly reduceMotion = signal(false);
  protected readonly historicalCount = signal(0);
  protected readonly sourceLabel = computed(() => 'Marché');
  protected readonly sourceTitle = computed(() =>
    this.historicalCount() > 0
      ? 'Cotations de la base (dernières clôtures) — pas un cours en direct.'
      : 'Cotations pédagogiques du serveur de simulation.',
  );

  protected readonly asOfLabel = computed(() => {
    const raw = this.asOf();
    if (!raw) return '';
    try {
      return new Intl.DateTimeFormat('fr-FR', {
        hour: '2-digit',
        minute: '2-digit',
        second: '2-digit',
        hour12: false,
      }).format(new Date(raw));
    } catch {
      return raw;
    }
  });

  constructor() {
    const destroyRef = inject(DestroyRef);
    destroyRef.onDestroy(() => (this.destroyed = true));

    try {
      const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
      this.reduceMotion.set(mq.matches);
      const onMq = () => this.reduceMotion.set(mq.matches);
      mq.addEventListener('change', onMq);
      destroyRef.onDestroy(() => mq.removeEventListener('change', onMq));
    } catch {
      // Media query unavailable.
    }

    void this.refresh();
    const timer = window.setInterval(() => void this.refresh(), 60_000);
    destroyRef.onDestroy(() => window.clearInterval(timer));
  }

  protected formatMid(item: PulseItem): string {
    if (item.mid === null) return '—';
    return item.mid.toLocaleString('fr-FR', {
      minimumFractionDigits: Math.min(2, item.decimals),
      maximumFractionDigits: item.decimals,
    });
  }

  protected togglePause(): void {
    this.userPaused = !this.userPaused;
    this.paused.set(this.userPaused);
  }

  protected onHoverLeave(): void {
    if (!this.userPaused) this.paused.set(false);
  }

  protected onFocusOut(event: FocusEvent): void {
    const root = event.currentTarget as HTMLElement;
    const next = event.relatedTarget as Node | null;
    if (!next || !root.contains(next)) {
      if (!this.userPaused) this.paused.set(false);
    }
  }

  private async refresh(): Promise<void> {
    try {
      const snap = await this.api.instruments();
      if (this.destroyed) return;
      const historical = snap.instruments.filter(
        (i) => !i.fictional && (i.dataKind === 'HISTORICAL' || !!i.quote),
      );
      this.historicalCount.set(historical.filter((i) => !!i.quote).length);
      this.items.set(this.toItems(snap));
      this.asOf.set(snap.asOf);
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Cotations indisponibles.'));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }

  private toItems(snap: MarketSnapshot): PulseItem[] {
    const withQuote = snap.instruments.filter(
      (i) => (i.quote || i.changePct !== null) && (i.quote?.mid === undefined || i.quote?.mid === null || i.quote.mid > 0),
    );
    // Prefer Tunisian / TND names so the tape reads in a French local-market context.
    const tn = withQuote.filter(
      (i) => i.market === 'TN' || i.currency === 'TND' || (!i.fictional && i.dataKind === 'HISTORICAL' && i.currency === 'TND'),
    );
    const historical = withQuote.filter((i) => !i.fictional || i.dataKind === 'HISTORICAL');
    const pool = tn.length >= 8 ? tn : historical.length >= 8 ? historical : withQuote;
    // Prefer credible session moves; fall back to price-bearing quotes if few remain.
    const credible = pool.filter((i) => i.changePct !== null && Math.abs(i.changePct) <= 40);
    const rankedSource = credible.length >= 8 ? credible : pool.filter((i) => i.quote?.mid);
    const ranked = [...rankedSource].sort((a, b) => Math.abs(b.changePct ?? 0) - Math.abs(a.changePct ?? 0));
    const ordered = ranked.length ? ranked : snap.instruments;
    return ordered.slice(0, 28).map((i) => this.mapInstrument(i));
  }

  private mapInstrument(i: InstrumentView): PulseItem {
    return {
      symbol: frenchTapeSymbol(i),
      label: shortLabel(i),
      mid: i.quote?.mid ?? null,
      changePct: i.changePct,
      decimals: i.priceDecimals || 2,
      currency: i.currency,
    };
  }
}

/** Affiche un libellé lisible (nom) plutôt qu'un ISIN / code technique. */
function frenchTapeSymbol(i: InstrumentView): string {
  const sym = i.symbol?.trim() ?? '';
  const name = i.name?.trim() ?? '';
  const looksIsin = /^[A-Z]{2}[A-Z0-9]{9,}$/i.test(sym) || sym.length > 10;
  if (looksIsin && name) {
    const short = name.replace(/\s*\(.*?\)\s*/g, ' ').trim().split(/\s+/)[0];
    return short || name.slice(0, 12);
  }
  return sym || name;
}

function shortLabel(i: InstrumentView): string {
  if (i.assetClass === 'FX') return 'EUR/TND';
  if (i.assetClass === 'COMMODITY') return i.name.length > 22 ? i.symbol : i.name;
  return i.name.length > 18 ? i.symbol : i.name;
}
