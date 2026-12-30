import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree, type ActivatedRouteSnapshot, type RouterStateSnapshot } from '@angular/router';
import { OnboardingApi } from '../core/api/onboarding-api';
import { AuthService } from '../core/auth/auth.service';
import { onboardingGuard } from './onboarding.guard';

describe('onboardingGuard', () => {
  function run(user: { id: string; role: string } | null, overview: () => Promise<unknown>) {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { user: () => user } },
        { provide: OnboardingApi, useValue: { overview: vi.fn(overview) } },
      ],
    });
    return TestBed.runInInjectionContext(() =>
      onboardingGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    ) as Promise<boolean | UrlTree>;
  }

  it('sends a new account to the diagnostic once', async () => {
    const result = await run({ id: 'u-new', role: 'INVESTOR' }, async () => ({ needsOnboarding: true }));
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/onboarding');
  });

  it('lets historical accounts, staff and errors through', async () => {
    expect(await run({ id: 'u-old', role: 'INVESTOR' }, async () => ({ needsOnboarding: false }))).toBe(true);
    TestBed.resetTestingModule();
    expect(await run({ id: 'u-staff', role: 'ADMIN' }, async () => ({ needsOnboarding: true }))).toBe(true);
    TestBed.resetTestingModule();
    expect(await run({ id: 'u-err', role: 'INVESTOR' }, async () => { throw new Error('hors ligne'); })).toBe(true);
  });
});
