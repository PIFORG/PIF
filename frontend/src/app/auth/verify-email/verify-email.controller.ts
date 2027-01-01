import { Directive, inject, signal } from '@angular/core';
import { AuthApi } from '../../core/api/auth-api';
import { describeApiError } from '../../core/api/errors';
import { takeUrlToken } from '../../core/auth/url-token';

/** Verifies the address, only when the person confirms. */
@Directive()
export abstract class VerifyEmailController {
  private readonly api = inject(AuthApi);

  protected readonly token = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly success = signal<string | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    takeUrlToken((token) => this.token.set(token));
  }

  protected async confirm(): Promise<void> {
    const token = this.token();
    if (!token) {
      this.error.set('Lien incomplet. Rouvrez le lien reçu par e-mail.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.success.set(null);
    try {
      const res = await this.api.verifyEmail(token);
      this.success.set(res.message || 'E-mail vérifié. Vous pouvez vous connecter.');
      this.token.set(null);
    } catch (err) {
      this.error.set(describeApiError(err, 'Échec de la vérification. Le lien a peut-être expiré.'));
    } finally {
      this.busy.set(false);
    }
  }
}
