import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';
import { AuthApi } from '@pif/core/api/auth-api';
import { MfaApi } from '@pif/core/api/mfa-api';
import { OnboardingApi } from '@pif/core/api/onboarding-api';
import { ReferralApi } from '@pif/core/api/referral-api';
import { SessionsApi } from '@pif/core/api/sessions-api';
import type { User, UserPreferences } from '@pif/core/api/types';
import { AuthService } from '@pif/core/auth/auth.service';
import { ProfilePage } from './profile.page';
import { SecurityPage } from './security.page';
import { SessionsPage } from './sessions.page';
import { ago } from './when';

const text = (el: Element | null | undefined) => el?.textContent?.replace(/[\s\u00a0\u202f]+/g, ' ').trim() ?? '';
const preferences = { preferredCurrency: 'TND', timezone: 'Africa/Tunis', chartTheme: 'dark', trainingDifficulty: 'adaptive', notifyEmailSecurity: true, notifyMarketDigest: false, reduceMotion: false, highContrast: false } as UserPreferences;
const person: User = {
  id: 'u1', email: 'ada@exemple.test', firstName: 'Ada', lastName: 'Lovelace', role: 'INVESTOR', experienceLevel: 'BEGINNER', emailVerified: true,
  status: 'ACTIVE', mfaEnabled: false, createdAt: '2026-01-02T10:00:00.000Z', lastLoginAt: null, preferences,
};
const session = (id: string, lastSeenAt: string, current = false) => ({ id, userAgent: null, deviceLabel: id, current, createdAt: lastSeenAt, lastSeenAt, expiresAt: lastSeenAt });

function setUp(api: object = {}, sessions: object = {}) {
  const user = signal<User | null>(person);
  const auth = { user, refreshUser: vi.fn(() => Promise.resolve(user.update((u) => ({ ...u! })))) };
  TestBed.configureTestingModule({
    providers: [
      provideRouter([]),
      { provide: AuthService, useValue: auth },
      { provide: AuthApi, useValue: api },
      { provide: MfaApi, useValue: {} },
      { provide: OnboardingApi, useValue: { overview: () => Promise.reject(new Error('panne')) } },
      { provide: ReferralApi, useValue: { mine: () => Promise.reject(new Error('panne')) } },
      { provide: SessionsApi, useValue: { listSessions: () => Promise.resolve([]), ...sessions } },
    ],
  });
}

async function show(page: typeof ProfilePage | typeof SecurityPage | typeof SessionsPage) {
  const fixture = TestBed.createComponent<ProfilePage | SecurityPage | SessionsPage>(page);
  const settle = async () => {
    for (let i = 0; i < 4; i++) await fixture.whenStable();
  };
  await settle();
  const root = fixture.nativeElement as HTMLElement;
  const type = (selector: string, value: string) => {
    const field = root.querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
  };
  return { root, settle, type };
}

describe('settings (new look)', () => {
  it('saves a display choice at once and keeps the name being typed', async () => {
    const updatePreferences = vi.fn().mockResolvedValue({});
    setUp({ updatePreferences });
    const page = await show(ProfilePage);
    page.type('#firstName', 'Augusta');
    page.root.querySelectorAll<HTMLInputElement>('.toggle input')[2].click();
    await page.settle();
    expect(updatePreferences).toHaveBeenCalledWith({ highContrast: true });
    expect(page.root.querySelector<HTMLInputElement>('#firstName')!.value).toBe('Augusta');
  });

  it('sends the profile without touching the preferences this page does not show', async () => {
    const updateProfile = vi.fn().mockResolvedValue({});
    const updatePreferences = vi.fn();
    setUp({ updateProfile, updatePreferences });
    const page = await show(ProfilePage);
    const save = page.root.querySelector<HTMLButtonElement>('.k-cta')!;
    expect(save.disabled).toBe(true);
    page.type('#firstName', 'Augusta');
    await page.settle();
    save.click();
    await page.settle();
    expect(updateProfile).toHaveBeenCalledWith({ firstName: 'Augusta', lastName: 'Lovelace', experienceLevel: 'BEGINNER' });
    expect(updatePreferences).not.toHaveBeenCalled();
  });

  it('says while typing whether the two new passwords match', async () => {
    setUp();
    const page = await show(SecurityPage);
    page.type('#newPassword', 'exemple-9');
    page.type('#confirmPassword', 'exemple-8');
    await page.settle();
    expect(text(page.root)).not.toContain('Identiques');
    page.type('#confirmPassword', 'exemple-9');
    await page.settle();
    expect(text(page.root)).toContain('Identiques');
  });

  it('puts this device first, then the latest used, and never offers to close it alone', async () => {
    const sessions = [session('ancien', '2026-12-01T10:00:00Z'), session('recent', '2026-12-29T10:00:00Z'), session('ici', '2026-12-20T10:00:00Z', true)];
    setUp({}, { listSessions: () => Promise.resolve(sessions) });
    const page = await show(SessionsPage);
    const rows = [...page.root.querySelectorAll('.devices li')];
    expect(rows.map((r) => text(r.querySelector('strong')).split(' ')[0])).toEqual(['ici', 'recent', 'ancien']);
    expect(rows.map((r) => !!r.querySelector('button'))).toEqual([false, true, true]);
  });

  it('writes time the way one says it', () => {
    const now = Date.parse('2026-12-30T12:00:00Z');
    expect(ago('2026-12-30T11:59:40Z', now)).toBe("à l'instant");
    expect(ago('2026-12-30T09:00:00Z', now)).toBe('il y a 3 heures');
    expect(ago('2026-12-01T09:00:00Z', now)).toMatch(/^le /);
    expect(ago(null, now)).toBe('jamais');
  });
});
