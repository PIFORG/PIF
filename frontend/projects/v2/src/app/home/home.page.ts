import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeApiError } from '@pif/core/api/errors';
import { LearningApi, type LearningProfile } from '@pif/core/api/learning-api';
import {
  MarketApi,
  PortfolioApi,
  rememberPortfolio,
  rememberedPortfolio,
  type EquityHistory,
  type InstrumentView,
  type MarketSnapshot,
  type PortfolioAnalytics,
  type PortfolioSummary,
  type WatchlistResponse,
} from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { formatNumber } from '@pif/core/format/finance';
import { LineChartComponent, type ChartSeries } from '@pif/shared/charts/charts.components';
import { frDate } from '@pif/trading/chart-data-badge';
import { describeTradingError, dt, pct, price, signedDt } from '@pif/trading/trading-format';
import { PLACES } from '../market-choice/places';
import { accountPlace } from '../shared/account-kind';
import { initialsOf } from '../shell/initials';
import { boardOf } from '../shared/market-board';
import { gainSince, gainsByDay } from './home-figures';

interface Detail {
  id: string;
  analytics: PortfolioAnalytics;
  history: EquityHistory;
}

interface Todo {
  title: string;
  href: string;
  action: string;
}

/**
 * /dashboard: what the player should know on arriving. The accounts and their gains, the day of the chosen one, the
 * three markets as they stand, and the next thing to do. Every figure is read from the server, nothing is a sample.
 */
@Component({
  selector: 'mtr-home-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, LineChartComponent],
  templateUrl: './home.page.html',
  styleUrls: ['../shared/accounts.css', './home.page.css'],
})
export class HomePage {
  private readonly portfolioApi = inject(PortfolioApi);
  private readonly marketApi = inject(MarketApi);
  private readonly user = inject(AuthService).user;
  private destroyed = false;

  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly greeting = computed(() => {
    const word = new Date().getHours() < 18 ? 'Bonjour' : 'Bonsoir';
    const name = this.user()?.firstName;
    return name ? `${word}, ${name}` : word;
  });

  protected readonly portfolios = signal<PortfolioSummary[] | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly activeId = signal<string | null>(null);
  protected readonly detail = signal<Detail | null>(null);
  protected readonly detailError = signal<string | null>(null);
  protected readonly market = signal<MarketSnapshot | null>(null);
  protected readonly marketError = signal<string | null>(null);
  protected readonly watched = signal<WatchlistResponse['items']>([]);
  protected readonly learning = signal<LearningProfile | null>(null);
  protected readonly learningError = signal<string | null>(null);

  protected readonly portfolio = computed(() => this.portfolios()?.find((p) => p.id === this.activeId()) ?? null);
  private readonly currency = computed(() => this.portfolio()?.baseCurrency);
  protected readonly amountIn = dt;
  protected readonly signedIn = signedDt;
  protected readonly money = (value: number) => dt(value, this.currency());
  protected readonly signed = (value: number) => signedDt(value, this.currency());
  protected readonly wholeNumber = (value: number) => formatNumber(value, 0);
  protected readonly accountPlace = accountPlace;
  protected readonly price = price;
  protected readonly pct = pct;
  protected readonly frDate = frDate;
  /** The market gives percents (2.11 is +2.11 %), the formatter takes ratios. */
  protected readonly change = (percent: number) => pct(percent / 100, true);

  protected readonly today = computed(() => gainSince(this.detail()?.history.points ?? []));
  protected readonly risk = computed(() => this.detail()?.analytics.risk.valueAtRisk95 ?? null);
  /** Options and turbos are not in the risk figure: said next to it, as on the risk page. */
  protected readonly derivatives = computed(() => (this.detail()?.analytics.valuation.derivativesValue ?? 0) !== 0);

  /** Cash only: no price can move the account. */
  protected readonly idle = computed(() => this.detail()?.analytics.valuation.positionsValue === 0 && !this.derivatives());

  protected readonly chart = computed(() => {
    const days = gainsByDay(this.detail()?.history.points ?? []);
    if (days.length <= 2) return null;
    const last = days[days.length - 1];
    const series: ChartSeries[] = [{ label: 'Gain', values: days.map((d) => d.gain), tone: 'brand', area: true }];
    return {
      series,
      labels: days.map((d) => d.label),
      ends: [days[0].label, last.label] as [string, string],
      summary: `Gain du compte jour après jour, dépôts et retraits exclus : ${this.signed(last.gain)} maintenant.`,
      minSpan: Math.max(1, (this.portfolio()?.equity ?? 0) * 0.01),
    };
  });

