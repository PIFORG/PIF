import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { Router, RouterLink } from '@angular/router';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type MarketSnapshot,
  type PortfolioSummary,
} from '@pif/core/api/trading-api';
import { describeTradingError, dt } from '@pif/trading/trading-format';
import { MarketGlobeComponent } from './market-globe.component';
import { PLACES, type MarketId } from './places';

/**
 * /trading/marche: choose a country on the globe, the desk opens on its market. An account trades one market
 * only (dinars, euros or dollars), so choosing a country means opening the account held there.
 */
@Component({
  selector: 'mtr-market-choice-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, RouterLink, MarketGlobeComponent],
  templateUrl: './market-choice.page.html',
  styleUrl: './market-choice.page.css',
})
export class MarketChoicePage {
  private readonly router = inject(Router);
  private readonly globe = viewChild.required(MarketGlobeComponent);
  private destroyed = false;

  protected readonly places = PLACES;
  protected readonly dt = dt;
  private readonly portfolios = signal<PortfolioSummary[] | null>(null);
  private readonly closed = signal<NonNullable<MarketSnapshot['closedMarkets']>>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = computed(() => this.portfolios() === null && !this.error());
  /** The country being opened. */
  protected readonly opening = signal<MarketId | null>(null);
  /** The country chosen without any account there. */
  protected readonly missing = signal<MarketId | null>(null);

  protected readonly cards = computed(() =>
    PLACES.map((place) => {
      const accounts = (this.portfolios() ?? []).filter((p) => (p.market ?? 'TN') === place.id);
      const last = rememberedPortfolio();
      return {
        ...place,
        count: accounts.length,
        account: accounts.find((p) => p.id === last) ?? accounts[0] ?? null,
        closure: this.closed().find((c) => c.market === place.id) ?? null,
      };
    }),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    inject(PortfolioApi)
      .list()
      .then(({ portfolios }) => this.portfolios.set(portfolios))
      .catch((err) => this.error.set(describeTradingError(err, "Vos portefeuilles n'ont pas pu être chargés.")));
    inject(MarketApi)
      .instruments()
      .then((m) => this.closed.set(m.closedMarkets ?? []))
      .catch(() => undefined); // the desk itself reports a market that cannot be read
  }

  protected async open(id: MarketId): Promise<void> {
    if (this.opening() || this.loading()) return;
    const account = this.cards().find((c) => c.id === id)?.account;
    this.missing.set(null);
    this.opening.set(id);
    await this.globe().flyTo(id);
    if (this.destroyed) return;
    if (!account) {
      this.opening.set(null);
      if (!this.error()) this.missing.set(id);
      return;
    }
    rememberPortfolio(account.id);
    await this.router.navigateByUrl('/trading');
  }
}
