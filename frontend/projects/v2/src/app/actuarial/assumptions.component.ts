import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import type { AssumptionForm, FormErrors } from '@pif/actuarial/assumption-form';
import type { AssumptionChange } from '@pif/actuarial/assumptions-form.component';
import { SliderFieldComponent } from './slider-field.component';

/** The assumptions of an insurance portfolio: how often, how much, what it costs to run, how careful the insurer is. */
@Component({
  selector: 'mtr-assumptions',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [SliderFieldComponent],
  templateUrl: './assumptions.component.html',
  styles: `
    :host {
      display: grid;
      gap: 20px;
    }
    fieldset {
      display: grid;
      gap: 12px;
      min-width: 0;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      margin-bottom: 10px;
      padding: 0;
      font-weight: 600;
    }
    .kinds {
      display: flex;
      flex-wrap: wrap;
      gap: 4px;
    }
  `,
})
export class AssumptionsComponent {
  readonly form = input.required<AssumptionForm>();
  readonly errors = input<FormErrors>({});
  readonly changed = output<AssumptionChange>();

  protected set(key: keyof AssumptionForm, value: string): void {
    this.changed.emit({ key, value });
  }

  /** θ is a percentage and k a multiple of the standard deviation: the figure of one means nothing for the other. */
  protected loading(method: AssumptionForm['loadingMethod']): void {
    if (method === this.form().loadingMethod) return;
    this.set('loadingMethod', method);
    if (method !== 'NONE') this.set('loadingParameter', method === 'EXPECTED_VALUE' ? '10' : '0.25');
  }
}
