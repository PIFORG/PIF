import { DestroyRef, Directive, computed, effect, inject, signal } from '@angular/core';
import { ActuarialApi, type ActuarialPreset, type PricingAssumptions, type PricingResult } from '../core/api/actuarial-api';
import { describeActuarialError } from './actuarial-parts.components';
import { formFromAssumptions, validateForm, type AssumptionForm } from './assumption-form';
import type { AssumptionChange } from './assumptions-form.component';

const DEBOUNCE_MS = 350;

/** Pricing studio: every change of the assumptions is priced again by the server. Nothing is stored. */
@Directive()
export abstract class PricingStudioController {
  private readonly api = inject(ActuarialApi);
  private destroyed = false;
  private controller: AbortController | null = null;

  protected readonly presets = signal<ActuarialPreset[] | null>(null);
  protected readonly presetId = signal('');
  protected readonly form = signal<AssumptionForm | null>(null);
  protected readonly result = signal<PricingResult | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly loadError = signal<string | null>(null);

  protected readonly validation = computed(() => {
    const form = this.form();
    return form ? validateForm(form) : null;
  });
  protected readonly hasErrors = computed(() => Object.keys(this.validation()?.errors ?? {}).length > 0);

  constructor() {
    void this.loadPresets();

    effect((onCleanup) => {
      const assumptions = this.validation()?.assumptions;
      if (!assumptions) return;
      const timer = window.setTimeout(() => this.price(assumptions), DEBOUNCE_MS);
      onCleanup(() => window.clearTimeout(timer));
    });

    inject(DestroyRef).onDestroy(() => {
      this.destroyed = true;
      this.controller?.abort();
    });
  }

  private async loadPresets(): Promise<void> {
    try {
      const res = await this.api.presets();
      if (this.destroyed) return;
      this.presets.set(res.presets);
      this.presetId.set(res.presets[0]?.id ?? '');
      if (res.presets[0]) this.form.set(formFromAssumptions(res.presets[0].assumptions));
    } catch (err) {
      if (!this.destroyed) this.loadError.set(describeActuarialError(err, 'Les portefeuilles d\'exemple n\'ont pas pu être chargés.'));
    }
  }

  private price(assumptions: PricingAssumptions): void {
    this.controller?.abort();
    const current = new AbortController();
    this.controller = current;
    this.busy.set(true);
    this.api
      .price(assumptions, { signal: current.signal })
      .then((res) => {
        if (current.signal.aborted) return;
        this.result.set(res);
        this.error.set(null);
      })
      .catch((err: unknown) => {
        if (current.signal.aborted || (err instanceof DOMException && err.name === 'AbortError')) return;
        this.error.set(describeActuarialError(err, "La prime n'a pas pu être calculée. Réessayez."));
      })
      .finally(() => {
        if (!current.signal.aborted) this.busy.set(false);
      });
  }

  protected update({ key, value }: AssumptionChange): void {
    this.form.update((prev) => (prev ? { ...prev, [key]: value } : prev));
    this.presetId.set('');
  }

  protected applyPreset(id: string): void {
    const preset = this.presets()?.find((p) => p.id === id);
    this.presetId.set(id);
    if (preset) this.form.set(formFromAssumptions(preset.assumptions));
  }

  protected loadScenario(form: AssumptionForm): void {
    this.form.set(form);
    this.presetId.set('');
  }
}
