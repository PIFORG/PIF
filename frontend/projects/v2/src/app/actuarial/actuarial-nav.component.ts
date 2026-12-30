import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { ACTUARIAL_WORKSPACES } from '@pif/actuarial/actuarial-parts.components';

/** The eight pages of the actuarial lab, in pills under the title. */
@Component({
  selector: 'mtr-actuarial-nav',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, RouterLinkActive],
  template: `
    <nav aria-label="Pages d'actuariat">
      @for (w of workspaces; track w.id) {
        <a class="k-switch" [routerLink]="w.href" routerLinkActive="on" [routerLinkActiveOptions]="{ exact: true }" ariaCurrentWhenActive="page">{{ w.title }}</a>
      }
    </nav>
  `,
  styles: `
    nav {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
      margin-bottom: 16px;
    }
    a {
      flex: none;
      text-decoration: none;
    }
    .on {
      border-color: color-mix(in srgb, var(--k-cyan) 35%, transparent);
      color: var(--k-cyan);
    }
    @media (max-width: 700px) {
      nav {
        flex-wrap: nowrap;
        overflow-x: auto;
        scrollbar-width: none;
      }
    }
  `,
})
export class ActuarialNavComponent {
  protected readonly workspaces = ACTUARIAL_WORKSPACES;
}
