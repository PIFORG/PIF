import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-dashboard';
import { AuthApi } from '../core/api/auth-api';
import { describeApiError } from '../core/api/errors';
import { LEVEL_LABEL, LearningApi, type LearningProfile } from '../core/api/learning-api';
import { SessionsApi } from '../core/api/sessions-api';
import {
  MarketApi,
  PortfolioApi,
  rememberedPortfolio,
  type EquityHistory,
  type PortfolioAnalytics,
  type PortfolioSummary,
  type WatchlistResponse,
} from '../core/api/trading-api';
import type { AuthSession, DashboardContext, User } from '../core/api/types';
import { AuthService } from '../core/auth/auth.service';
import {
  SAMPLE_CURRENCY,
  SAMPLE_DATA_NOTICE,
  sampleAllocation,
  sampleBenchmarkCurve,
  sampleCash,
  sampleEquityCurve,
  sampleMarketValue,
  samplePositions,
  sampleRisk,
  sampleSummary,
  sampleUnrealised,
  sampleWatchlist,
} from '../core/demo/sample-workspace';
import { describeDevice } from '../core/format/device';
import { formatDateTime, formatMoney, formatNumber, formatPercent } from '../core/format/finance';
import { sectorLabel } from '../trading/trading-format';
import { AccountStatusBadgeComponent } from '../shared/account-status-badge.component';
import { AllocationBarComponent, LineChartComponent, SparklineComponent, type ChartSeries } from '../shared/charts/charts.components';
import { IconComponent, type IconName } from '../shared/icon/icon.component';
import { HeadingActionsSlot, HeadingDescriptionSlot, PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { InstrumentLabelPipe } from '../shared/instrument-label/instrument-label';

export function greetingForHour(date = new Date()): string {
  const hour = date.getHours();
  if (hour < 12) return 'Bonjour';
  if (hour < 18) return 'Bon après-midi';
  return 'Bonsoir';
}

const MODULE_ROUTES: Record<string, { href: string; icon: IconName; blurb: string; label: string }> = {
  portfolio: { href: '/portfolios', icon: 'portfolio', label: 'Portefeuille virtuel', blurb: 'Portefeuilles virtuels, positions et performance.' },
  orders: { href: '/trading', icon: 'trading', label: 'Desk', blurb: 'Ordres simulés et exécutions.' },
  learning: { href: '/learn', icon: 'academy', label: 'Parcours d\'apprentissage', blurb: 'Missions du parcours, profil de compétences et histoires financières.' },
  ai: { href: '/ai', icon: 'ai', label: 'Prévisions de marché', blurb: 'Prévisions apprises sur les vraies séances, jugées sur les années passées.' },
  stress: { href: '/stress-testing', icon: 'bank', label: 'Simuler une crise bancaire', blurb: 'Chocs macro sur un bilan bancaire type — capital et liquidité.' },
  actuarial: { href: '/actuarial', icon: 'actuarial', label: 'Outils actuariels', blurb: 'Fréquence et sévérité des sinistres, perte agrégée et tarification.' },
  admin: { href: '/admin', icon: 'platform', label: 'Administration', blurb: 'Utilisateurs, rôles et journal d\'audit de sécurité.' },
};

const EXPERIENCE_LABEL: Record<User['experienceLevel'], string> = {
  BEGINNER: 'Débutant',
  INTERMEDIATE: 'Intermédiaire',
  ADVANCED: 'Avancé',
};

@Component({
  selector: 'span[mtr-pending-value]',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'db-pendingValue' },
  template: `—<span class="sr-only">pas encore disponible</span>`,
})
export class PendingValueComponent {}

