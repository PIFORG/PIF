import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { OnboardingController } from '@pif/onboarding/onboarding.controller';
import { EntryBrandComponent } from './entry-frame.component';

/** /onboarding: one task on screen, without the shell. Three steps: choose a method, take it, see one's level. */
@Component({
  selector: 'mtr-onboarding-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, EntryBrandComponent],
  templateUrl: './onboarding.page.html',
  styleUrls: ['./entry.css', './onboarding.page.css'],
})
export class OnboardingPage extends OnboardingController {
  /** Stopping is asked once more, since the answers given are lost. */
  protected readonly leaving = signal(false);

  protected async leave(): Promise<void> {
    await this.abandonNow();
    this.leaving.set(false);
  }
}
