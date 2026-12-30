import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ConfirmEmailChangeController } from '@pif/auth/confirm-email-change/confirm-email-change.controller';
import { ResetPasswordController } from '@pif/auth/reset-password/reset-password.controller';
import { VerifyEmailController } from '@pif/auth/verify-email/verify-email.controller';
import { PasswordFieldComponent } from '@pif/shared/fields/password-field.component';
import { PasswordStrengthHintComponent } from '@pif/shared/fields/password-strength-hint.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { EntryFrameComponent } from './entry-frame.component';

const IMPORTS = [RouterLink, EntryFrameComponent, FormErrorComponent, FormSuccessComponent];

/** Pages opened from an e-mail. Opening one changes nothing (mail scanners open links too): the button does. */

/** /verify-email. */
@Component({
  selector: 'mtr-verify-email-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: IMPORTS,
  template: `
    <mtr-entry-frame heading="Activer votre compte">
      <mtr-form-error [message]="error()" />
      <mtr-form-success [message]="success()" />
      @if (success()) {
        <a class="k-cta" routerLink="/login">Se connecter</a>
      } @else if (token()) {
        <p class="muted">Confirmez que cette adresse e-mail est la vôtre.</p>
        <button type="button" class="k-cta" (click)="confirm()" [disabled]="busy()">
          {{ busy() ? 'Activation…' : 'Activer mon compte' }}
        </button>
      } @else {
        <p class="muted">Cette page s'ouvre avec le lien reçu par e-mail.</p>
      }
      <ng-container ngProjectAs="[entryFoot]">
        @if (!success()) {
          <a routerLink="/resend-verification">Recevoir un nouveau lien</a>
        }
      </ng-container>
    </mtr-entry-frame>
  `,
})
export class VerifyEmailPage extends VerifyEmailController {}

/** /reset-password. */
@Component({
  selector: 'mtr-reset-password-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...IMPORTS, PasswordFieldComponent, PasswordStrengthHintComponent],
  template: `
    <mtr-entry-frame heading="Nouveau mot de passe" [lead]="token() && !success() ? 'Toutes vos sessions ouvertes seront fermées.' : undefined">
      <mtr-form-error [message]="error()" />
      <mtr-form-success [message]="success()" />
      @if (success()) {
        <a class="k-cta" routerLink="/login">Se connecter</a>
      } @else if (token()) {
        <form (submit)="onSubmit($event)" novalidate>
          <mtr-password-field
            fieldId="password"
            label="Nouveau mot de passe"
            autocomplete="new-password"
            [hint]="passwordHint"
            name="password"
            [error]="form.errors().password"
            [value]="form.values().password"
            (valueChange)="form.set('password', $event)"
          />
          <mtr-password-strength-hint [password]="form.values().password" />
          <mtr-password-field
            fieldId="confirmPassword"
            label="Confirmer le mot de passe"
            autocomplete="new-password"
            name="confirmPassword"
            [error]="form.errors().confirmPassword"
            [value]="form.values().confirmPassword"
            (valueChange)="form.set('confirmPassword', $event)"
          />
          <button type="submit" class="k-cta" [disabled]="form.submitting()">
            {{ form.submitting() ? 'Enregistrement…' : 'Enregistrer' }}
          </button>
        </form>
      } @else {
        <p class="muted">Cette page s'ouvre avec le lien reçu par e-mail.</p>
      }
      <ng-container ngProjectAs="[entryFoot]">
        @if (!success()) {
          <a routerLink="/forgot-password">Recevoir un nouveau lien</a>
        }
      </ng-container>
    </mtr-entry-frame>
  `,
})
export class ResetPasswordPage extends ResetPasswordController {}

/** /confirm-email-change. */
@Component({
  selector: 'mtr-confirm-email-change-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: IMPORTS,
  template: `
    <mtr-entry-frame heading="Nouvelle adresse e-mail">
      <mtr-form-error [message]="error()" />
      <mtr-form-success [message]="success()" />
      @if (success()) {
        <a class="k-cta" routerLink="/login">Se connecter</a>
      } @else if (token()) {
        <p class="muted">Elle remplacera l'ancienne pour vous connecter. Tous vos appareils seront déconnectés.</p>
        <button type="button" class="k-cta" (click)="confirm()" [disabled]="busy()">
          {{ busy() ? 'Confirmation…' : 'Confirmer cette adresse' }}
        </button>
      } @else {
        <p class="muted">Cette page s'ouvre avec le lien reçu par e-mail.</p>
      }
    </mtr-entry-frame>
  `,
})
export class ConfirmEmailChangePage extends ConfirmEmailChangeController {}
