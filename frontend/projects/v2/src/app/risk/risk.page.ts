import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import type { ShockBasis } from '@pif/core/api/trading-api';
import { AuthService } from '@pif/core/auth/auth.service';
import { RiskController, type PnlBin } from '@pif/risk/risk.controller';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { InstrumentLabelPipe } from '@pif/shared/instrument-label/instrument-label';
import { dt, units } from '@pif/trading/trading-format';
import { accountKind } from '../shared/account-kind';
import { initialsOf } from '../shell/initials';

type PastTab = 'fall' | 'method';

/** Said next to a line whose move is not its own past. */
const BASIS_NOTE: Partial<Record<ShockBasis, string>> = {
  MARKET: 'Pas encore coté : baisse du marché',
  UNKNOWN: 'Pas encore coté : non compté',
  NONE: 'Non concerné',
};

/** /risk in the new look: what the account can lose in a day, where it comes from, and what past crashes would do to it. */
@Component({
  selector: 'mtr-risk-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, InstrumentLabelPipe, LineChartComponent],
  templateUrl: './risk.page.html',
  styleUrls: ['../shared/accounts.css', './risk.page.css'],
})
export class RiskPage extends RiskController {
  private readonly auth = inject(AuthService);
  protected readonly initials = computed(() => initialsOf(this.auth.user()));
  protected readonly past = signal<PastTab>('fall');
  private readonly pointed = signal<PnlBin | null>(null);
  private readonly chosenShock = signal<string | null>(null);

  protected readonly accountKind = accountKind;
  protected readonly units = units;
  protected readonly basisNote = BASIS_NOTE;
  protected readonly amountIn = (value: number, currency: string) => dt(value, currency);

  protected readonly risk = computed(() => this.analytics()?.risk ?? null);
  protected readonly invested = computed(() => (this.analytics()?.allocation.byInstrument.length ?? 0) > 0);
  protected readonly tallest = computed(() => Math.max(1, ...this.bins().map((b) => b.count)));
  protected readonly tailCount = computed(() => this.bins().reduce((n, b) => n + (b.tail ? b.count : 0), 0));
  /** Where the zero falls on the axis of the distribution, in percent of its width. */
  protected readonly zeroAt = computed(() => {
    const bins = this.bins();
    if (bins.length === 0) return null;
    const from = bins[0].from;
    const at = (-from / (bins[bins.length - 1].to - from)) * 100;
    return at > 0 && at < 100 ? at : null;
  });
  protected readonly varAt = computed(() => {
    const bins = this.bins();
    return bins.length ? (bins.filter((b) => b.tail).length / bins.length) * 100 : 0;
  });
  /** The bar under the pointer, or what the red bars are. */
  protected readonly reading = computed(() => {
    const b = this.pointed();
    const total = this.risk()?.observations ?? 0;
    return b
      ? `De ${this.signed(b.from)} à ${this.signed(b.to)} : ${b.count} séance${b.count > 1 ? 's' : ''} sur ${total}`
      : `En rouge : les ${this.tailCount()} pires séances sur ${total}. Leur perte moyenne est l’ES.`;
  });

  protected readonly shock = computed(() => {
    const list = this.analytics()?.stress ?? [];
    return list.find((s) => s.id === this.chosenShock()) ?? list[0] ?? null;
  });
  /** The deepest fall of the list, the full length of a bar. */
  protected readonly deepest = computed(() => Math.max(1e-9, ...(this.analytics()?.stress ?? []).map((s) => Math.abs(s.impact))));

  protected readonly derivativesNote = computed(() => !!this.analytics()?.valuation.derivativesValue);
  protected readonly correlation = computed(() => this.analytics()?.diversification?.meanPairwiseCorrelation ?? null);
  protected readonly limit = computed(() => this.preTrade()?.proposed?.maxPositionWeightPct ?? null);

  protected point(bin: PnlBin | null): void {
    this.pointed.set(bin);
  }

  protected chooseShock(id: string): void {
    this.chosenShock.set(id);
  }

  protected readonly abs = Math.abs;

  /** A share of the tail loss as the width of a bar: a line that gains on the worst days has none. */
  protected width(share: number | null): number {
    return Math.min(100, Math.max(0, (share ?? 0) * 100));
  }
}
