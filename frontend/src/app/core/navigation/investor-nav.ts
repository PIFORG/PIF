import type { NavIcon, NavItem } from './workspace-nav';

/** Top-level investor navbar sections (horizontal). No admin entries. */
export interface InvestorNavSection {
  id: string;
  label: string;
  /** Direct destination when the section has no dropdown. */
  href?: string;
  match?: string[];
  children?: NavItem[];
}

/** Primary destinations shown as the permanent left icon rail. */
export interface InvestorRailItem {
  id: string;
  label: string;
  href: string;
  icon: NavIcon;
  match?: string[];
}

/**
 * Real Angular destinations only. Labels are user-facing; hrefs match app.routes.ts.
 * Kept for drawer coverage and tests; primary chrome uses RAIL + TOP.
 */
export const INVESTOR_NAV: InvestorNavSection[] = [
  {
    id: 'overview',
    label: "Vue d'ensemble",
    href: '/dashboard',
  },
  {
    id: 'markets',
    label: 'Marchés',
    children: [
      { href: '/markets', label: 'Cotations', icon: 'markets', status: 'LIVE_INTEGRATED' },
    ],
  },
  {
    id: 'trade',
    label: 'Négociation',
    children: [
      { href: '/trading', label: 'Desk', icon: 'trading', status: 'LIVE_INTEGRATED' },
      { href: '/options', label: 'Options sur SPY', icon: 'trading', status: 'LIVE_INTEGRATED' },
      { href: '/turbos', label: 'Turbos sur le CAC 40', icon: 'trading', status: 'LIVE_INTEGRATED' },
      { href: '/bonds', label: 'Bons du Trésor (BTA)', icon: 'trading', status: 'LIVE_INTEGRATED' },
    ],
  },
  {
    id: 'portfolios',
    label: 'Portefeuilles',
    match: ['/portfolios', '/bank'],
    children: [
      { href: '/portfolios', label: 'Mes comptes-titres', icon: 'portfolio', status: 'LIVE_INTEGRATED' },
      { href: '/bank', label: 'Ma banque', icon: 'portfolio', status: 'LIVE_INTEGRATED' },
    ],
  },
  {
    id: 'analyze',
    label: 'Analyses',
    children: [
      { href: '/risk', label: 'Analyser les risques', icon: 'risk', status: 'LIVE_INTEGRATED' },
      {
        href: '/backtesting',
        label: 'Tester une stratégie',
        icon: 'strategy',
        status: 'LIVE_INTEGRATED',
        match: ['/strategies', '/backtesting'],
      },
      { href: '/strategies', label: 'Catalogue de stratégies', icon: 'strategy', status: 'LIVE_INTEGRATED' },
      { href: '/ai', label: 'Prévisions de marché', icon: 'ai', status: 'LIVE_INTEGRATED' },
      { href: '/ai/agent', label: 'Agent de trading', icon: 'ai', status: 'LIVE_INTEGRATED' },
      { href: '/explainability', label: 'Comprendre les prévisions', icon: 'xai', status: 'LIVE_INTEGRATED' },
      { href: '/stress-testing', label: 'Simuler une crise bancaire', icon: 'bank', status: 'LIVE_INTEGRATED' },
      {
        href: '/actuarial',
        label: 'Assurance et actuariat',
        icon: 'actuarial',
        status: 'LIVE_INTEGRATED',
        match: ['/actuarial'],
      },
    ],
  },
  {
    id: 'learn',
    label: 'Apprentissage',
    children: [
      {
        href: '/learn',
        label: 'Mon parcours',
        icon: 'academy',
        status: 'LIVE_INTEGRATED',
        match: ['/learn'],
      },
      { href: '/stories', label: 'Histoires financières', icon: 'stories', status: 'LIVE_INTEGRATED' },
      { href: '/challenges', label: 'Défis boursiers', icon: 'challenge', status: 'LIVE_INTEGRATED' },
      { href: '/rooms', label: 'Salles de marché', icon: 'challenge', status: 'LIVE_INTEGRATED', match: ['/rooms'] },
    ],
  },
];

/** Slim left rail — primary investor destinations. */
export const INVESTOR_RAIL: InvestorRailItem[] = [
  { id: 'overview', label: "Vue d'ensemble", href: '/dashboard', icon: 'overview' },
  { id: 'markets', label: 'Marchés', href: '/markets', icon: 'markets' },
  { id: 'trade', label: 'Desk', href: '/trading', icon: 'trading' },
  { id: 'portfolios', label: 'Portefeuilles', href: '/portfolios', icon: 'portfolio' },
  { id: 'bank', label: 'Ma banque', href: '/bank', icon: 'portfolio' },
  { id: 'learn', label: 'Apprentissage', href: '/learn', icon: 'academy', match: ['/learn'] },
];

/**
 * Compact top overflow — secondary destinations not on the rail.
 * Analyses stays as a dropdown; learn extras (stories, challenges) as a second menu.
 */
export const INVESTOR_TOP: InvestorNavSection[] = [
  {
    id: 'analyze',
    label: 'Analyses',
    children: INVESTOR_NAV.find((s) => s.id === 'analyze')!.children,
  },
  {
    id: 'learn-more',
    label: 'Parcours+',
    children: [
      { href: '/stories', label: 'Histoires financières', icon: 'stories', status: 'LIVE_INTEGRATED' },
      { href: '/challenges', label: 'Défis boursiers', icon: 'challenge', status: 'LIVE_INTEGRATED' },
      { href: '/rooms', label: 'Salles de marché', icon: 'challenge', status: 'LIVE_INTEGRATED', match: ['/rooms'] },
    ],
  },
];

export const INVESTOR_MOBILE_PRIMARY = ['/dashboard', '/markets', '/trading', '/learn', '/settings/profile'];

/** Routes that should use full-bleed main (no max-width padding). */
export const INVESTOR_BLEED_ROUTES = ['/trading'];

export function isInvestorSectionActive(section: InvestorNavSection, pathname: string): boolean {
  if (section.href) {
    return pathname === section.href || pathname.startsWith(`${section.href}/`);
  }
  return (section.children ?? []).some((item) => {
    if (pathname === item.href || pathname.startsWith(`${item.href}/`)) return true;
    return (item.match ?? []).some((prefix) => pathname.startsWith(prefix));
  });
}

export function isInvestorItemActive(item: NavItem, pathname: string): boolean {
  if (pathname === item.href || pathname.startsWith(`${item.href}/`)) return true;
  return (item.match ?? []).some((prefix) => pathname.startsWith(prefix));
}

export function isInvestorRailActive(item: InvestorRailItem, pathname: string): boolean {
  if (pathname === item.href || pathname.startsWith(`${item.href}/`)) return true;
  return (item.match ?? []).some((prefix) => pathname.startsWith(prefix));
}

export function isInvestorBleedRoute(pathname: string): boolean {
  return INVESTOR_BLEED_ROUTES.some((r) => pathname === r || pathname.startsWith(`${r}/`));
}

/** All investor destinations reachable from the navbar (for coverage checks). */
export function investorNavHrefs(): string[] {
  const hrefs: string[] = [];
  for (const section of INVESTOR_NAV) {
    if (section.href) hrefs.push(section.href);
    for (const child of section.children ?? []) hrefs.push(child.href);
  }
  return hrefs;
}
