import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { describe, expect, it, vi } from 'vitest';
import { EVENT_GROUPS } from '@pif/admin/admin-security-labels';
import { AdminApi } from '@pif/core/api/admin-api';
import { AdminPlatformApi } from '@pif/core/api/admin-platform-api';
import type { User, UserRole } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { rolesFor, sectionsForRole } from '../shell/sections';
import { contextHint, contextLines, duration, plain } from './admin-text';
import { AdminAuditPage } from './audit.page';
import { AdminPlatformPage } from './platform.page';
import { AdminUserPage } from './user.page';
import { AdminUsersPage } from './users.page';

const ACCOUNT = '00000001-1111-4222-8333-444455556666';
const text = (el: Element | null | undefined) => el?.textContent?.replace(/[\s\u00a0\u202f]+/g, ' ').trim() ?? '';
const person = (role: UserRole, change: Partial<User> = {}): User => ({
  id: 'staff-1', email: 'g•••@exemple.test', firstName: 'Grace', lastName: 'Hopper', role, experienceLevel: 'ADVANCED', emailVerified: true,
  status: 'ACTIVE', mfaEnabled: false, createdAt: '2026-01-02T10:00:00.000Z', lastLoginAt: null, preferences: null, ...change,
});

function setUp(role: UserRole, admin: object, platform: object = {}) {
  TestBed.configureTestingModule({
    providers: [
      provideRouter([
        { path: 'admin/platform', component: AdminPlatformPage },
        { path: 'admin/users', component: AdminUsersPage },
        { path: 'admin/users/:id', component: AdminUserPage },
        { path: 'admin/audit', component: AdminAuditPage },
      ]),
      { provide: AdminApi, useValue: admin },
      { provide: AdminPlatformApi, useValue: platform },
      { provide: AuthService, useValue: { user: signal(person(role)) } },
    ],
  });
}

async function open(url: string) {
  const harness = await RouterTestingHarness.create(url);
  const settle = async () => {
    for (let i = 0; i < 4; i++) await harness.fixture.whenStable();
  };
  await settle();
  const root = harness.routeNativeElement as HTMLElement;
  const button = (label: string, scope: ParentNode = root) => [...scope.querySelectorAll('button')].find((b) => text(b) === label)!;
  const type = (selector: string, value: string) => {
    const field = root.querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  };
  return { root, settle, button, type };
}

/** Every read of the platform, with what a test replaces. */
function platformApi(change: object = {}) {
  const sessions = { markets: [{ market: 'TN', open: true }, { market: 'FR', open: true }, { market: 'US', open: true }], history: [], rules: [] };
  return {
    supervision: vi.fn().mockResolvedValue({ modules: [], stats: {} }),
    markets: vi.fn().mockResolvedValue({ writable: true, instruments: [], sources: [] }),
    learning: vi.fn().mockResolvedValue({ missions: [], stats: {} }),
    news: vi.fn().mockResolvedValue({ items: [], availability: 'PAUSED_BY_ADMIN' }),
    ai: vi.fn().mockResolvedValue({ models: [] }),
    stress: vi.fn().mockResolvedValue({ presets: [] }),
    actuarial: vi.fn().mockResolvedValue({ modules: [], note: '' }),
    challenges: vi.fn().mockResolvedValue({ challenges: [] }),
    simulation: vi.fn().mockResolvedValue({ newsPaused: false }),
    sessions: vi.fn().mockResolvedValue(sessions),
    players: vi.fn().mockResolvedValue({ players: [], method: [] }),
    operations: vi.fn().mockResolvedValue({ asOf: '2026-12-30T10:00:00Z', auditChain: null, alerts: [], freshness: [], jobs: [] }),
    decideSession: vi.fn().mockResolvedValue(sessions),
    setInstrumentStatus: vi.fn().mockResolvedValue({}),
    ...change,
  };
}

