import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AdminPlatformController } from '@pif/admin/platform/admin-platform.controller';
import type { MarketCode, MarketSessionState, PlayerPerformanceRow } from '@pif/core/api/admin-platform-api';
import { directionOf, formatNumber, formatPercent } from '@pif/core/format/finance';
import { StepUp } from '@pif/core/forms/step-up';
import { ConfirmDialogComponent } from '@pif/shared/confirm-dialog.component';
import { FormFieldComponent } from '@pif/shared/fields/form-field.component';
import { StepUpFieldsComponent } from '@pif/shared/fields/step-up-fields.component';
import { assetClassLabel } from '@pif/trading/trading-format';
import { ago, atTime, onDay } from '../settings/when';
import { AdminMessagesComponent } from './admin-messages.component';
import { JOBS, JOB_TONE, duration, jobLabel, marketName, plain } from './admin-text';

type Tab = 'health' | 'markets' | 'players' | 'contents' | 'models';
type Sort = 'return' | 'recent' | 'refused';
interface Instrument { symbol: string; name: string; assetClass: string; status: string; operatorHalted: boolean; fictional: boolean; currency: string }
interface Batch { id: string; sourceId: string; status: string; rowsRead: number | null; rowsInserted: number | null; rowsRejected: number | null; startedAt: string | null }
interface Coverage { sourceId: string; bars: number; minDate: string | null; maxDate: string | null }
/** A decision that reaches every player waits for a yes. */
interface Pending { heading: string; description: string; label: string; danger: boolean; run: () => void }

const SEARCH_DELAY = 300;
const LEVEL: Record<string, string> = { BEGINNER: 'débutant', INTERMEDIATE: 'intermédiaire', ADVANCED: 'avancé' };

/** /admin/platform: health, markets, players, contents, models. Each role sees and decides only its part. */
@Component({
  selector: 'mtr-admin-platform-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, ConfirmDialogComponent, FormFieldComponent, StepUpFieldsComponent, AdminMessagesComponent],
  host: { class: 'k-forms' },
  templateUrl: './platform.page.html',
  styleUrls: ['../shared/accounts.css', '../lab/lab.css', '../settings/settings.css', './admin.css'],
})
export class AdminPlatformPage extends AdminPlatformController {
  private readonly chosen = signal<Tab | null>(null);
  protected readonly tabs = computed(() => {
    const alerts = this.operations()?.alerts.filter((a) => a.level !== 'INFO').length ?? 0;
    const all: { id: Tab; label: string; shown: boolean; count?: number }[] = [
      { id: 'health', label: 'Santé', shown: this.canSeeOperations(), count: alerts },
      { id: 'markets', label: 'Marchés', shown: true },
      { id: 'players', label: 'Joueurs', shown: this.canSeePlayers() },
      { id: 'contents', label: 'Contenus', shown: true },
      { id: 'models', label: 'Modèles et scénarios', shown: true },
    ];
    return all.filter((t) => t.shown);
  });
  protected readonly tab = computed(() => this.chosen() ?? this.tabs()[0].id);

  // ---- Health
  protected readonly openedJob = signal<string | null>(null);
  protected readonly jobs = computed(() => {
    const byJob = new Map<string, NonNullable<ReturnType<typeof this.operations>>['jobs']>();
    for (const run of this.operations()?.jobs ?? []) byJob.set(run.job, [...(byJob.get(run.job) ?? []), run]);
    return [...byJob].map(([job, runs]) => ({ job, label: jobLabel(job), what: JOBS[job]?.what ?? '', last: runs[0], runs, strip: runs.slice(0, 12).reverse() }));
  });

  // ---- Markets
  protected readonly instruments = computed(() => (this.markets()?.instruments ?? []) as unknown as Instrument[]);
  protected readonly batches = computed(() => (this.markets()?.importBatches ?? []) as unknown as Batch[]);
  protected readonly coverage = computed(() => (this.markets()?.warehouse?.['bySource'] ?? []) as Coverage[]);
  protected readonly sourceNames = computed(
    () => new Map((this.markets()?.sources ?? []).map((s) => [String(s['id']), String(s['name'])] as const)),
  );
  protected readonly session = signal<MarketSessionState | null>(null);
  protected readonly sessionReason = signal('');
  protected readonly stepUp = new StepUp(computed(() => !!this.auth.user()?.mfaEnabled));
  protected readonly mfaEnabled = computed(() => !!this.auth.user()?.mfaEnabled);
  private searching: ReturnType<typeof setTimeout> | undefined;

