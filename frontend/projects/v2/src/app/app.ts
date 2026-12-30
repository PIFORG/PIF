import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';

/** Root of the new front: starts the session restore at once (the refresh cookie is shared with the current front). */
@Component({
  selector: 'mtr-root',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet],
  host: { style: 'display: contents' },
  template: `<router-outlet />`,
})
export class App {
  constructor() {
    inject(AuthService);
  }
}
