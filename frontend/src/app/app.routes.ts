import type { Routes } from '@angular/router';
import { accountsGuard, adminGuard, adminHomeGuard, auditGuard } from './core/auth/guards';
import { NotFoundPage } from './core/not-found/not-found.page';
import { FocusLayoutComponent } from './layout/focus-layout.component';
import { WorkspaceLayoutComponent } from './layout/workspace-layout.component';
import { onboardingGuard } from './onboarding/onboarding.guard';
import { PREVIEW_MODULE_ROUTES } from './modules/module-preview-routes';
import { pageStyles } from './core/styles/page-styles';
import { SettingsLayoutComponent } from './settings/settings-layout.component';

export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./auth/login/login.page').then((m) => m.LoginPage),
  },
  {
    path: 'register',
    loadComponent: () => import('./auth/register/register.page').then((m) => m.RegisterPage),
  },
  {
    path: 'verify-email',
    loadComponent: () =>
      import('./auth/verify-email/verify-email.page').then((m) => m.VerifyEmailPage),
  },
  {
    path: 'resend-verification',
    loadComponent: () =>
      import('./auth/resend-verification/resend-verification.page').then(
        (m) => m.ResendVerificationPage,
      ),
  },
  {
    path: 'forgot-password',
    loadComponent: () =>
      import('./auth/forgot-password/forgot-password.page').then((m) => m.ForgotPasswordPage),
  },
  {
    path: 'reset-password',
    loadComponent: () =>
      import('./auth/reset-password/reset-password.page').then((m) => m.ResetPasswordPage),
  },
  {
    path: 'confirm-email-change',
    loadComponent: () =>
      import('./auth/confirm-email-change/confirm-email-change.page').then(
        (m) => m.ConfirmEmailChangePage,
      ),
  },
  {
    path: 'unauthorized',
    loadComponent: () =>
      import('./auth/unauthorized/unauthorized.page').then((m) => m.UnauthorizedPage),
  },
  {
    path: '',
    pathMatch: 'full',
    canActivate: [pageStyles('marketing')],
    loadComponent: () => import('./marketing/landing.page').then((m) => m.LandingPage),
  },
  {
    path: 'admin',
    loadComponent: () =>
      import('./admin/admin-layout.component').then((m) => m.AdminLayoutComponent),
    canActivate: [adminGuard],
    canActivateChild: [adminGuard],
    children: [
      {
        path: '',
        pathMatch: 'full',
        canActivate: [adminHomeGuard],
        loadComponent: () =>
          import('./admin/overview/admin-overview.page').then((m) => m.AdminOverviewPage),
      },
      {
        path: 'platform',
        loadComponent: () =>
          import('./admin/platform/admin-platform.page').then((m) => m.AdminPlatformPage),
      },
      {
        path: 'users',
        canActivate: [accountsGuard],
        loadComponent: () => import('./admin/users/admin-users.page').then((m) => m.AdminUsersPage),
      },
      {
        path: 'users/:id',
        canActivate: [accountsGuard],
        loadComponent: () =>
          import('./admin/user-detail/admin-user-detail.page').then((m) => m.AdminUserDetailPage),
      },
      {
        path: 'audit',
        canActivate: [auditGuard],
        loadComponent: () => import('./admin/audit/admin-audit.page').then((m) => m.AdminAuditPage),
      },
    ],
  },
  {
    path: 'onboarding',
    component: FocusLayoutComponent,
    children: [
      {
        path: '',
        loadComponent: () => import('./onboarding/onboarding.page').then((m) => m.OnboardingPage),
      },
    ],
  },
  {
    path: '',
    component: WorkspaceLayoutComponent,
    children: [
      {
        path: 'dashboard',
        canActivate: [onboardingGuard],
        loadComponent: () => import('./dashboard/dashboard.page').then((m) => m.DashboardPage),
      },
      {
        path: 'markets',
        loadComponent: () => import('./trading/markets.page').then((m) => m.MarketsPage),
      },
      {
        path: 'markets/rules',
        loadComponent: () => import('./trading/market-rules.page').then((m) => m.MarketRulesPage),
      },
      {
        path: 'trading',
        loadComponent: () => import('./trading/trading-desk.page').then((m) => m.TradingDeskPage),
      },
      {
        path: 'portfolios',
        loadComponent: () => import('./trading/portfolios.page').then((m) => m.PortfoliosPage),
      },
      {
        path: 'options',
        loadComponent: () => import('./trading/options.page').then((m) => m.OptionsPage),
      },
      {
        path: 'turbos',
        loadComponent: () => import('./trading/turbos.page').then((m) => m.TurbosPage),
      },
      {
        path: 'bonds',
        loadComponent: () => import('./trading/bonds.page').then((m) => m.BondsPage),
      },
      { path: 'bank', loadComponent: () => import('./trading/bank.page').then((m) => m.BankPage) },
      {
        path: 'risk',
        loadComponent: () => import('./risk/risk-analytics.page').then((m) => m.RiskAnalyticsPage),
      },
      {
        path: 'backtesting',
        loadComponent: () =>
          import('./backtesting/backtesting.page').then((m) => m.BacktestingPage),
      },
      {
        path: 'strategies',
        loadComponent: () => import('./backtesting/strategies.page').then((m) => m.StrategiesPage),
      },
      {
        path: 'learn',
        canActivate: [pageStyles('learning')],
        loadComponent: () => import('./learning/learning-hub.page').then((m) => m.LearningHubPage),
      },
      {
        path: 'learn/missions/:slug',
        canActivate: [pageStyles('learning')],
        loadComponent: () =>
          import('./learning/mission-briefing.page').then((m) => m.MissionBriefingPage),
      },
      {
        path: 'learn/sessions/:id',
        canActivate: [pageStyles('learning')],
        loadComponent: () =>
          import('./learning/mission-player.page').then((m) => m.MissionPlayerPage),
      },
      {
        path: 'learn/sessions/:id/review',
        canActivate: [pageStyles('learning')],
        loadComponent: () =>
          import('./learning/session-review.page').then((m) => m.SessionReviewPage),
      },
      {
        path: 'stories',
        canActivate: [pageStyles('stories')],
        loadComponent: () => import('./stories/story-feed.page').then((m) => m.StoryFeedPage),
      },
      {
        path: 'actuarial',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/actuarial-overview.page').then((m) => m.ActuarialOverviewPage),
      },
      {
        path: 'actuarial/pricing',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/pricing-studio.page').then((m) => m.PricingStudioPage),
      },
      {
        path: 'actuarial/monte-carlo',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/monte-carlo-lab.page').then((m) => m.MonteCarloLabPage),
      },
      {
        path: 'actuarial/reserving',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/reserving-studio.page').then((m) => m.ReservingStudioPage),
      },
      {
        path: 'actuarial/capital',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/capital-studio.page').then((m) => m.CapitalStudioPage),
      },
      {
        path: 'actuarial/integrity',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/market-integrity.page').then((m) => m.MarketIntegrityPage),
      },
      {
        path: 'actuarial/news',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () =>
          import('./actuarial/news-reaction.page').then((m) => m.NewsReactionPage),
      },
      {
        path: 'actuarial/alm',
        canActivate: [pageStyles('actuarial')],
        loadComponent: () => import('./actuarial/alm-studio.page').then((m) => m.AlmStudioPage),
      },
      {
        path: 'stress-testing',
        canActivate: [pageStyles('stress')],
        loadComponent: () =>
          import('./stress/stress-testing.page').then((m) => m.StressTestingPage),
      },
      { path: 'ai', loadComponent: () => import('./ai/ai-lab.page').then((m) => m.AiLabPage) },
      { path: 'ai/agent', loadComponent: () => import('./ai/agent.page').then((m) => m.AgentPage) },
      {
        path: 'explainability',
        loadComponent: () => import('./ai/explainability.page').then((m) => m.ExplainabilityPage),
      },
      {
        path: 'challenges',
        canActivate: [pageStyles('learning')],
        loadComponent: () => import('./challenges/challenges.page').then((m) => m.ChallengesPage),
      },
      {
        path: 'rooms',
        loadComponent: () => import('./rooms/rooms.page').then((m) => m.RoomsPage),
      },
      {
        path: 'rooms/:id',
        loadComponent: () => import('./rooms/room-session.page').then((m) => m.RoomSessionPage),
      },
      ...PREVIEW_MODULE_ROUTES.map((slug: string) => ({
        path: slug,
        data: { module: slug },
        canActivate: [pageStyles('module-preview')],
        loadComponent: () =>
          import('./modules/module-preview.page').then((m) => m.ModulePreviewPage),
      })),
      {
        path: 'settings',
        component: SettingsLayoutComponent,
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'profile' },
          {
            path: 'profile',
            loadComponent: () =>
              import('./settings/profile/profile.page').then((m) => m.ProfilePage),
          },
          {
            path: 'security',
            loadComponent: () =>
              import('./settings/security/security.page').then((m) => m.SecurityPage),
          },
          {
            path: 'sessions',
            loadComponent: () =>
              import('./settings/sessions/sessions.page').then((m) => m.SessionsPage),
          },
        ],
      },
    ],
  },
  { path: '**', component: NotFoundPage },
];
