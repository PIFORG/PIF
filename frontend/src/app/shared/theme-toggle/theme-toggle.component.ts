import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { ThemeService } from '../../core/theme/theme.service';

@Component({
  selector: 'mtr-theme-toggle',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { style: 'display: contents' },
  styleUrl: './theme-toggle.component.css',
  template: `
    <button type="button" class="toggle" (click)="choice.toggle()" [attr.aria-label]="label()" [attr.title]="label()">
      @if (theme() === 'light') {
        <svg viewBox="0 0 20 20" width="18" height="18" aria-hidden="true">
          <path d="M15.5 12.6A6.5 6.5 0 0 1 7.4 4.5a6.5 6.5 0 1 0 8.1 8.1Z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round" />
        </svg>
      } @else {
        <svg viewBox="0 0 20 20" width="18" height="18" aria-hidden="true">
          <circle cx="10" cy="10" r="3.4" fill="none" stroke="currentColor" stroke-width="1.6" />
          <path d="M10 2.5v2M10 15.5v2M2.5 10h2M15.5 10h2M4.7 4.7l1.4 1.4M13.9 13.9l1.4 1.4M4.7 15.3l1.4-1.4M13.9 6.1l1.4-1.4" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />
        </svg>
      }
    </button>
  `,
})
export class ThemeToggleComponent {
  protected readonly choice = inject(ThemeService);
  protected readonly theme = this.choice.theme;
  protected readonly label = computed(() => (this.theme() === 'light' ? 'Passer au thème sombre' : 'Passer au thème clair'));
}
