import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';

/** What the server answered, kept in sight; a staff account without its second step is told where to turn it on. */
@Component({
  selector: 'mtr-admin-messages',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  template: `
    @if (error(); as message) {
      <p class="k-banner" data-tone="neg" role="alert">
        <span>{{ message }}</span>
        @if (secondStep()) {
          <a class="k-pill go" routerLink="/settings/security">L'activer</a>
        }
      </p>
    }
    @if (success(); as message) {
      <p class="k-banner" data-tone="pos" role="status"><span>{{ message }}</span></p>
    }
  `,
  styles: `
    :host { position: sticky; z-index: 3; top: 0; display: grid; gap: 8px; }
    :host:has(p) { margin-bottom: 16px; }
    p { background-color: var(--k-card); }
    .go { color: var(--k-text); text-decoration: none; }
  `,
})
export class AdminMessagesComponent {
  private readonly auth = inject(AuthService);
  readonly error = input<string | null>(null);
  readonly success = input<string | null>(null);
  protected readonly secondStep = computed(
    () => !!this.error()?.includes('deux étapes') && this.auth.user()?.mfaEnabled === false,
  );
}
