import { DestroyRef, Directive, inject, input, output, signal } from '@angular/core';
import { ActuarialApi, type ScenarioSummary } from '../core/api/actuarial-api';
import { hasErrorCode } from '../core/api/errors';
import { probability, ratio, tnd } from './actuarial-format';
import { describeActuarialError, type ActuarialMessage } from './actuarial-parts.components';
import { formFromAssumptions, validateForm, type AssumptionForm } from './assumption-form';

const SCENARIO_NAME = /^[\p{L}\p{N} .,'&()%+/-]{1,80}$/u;

/** The user's saved pricing scenarios: list, save, load, delete. */
@Directive()
export abstract class ScenariosController {
  private readonly api = inject(ActuarialApi);
  private destroyed = false;

  readonly form = input.required<AssumptionForm | null>();
  /** Assumptions of a stored scenario, to be recalculated with the current model. */
  readonly loaded = output<AssumptionForm>();

  protected readonly scenarios = signal<ScenarioSummary[] | null>(null);
  protected readonly limit = signal(50);
  protected readonly name = signal('');
  protected readonly message = signal<ActuarialMessage | null>(null);
  protected readonly pending = signal(false);
  protected readonly tnd = tnd;
  protected readonly ratio = ratio;
  protected readonly probability = probability;

  protected scenariosDescription(): string {
    return `Hypothèses et résultats calculés côté serveur, privés. Jusqu’à ${this.limit()}.`;
  }

  constructor() {
    void this.refresh();
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
  }

  private async refresh(): Promise<void> {
    try {
      const res = await this.api.scenarios();
      if (this.destroyed) return;
      this.scenarios.set(res.scenarios);
      this.limit.set(res.limit);
    } catch (err) {
      if (this.destroyed) return;
      this.scenarios.set([]);
      this.message.set({ tone: 'error', text: describeActuarialError(err, 'Vos scénarios enregistrés n\'ont pas pu être chargés.') });
    }
  }

  protected async save(event: Event): Promise<void> {
    event.preventDefault();
    const trimmed = this.name().trim();
    if (!SCENARIO_NAME.test(trimmed)) {
      this.message.set({ tone: 'error', text: "Utilisez 1 à 80 lettres, chiffres, espaces ou . , ' & ( ) % + / -" });
      return;
    }
    const form = this.form();
    const assumptions = form ? validateForm(form).assumptions : null;
    if (!assumptions) {
      this.message.set({ tone: 'error', text: 'Corrigez les hypothèses avant d’enregistrer.' });
      return;
    }
    this.pending.set(true);
    try {
      await this.api.saveScenario(trimmed, assumptions);
      if (this.destroyed) return;
      this.name.set('');
      this.message.set({ tone: 'ok', text: `« ${trimmed} » enregistré.` });
      await this.refresh();
    } catch (err) {
      if (this.destroyed) return;
      this.message.set({
        tone: 'error',
        text: hasErrorCode(err, 'SCENARIO_NAME_TAKEN') ? 'Vous avez déjà un scénario avec ce nom.' : describeActuarialError(err, 'Le scénario n\'a pas pu être enregistré.'),
      });
    } finally {
      this.pending.set(false);
    }
  }

  protected async load(s: ScenarioSummary): Promise<void> {
    try {
      const detail = await this.api.scenario(s.id);
      if (this.destroyed) return;
      this.loaded.emit(formFromAssumptions(detail.inputs));
      this.message.set({ tone: 'ok', text: `« ${s.name} » chargé. Les résultats sont recalculés avec le modèle actuel.` });
    } catch (err) {
      if (!this.destroyed) this.message.set({ tone: 'error', text: describeActuarialError(err, 'Le scénario n\'a pas pu être chargé.') });
    }
  }

  protected async remove(s: ScenarioSummary): Promise<void> {
    if (!window.confirm(`Supprimer le scénario « ${s.name} » ?`)) return;
    try {
      await this.api.deleteScenario(s.id);
      if (this.destroyed) return;
      this.message.set({ tone: 'ok', text: `« ${s.name} » supprimé.` });
      await this.refresh();
    } catch (err) {
      if (!this.destroyed) this.message.set({ tone: 'error', text: describeActuarialError(err, 'Le scénario n\'a pas pu être supprimé.') });
    }
  }
}
