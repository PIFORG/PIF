import { accountsGuard, adminGuard, adminHomeGuard, auditGuard } from '@pif/core/auth/guards';
import type { Routes } from '@angular/router';
import { pageStyles } from '@pif/core/styles/page-styles';
import { FocusLayoutComponent } from '@pif/layout/focus-layout.component';
import { onboardingGuard } from '@pif/onboarding/onboarding.guard';
import { ShellComponent } from './shell/shell.component';

/**
 * The new front keeps the URLs of the current one, so that links already sent keep working.
 * An unknown address opens a page that says so.
 */
export const routes: Routes = [
  { path: '', pathMatch: 'full', title: 'Market Trading Room', loadComponent: () => import('./entry/landing.page').then((m) => m.LandingPage) },
  { path: 'login', title: 'Connexion · Market Trading Room', loadComponent: () => import('./entry/login.page').then((m) => m.LoginPage) },
  { path: 'register', title: 'Créer un compte · Market Trading Room', loadComponent: () => import('./entry/register.page').then((m) => m.RegisterPage) },
  {
    path: 'forgot-password',
    title: 'Mot de passe oublié · Market Trading Room',
    loadComponent: () => import('./entry/email-request.pages').then((m) => m.ForgotPasswordPage),
  },
  {
    path: 'resend-verification',
    title: 'Activer votre compte · Market Trading Room',
    loadComponent: () => import('./entry/email-request.pages').then((m) => m.ResendVerificationPage),
  },
  { path: 'verify-email', title: 'Activer votre compte · Market Trading Room', loadComponent: () => import('./entry/email-link.pages').then((m) => m.VerifyEmailPage) },
  {
    path: 'reset-password',
    title: 'Nouveau mot de passe · Market Trading Room',
    loadComponent: () => import('./entry/email-link.pages').then((m) => m.ResetPasswordPage),
  },
  {
    path: 'confirm-email-change',
    title: 'Nouvelle adresse e-mail · Market Trading Room',
    loadComponent: () => import('./entry/email-link.pages').then((m) => m.ConfirmEmailChangePage),
  },
  { path: 'unauthorized', title: 'Accès refusé · Market Trading Room', loadComponent: () => import('./entry/unauthorized.page').then((m) => m.UnauthorizedPage) },
  {
    path: 'onboarding',
    title: 'Évaluation de départ · Market Trading Room',
    component: FocusLayoutComponent,
    children: [{ path: '', loadComponent: () => import('./entry/onboarding.page').then((m) => m.OnboardingPage) }],
  },
  {
    path: '',
    component: ShellComponent,
    children: [
      {
        path: 'dashboard',
        title: 'Accueil · Market Trading Room',
        canActivate: [onboardingGuard],
        loadComponent: () => import('./home/home.page').then((m) => m.HomePage),
      },
      { path: 'markets', title: 'Cotes · Market Trading Room', loadComponent: () => import('./markets/markets.page').then((m) => m.MarketsPage) },
      { path: 'markets/news', title: 'Actualités en direct · Market Trading Room', loadComponent: () => import('./news/news.page').then((m) => m.NewsPage) },
      { path: 'markets/rules', title: 'Règles du marché · Market Trading Room', loadComponent: () => import('./markets/rules.page').then((m) => m.MarketRulesPage) },
      {
        path: 'trading/marche',
        title: 'Choix du marché · Market Trading Room',
        loadComponent: () => import('./market-choice/market-choice.page').then((m) => m.MarketChoicePage),
      },
      { path: 'trading', title: 'Négociation · Market Trading Room', loadComponent: () => import('./desk/desk.page').then((m) => m.DeskPage) },
      { path: 'options', title: 'Options SPY · Market Trading Room', loadComponent: () => import('./options/options.page').then((m) => m.OptionsPage) },
      { path: 'turbos', title: 'Turbos CAC 40 · Market Trading Room', loadComponent: () => import('./turbos/turbos.page').then((m) => m.TurbosPage) },
      { path: 'bonds', title: 'Bons du Trésor · Market Trading Room', loadComponent: () => import('./bonds/bonds.page').then((m) => m.BondsPage) },
      {
        path: 'portfolios',
        title: 'Portefeuilles · Market Trading Room',
        loadComponent: () => import('./portfolios/portfolios.page').then((m) => m.PortfoliosPage),
      },
      { path: 'risk', title: 'Risque · Market Trading Room', loadComponent: () => import('./risk/risk.page').then((m) => m.RiskPage) },
      { path: 'bank', title: 'Banque · Market Trading Room', loadComponent: () => import('./bank/bank.page').then((m) => m.BankPage) },
      {
        path: 'backtesting',
        title: 'Tester une stratégie · Market Trading Room',
        loadComponent: () => import('./backtesting/backtesting.page').then((m) => m.BacktestingPage),
      },
      { path: 'strategies', redirectTo: 'backtesting' },
      { path: 'ai', pathMatch: 'full', title: 'IA de prédiction · Market Trading Room', loadComponent: () => import('./lab/predictions.page').then((m) => m.PredictionsPage) },
      { path: 'ai/agent', title: 'Agent de trading · Market Trading Room', loadComponent: () => import('./lab/agent.page').then((m) => m.AgentPage) },
      { path: 'stress-testing', title: 'Stress test bancaire · Market Trading Room', loadComponent: () => import('./lab/stress.page').then((m) => m.StressPage) },
      { path: 'explainability', title: 'Explicabilité · Market Trading Room', loadComponent: () => import('./lab/explain.page').then((m) => m.ExplainPage) },
      {
        path: 'actuarial',
        pathMatch: 'full',
        title: 'Actuariat · Market Trading Room',
        loadComponent: () => import('./actuarial/overview.page').then((m) => m.ActuarialPage),
      },
      {
        path: 'actuarial/pricing',
        title: 'Calculer une prime · Market Trading Room',
        loadComponent: () => import('./actuarial/pricing.page').then((m) => m.PricingPage),
      },
      {
        path: 'actuarial/monte-carlo',
        title: 'Simuler les pertes · Market Trading Room',
        loadComponent: () => import('./actuarial/monte-carlo.page').then((m) => m.MonteCarloPage),
      },
      {
        path: 'actuarial/reserving',
        title: 'Estimer les provisions · Market Trading Room',
        loadComponent: () => import('./actuarial/reserving.page').then((m) => m.ReservingPage),
      },
      {
        path: 'actuarial/capital',
        title: 'Capital économique · Market Trading Room',
        loadComponent: () => import('./actuarial/capital.page').then((m) => m.CapitalPage),
      },
      {
        path: 'actuarial/alm',
        title: 'Gestion actif-passif · Market Trading Room',
        loadComponent: () => import('./actuarial/alm.page').then((m) => m.AlmPage),
      },
      {
        path: 'actuarial/integrity',
        title: 'Risque de manipulation · Market Trading Room',
        loadComponent: () => import('./actuarial/integrity.page').then((m) => m.IntegrityPage),
      },
      {
        path: 'actuarial/news',
        title: 'Réaction aux actualités · Market Trading Room',
        loadComponent: () => import('./actuarial/news.page').then((m) => m.NewsPage),
      },
      { path: 'learn', title: 'Missions · Market Trading Room', loadComponent: () => import('./learn/missions.page').then((m) => m.MissionsPage) },
      {
        path: 'learn/missions/:slug',
        title: 'Présentation de la mission · Market Trading Room',
        loadComponent: () => import('./learn/briefing.page').then((m) => m.BriefingPage),
      },
      { path: 'learn/sessions/:id', title: 'Mission en cours · Market Trading Room', loadComponent: () => import('./learn/player.page').then((m) => m.PlayerPage) },
      {
        path: 'learn/sessions/:id/review',
        title: 'Bilan de la mission · Market Trading Room',
        loadComponent: () => import('./learn/review.page').then((m) => m.ReviewPage),
      },
      {
        path: 'stories',
        title: 'FinStories · Market Trading Room',
        canActivate: [pageStyles('stories')],
        loadComponent: () => import('./stories/finstories.page').then((m) => m.FinstoriesPage),
      },
      { path: 'rooms', title: 'Salles · Market Trading Room', loadComponent: () => import('./play/rooms.page').then((m) => m.RoomsPage) },
      { path: 'rooms/:id', title: 'Salle · Market Trading Room', loadComponent: () => import('./play/room.page').then((m) => m.RoomPage) },
      {
        path: 'challenges',
        title: 'Défis et classement · Market Trading Room',
        loadComponent: () => import('./play/challenges.page').then((m) => m.ChallengesPage),
      },
      { path: 'settings', pathMatch: 'full', redirectTo: 'settings/profile' },
      { path: 'settings/profile', title: 'Profil · Market Trading Room', loadComponent: () => import('./settings/profile.page').then((m) => m.ProfilePage) },
      { path: 'settings/security', title: 'Sécurité · Market Trading Room', loadComponent: () => import('./settings/security.page').then((m) => m.SecurityPage) },
      { path: 'settings/sessions', title: 'Appareils connectés · Market Trading Room', loadComponent: () => import('./settings/sessions.page').then((m) => m.SessionsPage) },
      { path: 'admin', pathMatch: 'full', title: 'Comptes · Market Trading Room', canActivate: [adminHomeGuard, adminGuard], loadComponent: () => import('./admin/overview.page').then((m) => m.AdminOverviewPage) },
      { path: 'admin/platform', title: 'Supervision · Market Trading Room', canActivate: [adminGuard], loadComponent: () => import('./admin/platform.page').then((m) => m.AdminPlatformPage) },
      { path: 'admin/users', title: 'Utilisateurs · Market Trading Room', canActivate: [accountsGuard], loadComponent: () => import('./admin/users.page').then((m) => m.AdminUsersPage) },
      { path: 'admin/users/:id', title: 'Compte · Market Trading Room', canActivate: [accountsGuard], loadComponent: () => import('./admin/user.page').then((m) => m.AdminUserPage) },
      { path: 'admin/audit', title: "Journal d'audit · Market Trading Room", canActivate: [auditGuard], loadComponent: () => import('./admin/audit.page').then((m) => m.AdminAuditPage) },
      { path: '**', title: 'Page introuvable · Market Trading Room', loadComponent: () => import('./not-found/not-found.page').then((m) => m.NotFoundPage) },
    ],
  },
];
