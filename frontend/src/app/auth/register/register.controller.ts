import { Directive, effect, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { describeApiError } from '../../core/api/errors';
import { AuthService } from '../../core/auth/auth.service';
import { FormModel } from '../../core/forms/form-model';
import { PASSWORD_HINT, validateRegister } from '../../core/validation/validators';

/** Account creation; `?ref=` fills the referral code. */
@Directive()
export abstract class RegisterController {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly passwordHint = PASSWORD_HINT;
  protected readonly error = signal<string | null>(null);
  protected readonly success = signal<string | null>(null);
  protected readonly form = new FormModel(
    { firstName: '', lastName: '', email: '', password: '', confirmPassword: '', referralCode: '' },
    validateRegister,
    {
      firstName: 'firstName',
      lastName: 'lastName',
      email: 'email',
      password: 'password',
      confirmPassword: 'confirmPassword',
      referralCode: 'referralCode',
    },
  );

  constructor() {
    // Lien de parrainage : /register?ref=CODE
    const ref = this.route.snapshot.queryParamMap.get('ref');
    if (ref) this.form.set('referralCode', ref.slice(0, 20));
    effect(() => {
      if (this.auth.status() === 'authenticated') {
        void this.router.navigateByUrl('/dashboard', { replaceUrl: true });
      }
    });
  }

  protected onSubmit(event: Event): Promise<void> {
    return this.form.submit(event, async (values) => {
      this.error.set(null);
      this.success.set(null);
      try {
        await this.auth.register({
          email: values.email,
          password: values.password,
          passwordConfirmation: values.confirmPassword,
          firstName: values.firstName,
          lastName: values.lastName,
          ...(values.referralCode ? { referralCode: values.referralCode } : {}),
        });
        this.success.set(
          'Si cette adresse peut être enregistrée, vous recevrez bientôt un message de vérification.',
        );
      } catch (err) {
        this.error.set(describeApiError(err, 'Échec de l\'inscription. Veuillez réessayer.'));
      }
    });
  }
}
