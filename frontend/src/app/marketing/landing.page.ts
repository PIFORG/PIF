import { afterNextRender, ChangeDetectionStrategy, Component, DOCUMENT, effect, inject, Injector } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import '../../styles/lazy-marketing';
import { AuthService } from '../core/auth/auth.service';
import { BrandLockupComponent } from '../shared/brand/brand.component';
import { IconComponent } from '../shared/icon/icon.component';
import { ThemeToggleComponent } from '../shared/theme-toggle/theme-toggle.component';
import { DISCLAIMER, LIVE_NOW, PILLARS, STEPS } from './landing-content';
import { ProductPreviewComponent } from './product-preview.component';

/** `/`: landing page. Signed-in visitors go straight to the dashboard. */
@Component({
  selector: 'mtr-landing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, BrandLockupComponent, IconComponent, ThemeToggleComponent, ProductPreviewComponent],
  host: { style: 'display: contents', '(click)': 'onSectionLink($event)' },
  templateUrl: './landing.page.html',
})
export class LandingPage {
  private readonly document = inject(DOCUMENT);
  protected readonly status = inject(AuthService).status;
  protected readonly pillars = PILLARS;
  protected readonly steps = STEPS.map((step, i) => ({ ...step, index: String(i + 1).padStart(2, '0') }));
  protected readonly liveNow = LIVE_NOW;
  protected readonly disclaimer = DISCLAIMER;

  constructor() {
    const router = inject(Router);
    const injector = inject(Injector);
    let initialHashHandled = false;
    effect(() => {
      const status = this.status();
      if (status === 'authenticated') void router.navigateByUrl('/dashboard', { replaceUrl: true });
      if (status !== 'unauthenticated' || initialHashHandled) return;
      initialHashHandled = true;
      // The router resets scroll to the top after each navigation (scrollPositionRestoration: 'top').
      afterNextRender(() => setTimeout(() => this.sectionFor(this.document.location.hash)?.scrollIntoView()), {
        injector,
      });
    });
  }

  /**
   * Same-page `#section` links: a hash change would be a router navigation that scrolls back to the top,
   * so the jump is done without notifying the router.
   */
  protected onSectionLink(event: MouseEvent): void {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
      return;
    }
    const hash = (event.target as Element | null)?.closest('a[href^="#"]')?.getAttribute('href');
    const section = hash ? this.sectionFor(hash) : null;
    if (!hash || !section) return;
    event.preventDefault();
    const history = this.document.defaultView?.history;
    if (this.document.location.hash !== hash) history?.pushState(history.state, '', hash);
    section.scrollIntoView();
  }

  private sectionFor(hash: string): HTMLElement | null {
    const id = decodeURIComponent(hash.replace(/^#/, ''));
    return id ? this.document.getElementById(id) : null;
  }
}
