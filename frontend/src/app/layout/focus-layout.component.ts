import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { ProtectedRouteComponent } from '../auth/protected-route.component';

/** Signed-in page without the workspace shell: one task on screen (the onboarding diagnostic). */
@Component({
  selector: 'mtr-focus-layout',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, ProtectedRouteComponent],
  host: { style: 'display: contents' },
  template: `
    <mtr-protected-route>
      <ng-template><router-outlet /></ng-template>
    </mtr-protected-route>
  `,
})
export class FocusLayoutComponent {}
