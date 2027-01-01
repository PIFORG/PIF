import { ChangeDetectionStrategy, Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AiApi, type AgentDecision, type AgentReport, type AgentStrategyResult, type AiMarketCode } from '@pif/core/api/ai-api';
import { describeApiError } from '@pif/core/api/errors';
import { formatNumber } from '@pif/core/format/finance';
import { type ChartSeries, LineChartComponent } from '@pif/shared/charts/charts.components';
import { currencyUnit } from '@pif/trading/trading-format';
import { percent, readable } from '../finboursa/answer-text';
import { PLACES } from '../market-choice/places';
import { decimal, points, signedPercent, variableLabel } from './ai-text';
import { LabChoice } from './lab-choice';

type StrategyId = AgentStrategyResult['id'];
const NAMES: Record<StrategyId, { label: string; tone: ChartSeries['tone'] }> = {
  agent: { label: 'Agent', tone: 'brand' },
  'buy-and-hold': { label: 'Tout garder', tone: 'muted' },
  'moving-average': { label: 'Moyenne mobile', tone: 'violet' },
};
const ACTIONS: Record<AgentDecision['action'], string> = { ACHETER: 'Achète', VENDRE: 'Vend', CONSERVER: 'Garde', ATTENDRE: 'Écarte' };
const JOURNAL_FIRST = 8;

/** /ai/agent: a trading agent with its own portfolio, against two simple references, with the reason of each decision. */
@Component({
  selector: 'mtr-agent-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, LineChartComponent],
  templateUrl: './agent.page.html',
  styleUrls: ['../shared/accounts.css', './lab.css', './agent.page.css'],
})
export class AgentPage {
  private readonly api = inject(AiApi);
  protected readonly choice = inject(LabChoice);
  protected readonly places = PLACES;
  protected readonly names = NAMES;
  protected readonly actionName = ACTIONS;
  protected readonly ids: StrategyId[] = ['agent', 'buy-and-hold', 'moving-average'];
  protected readonly readable = readable;
  protected readonly percent = percent;
  protected readonly signed = signedPercent;
  protected readonly points = points;
  protected readonly number = formatNumber;
  protected readonly decimal = decimal;
  protected readonly variable = variableLabel;
  protected readonly axis = (v: number) => formatNumber(v, 0);

  protected readonly report = signal<AgentReport | null>(null);
  protected readonly error = signal<string | null>(null);
  /** Strategies taken off the chart. */
  protected readonly off = signal<ReadonlySet<StrategyId>>(new Set());
  protected readonly opened = signal<string | null>(null);
  protected readonly wholeJournal = signal(false);

  protected readonly unit = computed(() => currencyUnit(this.report()?.currency));
  protected readonly strategies = computed(() => this.report()?.yearToDate.strategies ?? []);

  protected readonly chart = computed(() => {
    const shown = this.strategies().filter((s) => !this.off().has(s.id));
    const longest = shown[0]?.curve ?? [];
    if (longest.length < 2) return null;
    const dates = longest.map((p) => readable(p.date));
    return {
      series: shown.map((s): ChartSeries => ({ label: NAMES[s.id].label, values: s.curve.map((p) => p.equity), tone: NAMES[s.id].tone, dashed: s.id === 'buy-and-hold' })),
      dates,
      ends: [dates[0], dates.at(-1)!] as [string, string],
      summary: shown.map((s) => `${NAMES[s.id].label} : ${signedPercent(s.totalReturn)}`).join(', '),
    };
  });

  /** The agent against doing nothing, in one sentence. */
  protected readonly verdict = computed(() => {
    const agent = this.strategies().find((s) => s.id === 'agent');
    const hold = this.strategies().find((s) => s.id === 'buy-and-hold');
    if (!agent || !hold) return null;
    if (agent.trades === 0) {
      return "L'agent n'a passé aucun ordre : aucune prévision ne paie un aller-retour. Il reste en liquidités, sans gain ni perte.";
    }
    const cost = `Ses ${agent.trades} ordres lui ont coûté ${formatNumber(agent.fees + agent.impact, 0)} ${this.unit()}.`;
    return agent.totalReturn > hold.totalReturn
      ? `L'agent fait mieux que de tout garder cette année. ${cost}`
      : `Il valait mieux tout garder sans rien faire. ${cost}`;
  });

  protected readonly acting = computed(() => (this.report()?.decisions ?? []).filter((d) => d.action !== 'ATTENDRE'));
  protected readonly waiting = computed(() => (this.report()?.decisions ?? []).filter((d) => d.action === 'ATTENDRE').slice(0, 8));
  protected readonly journal = computed(() => {
    const rows = this.report()?.yearToDate.journal ?? [];
    return { rows: this.wholeJournal() ? rows : rows.slice(0, JOURNAL_FIRST), more: !this.wholeJournal() && rows.length > JOURNAL_FIRST, total: rows.length };
  });

  constructor() {
    effect(() => {
      const market = this.choice.market();
      void untracked(() => this.load(market));
    });
  }

  protected chooseMarket(id: AiMarketCode): void {
    this.choice.chooseMarket(id);
  }

  protected toggle(id: StrategyId): void {
    this.off.update((off) => {
      const next = new Set(off);
      if (!next.delete(id) && next.size < this.strategies().length - 1) next.add(id);
      return next;
    });
  }

  protected of(rows: AgentStrategyResult[], id: StrategyId): AgentStrategyResult | undefined {
    return rows.find((r) => r.id === id);
  }

  private async load(market: AiMarketCode): Promise<void> {
    this.error.set(null);
    this.report.set(null);
    this.opened.set(null);
    this.wholeJournal.set(false);
    try {
      const report = await this.api.agent(market);
      if (market === this.choice.market()) this.report.set(report);
    } catch (err) {
      if (market === this.choice.market()) this.error.set(describeApiError(err, "L'agent est indisponible pour le moment."));
    }
  }
}
