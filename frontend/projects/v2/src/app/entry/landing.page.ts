import { ChangeDetectionStrategy, Component, ViewEncapsulation, computed, effect, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { LIVE_NOW, PILLARS, STEPS } from '@pif/marketing/landing-content';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { MarketGlobeComponent } from '../market-choice/market-globe.component';
import { PLACES, type MarketId } from '../market-choice/places';
import { EntryBrandComponent } from './entry-frame.component';

/** `/`: public page. The globe is the one that chooses the market once signed in; no price is shown here. */
@Component({
  selector: 'mtr-landing-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  imports: [RouterLink, IconComponent, MarketGlobeComponent, EntryBrandComponent],
  host: { class: 'entry' },
  templateUrl: './landing.page.html',
  styleUrls: ['./entry.css', './landing.page.css'],
})
export class LandingPage {
  protected readonly status = inject(AuthService).status;
  protected readonly places = PLACES;
  protected readonly pillars = PILLARS;
  protected readonly liveNow = LIVE_NOW;
  protected readonly steps = STEPS;
  /** The country picked: what one trades there. */
  protected readonly place = signal(PLACES[0]);
  protected readonly besides = computed(() => {
    const { label } = this.place().extra;
    return label[0].toLowerCase() + label.slice(1);
  });
  protected readonly turning = signal(false);
  private readonly globe = viewChild(MarketGlobeComponent);

  constructor() {
    const router = inject(Router);
    effect(() => {
      if (this.status() === 'authenticated') void router.navigateByUrl('/dashboard', { replaceUrl: true });
    });
  }

  protected async pick(id: MarketId): Promise<void> {
    if (this.turning()) return;
    this.place.set(PLACES.find((p) => p.id === id) ?? PLACES[0]);
    this.turning.set(true);
    await this.globe()?.flyTo(id);
    this.turning.set(false);
  }
}