describe('words of the administration', () => {
  it('writes the amount of a cash movement in its own currency, and never the raw code', () => {
    const lines = contextLines({ type: 'DIVIDEND', amountMillimes: 1_243_569, currency: 'EUR', origin: 'PLAYER', valueAt: '2026-12-28T00:00:00.000Z' });
    expect(text({ textContent: lines[0].value } as Element)).toBe('1 243,57 €');
    expect(lines.map((l) => l.label)).toEqual(['Montant', 'Nature', 'Origine', 'Date de valeur']);
    expect(lines.map((l) => l.value).join(' ')).not.toMatch(/DIVIDEND|PLAYER|00:00/);
  });

  it('keeps only the start of an identifier, with the whole one at hand', () => {
    expect(contextLines({ sessionId: ACCOUNT })[0]).toMatchObject({ value: '00000001', full: ACCOUNT });
  });

  it('sums an event up in a few words', () => {
    expect(contextHint({ from: 'INVESTOR', to: 'AUDITOR' })).toBe('Investisseur → Auditeur');
    expect(contextHint({ refusal: 'INSUFFICIENT_CASH' })).toBe('liquidités insuffisantes');
    expect(contextHint(null)).toBe('');
  });

  it('names the tasks and dates found in a sentence of the server', () => {
    const said = plain('La tâche NEWS_IMPORT échoue depuis le 2026-12-28T22:30:00.000Z.');
    expect(said).toContain('« Collecte des actualités »');
    expect(said).not.toMatch(/NEWS_IMPORT|T22:30/);
    expect(duration(66_896)).toBe('1 min 07 s');
  });
});

describe('who sees what', () => {
  it('shows each role its own tabs, and guards the addresses with the same rule', () => {
    const tabs = (role: UserRole) => sectionsForRole(role).find((s) => s.id === 'admin')?.tabs.map((t) => t.href);
    expect(tabs('ADMIN')).toEqual(['/admin', '/admin/platform', '/admin/users', '/admin/audit']);
    expect(tabs('AUDITOR')).toEqual(['/admin/platform', '/admin/audit']);
    expect(tabs('GAME_MASTER')).toEqual(['/admin/platform']);
    expect(tabs('INVESTOR')).toBeUndefined();
    expect(rolesFor(`/admin/users/${ACCOUNT}`)).toEqual(['ADMIN']);
    expect(rolesFor('/admin/platform')).toEqual(['ADMIN', 'GAME_MASTER', 'AUDITOR']);
    expect(rolesFor('/bank')).toBeUndefined();
  });

  it('never asks the players of an auditor, nor the tasks of a game master', async () => {
    const forAuditor = platformApi();
    setUp('AUDITOR', {}, forAuditor);
    const page = await open('/admin/platform');
    expect(forAuditor.players).not.toHaveBeenCalled();
    page.button('Marchés').click();
    await page.settle();
    expect(page.button('Fermer le marché')).toBeUndefined();

    TestBed.resetTestingModule();
    const forMaster = platformApi();
    setUp('GAME_MASTER', {}, forMaster);
    await open('/admin/platform');
    expect(forMaster.operations).not.toHaveBeenCalled();
    expect(forMaster.players).toHaveBeenCalled();
  });
});

describe('supervision', () => {
  it('closes a market only with a reason and the password, and clears the password once refused', async () => {
    const decideSession = vi.fn().mockRejectedValueOnce(new Error('refus')).mockResolvedValue({ markets: [], history: [], rules: [] });
    setUp('GAME_MASTER', {}, platformApi({ decideSession }));
    const page = await open('/admin/platform');
    page.button('Fermer le marché').click();
    await page.settle();
    const panel = () => page.root.querySelector('.dialog-panel')!;
    page.button('Fermer le marché', panel()).click();
    await page.settle();
    expect(text(panel())).toContain('au moins 5 caractères');
    expect(decideSession).not.toHaveBeenCalled();

    page.type('#session-reason', 'Incident technique');
    page.type('#session-password', 'saisi');
    await page.settle();
    page.button('Fermer le marché', panel()).click();
    await page.settle();
    expect(decideSession).toHaveBeenCalledWith('TN', { action: 'CLOSE', reason: 'Incident technique', password: 'saisi', totpCode: undefined });
    expect(page.root.querySelector<HTMLInputElement>('#session-password')!.value).toBe('');
    expect(page.root.querySelector<HTMLInputElement>('#session-reason')!.value).toBe('Incident technique');
  });

  it('offers to put back only a share halted here, and asks before halting one', async () => {
    const share = (symbol: string, status: string, operatorHalted: boolean) => ({ symbol, name: symbol, assetClass: 'EQUITY', status, operatorHalted, fictional: false, currency: 'TND' });
    const api = platformApi({ markets: vi.fn().mockResolvedValue({ writable: true, sources: [], instruments: [share('AAA', 'ACTIVE', false), share('BBB', 'HALTED', true), share('CCC', 'HALTED', false)] }) });
    setUp('ADMIN', {}, api);
    const page = await open('/admin/platform');
    page.button('Marchés').click();
    await page.settle();
    const rows = [...page.root.querySelectorAll('[aria-labelledby="inst-title"] tbody tr')];
    expect(rows.map((r) => text(r.querySelector('button')))).toEqual(['Suspendre', 'Remettre en jeu', '']);
    rows[0].querySelector('button')!.click();
    await page.settle();
    expect(api.setInstrumentStatus).not.toHaveBeenCalled();
    page.button('Suspendre', page.root.querySelector('.dialog-panel')!).click();
    await page.settle();
    expect(api.setInstrumentStatus).toHaveBeenCalledWith('AAA', 'HALTED');
  });

  it('still shows the rest when one part does not answer, and says which', async () => {
    setUp('GAME_MASTER', {}, platformApi({ learning: vi.fn().mockRejectedValue(new Error('panne')) }));
    const page = await open('/admin/platform');
    expect(text(page.root.querySelector('[role="alert"]'))).toContain('missions');
    expect(page.button('Fermer le marché')).toBeDefined();
  });

  it('bears a news feed on pause, which comes without its source', async () => {
    setUp('GAME_MASTER', {}, platformApi({ simulation: vi.fn().mockResolvedValue({ newsPaused: true }) }));
    const page = await open('/admin/platform');
    page.button('Contenus').click();
    await page.settle();
    expect(text(page.root)).toContain('Le fil est en pause');
    expect(page.root.querySelector('[aria-label="Fil d\'actualités visible"]')!.getAttribute('aria-checked')).toBe('false');
  });
});

