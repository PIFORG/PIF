import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import type { EchoAction, EchoAnswer, EchoOrderDraft, EvidenceKind } from '@pif/core/echo/echo-api';
import { STATUS_LABELS } from '@pif/echo/echo-format';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { AnswerChartComponent } from './answer-chart.component';
import { METRICS, figure, readable } from './answer-text';
import { CompareRowsComponent } from './compare-rows.component';
import { OrderSimulatorComponent } from './order-simulator.component';
import { RevealTextComponent } from './reveal-text.component';
import { ShockSimulatorComponent } from './shock-simulator.component';

export interface AnswerChoice {
  label: string;
  message?: string;
  context?: Record<string, unknown>;
}

/** Figures shown before one asks for the others. */
const FIRST_FIGURES = 4;
/** Answers whose bars are shares of the portfolio. */
const BY_SHARE = ['PORTFOLIO_EXPOSURE', 'PORTFOLIO_RISK'];
const SEVERITY: Record<string, string> = { INFO: 'À savoir', WARNING: 'Attention', CRITICAL: 'Bloquant' };

/** One answer of Finboursa: its text, then what one can handle in it (figures, chart, simulator), then the next steps. */
@Component({
  selector: 'mtr-answer-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AnswerChartComponent, CompareRowsComponent, IconComponent, OrderSimulatorComponent, RevealTextComponent, ShockSimulatorComponent],
  templateUrl: './answer-card.component.html',
  styleUrl: './answer-card.component.css',
})
export class AnswerCardComponent {
  readonly answer = input.required<EchoAnswer>();
  /** Just received: the text is written, then the rest appears. */
  readonly fresh = input(false);
  readonly action = output<EchoAction>();
  readonly choose = output<AnswerChoice>();
  readonly ask = output<string>();

  protected readonly ready = signal(false);
  protected readonly provenance = signal(false);
  protected readonly allFigures = signal(false);
  protected readonly kind = signal<EvidenceKind | null>(null);
  protected readonly opened = signal<number | null>(null);
  protected readonly severity = SEVERITY;
  protected readonly readable = readable;

  protected readonly text = computed(() => readable(this.answer().answer));
  /** A warning the answer already states word for word is not said twice. */
  protected readonly flags = computed(() => this.answer().riskFlags.filter((f) => !this.answer().answer.includes(f.message)));
  protected readonly status = computed(() => STATUS_LABELS[this.answer().status] ?? '');
  protected readonly day = computed(() => readable(this.answer().dataAsOf?.slice(0, 10)));
  protected readonly currency = computed(() => {
    const own = this.answer().context?.['currency'];
    if (typeof own === 'string') return own;
    return this.answer().evidence.find((e) => /^(TND|EUR|USD)$/.test(e.unit ?? ''))?.unit ?? null;
  });
  protected readonly byShare = computed(() => BY_SHARE.includes(this.answer().intent));
  protected readonly chart = computed(() => {
    const v = this.answer().visualization;
    return v && v.points.length > (v.type === 'line' ? 1 : 0) ? v : null;
  });

  /** What the scenario of the answer lets one do: replay the shock, move the quantity, or only compare. */
  protected readonly scenario = computed(() => {
    const { scenario, context, intent } = this.answer();
    const order = context?.['orderDraft'] as EchoOrderDraft | undefined;
    const portfolioId = context?.['portfolioId'];
    if (!scenario?.rows.length) {
      // Refused order: one can still look for a quantity that passes.
      if (intent !== 'PRETRADE' || !order || !(order.quantity > 1) || typeof portfolioId !== 'string') return null;
      const limit = order.quantity;
      return { mode: 'order' as const, label: 'Essayer une autre quantité', hypothetical: true, assumptions: [], rows: [], order, portfolioId, held: null, limit };
    }
    const base = { label: readable(scenario.label), hypothetical: scenario.hypothetical, assumptions: scenario.assumptions ?? [], rows: scenario.rows };
    const numeric = (key: string) => (typeof context?.[key] === 'number' ? (context[key] as number) : null);
    const shock = numeric('shockPct');
    if (shock !== null && scenario.rows.every((r) => typeof r['value'] === 'number')) {
      return { ...base, label: 'Changez la taille du choc', mode: 'shock' as const, shock, equity: numeric('equity') };
    }
    if (order?.symbol && order.quantity > 0 && typeof portfolioId === 'string') {
      return { ...base, label: 'Changez la quantité', mode: 'order' as const, order, portfolioId, held: order.side === 'SELL' ? numeric('held') : null, limit: null };
    }
    const comparable = scenario.rows.some((r) => Object.keys(METRICS).some((k) => typeof r[k] === 'number'));
    return comparable ? { ...base, mode: 'compare' as const } : null;
  });

  private readonly figures = computed(() =>
    this.answer().evidence.map((e, id) => {
      const value = figure(e);
      return { id, kind: e.kind, kindLabel: e.kindLabel, label: readable(e.label), source: readable(e.source), value, wide: value.length > 22 };
    }),
  );
  /** The natures present in the answer, with their count: observed, calculated, assumed… */
  protected readonly kinds = computed(() => {
    const found = new Map<EvidenceKind, { kind: EvidenceKind; label: string; count: number }>();
    for (const f of this.figures()) {
      const k = found.get(f.kind) ?? { kind: f.kind, label: f.kindLabel, count: 0 };
      k.count++;
      found.set(f.kind, k);
    }
    return [...found.values()];
  });
  protected readonly matching = computed(() => this.figures().filter((f) => !this.kind() || f.kind === this.kind()));
  protected readonly shown = computed(() => (this.allFigures() || this.kind() ? this.matching() : this.matching().slice(0, FIRST_FIGURES)));
  protected readonly hidden = computed(() => this.matching().length - this.shown().length);

  protected readonly questions = computed(() => this.answer().suggestedActions.filter((a) => a.kind === 'ASK'));
  protected readonly links = computed(() => this.answer().suggestedActions.filter((a) => a.kind === 'NAVIGATE'));
  protected readonly hasProvenance = computed(() => {
    const a = this.answer();
    return a.limitations.length > 0 || a.sources.length > 0 || !!a.dataAsOf || !!a.routing;
  });
}
