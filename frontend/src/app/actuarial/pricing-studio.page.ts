import '../../styles/lazy-actuarial';
import { ChangeDetectionStrategy, Component } from '@angular/core';
import { FR } from '../core/i18n/fr';
import { IconComponent } from '../shared/icon/icon.component';
import { PageHeadingComponent } from '../shared/page-heading/page-heading.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { ActuarialTabsComponent, EstimateNoteComponent } from './actuarial-parts.components';
import { AssumptionsFormComponent } from './assumptions-form.component';
import {
  FrequencyPanelComponent,
  LossDistributionPanelComponent,
  PremiumBuildUpComponent,
  PremiumKpisComponent,
  PricingFormulaPanelComponent,
  PricingSensitivityPanelComponent,
  SeverityPanelComponent,
} from './pricing-results.components';
import { PricingStudioController } from './pricing-studio.controller';
import { ScenariosController } from './scenarios.controller';


@Component({
  selector: 'mtr-scenarios-panel',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  template: `
    <section mtr-panel panelId="scenarios" heading="Scénarios enregistrés" [description]="scenariosDescription()">
      <form class="ac-saveForm" (submit)="save($event)">
        <div class="field">
          <label class="field-label" for="act-scenario-name">Nom du scénario</label>
          <input id="act-scenario-name" class="input" maxlength="80" autocomplete="off" [value]="name()" (input)="name.set($any($event.target).value)" />
        </div>
        <button type="submit" class="btn btn-secondary" [disabled]="pending() || !name().trim()">{{ pending() ? 'Enregistrement…' : 'Enregistrer les hypothèses actuelles' }}</button>
      </form>
      @if (message(); as m) {
        <p [class]="m.tone === 'error' ? 'field-error' : 'field-hint'" [attr.role]="m.tone === 'error' ? 'alert' : 'status'">{{ m.text }}</p>
      }
      @if (scenarios() === null) {
        <div mtr-panel-skeleton [rows]="2"></div>
      } @else if (scenarios()!.length === 0) {
        <div mtr-empty-state icon="info" heading="Aucun scénario enregistré" description="Enregistrez les hypothèses actuelles pour les comparer plus tard."></div>
      } @else {
        <div class="table-wrap ac-rows">
          <table class="data-table">
            <caption class="sr-only">Vos scénarios de tarification enregistrés</caption>
            <thead>
              <tr>
                <th scope="col">Nom</th>
                <th scope="col" class="num">Prime par police</th>
                <th scope="col" class="num">Ratio combiné</th>
                <th scope="col" class="num">P(perte technique)</th>
                <th scope="col"><span class="sr-only">Actions</span></th>
              </tr>
            </thead>
            <tbody>
              @for (s of scenarios(); track s.id) {
                <tr>
                  <th scope="row">
                    {{ s.name }}
                    @if (s.stale) {
                      <span class="ac-hint">Enregistré avec une version antérieure du modèle</span>
                    }
                  </th>
                  <td class="num">{{ tnd(s.headline.grossPremiumPerPolicy) }}</td>
                  <td class="num">{{ ratio(s.headline.combinedRatio, 1) }}</td>
                  <td class="num">{{ probability(s.headline.probabilityOfUnderwritingLoss) }}</td>
                  <td>
                    <div class="ac-rowActions">
                      <button type="button" class="btn btn-ghost btn-sm" (click)="load(s)">Charger<span class="sr-only"> {{ s.name }}</span></button>
                      <button type="button" class="btn btn-ghost btn-sm" (click)="remove(s)">Supprimer<span class="sr-only"> {{ s.name }}</span></button>
                    </div>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </section>
  `,
})
export class ScenariosPanelComponent extends ScenariosController {}

/** /actuarial/pricing: pricing studio. */
@Component({
  selector: 'mtr-pricing-studio-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    IconComponent,
    PageHeadingComponent,
    ...WORKSPACE_PRIMITIVES,
    ActuarialTabsComponent,
    EstimateNoteComponent,
    AssumptionsFormComponent,
    PremiumKpisComponent,
    PremiumBuildUpComponent,
    LossDistributionPanelComponent,
    FrequencyPanelComponent,
    SeverityPanelComponent,
    PricingSensitivityPanelComponent,
    PricingFormulaPanelComponent,
    ScenariosPanelComponent,
  ],
  host: { style: 'display: contents' },
  templateUrl: './pricing-studio.page.html',
})
export class PricingStudioPage extends PricingStudioController {
  protected readonly copy = FR.actuarial;
}
