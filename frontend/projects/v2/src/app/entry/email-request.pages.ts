import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ForgotPasswordController } from '@pif/auth/forgot-password/forgot-password.controller';
import { ResendVerificationController } from '@pif/auth/resend-verification/resend-verification.controller';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { EntryFrameComponent } from './entry-frame.component';

const IMPORTS = [RouterLink, EntryFrameComponent, FormErrorComponent, FormSuccessComponent, FormFieldComponent];

/** /forgot-password. The answer is the same whether or not the address has an account. */
@Component({
  selector: 'mtr-forgot-password-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: IMPORTS,
  templateUrl: './email-request.page.html',
})
export class ForgotPasswordPage extends ForgotPasswordController {
  protected readonly heading = 'Mot de passe oublié';
  protected readonly lead = 'Si un compte existe à cette adresse, un lien y sera envoyé.';
  protected readonly action = 'Recevoir le lien';
}

/** /resend-verification. */
@Component({
  selector: 'mtr-resend-verification-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: IMPORTS,
  templateUrl: './email-request.page.html',
})
export class ResendVerificationPage extends ResendVerificationController {
  protected readonly heading = 'Activer votre compte';
  protected readonly lead = 'Le nouveau lien remplace les précédents.';
  protected readonly action = 'Renvoyer le lien';
}