@Component({
  selector: 'mtr-readiness-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  template: `
    <section mtr-panel panelId="readiness" heading="État du compte" description="Données en direct depuis votre compte.">
      <div class="db-progress">
        <div class="db-progressTrack"><span [style.width.%]="(completed() / items().length) * 100"></span></div>
        <span class="num">{{ completed() }} sur {{ items().length }} terminé(s)</span>
      </div>
      <ul class="db-checklist">
        @for (item of items(); track item.title) {
          <li [attr.data-done]="item.done ? 'true' : 'false'">
            <span class="db-checkIcon"><svg mtrIcon [name]="item.done ? 'check' : 'alert'" [size]="14" /></span>
            <span class="db-checkText">
              <strong>{{ item.title }}<span class="sr-only">{{ item.done ? ' — fait' : ' — à faire' }}</span></strong>
              <span>{{ item.detail }}</span>
            </span>
            @if (!item.done) {
              <a [routerLink]="item.href" class="btn btn-secondary btn-sm">{{ item.action }}</a>
            }
          </li>
        }
      </ul>
    </section>
  `,
})
export class ReadinessPanelComponent {
  readonly user = input.required<User>();
  protected readonly items = computed(() => {
    const user = this.user();
    return [
      {
        done: user.emailVerified,
        title: 'Vérifiez votre e-mail',
        detail: user.emailVerified ? `Vérifié · ${user.email}` : 'Requis pour débloquer toutes les capacités du compte.',
        href: '/resend-verification',
        action: 'Renvoyer le lien',
      },
      {
        done: user.mfaEnabled,
        title: 'Activez la vérification en deux étapes',
        detail: user.mfaEnabled ? 'Application d\'authentification activée.' : 'Protégez la connexion avec une application d\'authentification.',
        href: '/settings/security',
        action: 'Configurer',
      },
      {
        done: !!user.preferences,
        title: 'Préférences d\'affichage',
        detail: user.preferences ? `${user.preferences.preferredCurrency} · ${user.preferences.timezone}` : 'Choisissez votre devise et fuseau horaire.',
        href: '/settings/profile',
        action: 'Consulter',
      },
    ];
  });
  protected readonly completed = computed(() => this.items().filter((i) => i.done).length);
}

@Component({
  selector: 'mtr-sessions-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  template: `
    <section mtr-panel panelId="devices" heading="Appareils connectés">
      <a mtrPanelActions routerLink="/settings/sessions" class="btn btn-ghost btn-sm">Gérer</a>
      @if (error()) {
        <div mtr-empty-state tone="error" heading="Sessions indisponibles" [description]="error()"></div>
      } @else if (!sessions()) {
        <div mtr-panel-skeleton [rows]="3"></div>
      } @else if (sessions()!.length === 0) {
        <div mtr-empty-state icon="sessions" heading="Aucune session active"></div>
      } @else {
        <ul class="db-sessionList">
          @for (s of shown(); track s.id) {
            <li>
              <span class="db-sessionIcon"><svg mtrIcon name="sessions" [size]="16" /></span>
              <span class="db-sessionText">
                <strong [attr.title]="s.userAgent ?? null">{{ device(s) }}</strong>
                <span>Dernière activité {{ lastActive(s) }}</span>
              </span>
              @if (s.current) {
                <span class="badge badge-info">Cet appareil</span>
              }
            </li>
          }
          @if (sessions()!.length > 3) {
            <li class="db-sessionMore">+{{ sessions()!.length - 3 }} de plus · <a routerLink="/settings/sessions">tout voir</a></li>
          }
        </ul>
      }
    </section>
  `,
})
export class SessionsPanelComponent {
  readonly sessions = input<AuthSession[] | null>(null);
  readonly error = input<string | null>(null);
  readonly timeZone = input<string | undefined>(undefined);
  protected readonly shown = computed(() => (this.sessions() ?? []).slice(0, 3));

  protected device(session: AuthSession): string {
    return describeDevice(session.deviceLabel, session.userAgent);
  }

  protected lastActive(session: AuthSession): string {
    return formatDateTime(session.lastSeenAt, this.timeZone());
  }
}

@Component({
  selector: 'mtr-learning-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  template: `
    <section mtr-panel panelId="learning" heading="Apprentissage" description="Prochaine mission et compétences.">
      <a mtrPanelActions routerLink="/learn" class="btn btn-ghost btn-sm">Ouvrir</a>
      @if (error()) {
        <div mtr-empty-state tone="error" heading="Progression indisponible" [description]="error()"></div>
      } @else if (profile(); as p) {
        <div class="db-progress">
          <div class="db-progressTrack"><span [style.width.%]="progress()"></span></div>
          <span class="num">{{ missionsPassed() }} sur {{ playableMissions() }} missions réussies</span>
        </div>
        <ul class="db-sessionList">
          @if (active(); as a) {
            <li>
              <span class="db-sessionIcon"><svg mtrIcon name="play" [size]="16" /></span>
              <span class="db-sessionText">
                <strong>{{ a.missionTitle }}</strong>
                <span>En cours · jour {{ a.currentStep }}</span>
              </span>
              <a [routerLink]="'/learn/sessions/' + a.id" class="btn btn-primary btn-sm">Continuer</a>
            </li>
          }
          @for (r of recommendations(); track r.slug) {
            <li>
              <span class="db-sessionIcon"><svg mtrIcon name="academy" [size]="16" /></span>
              <span class="db-sessionText">
                <strong>{{ r.title }}</strong>
                <span>{{ levelLabel[r.level] }} · {{ r.reason }}</span>
              </span>
              <a [routerLink]="'/learn/missions/' + r.slug" class="btn btn-secondary btn-sm">Briefing</a>
            </li>
          }
          <li class="db-sessionMore">Niveau recommandé : {{ levelLabel[p.unlockedLevel] }} · <a routerLink="/stories">Voir une histoire financière</a></li>
        </ul>
      } @else {
        <div mtr-panel-skeleton [rows]="3"></div>
      }
    </section>
  `,
})
export class LearningPanelComponent {
  protected readonly profile = signal<LearningProfile | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly levelLabel = LEVEL_LABEL;
  protected readonly active = computed(() => this.profile()?.activeSessions.find((s) => s.kind === 'MISSION') ?? null);
  protected readonly missionsPassed = computed(() => this.profile()?.stats.missionsPassed ?? 0);
  protected readonly playableMissions = computed(() => this.profile()?.stats.playableMissions ?? 0);
  protected readonly progress = computed(() => (this.playableMissions() ? (this.missionsPassed() / this.playableMissions()) * 100 : 0));
  protected readonly recommendations = computed(() => (this.profile()?.recommendations ?? []).slice(0, this.active() ? 1 : 2));

  constructor() {
    let destroyed = false;
    inject(DestroyRef).onDestroy(() => (destroyed = true));
    inject(LearningApi)
      .profile()
      .then((p) => !destroyed && this.profile.set(p))
      .catch((err) => !destroyed && this.error.set(describeApiError(err, 'Impossible de charger votre progression d\'apprentissage.')));
  }
}

@Component({
  selector: 'mtr-modules-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [NgTemplateOutlet, RouterLink, IconComponent, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  template: `
    <section mtr-panel panelId="modules" heading="Accès rapide" description="Raccourcis vers les espaces de travail de votre compte.">
      @if (error()) {
        <div mtr-empty-state tone="error" heading="Modules indisponibles" [description]="error()"></div>
      } @else if (!context()) {
        <div mtr-panel-skeleton [rows]="4"></div>
      } @else {
        <ul class="db-modules">
          @for (mod of modules(); track mod.id) {
            <li>
              @if (mod.permitted && mod.route) {
                <a [routerLink]="mod.route.href" class="db-module"><ng-container [ngTemplateOutlet]="body" [ngTemplateOutletContext]="{ $implicit: mod }" /></a>
              } @else {
                <div class="db-module" aria-disabled="true" title="Votre rôle n'inclut pas ce module."><ng-container [ngTemplateOutlet]="body" [ngTemplateOutletContext]="{ $implicit: mod }" /></div>
              }
            </li>
          }
        </ul>
      }
    </section>
    <ng-template #body let-mod>
      <span class="db-moduleIcon"><svg mtrIcon [name]="mod.route?.icon ?? 'overview'" [size]="18" /></span>
      <span class="db-moduleText">
        <strong>{{ mod.label }}</strong>
        <span>{{ mod.route?.blurb ?? 'Détails du module bientôt disponibles.' }}</span>
      </span>
      @if (!mod.permitted) {
        <span class="badge badge-muted"><svg mtrIcon name="lock" [size]="12" /> Non autorisé</span>
      } @else if (!mod.available) {
        <span class="badge badge-muted">Aperçu</span>
      }
    </ng-template>
  `,
})
export class ModulesPanelComponent {
  readonly context = input<DashboardContext | null>(null);
  readonly error = input<string | null>(null);
  readonly user = input.required<User>();
  protected readonly modules = computed(() =>
    (this.context()?.modules.filter((m) => m.id !== 'admin' || this.user().role !== 'INVESTOR') ?? []).map((m) => {
      const route = MODULE_ROUTES[m.id] ?? null;
      return {
        ...m,
        label: route?.label ?? m.label,
        route,
      };
    }),
  );
}

/** /dashboard: the investor's home screen. */
@Component({
  selector: 'mtr-dashboard-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [InstrumentLabelPipe, 
    RouterLink,
    IconComponent,
    PageHeadingComponent,
    HeadingActionsSlot,
    HeadingDescriptionSlot,
    ...WORKSPACE_PRIMITIVES,
    AccountStatusBadgeComponent,
    LineChartComponent,
    SparklineComponent,
    AllocationBarComponent,
    PendingValueComponent,
    ReadinessPanelComponent,
    SessionsPanelComponent,
    LearningPanelComponent,
    ModulesPanelComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './dashboard.page.html',
})
export class DashboardPage {
  private readonly auth = inject(AuthService);
  private readonly authApi = inject(AuthApi);
  private readonly sessionsApi = inject(SessionsApi);
  private readonly portfolioApi = inject(PortfolioApi);
  private readonly marketApi = inject(MarketApi);

  protected readonly user = this.auth.user;
  protected readonly context = signal<DashboardContext | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly sessions = signal<AuthSession[] | null>(null);
  protected readonly sessionsError = signal<string | null>(null);
  protected readonly sample = signal(false);
  protected readonly livePortfolio = signal<PortfolioSummary | null>(null);
  protected readonly liveAnalytics = signal<PortfolioAnalytics | null>(null);
  protected readonly liveHistory = signal<EquityHistory | null>(null);
  protected readonly liveWatchlist = signal<WatchlistResponse | null>(null);
  protected readonly liveError = signal<string | null>(null);
  protected readonly liveLoading = signal(true);

  protected readonly greeting = greetingForHour();
  protected readonly experienceLabel = EXPERIENCE_LABEL;
  protected readonly sampleSummaryData = sampleSummary();
  protected readonly sampleRiskData = sampleRisk;
  protected readonly sampleWatchlistData = sampleWatchlist;
  protected readonly sampleAllocationData = sampleAllocation;
  protected readonly samplePositionsData = samplePositions.map((p) => ({
    ...p,
    marketValue: formatMoney(sampleMarketValue(p), SAMPLE_CURRENCY),
    unrealised: sampleUnrealised(p),
  }));
  /** Template aliases: sample mode uses demo constants; live mode uses portfolio analytics when present. */
  protected readonly summary = this.sampleSummaryData;
  protected readonly risk = this.sampleRiskData;
  protected readonly watchlist = this.sampleWatchlistData;
  protected readonly allocation = this.sampleAllocationData;
  protected readonly positions = this.samplePositionsData;
  protected readonly currency = SAMPLE_CURRENCY;
  protected readonly formatNumber = formatNumber;
  protected readonly formatPercent = formatPercent;
  protected readonly sectorLabel = sectorLabel;
  protected readonly hasLivePortfolio = computed(() => !!this.livePortfolio() && !!this.liveAnalytics());
  protected readonly showLive = computed(() => !this.sample() && this.hasLivePortfolio());
  protected readonly equity = computed(() => {
    if (this.sample()) return formatMoney(this.sampleSummaryData.equity, SAMPLE_CURRENCY);
    const a = this.liveAnalytics();
    return a ? formatMoney(a.valuation.equity, a.currency === 'TND' ? 'TND' : a.currency) : null;
  });
  protected readonly cashSample = computed(() => formatMoney(sampleCash(), SAMPLE_CURRENCY));
  protected readonly liveCash = computed(() => {
    const a = this.liveAnalytics();
    if (!a) return null;
    return formatMoney(a.valuation.availableCash ?? a.valuation.cash, a.currency === 'TND' ? 'TND' : a.currency);
  });
  protected readonly liveReturnPct = computed(() => {
    const a = this.liveAnalytics();
    const v = a?.performance.timeWeightedReturn.value;
    return v == null ? null : v;
  });
  protected readonly varValue = computed(() => {
    if (this.sample()) return formatPercent(sampleRisk.var95);
    // the server gives the VaR as an amount in the account's currency (as the risk page shows it), not a fraction
    const a = this.liveAnalytics();
    const v = a?.risk.valueAtRisk95.value;
    if (a == null || v == null) return null;
    const amount = formatMoney(v, a.currency === 'TND' ? 'TND' : a.currency);
    const equity = a.valuation.equity;
    return equity > 0 ? `${amount} (${formatPercent(v / equity, { digits: 1 })})` : amount;
  });
  /** Expected shortfall: an amount in the account's currency, like the VaR. */
  protected readonly esValue = computed(() => {
    const a = this.liveAnalytics();
    const v = a?.risk.expectedShortfall95.value;
    if (a == null || v == null) return null;
    const amount = formatMoney(v, a.currency === 'TND' ? 'TND' : a.currency);
    const equity = a.valuation.equity;
    return equity > 0 ? `${amount} (${formatPercent(v / equity, { digits: 1 })})` : amount;
  });
  protected readonly varHint = computed(() => {
    if (this.sample()) return `Volatilité ${formatPercent(sampleRisk.annualVolatility, { digits: 1 })} · exemple`;
    const vol = this.liveAnalytics()?.risk.realizedVolatilityAnnualized.value;
    return vol == null ? 'VaR historique du portefeuille simulé' : `Volatilité ${formatPercent(vol, { digits: 1 })} · portefeuille`;
  });
  protected readonly varVolatility = computed(() => {
    if (this.sample()) return formatPercent(sampleRisk.annualVolatility, { digits: 1 });
    const vol = this.liveAnalytics()?.risk.realizedVolatilityAnnualized.value;
    return vol == null ? null : formatPercent(vol, { digits: 1 });
  });
  protected readonly varDrawdown = computed(() => {
    if (this.sample()) return formatPercent(sampleRisk.maxDrawdown, { digits: 1 });
    const d = this.liveAnalytics()?.risk.maxDrawdown.value;
    return d == null ? null : formatPercent(d, { digits: 1 });
  });
  protected readonly liveAllocation = computed(() => {
    const a = this.liveAnalytics();
    if (!a) return [];
    return a.allocation.byAssetClass.map((line) => ({
      label: line.label ?? line.name,
      weight: line.weight ?? 0,
    }));
  });
  protected readonly liveWatchRows = computed(() => {
    const w = this.liveWatchlist();
    if (!w) return [];
    return w.items.map((item) => ({
      symbol: item.instrument.symbol,
      name: item.instrument.name,
      last: item.instrument.quote?.mid ?? null,
      change: item.instrument.changePct,
    }));
  });
  protected readonly performanceSeries = computed<ChartSeries[]>(() => {
    if (this.sample()) {
      return [
        { label: "Portefeuille d'exemple", values: sampleEquityCurve.map((p) => p.value), tone: 'brand', area: true },
        { label: 'Indice de référence', values: sampleBenchmarkCurve.map((p) => p.value), tone: 'mauve', dashed: true },
      ];
    }
    const points = this.liveHistory()?.points ?? [];
    if (points.length < 2) return [];
    return [{ label: 'Capitaux propres simulés', values: points.map((p) => p.equity), tone: 'brand', area: true }];
  });
  protected readonly performanceSummary = computed(() => {
    if (this.sample()) {
      return `Données d'exemple. Le portefeuille fictif passe de ${formatMoney(sampleEquityCurve[0].value, SAMPLE_CURRENCY)} à ${formatMoney(this.sampleSummaryData.equity, SAMPLE_CURRENCY)} sur 64 séances, devant un indice de référence fictif.`;
    }
    const points = this.liveHistory()?.points ?? [];
    if (points.length < 2) return 'Courbe absente : créez un portefeuille ou placez des ordres simulés.';
    const cur = this.liveAnalytics()?.currency === 'TND' ? 'TND' : this.liveAnalytics()?.currency ?? 'TND';
    return `Portefeuille simulé de ${formatMoney(points[0].equity, cur)} à ${formatMoney(points[points.length - 1].equity, cur)}.`;
  });
  protected readonly performanceAxis = (v: number) => {
    const cur = this.sample() ? SAMPLE_CURRENCY : this.liveAnalytics()?.currency === 'TND' ? 'TND' : this.liveAnalytics()?.currency ?? 'TND';
    return formatMoney(v, cur, { compact: true });
  };
  protected readonly sessionLabels = computed<[string, string]>(() => {
    if (this.sample()) return ['Séance 1', 'Séance 64'];
    const points = this.liveHistory()?.points ?? [];
    if (points.length < 2) return ['Début', 'Fin'];
    return [points[0].at.slice(0, 10), points[points.length - 1].at.slice(0, 10)];
  });

  protected readonly contextualInsights = computed(() => {
    const ctx = this.context();
    if (!ctx) return [];
    const out: { icon: IconName; title: string; detail: string; href?: string; action?: string }[] = [];
    if (ctx.experienceLevelNotice) {
      out.push({
        icon: 'academy',
        title: 'Niveau d\'expérience',
        detail:
          'Le niveau d\'expérience adapte uniquement le contenu pédagogique. Ce n\'est ni une évaluation d\'adéquation à l\'investissement, ni une certification de trading.',
        href: '/learn',
        action: "Ouvrir le parcours d'apprentissage",
      });
    }
    for (const mod of ctx.modules.filter((m) => m.permitted && !m.available).slice(0, 2)) {
      const route = MODULE_ROUTES[mod.id];
      out.push({
        icon: route?.icon ?? 'overview',
        title: mod.label,
        detail: 'Écran conçu — le moteur de ce module n\'est pas encore connecté.',
        href: route?.href,
        action: route ? 'Aperçu' : undefined,
      });
    }
    if (ctx.requiredActions.includes('ENROLL_MFA_FOR_ADMIN')) {
      out.push({
        icon: 'lock',
        title: 'Sécurité administrateur',
        detail: 'Activez la vérification en deux étapes pour déverrouiller les outils d\'administration.',
        href: '/settings/security',
        action: 'Configurer',
      });
    }
    return out;
  });

  protected readonly readinessPct = computed(() => {
    const user = this.user();
    if (!user) return 0;
    const done = [user.emailVerified, user.mfaEnabled, !!user.preferences].filter(Boolean).length;
    return Math.round((done / 3) * 100);
  });

  protected readonly timeZone = computed(() => this.user()?.preferences?.timezone);
  protected readonly sampleNotice = computed(() => {
    const preferred = this.user()?.preferences?.preferredCurrency;
    const amounts =
      preferred && preferred !== SAMPLE_CURRENCY
        ? `Les montants sont en dinars tunisiens (DT), devise du marché simulé. Ils ne sont pas convertis dans votre devise d'affichage (${preferred}).`
        : 'Les montants sont en dinars tunisiens (DT), devise du marché simulé.';
    return `${SAMPLE_DATA_NOTICE} ${amounts}`;
  });
  protected readonly adminMfaRequired = computed(() => !!this.context()?.requiredActions.includes('ENROLL_MFA_FOR_ADMIN'));
  private readonly contextKey = computed(() => `${this.user()?.role}|${this.user()?.mfaEnabled}`);

  constructor() {
    effect((onCleanup) => {
      this.contextKey();
      let cancelled = false;
      onCleanup(() => (cancelled = true));
      untracked(() =>
        this.authApi
          .fetchDashboardContext()
          .then((ctx) => !cancelled && this.context.set(ctx))
          .catch((err) => !cancelled && this.error.set(describeApiError(err, 'Impossible de charger votre espace de travail.'))),
      );
    });

    let destroyed = false;
    inject(DestroyRef).onDestroy(() => (destroyed = true));
    this.sessionsApi
      .listSessions()
      .then((list) => !destroyed && this.sessions.set(list))
      .catch((err) => !destroyed && this.sessionsError.set(describeApiError(err, 'Impossible de charger vos sessions.')));

    void this.loadLiveWorkspace().finally(() => {
      if (!destroyed) this.liveLoading.set(false);
    });
  }

  private async loadLiveWorkspace(): Promise<void> {
    try {
      const [{ portfolios }, watchlist] = await Promise.all([this.portfolioApi.list(), this.marketApi.watchlist()]);
      this.liveWatchlist.set(watchlist);
      if (!portfolios.length) {
        this.livePortfolio.set(null);
        this.liveAnalytics.set(null);
        this.liveHistory.set(null);
        return;
      }
      const remembered = rememberedPortfolio();
      const selected = portfolios.find((p) => p.id === remembered) ?? portfolios[0];
      const [analytics, history] = await Promise.all([
        this.portfolioApi.analytics(selected.id),
        this.portfolioApi.history(selected.id),
      ]);
      this.livePortfolio.set(selected);
      this.liveAnalytics.set(analytics);
      this.liveHistory.set(history);
    } catch (err) {
      this.liveError.set(describeApiError(err, 'Impossible de charger le portefeuille simulé.'));
    }
  }
}