  // ---- Players
  protected readonly sort = signal<Sort>('return');
  protected readonly ranked = computed(() => {
    const value: Record<Sort, (r: PlayerPerformanceRow) => number> = {
      return: (r) => r.timeWeightedReturn ?? -Infinity,
      recent: (r) => (r.lastActiveAt ? Date.parse(r.lastActiveAt) : -Infinity),
      refused: (r) => r.rejectedOrders,
    };
    const by = value[this.sort()];
    return [...(this.players()?.players ?? [])].sort((a, b) => (by(a) === by(b) ? 0 : by(b) - by(a)));
  });

  // ---- Contents
  protected readonly allNews = signal(false);
  protected readonly newsItems = computed(() => {
    const items = this.news()?.items ?? [];
    return this.allNews() ? items : items.slice(0, 8);
  });
  protected readonly feedPaused = computed(() => this.simulation()?.['newsPaused'] === true);
  protected readonly models = computed(() => (this.ai()?.models ?? []) as { id: string; title: string; adminDisabled?: boolean; testR2?: number | null }[]);
  protected readonly presets = computed(() => (this.stress()?.presets ?? []) as { id: string; name: string; description?: string; adminDisabled?: boolean }[]);

  protected readonly pending = signal<Pending | null>(null);
  protected readonly ago = ago;
  protected readonly atTime = atTime;
  protected readonly onDay = onDay;
  protected readonly plain = plain;
  protected readonly duration = duration;
  protected readonly jobTone = JOB_TONE;
  protected readonly marketName = marketName;
  protected readonly assetClass = assetClassLabel;
  protected readonly directionOf = directionOf;
  protected readonly count = (n: number | null | undefined) => (n == null ? '—' : formatNumber(n, 0));
  /** Two decimals: these gaps are tiny, and a rounded « −0,0 % » would say nothing. */
  protected readonly r2 = (value: number) => formatPercent(value, { digits: 2 });
  protected readonly level = (code: string) => LEVEL[code] ?? code;

  constructor() {
    super();
    inject(DestroyRef).onDestroy(() => clearTimeout(this.searching));
  }

  protected open(tab: Tab): void {
    this.chosen.set(tab);
  }

  protected refresh(): void {
    void this.load();
  }

  protected toggleJob(job: string): void {
    this.openedJob.update((open) => (open === job ? null : job));
  }

  protected find(query: string): void {
    clearTimeout(this.searching);
    this.searching = setTimeout(() => void this.searchInstruments(query), SEARCH_DELAY);
  }

  protected instrumentState(i: Instrument): { tone: string; label: string } {
    if (i.operatorHalted) return { tone: 'bad', label: 'Suspendu ici' };
    if (i.status === 'ACTIVE') return { tone: 'ok', label: 'En jeu' };
    return { tone: 'none', label: i.fictional ? 'Ancien titre fictif' : 'Hors du jeu' };
  }

  protected askInstrument(i: Instrument): void {
    if (i.operatorHalted) {
      void this.toggleInstrument(i.symbol, 'HALTED', i.name);
      return;
    }
    this.pending.set({
      heading: `Suspendre ${i.name} ?`,
      description: "Aucun joueur ne pourra plus passer d'ordre dessus, jusqu'à ce que vous le remettiez en jeu.",
      label: 'Suspendre',
      danger: true,
      run: () => void this.toggleInstrument(i.symbol, 'ACTIVE', i.name),
    });
  }

  protected askRemoval(id: string, title: string): void {
    this.pending.set({
      heading: 'Retirer cette actualité ?',
      description: `« ${title} » disparaît du fil de tous les joueurs. Il faudra la réécrire pour la remettre.`,
      label: 'Retirer',
      danger: true,
      run: () => this.removeNews(id),
    });
  }

  protected confirmPending(): void {
    const decision = this.pending();
    this.pending.set(null);
    decision?.run();
  }

  protected setFeed(paused: boolean): void {
    this.newsPaused = paused;
    this.saveSimulation();
  }

  protected openSession(state: MarketSessionState): void {
    this.error.set(null);
    this.notice.set(null);
    this.sessionReason.set('');
    this.stepUp.reset();
    this.session.set(state);
  }

  protected closeSession(): void {
    if (this.busy()) return;
    this.session.set(null);
    this.error.set(null);
    this.stepUp.reset();
  }

  protected async confirmSession(): Promise<void> {
    const state = this.session();
    if (!state) return;
    const { password, totpCode } = this.stepUp.values();
    const done = await this.decideSession(state.market as MarketCode, state.open ? 'CLOSE' : 'OPEN', { reason: this.sessionReason(), password, totpCode });
    this.stepUp.patch({ password: '', totpCode: '' });
    if (done) this.session.set(null);
  }
}
