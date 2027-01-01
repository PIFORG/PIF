import type { UserRole } from '@pif/core/api/types';
import type { IconName } from '@pif/shared/icon/icon.component';

export interface SectionTab {
  href: string;
  label: string;
  /** Other addresses that belong to this tab. */
  match?: string[];
  /** The tab is active on this exact address only (another tab lives under it). */
  exact?: boolean;
  /** Who may open it, when narrower than the section (server: StaffRole). */
  roles?: UserRole[];
}

export interface Section {
  id: string;
  label: string;
  icon: IconName;
  tabs: SectionTab[];
  roles?: UserRole[];
  /** Pinned at the bottom of the rail. */
  foot?: boolean;
}

/**
 * The seven sections of the platform, in the order of the user's journey, then settings and administration.
 * Every section reads the same way: rail, section tabs, page. The addresses are those of the current front.
 */
export const SECTIONS: Section[] = [
  { id: 'home', label: 'Accueil', icon: 'overview', tabs: [{ href: '/dashboard', label: "Vue d'ensemble" }] },
  {
    id: 'markets',
    label: 'Marchés',
    icon: 'markets',
    tabs: [
      { href: '/markets', label: 'Cotes', exact: true },
      { href: '/markets/news', label: 'Actualités en direct' },
      { href: '/markets/rules', label: 'Règles du marché' },
    ],
  },
  {
    id: 'trade',
    label: 'Négocier',
    icon: 'trading',
    tabs: [
      { href: '/trading/marche', label: 'Choix du marché' },
      { href: '/trading', label: 'Actions', exact: true },
      { href: '/options', label: 'Options SPY' },
      { href: '/turbos', label: 'Turbos CAC 40' },
      { href: '/bonds', label: 'Bons du Trésor (BTA)' },
    ],
  },
  {
    id: 'money',
    label: 'Mon argent',
    icon: 'portfolio',
    tabs: [
      { href: '/portfolios', label: 'Portefeuilles' },
      { href: '/risk', label: 'Risque' },
      { href: '/bank', label: 'Banque' },
    ],
  },
  {
    id: 'learn',
    label: 'Apprendre',
    icon: 'academy',
    tabs: [
      { href: '/learn', label: 'Missions' },
      { href: '/stories', label: 'FinStories' },
    ],
  },
  {
    id: 'play',
    label: 'Jouer',
    icon: 'challenge',
    tabs: [
      { href: '/rooms', label: 'Salles' },
      { href: '/challenges', label: 'Défis et classement' },
    ],
  },
  {
    id: 'lab',
    label: 'Laboratoire',
    icon: 'flask',
    tabs: [
      { href: '/ai', label: 'IA de prédiction', exact: true },
      { href: '/ai/agent', label: 'Agent' },
      { href: '/explainability', label: 'Explicabilité' },
      { href: '/backtesting', label: 'Stratégies et backtest', match: ['/strategies'] },
      { href: '/stress-testing', label: 'Stress test bancaire' },
      { href: '/actuarial', label: 'Actuariat' },
    ],
  },
  {
    id: 'admin',
    label: 'Admin',
    icon: 'platform',
    foot: true,
    roles: ['ADMIN', 'GAME_MASTER', 'AUDITOR'],
    tabs: [
      { href: '/admin', label: 'Comptes', exact: true, roles: ['ADMIN'] },
      { href: '/admin/platform', label: 'Supervision' },
      { href: '/admin/users', label: 'Utilisateurs', roles: ['ADMIN'] },
      { href: '/admin/audit', label: "Journal d'audit", roles: ['ADMIN', 'AUDITOR'] },
    ],
  },
  {
    id: 'settings',
    label: 'Paramètres',
    icon: 'profile',
    foot: true,
    tabs: [
      { href: '/settings/profile', label: 'Profil' },
      { href: '/settings/security', label: 'Sécurité' },
      { href: '/settings/sessions', label: 'Appareils' },
    ],
  },
];

export function sectionsForRole(role: UserRole | undefined): Section[] {
  return SECTIONS.filter((s) => allows(s, role)).map((s) => ({ ...s, tabs: s.tabs.filter((t) => allows(t, role)) }));
}

const allows = (item: { roles?: UserRole[] }, role: UserRole | undefined) =>
  !item.roles || (role !== undefined && item.roles.includes(role));

const under = (path: string, base: string) => path === base || path.startsWith(`${base}/`);

export function isTabActive(tab: SectionTab, path: string): boolean {
  if (tab.exact ? path === tab.href : under(path, tab.href)) return true;
  return (tab.match ?? []).some((m) => under(path, m));
}

/** Who may open this address; undefined when any signed-in account may. */
export function rolesFor(path: string): UserRole[] | undefined {
  const section = findSection(path);
  return section?.tabs.find((t) => isTabActive(t, path))?.roles ?? section?.roles;
}

export function findSection(path: string): Section | null {
  return SECTIONS.find((s) => s.tabs.some((t) => isTabActive(t, path))) ?? null;
}
