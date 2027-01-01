import { inject } from '@angular/core';
import { Router, type CanActivateFn } from '@angular/router';
import { OnboardingApi } from '../core/api/onboarding-api';
import { isStaff } from '../core/api/types';
import { AuthService } from '../core/auth/auth.service';

/** Comptes pour lesquels on sait déjà qu'aucune redirection n'est due (une seule requête par session). */
const settled = new Set<string>();

/**
 * Un compte créé après l'arrivée du diagnostic, qui ne l'a ni passé ni reporté, est conduit une fois vers
 * /onboarding en arrivant sur le tableau de bord. Les comptes historiques, le personnel et toute erreur passent :
 * rien n'est bloqué.
 */
export const onboardingGuard: CanActivateFn = async () => {
  const user = inject(AuthService).user();
  const router = inject(Router);
  const api = inject(OnboardingApi);
  if (!user || isStaff(user.role) || settled.has(user.id)) return true;
  try {
    const overview = await api.overview();
    if (!overview.needsOnboarding) {
      settled.add(user.id);
      return true;
    }
    return router.parseUrl('/onboarding');
  } catch {
    return true;
  }
};
