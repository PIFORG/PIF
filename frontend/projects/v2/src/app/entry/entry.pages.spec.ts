import { Location } from '@angular/common';
import { Component, signal } from '@angular/core';
import { DeferBlockBehavior, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthApi } from '@pif/core/api/auth-api';
import { ApiError, type User } from '@pif/core/api/types';
import { AuthService, type AuthStatus } from '@pif/core/auth/auth.service';
import { ShellComponent } from '../shell/shell.component';
import { ConfirmEmailChangePage, ResetPasswordPage, VerifyEmailPage } from './email-link.pages';
import { ForgotPasswordPage, ResendVerificationPage } from './email-request.pages';
import { LandingPage } from './landing.page';
import { LoginPage } from './login.page';
import { RegisterPage } from './register.page';

@Component({ template: '<h1>Page protégée</h1>' })
class InsidePage {}

describe('Entry pages of the new front', () => {
  const user = { id: 'u1', email: 'ada@example.com', role: 'USER', status: 'ACTIVE', emailVerified: true } as unknown as User;
  let status: ReturnType<typeof signal<AuthStatus>>;
  let account: ReturnType<typeof signal<User | null>>;
  let auth: Record<string, unknown>;
  let api: Record<string, ReturnType<typeof vi.fn>>;

  beforeEach(() => {
    status = signal<AuthStatus>('unauthenticated');
    account = signal<User | null>(null);
    const leave = () => {
      account.set(null);
      status.set('unauthenticated');
    };
    auth = {
      status,
      user: account,
      serverUnreachable: false,
      login: vi.fn(),
      register: vi.fn().mockResolvedValue(undefined),
      completeMfa: vi.fn(),
      resume: vi.fn(),
      endLocalSession: vi.fn(leave),
      logout: vi.fn(async () => leave()),
    };
    api = { forgotPassword: vi.fn(), resendVerification: vi.fn(), verifyEmail: vi.fn(), resetPassword: vi.fn(), confirmEmailChange: vi.fn() };
    TestBed.configureTestingModule({
      deferBlockBehavior: DeferBlockBehavior.Manual,
      providers: [
        provideRouter([
          { path: '', pathMatch: 'full', component: LandingPage },
          { path: 'login', component: LoginPage },
          { path: 'register', component: RegisterPage },
          { path: 'forgot-password', component: ForgotPasswordPage },
          { path: 'resend-verification', component: ResendVerificationPage },
          { path: 'verify-email', component: VerifyEmailPage },
          { path: 'reset-password', component: ResetPasswordPage },
          { path: 'confirm-email-change', component: ConfirmEmailChangePage },
          {
            path: '',
            component: ShellComponent,
            children: [
              { path: 'dashboard', component: InsidePage },
              { path: 'bank', component: InsidePage },
            ],
          },
        ]),
        { provide: AuthService, useValue: auth },
        { provide: AuthApi, useValue: api },
      ],
    });
  });

  async function open(url: string) {
    const harness = await RouterTestingHarness.create(url);
    await harness.fixture.whenStable();
    await harness.fixture.whenStable();
    return harness.fixture.nativeElement as HTMLElement;
  }

  const url = () => TestBed.inject(Router).url;
  const settle = () => new Promise((done) => setTimeout(done));
  const button = (root: HTMLElement, label: string) =>
    Array.from(root.querySelectorAll('button')).find((b) => b.textContent?.trim() === label) as HTMLButtonElement;
  function type(root: HTMLElement, id: string, value: string) {
    const input = root.querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('sends a signed-out visitor to sign in, and back to the page asked for', async () => {
    const root = await open('/bank');
    expect(url()).toBe('/login?returnTo=%2Fbank');
    expect(root.textContent).not.toContain('Page protégée');

    account.set(user);
    status.set('authenticated');
    await settle();
    expect(url()).toBe('/bank');
  });

  it('stays on the page when the server is down: the session is not in question', async () => {
    auth['serverUnreachable'] = true;
    const root = await open('/bank');
    expect(url()).toBe('/bank');
    expect(root.textContent).toContain('Le serveur ne répond pas');
  });

  it('signs out from the rail', async () => {
    account.set(user);
    status.set('authenticated');
    const root = await open('/bank');
    button(root, 'Déconnexion').click();
    await settle();
    await settle();
    expect(auth['logout']).toHaveBeenCalledTimes(1);
    expect(url()).toBe('/login');
  });

  it('says so when signing out failed, and keeps the page', async () => {
    auth['logout'] = vi.fn().mockRejectedValue(new TypeError('network'));
    account.set(user);
    status.set('authenticated');
    const root = await open('/bank');
    button(root, 'Déconnexion').click();
    await settle();
    expect(url()).toBe('/bank');
    expect(root.querySelector('[role="alert"]')?.textContent).toContain('Le serveur est injoignable');
  });

  it('asks for the second step when the account has one', async () => {
    (auth['login'] as ReturnType<typeof vi.fn>).mockResolvedValue({ mfaRequired: true, mfaChallengeToken: 'challenge-1' });
    const root = await open('/login');
    type(root, 'email', 'ada@example.com');
    type(root, 'password', 'password1!');
    button(root, 'Se connecter').click();
    await settle();
    expect(root.querySelector('h1')?.textContent).toBe('Deuxième étape');

    type(root, 'code', '123456');
    button(root, 'Vérifier et entrer').click();
    await settle();
    expect(auth['completeMfa']).toHaveBeenCalledWith('challenge-1', '123456');
  });

  it('hands the unverified address over without writing it in the URL', async () => {
    (auth['login'] as ReturnType<typeof vi.fn>).mockRejectedValue(new ApiError(403, 'Non vérifiée', 'EMAIL_NOT_VERIFIED'));
    const root = await open('/login');
    type(root, 'email', 'ada@example.com');
    type(root, 'password', 'password1!');
    button(root, 'Se connecter').click();
    await settle();
    (Array.from(root.querySelectorAll('a')).find((a) => a.textContent === 'Recevoir un nouveau lien') as HTMLAnchorElement).click();
    await settle();
    expect(TestBed.inject(Location).path()).toBe('/resend-verification');
    expect(root.querySelector<HTMLInputElement>('#email')?.value).toBe('ada@example.com');
  });

  it('creates an account, then only shows what to do next', async () => {
    const root = await open('/register?ref=ABCDEFGH');
    expect(root.querySelector<HTMLInputElement>('#referralCode')?.value).toBe('ABCDEFGH');
    expect(root.textContent).toContain("Les autres joueurs ne voient que votre prénom et l'initiale de votre nom.");
    for (const [id, value] of Object.entries({
      firstName: 'Ada',
      lastName: 'Lovelace',
      email: 'ada@example.com',
      password: 'Machine-1843',
      confirmPassword: 'Machine-1843',
    })) {
      type(root, id, value);
    }
    button(root, 'Créer mon compte').click();
    await settle();
    expect(auth['register']).toHaveBeenCalledTimes(1);
    expect(root.querySelector('h1')?.textContent).toBe('Regardez vos e-mails');
    expect(root.querySelector('form')).toBeNull();
  });

  it('changes nothing when an e-mail link is merely opened', async () => {
    let root = await open('/verify-email?token=abc');
    expect(url()).toBe('/verify-email');
    expect(api['verifyEmail']).not.toHaveBeenCalled();
    api['verifyEmail'].mockResolvedValue({ message: 'Adresse e-mail vérifiée.' });
    button(root, 'Activer mon compte').click();
    await settle();
    expect(api['verifyEmail']).toHaveBeenCalledWith('abc');
    expect(root.textContent).toContain('Adresse e-mail vérifiée.');

    root = await openAgain('/confirm-email-change?token=def');
    expect(api['confirmEmailChange']).not.toHaveBeenCalled();
    expect(button(root, 'Confirmer cette adresse')).toBeDefined();
  });

  async function openAgain(next: string) {
    await TestBed.inject(Router).navigateByUrl(next);
    await settle();
    return document.body;
  }

  it('sets the new password in one step', async () => {
    api['resetPassword'].mockResolvedValue({ message: 'Mot de passe mis à jour.' });
    const root = await open('/reset-password?token=abc');
    type(root, 'password', 'Machine-1843');
    type(root, 'confirmPassword', 'Machine-1843');
    button(root, 'Enregistrer').click();
    await settle();
    expect(api['resetPassword']).toHaveBeenCalledWith({
      token: 'abc',
      password: 'Machine-1843',
      passwordConfirmation: 'Machine-1843',
    });
    expect(root.textContent).toContain('Mot de passe mis à jour.');
  });

  it('explains a link page opened without its link', async () => {
    const root = await open('/reset-password');
    expect(root.textContent).toContain("Cette page s'ouvre avec le lien reçu par e-mail.");
    expect(root.querySelector('form')).toBeNull();
  });

  it('paces the reset link requests', async () => {
    api['forgotPassword'].mockResolvedValue({ message: 'Envoyé.' });
    const root = await open('/forgot-password');
    type(root, 'email', 'ada@example.com');
    button(root, 'Recevoir le lien').click();
    await settle();
    expect(root.querySelector<HTMLButtonElement>('button[type="submit"]')?.disabled).toBe(true);
    expect(root.querySelector('button[type="submit"]')?.textContent?.trim()).toMatch(/^Renvoyer dans \d+ s$/);
  });

  it('presents the platform to a visitor, and nothing that is not there yet', async () => {
    const root = await open('/');
    expect(root.querySelector('h1')?.textContent).toBe('Les marchés, sans le risque du réel.');
    expect(root.querySelectorAll('.landPillars li').length).toBe(6);
    button(root, 'États-Unis').click();
    await settle();
    expect(root.querySelector('.landPlace')?.textContent).toContain('Compte en dollars');
  });

  it('takes a signed-in visitor straight to the home page', async () => {
    account.set(user);
    status.set('authenticated');
    await open('/');
    expect(url()).toBe('/dashboard');
  });
});
