import { ChangeDetectionStrategy, Component, type ElementRef, computed, inject, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { BacktestController } from '@pif/backtesting/backtest.controller';
import { AuthService } from '@pif/core/auth/auth.service';
import { LineChartComponent } from '@pif/shared/charts/charts.components';
import { PLACES } from '../market-choice/places';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';

/** /backtesting: a strategy, shares of one market and a period on the right; what it would have given on the left. */
@Component({
  selector: 'mtr-backtesting-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, LineChartComponent],
  templateUrl: './backtesting.page.html',
  styleUrls: ['../shared/accounts.css', './backtesting.page.css'],
})
export class BacktestingPage extends BacktestController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly places = PLACES;
  protected readonly unit = computed(() => PLACES.find((p) => p.id === this.market())!.currency);
  private readonly sheet = viewChild<ElementRef<HTMLElement>>('sheet');

  constructor() {
    super();
    keepInView(this.sheet, this.ran);
  }
}
