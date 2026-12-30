import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { OnboardingController } from './onboarding.controller';

/**
 * Diagnostic d'onboarding en trois écrans : choisir sa méthode, la réaliser, découvrir son niveau.
 * Le score et le niveau viennent du serveur ; cette page n'envoie que des choix.
 */
@Component({
  selector: 'mtr-onboarding-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink],
  templateUrl: './onboarding.page.html',
  styleUrl: './onboarding.page.css',
})
export class OnboardingPage extends OnboardingController {}
