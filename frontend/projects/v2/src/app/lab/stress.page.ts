import { ChangeDetectionStrategy, Component, computed, signal } from '@angular/core';
import type { FactorDefinition } from '@pif/core/api/stress-api';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { StressTestingController } from '@pif/stress/stress-testing.controller';

type View = 'why' | 'who' | 'table' | 'credit' | 'compare' | 'ai' | 'bank';

/** /stress-testing: shocks on one side, what becomes of three banks on the other. The AI answers while a slider moves. */
@Component({
  selector: 'mtr-stress-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [LineChartComponent],
  templateUrl: './stress.page.html',
  styleUrls: ['../shared/accounts.css', './lab.css', './stress.page.css'],
})
export class StressPage extends StressTestingController {
  protected readonly views: { id: View; label: string }[] = [
    { id: 'why', label: "D'où vient la baisse" },
    { id: 'who', label: 'Qui paie' },
    { id: 'table', label: 'Avant et après' },
    { id: 'credit', label: 'Crédits' },
    { id: 'compare', label: 'Face à la banque participative' },
    { id: 'ai', label: "Estimation de l'IA" },
    { id: 'bank', label: 'La banque' },
  ];
  protected readonly view = signal<View>('why');

  protected readonly presetText = computed(() => this.catalog()?.presets.find((p) => p.id === this.presetId())?.description ?? null);

  /** Said of the state on screen: the engine's, or the AI's estimate while a slider moves. */
  protected readonly headline = computed(() => {
    const r = this.result();
    if (!r) return null;
    const live = this.livePreview();
    const down = r.banks
      .filter((b) => {
        const p = live?.banks.find((x) => x.id === b.id);
        return p ? p.cet1Ratio < r.thresholds.cet1Minimum || p.lcr < r.thresholds.lcrMinimum : b.resilience.status === 'VULNERABLE';
      })
      .map((b) => b.shortName);
    if (down.length === 0) return { ok: true, text: 'Les trois banques tiennent' };
    if (down.length === r.banks.length) return { ok: false, text: 'Aucune des trois banques ne tient' };
    return { ok: false, text: down.length === 1 ? `${down[0]} ne tient pas` : `${down.join(' et ')} ne tiennent pas` };
  });

  protected readonly rows = computed(() => {
    const p = this.selected()?.projections;
    if (!p) return [];
    const { initial: i, baseline: b, stressed: s } = p;
    return [
      { label: 'Ratio Tier 1', cells: [this.ratio(i.cet1Ratio), this.ratio(b.cet1Ratio), this.ratio(s.cet1Ratio)] },
      { label: 'Fonds propres de base (Tier 1)', cells: [this.mdt(i.cet1), this.mdt(b.cet1), this.mdt(s.cet1)] },
      { label: 'Actifs pondérés des risques', cells: [this.mdt(i.rwa), this.mdt(b.rwa), this.mdt(s.rwa)] },
      { label: 'Liquidité à 30 jours (LCR)', cells: [this.ratio(i.lcr, 0), this.ratio(b.lcr, 0), this.ratio(s.lcr, 0)] },
      { label: "Résultat net de l'année", cells: ['—', this.mdt(b.netIncome), this.mdt(s.netIncome)] },
      { label: 'Coût du risque', cells: ['—', this.mdt(b.creditCost), this.mdt(s.creditCost)] },
    ];
  });

  protected readonly mirror = computed(() => this.mirrors()?.find((m) => m.id === this.selectedBank()) ?? null);

  /** Wifak compared with a conventional bank: the selected one, or the one picked when Wifak itself is selected. */
  protected readonly pair = computed(() => {
    const list = this.result()?.comparisons ?? [];
    return list.find((c) => c.conventionalId === this.selectedBank()) ?? list.find((c) => c.conventionalId === this.comparedBank()) ?? list[0] ?? null;
  });

  protected readonly forces = computed(() => (this.result()?.sensitivity ?? []).map((p) => `Chocs × ${this.num(p.intensity, 2)}`));

  /** The filled part of a slider: between "no shock" and its value. */
  protected fill(def: FactorDefinition): { from: number; to: number } {
    const at = (v: number) => ((v - def.min) / (def.max - def.min)) * 100;
    const [a, b] = [at(def.neutral), at(this.factorValue(def.key))];
    return { from: Math.min(a, b), to: Math.max(a, b) };
  }

  protected shock(def: FactorDefinition): string {
    const v = this.factorValue(def.key);
    return def.unit === '×' ? `× ${this.num(v, 1)}` : `${v > 0 ? '+' : ''}${this.num(v)}\u00a0${def.unit}`;
  }

  protected isMoved(def: FactorDefinition): boolean {
    return this.factorValue(def.key) !== def.neutral;
  }
}
