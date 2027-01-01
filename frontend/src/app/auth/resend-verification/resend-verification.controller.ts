import { Location } from '@angular/common';
import { Directive, inject, signal } from '@angular/core';
import { AuthApi } from '../../core/api/auth-api';
import { describeApiError } from '../../core/api/errors';
import { createCooldown } from '../../core/forms/cooldown';
import { FormModel } from '../../core/forms/form-model';
import { validateEmailOnly } from '../../core/validation/validators';

/** Address typed on the sign-in page: handed over by the router state, never written in the URL. */
function emailFromSignIn(): string {
  const state = inject(Location).getState() as { email?: unknown } | null;
  return typeof state?.email === 'string' ? state.email : '';
}

/** Asks for a new verification link. */
@Directive()
export abstract class ResendVerificationController {
  private readonly api = inject(AuthApi);

  protected readonly error = signal<string | null>(null);
  protected readonly success = signal<string | null>(null);
  protected readonly form = new FormModel(
    { email: emailFromSignIn() },
    validateEmailOnly,
    { email: 'email' },
  );
  protected readonly cooldown = createCooldown(60);

  protected onSubmit(event: Event): Promise<void> {
    return this.form.submit(event, async (values) => {
      this.error.set(null);
      this.success.set(null);
      try {
        const res = await this.api.resendVerification(values.email);
        this.success.set(
          res.message ||
            'Si cette adresse est enregistrée et non vérifiée, un nouveau lien a été envoyé.',
        );
        this.cooldown.start();
      } catch (err) {
        this.error.set(describeApiError(err, 'Impossible de renvoyer l\'e-mail de vérification.'));
      }
    });
  }
}
