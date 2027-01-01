import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ActuarialApi, type ActuarialOverview } from '@pif/core/api/actuarial-api';
import { PricingStudioController } from '@pif/actuarial/pricing-studio.controller';
import { ActuarialNavComponent } from './actuarial-nav.component';
import { chance, dt, oneIn, rate, shortDate } from './actuarial-text';
import { HistogramComponent, type HistogramMarker } from './histogram.component';
import { followPortfolio } from './portfolio-choice';

const QUESTIONS = [
  { href: '/actuarial/pricing', title: 'Calculer une prime', text: 'Combien faire payer pour couvrir les sinistres, les frais et la prudence ?' },
  { href: '/actuarial/monte-carlo', title: 'Simuler les pertes', text: 'Que donnent des milliers d’années tirées au hasard ?' },
  { href: '/actuarial/reserving', title: 'Estimer les provisions', text: 'Combien garder pour des sinistres déjà arrivés mais pas encore payés ?' },
  { href: '/actuarial/capital', title: 'Capital économique', text: 'Combien mettre de côté pour survivre à une très mauvaise année ?' },
  { href: '/actuarial/alm', title: 'Gestion actif-passif', text: 'Que devient l’assureur si les taux d’intérêt bougent ?' },
  { href: '/actuarial/integrity', title: 'Risque de manipulation', text: 'Que perd celui qui achète trop tard dans un pump-and-dump ?' },
  { href: '/actuarial/news', title: 'Réaction aux actualités', text: 'Les cours bougent-ils avant, pendant ou après une nouvelle ?' },
];

/** /actuarial: one fictional portfolio priced at once, and the question each page answers. */
@Component({
  selector: 'mtr-actuarial-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ActuarialNavComponent, HistogramComponent],
  templateUrl: './overview.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', './actuarial.css', './overview.page.css'],
})
export class ActuarialPage extends PricingStudioController {
  private readonly actuarial = inject(ActuarialApi);
  private readonly choice = followPortfolio(this.presets, (id) => this.applyPreset(id));

  protected readonly questions = QUESTIONS;
  protected readonly saved = signal<ActuarialOverview | null>(null);
  protected readonly preset = computed(() => this.presets()?.find((p) => p.id === this.presetId()) ?? null);

  protected readonly markers = computed<HistogramMarker[]>(() => {
    const r = this.result();
    return r
      ? [
          { label: 'Sinistres attendus', value: r.aggregate.mean, tone: 'cyan' },
          { label: 'Budget sinistres', value: r.premium.totals.claimsBudget, tone: 'amber' },
        ]
      : [];
  });

  protected readonly dt = dt;
  protected readonly rate = rate;
  protected readonly chance = chance;
  protected readonly oneIn = oneIn;
  protected readonly shortDate = shortDate;

  constructor() {
    super();
    void this.loadSaved();
  }

  protected choose(id: string): void {
    this.choice.id.set(id);
    this.applyPreset(id);
  }

  /** The list of saved work is a convenience: without it the page still answers. */
  private async loadSaved(): Promise<void> {
    try {
      this.saved.set(await this.actuarial.overview());
    } catch {
      this.saved.set(null);
    }
  }
}
