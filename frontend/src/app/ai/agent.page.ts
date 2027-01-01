import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AiApi, type AgentReport, type AgentStrategyResult, type AiMarketCode } from '../core/api/ai-api';
import { describeApiError } from '../core/api/errors';
import { formatNumber, formatPercent } from '../core/format/finance';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';

const MARKETS: { id: AiMarketCode; label: string }[] = [
  { id: 'TN', label: 'Tunis' },
  { id: 'FR', label: 'Paris' },
  { id: 'US', label: 'New York' },
];

/** Chart frame, in SVG units. */
const WIDTH = 640;
const HEIGHT = 200;
const PAD = 8;

const ACTION_TONE: Record<string, string> = {
  ACHETER: 'pos',
  VENDRE: 'neg',
  CONSERVER: 'muted',
  ATTENDRE: 'muted',
};

/**
 * The trading agent: its own portfolio in the replay, set against buying and holding and a moving average, with
 * the reasons of each decision. It never trades the player's money.
 */
@Component({
  selector: 'mtr-agent-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ...WORKSPACE_PRIMITIVES],
  host: { style: 'display: contents' },
  templateUrl: './agent.page.html',
  styleUrl: './ai-lab.page.css',
})
export class AgentPage {
  private readonly api = inject(AiApi);
  private destroyed = false;

  protected readonly markets = MARKETS;
  protected readonly market = signal<AiMarketCode>('TN');
  protected readonly report = signal<AgentReport | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly loading = signal(true);
  protected readonly formatNumber = formatNumber;
  protected readonly formatPercent = formatPercent;
  protected readonly tone = (action: string): string => ACTION_TONE[action] ?? 'muted';
  protected readonly width = WIDTH;
  protected readonly height = HEIGHT;

  /** One polyline per strategy, on a common scale of the portfolio's value. */
  protected readonly chart = computed(() => {
    const strategies = this.report()?.yearToDate.strategies ?? [];
    const values = strategies.flatMap((s) => s.curve.map((p) => p.equity));
    if (values.length === 0) return [];
    const capital = this.report()?.capital ?? 0;
    const min = Math.min(capital, ...values);
    const max = Math.max(capital, ...values);
    const span = max - min || 1;
    return strategies.map((s) => ({
      id: s.id,
      label: s.label,
      points: s.curve
        .map((p, i) => {
          const x = PAD + (i / Math.max(1, s.curve.length - 1)) * (WIDTH - 2 * PAD);
          const y = HEIGHT - PAD - ((p.equity - min) / span) * (HEIGHT - 2 * PAD);
          return `${x.toFixed(1)},${y.toFixed(1)}`;
        })
        .join(' '),
    }));
  });

  protected readonly actions = computed(() =>
    (this.report()?.decisions ?? []).filter((d) => d.action !== 'ATTENDRE'),
  );

  protected readonly waiting = computed(() =>
    (this.report()?.decisions ?? []).filter((d) => d.action === 'ATTENDRE').slice(0, 5),
  );

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.load();
  }

  protected async onMarketChange(event: Event): Promise<void> {
    this.market.set((event.target as HTMLSelectElement).value as AiMarketCode);
    await this.load();
  }

  protected byId(rows: AgentStrategyResult[], id: string): AgentStrategyResult | undefined {
    return rows.find((r) => r.id === id);
  }

  private async load(): Promise<void> {
    this.loading.set(true);
    this.error.set(null);
    this.report.set(null);
    try {
      const report = await this.api.agent(this.market());
      if (!this.destroyed) this.report.set(report);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, "Impossible de charger l'agent de trading."));
    } finally {
      if (!this.destroyed) this.loading.set(false);
    }
  }
}