describe('accounts and audit log', () => {
  const event = { id: 'e1', eventType: 'LOGIN_FAILURE', outcome: 'FAILURE', actorUserId: null, subjectUserId: ACCOUNT, correlationId: null, createdAt: '2026-12-30T10:00:00Z', context: { reason: 'BAD_PASSWORD' } };

  it('opens the list on the status asked by the overview', async () => {
    const fetchAdminUsers = vi.fn().mockResolvedValue({ items: [], total: 0, page: 1, pageSize: 20 });
    setUp('ADMIN', { fetchAdminUsers });
    await open('/admin/users?statut=SUSPENDED');
    expect(fetchAdminUsers).toHaveBeenLastCalledWith(expect.objectContaining({ status: 'SUSPENDED' }));
  });

  it('reads an address only for a reason, and forbids to change one’s own account', async () => {
    const revealEmail = vi.fn().mockResolvedValue({ email: 'ada@exemple.test', revealedAt: '', note: 'Noté.' });
    const fetchAdminUser = vi.fn().mockResolvedValue({ user: person('INVESTOR', { id: ACCOUNT }), security: { locked: false, activeSessions: 1 }, auditSummary: [] });
    setUp('ADMIN', { fetchAdminUser, revealEmail });
    const page = await open(`/admin/users/${ACCOUNT}`);
    page.button("Lire l'adresse entière").click();
    await page.settle();
    page.button("Lire l'adresse").click();
    await page.settle();
    expect(revealEmail).not.toHaveBeenCalled();
    page.type('#reveal', 'demande de la personne');
    await page.settle();
    page.button("Lire l'adresse").click();
    await page.settle();
    expect(revealEmail).toHaveBeenCalledWith(ACCOUNT, 'demande de la personne');
    expect(text(page.root)).toContain('ada@exemple.test');

    TestBed.resetTestingModule();
    setUp('ADMIN', { fetchAdminUser: vi.fn().mockResolvedValue({ user: person('ADMIN'), security: { locked: false, activeSessions: 1 }, auditSummary: [] }) });
    const own = await open('/admin/users/staff-1');
    expect([...own.root.querySelectorAll('fieldset')].every((f) => f.disabled)).toBe(true);
  });

  it('filters by the events the server knows, and links an account only for the administrator', async () => {
    const fetchAuditEvents = vi.fn().mockResolvedValue({ items: [event], total: 1, page: 1, pageSize: 25 });
    setUp('AUDITOR', { fetchAuditEvents });
    const page = await open('/admin/audit?type=LOGIN_FAILURE');
    expect(fetchAuditEvents).toHaveBeenLastCalledWith(expect.objectContaining({ eventType: 'LOGIN_FAILURE' }));
    expect(page.root.querySelectorAll('#audit-type optgroup option')).toHaveLength(EVENT_GROUPS.flatMap((g) => Object.keys(g.events)).length);
    page.root.querySelector<HTMLButtonElement>('.log button')!.click();
    await page.settle();
    expect(text(page.root.querySelector('.log dl'))).toContain('mot de passe faux');
    expect(page.root.querySelector('.log dl a')).toBeNull();
    page.root.querySelector<HTMLButtonElement>('.log dl .link')!.click();
    await page.settle();
    expect(fetchAuditEvents).toHaveBeenLastCalledWith(expect.objectContaining({ subjectUserId: ACCOUNT }));
  });
});
