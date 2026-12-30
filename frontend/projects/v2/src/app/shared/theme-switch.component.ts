import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ThemeService } from '@pif/core/theme/theme.service';

/** Changes the theme; shows the one it leads to. The frame around it gives its look to the button. */
@Component({
  selector: 'mtr-theme-switch',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  styles: `
    button { display: grid; justify-items: center; gap: 2px; width: 100%; padding: 0; border: 0; background: none; color: var(--k-text-2); font-size: 11px; line-height: 14px; cursor: pointer; }
    button:hover { color: var(--k-text); }
    .disc { display: grid; place-items: center; width: 40px; height: 40px; }
  `,
  template: `
    <button type="button" (click)="choice.toggle()" [attr.aria-label]="'Passer au thème ' + next()">
      <span class="disc">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          @if (next() === 'clair') {
            <circle cx="12" cy="12" r="4" />
            <path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M5.6 18.4 7 17M17 7l1.4-1.4" />
          } @else {
            <path d="M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10Z" />
          }
        </svg>
      </span>
      {{ next() === 'clair' ? 'Clair' : 'Sombre' }}
    </button>
  `,
})
export class ThemeSwitchComponent {
  protected readonly choice = inject(ThemeService);
  protected readonly next = computed(() => (this.choice.theme() === 'dark' ? 'clair' : 'sombre'));
}
