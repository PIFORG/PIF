import { ChangeDetectionStrategy, Component } from '@angular/core';
import { ScenariosController } from '@pif/actuarial/scenarios.controller';
import { dt, shortDate } from './actuarial-text';

/** The user's own pricing scenarios: private, computed again by the server when opened. */
@Component({
  selector: 'mtr-saved-scenarios',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="k-cardHead"><h2>Vos scénarios</h2></div>
    <div class="body">
      <form class="row" (submit)="save($event)">
        <span class="k-field"><input aria-label="Nom du scénario" placeholder="Nom du scénario" maxlength="80" autocomplete="off" [value]="name()" (input)="name.set($any($event.target).value)" /></span>
        <button type="submit" class="k-pill" [disabled]="pending() || !form()">Enregistrer</button>
      </form>
      @if (message(); as m) {
        <p [class.k-error]="m.tone === 'error'" [class.up]="m.tone === 'ok'" role="status">{{ m.text }}</p>
      }
      <ul class="saved">
        @for (s of scenarios() ?? []; track s.id) {
          <li>
            <span>{{ s.name }}<span class="faint free">{{ dt(s.headline.grossPremiumPerPolicy, 2) }} par contrat, le {{ shortDate(s.updatedAt) }}</span></span>
            <button type="button" class="k-pill" (click)="load(s)">Ouvrir</button>
            <button type="button" class="k-pill" (click)="remove(s)" [attr.aria-label]="'Supprimer ' + s.name">Supprimer</button>
          </li>
        } @empty {
          <li class="muted">Aucun scénario enregistré. Ils sont privés, {{ limit() }} au plus.</li>
        }
      </ul>
    </div>
  `,
  styleUrls: ['../lab/lab.css', './actuarial.css'],
  styles: `
    .free {
      display: block;
    }
  `,
})
export class SavedScenariosComponent extends ScenariosController {
  protected readonly dt = dt;
  protected readonly shortDate = shortDate;
}
