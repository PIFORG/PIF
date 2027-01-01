import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { filter, map } from 'rxjs';
import { describeApiError } from '@pif/core/api/errors';
import { HealthApi, type ServiceHealth } from '@pif/core/api/health';
import { AuthService } from '@pif/core/auth/auth.service';
import { accessRedirect } from '@pif/core/auth/guards';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { FinboursaPanelComponent } from '../finboursa/finboursa-panel.component';
import { NewsTapeComponent } from './news-tape.component';
import { QuotesTapeComponent } from './quotes-tape.component';
import { ThemeSwitchComponent } from '../shared/theme-switch.component';
import { findSection, isTabActive, rolesFor, sectionsForRole } from './sections';

/** Frame of every page: the kit's side rail (one icon per section), then the tabs of the open section. */
@Component({
  selector: 'mtr-shell',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, RouterLink, IconComponent, FinboursaPanelComponent, NewsTapeComponent, QuotesTapeComponent, ThemeSwitchComponent],
  templateUrl: './shell.component.html',
  styleUrl: './shell.component.css',
})
export class ShellComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly status = this.auth.status;
  protected readonly unreachable = computed(() => this.status() === 'unauthenticated' && this.auth.serverUnreachable);
  protected readonly leaving = signal(false);
  protected readonly leaveError = signal<string | null>(null);
  /** State of the server and its database, read again as one moves from page to page. */
  protected readonly health = signal<ServiceHealth | null>(null);
  protected readonly healthText: Record<ServiceHealth, string> = { online: 'En ligne', degraded: 'Base arrêtée', offline: 'Hors ligne' };
  private readonly content = viewChild<ElementRef<HTMLElement>>('content');

  private readonly url = toSignal(
    this.router.events.pipe(
      filter((e) => e instanceof NavigationEnd),
      map((e) => e.urlAfterRedirects),
    ),
    { initialValue: this.router.url },
  );
  protected readonly path = computed(() => this.url().split(/[?#]/)[0]);
  private readonly sections = computed(() => sectionsForRole(this.auth.user()?.role));
  protected readonly main = computed(() => this.sections().filter((s) => !s.foot));
  protected readonly foot = computed(() => this.sections().filter((s) => s.foot));
  protected readonly section = computed(() => {
    const id = findSection(this.path())?.id;
    return this.sections().find((s) => s.id === id) ?? null;
  });
  /** Section tabs, or null when the section is a single page. */
  protected readonly tabs = computed(() => {
    const tabs = this.section()?.tabs ?? [];
    return tabs.length > 1 ? tabs.map((t) => ({ ...t, active: isTabActive(t, this.path()) })) : null;
  });

  constructor() {
    // Signed out (or a session that has just ended): sign in, then come back to the same page.
    effect(() => {
      if (this.status() === 'loading' || this.unreachable() || this.leaving()) return;
      const target = this.redirection();
      if (target) void this.router.navigateByUrl(target, { replaceUrl: true });
    });
    const health = inject(HealthApi);
    effect(() => {
      this.path();
      if (this.status() === 'authenticated') untracked(() => void health.fetchServiceHealth().then((h) => this.health.set(h)));
    });
    // While the server is stopped, the page tries again by itself and comes back as soon as it answers.
    effect((onCleanup) => {
      if (!this.unreachable()) return;
      const timer = window.setInterval(() => this.retry(), 5_000);
      onCleanup(() => window.clearInterval(timer));
    });
  }

  /** Where to go instead, or null. The server refuses anyway: this only avoids an empty page. */
  private redirection(): string | null {
    const path = this.path();
    const roles = rolesFor(path);
    const user = this.auth.user();
    // The first administration page holds the accounts: other staff land on the first one they may open.
    if (user && path === '/admin' && roles && !roles.includes(user.role)) {
      const first = this.sections().find((s) => s.id === 'admin')?.tabs[0]?.href;
      if (first) return first;
    }
    return accessRedirect(user, this.router.url, { roles, requireEmailVerified: roles !== undefined });
  }

  /** Ends the session on the server too; on failure one stays signed in, and is told so. */
  protected async signOut(): Promise<void> {
    if (this.leaving()) return;
    this.leaving.set(true);
    this.leaveError.set(null);
    try {
      await this.auth.logout();
      await this.router.navigateByUrl('/login', { replaceUrl: true });
    } catch (err) {
      this.leaveError.set(describeApiError(err, 'La déconnexion a échoué : votre session est toujours ouverte.'));
    } finally {
      this.leaving.set(false);
    }
  }

  protected toContent(event: Event): void {
    event.preventDefault();
    this.content()?.nativeElement.focus();
  }

  protected retry(): void {
    void this.auth.resume();
  }
}
