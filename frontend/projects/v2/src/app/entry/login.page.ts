import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LoginController } from '@pif/auth/login/login.controller';
import { FormErrorComponent, FormSuccessComponent } from '@pif/shared/form-messages.component';
import { EntryFrameComponent } from './entry-frame.component';

/** /login: e-mail and password, then the code of the second step when the account asks for it. */
@Component({
  selector: 'mtr-login-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, EntryFrameComponent, FormErrorComponent, FormSuccessComponent],
  templateUrl: './login.page.html',
})
export class LoginPage extends LoginController {}
