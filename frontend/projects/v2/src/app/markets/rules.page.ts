import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MarketApi, type MarketRulesPanel, type RuleCell, type RuleStatus } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { RULE_STATUS_LABEL } from '@pif/trading/rule-status';
import { describeTradingError } from '@pif/trading/trading-format';
import { PLACES, type MarketId } from '../market-choice/places';
import { initialsOf } from '../shell/initials';

const NARROW = '(max-width: 900px)';

/** /markets/rules: what the texts say on each market, where it is written, and what the game does with it. */
@Component({
  selector: 'mtr-market-rules-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './rules.page.html',
  styleUrls: ['../shared/accounts.css', './rules.page.css'],
})
export class MarketRulesPage {
  private readonly api = inject(MarketApi);
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly panel = signal<MarketRulesPanel | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly places = PLACES;
  protected readonly label = RULE_STATUS_LABEL;
  /** Side by side, or one market alone: three columns cannot be read on a narrow window. */
  protected readonly only = signal<MarketId | null>(window.matchMedia?.(NARROW).matches ? 'TN' : null);

  protected readonly markets = computed(() => (this.panel()?.markets ?? []).filter((m) => this.only() === null || m.id === this.only()));
  protected readonly rows = computed(() =>
    (this.panel()?.rows ?? []).map((r) => ({ id: r.id, topic: r.topic, cells: this.markets().map((m) => ({ id: m.id, ...this.cell(r, m.id) })) })),
  );
  /** How many of the rules shown the game applies, and how many it does not. */
  protected readonly tally = computed(() => {
    const cells = this.rows().flatMap((r) => r.cells);
    return (Object.keys(RULE_STATUS_LABEL) as RuleStatus[])
      .map((status) => ({ status, label: RULE_STATUS_LABEL[status], count: cells.filter((c) => c.status === status).length }))
      .filter((t) => t.count > 0);
  });

  constructor() {
    void this.load();
  }

  protected async load(): Promise<void> {
    this.error.set(null);
    try {
      this.panel.set(await this.api.rules());
    } catch (err) {
      this.error.set(describeTradingError(err, "Les règles n'ont pas pu être lues."));
    }
  }

  private cell(row: MarketRulesPanel['rows'][number], market: MarketId): RuleCell {
    return market === 'TN' ? row.tn : market === 'FR' ? row.fr : row.us;
  }
}
