import type { UserRole } from '../api/types';
import { FR } from '../i18n/fr';
import type { NavItem } from './workspace-nav';

export type AdminNavItem = NavItem & { roles: UserRole[] };

/** Administration sidebar: each destination lists the roles the server lets in (StaffRole). */
export const ADMIN_NAV: AdminNavItem[] = [
  { href: '/admin', label: 'Tableau de bord', icon: 'platform', status: 'LIVE_INTEGRATED', roles: ['ADMIN'] },
  { href: '/admin/users', label: FR.nav.users, icon: 'users', status: 'LIVE_INTEGRATED', roles: ['ADMIN'] },
  {
    href: '/admin/platform',
    label: 'Supervision des services',
    icon: 'platform',
    status: 'LIVE_INTEGRATED',
    match: ['/admin/platform'],
    roles: ['ADMIN', 'GAME_MASTER', 'AUDITOR'],
  },
  { href: '/admin/audit', label: FR.nav.audit, icon: 'audit', status: 'LIVE_INTEGRATED', roles: ['ADMIN', 'AUDITOR'] },
];

export function adminNavForRole(role: UserRole | undefined): AdminNavItem[] {
  return ADMIN_NAV.filter((item) => role !== undefined && item.roles.includes(role));
}

export function isAdminItemActive(item: NavItem, pathname: string): boolean {
  if (item.href === '/admin') return pathname === '/admin';
  if (pathname === item.href || pathname.startsWith(`${item.href}/`)) return true;
  return (item.match ?? []).some((prefix) => pathname.startsWith(prefix));
}