  /** The three markets, and whether the player holds an account on each. */
  protected readonly markets = computed(() => {
    const snapshot = this.market();
    if (!snapshot) return [];
    return PLACES.map((place) => ({
      ...place,
      ...boardOf(snapshot.instruments, place.id),
      closure: snapshot.closedMarkets?.find((c) => c.market === place.id) ?? null,
      held: this.accountOn(place.id),
    }));
  });

  protected readonly mission = computed(() => {
    const profile = this.learning();
    if (!profile) return null;
    const running = profile.activeSessions.find((s) => s.kind === 'MISSION');
    if (running) return { title: running.missionTitle, href: `/learn/sessions/${running.id}`, action: 'Continuer' };
    const next = profile.recommendations[0];
    return next ? { title: next.title, href: `/learn/missions/${next.slug}`, action: 'Lire la mission' } : null;
  });

  /** Only what is left to do; the card goes away once everything is done. */
  protected readonly todos = computed<Todo[]>(() => {
    const user = this.user();
    if (!user) return [];
    const out: Todo[] = [];
    if (!user.emailVerified) {
      out.push({ title: 'Confirmez votre adresse e-mail', href: '/resend-verification', action: 'Renvoyer le lien' });
    }
    if (!user.mfaEnabled) {
      out.push({
        title: 'Activez la double vérification',
        href: '/settings/security',
        action: 'Activer',
      });
    }
    return out;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.loadAccounts();
    void this.loadMarkets();
    this.marketApi
      .watchlist()
      .then((w) => this.watched.set(w.items))
      .catch(() => undefined); // an extra: the card stays away when the list cannot be read
    inject(LearningApi)
      .profile()
      .then((p) => this.learning.set(p))
      .catch((err) => this.learningError.set(describeApiError(err, 'Votre parcours ne peut pas être lu pour le moment.')));
  }

  protected async loadAccounts(): Promise<void> {
    this.error.set(null);
    try {
      const { portfolios } = await this.portfolioApi.list();
      if (this.destroyed) return;
      this.portfolios.set(portfolios);
      const last = rememberedPortfolio();
      const first = portfolios.find((p) => p.id === last) ?? portfolios[0];
      if (first) this.choose(first.id);
    } catch (err) {
      this.error.set(describeTradingError(err, "Vos comptes n'ont pas pu être chargés."));
    }
  }

  protected async loadMarkets(): Promise<void> {
    this.marketError.set(null);
    try {
      this.market.set(await this.marketApi.instruments());
    } catch (err) {
      this.marketError.set(describeTradingError(err, "Les marchés n'ont pas pu être lus."));
    }
  }

  protected choose(id: string): void {
    rememberPortfolio(id);
    this.activeId.set(id);
    void this.loadDetail(id);
  }

  /** The day and the risk of one account; an answer that comes after another account was chosen is dropped. */
  protected async loadDetail(id: string): Promise<void> {
    this.detail.set(null);
    this.detailError.set(null);
    try {
      const [analytics, history] = await Promise.all([this.portfolioApi.analytics(id), this.portfolioApi.history(id)]);
      if (!this.destroyed && this.activeId() === id) this.detail.set({ id, analytics, history });
    } catch (err) {
      if (this.activeId() === id) this.detailError.set(describeTradingError(err, "Le détail de ce compte n'a pas pu être chargé."));
    }
  }

  /** The desk opens on the remembered account: following a market's link must bring the account of that market. */
  protected useAccountOn(account: PortfolioSummary): void {
    rememberPortfolio(account.id);
  }

  protected heldOn(share: InstrumentView): PortfolioSummary | null {
    return this.accountOn(share.market ?? 'TN');
  }

  private accountOn(market: string): PortfolioSummary | null {
    const accounts = (this.portfolios() ?? []).filter((p) => (p.market ?? 'TN') === market);
    return accounts.find((p) => p.id === this.activeId()) ?? accounts[0] ?? null;
  }
}
