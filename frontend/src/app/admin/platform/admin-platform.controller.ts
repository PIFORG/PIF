import { Directive, DestroyRef, inject, signal } from '@angular/core';
import {
  AdminPlatformApi,
  type MarketCode,
  type MarketSessions,
  type Operations,
  type PlayersPerformance,
} from '../../core/api/admin-platform-api';
import { formatMoney, formatPercent } from '../../core/format/finance';
import { describeApiError } from '../../core/api/errors';
import { AuthService } from '../../core/auth/auth.service';
import { displayApiModuleLabel, displayApiStatus } from '../../core/i18n/api-display-labels';

const STAFF_LABELS = { ADMIN: 'Administrateur', GAME_MASTER: 'Animateur', AUDITOR: 'Auditeur' };
const STAFF_SCOPES = {
  ADMIN: 'comptes, référentiel des instruments, modèles d’IA, et tout ce que fait l’animateur.',
  GAME_MASTER:
    'séances des marchés, actualités, missions, scénarios, défis, performances sous pseudonyme ; aucun compte ni e-mail.',
  AUDITOR: 'lecture du journal d’audit, des tâches, des alertes et du rapprochement ; aucune modification.',
};

/** What the administration sees and decides on the game: markets, players, contents, models and data. */
@Directive()
export abstract class AdminPlatformController {
  private readonly api = inject(AdminPlatformApi);
  private destroyed = false;
  private firstFailure = '';
  protected readonly loading = signal(true);
  protected readonly instrumentQuery = signal('');
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly supervision = signal<{
    title: string;
    modules: { id: string; label: string; status: string }[];
    note: string;
    stats?: Record<string, unknown>;
  } | null>(null);
  protected readonly markets = signal<{
    instruments: Record<string, unknown>[];
    description: string;
    writable?: boolean;
    instrumentCount?: number;
    fictionalCount?: number;
    historicalCount?: number;
    warehouse?: Record<string, unknown>;
    importBatches?: Record<string, unknown>[];
    sources?: Record<string, unknown>[];
  } | null>(null);
  protected readonly learning = signal<{
    missions: { slug: string; title: string; availability: string; level: string; adminDisabled?: boolean }[];
    stats: Record<string, number>;
    progression?: Record<string, unknown>;
  } | null>(null);
  protected readonly news = signal<{
    items: { id?: string; title: string; publishedAt: string; symbol: string | null; adminManaged?: boolean }[];
    source: { description: string };
  } | null>(null);
  protected readonly ai = signal<{
    title?: string;
    models?: { id: string; title: string; adminDisabled?: boolean }[];
    disclaimer?: string;
  } | null>(null);
  protected readonly stress = signal<{
    presets?: { id: string; name: string; adminDisabled?: boolean }[];
  } | null>(null);
  protected readonly actuarial = signal<{
    title: string;
    modules: { id: string; label: string; status: string }[];
    note: string;
  } | null>(null);
  protected readonly challenges = signal<{
    challenges: { id: string; title: string; open?: boolean; startingCapital?: number }[];
    note?: string;
  } | null>(null);
  protected readonly simulation = signal<Record<string, unknown> | null>(null);

  protected newsTitle = '';
  protected newsSummary = '';
  protected newsSymbol = '';
  protected challengeTitle = '';
  protected challengeCapital = 100000;
  protected readonly sessions = signal<MarketSessions | null>(null);
  protected readonly players = signal<PlayersPerformance | null>(null);
  protected readonly operations = signal<Operations | null>(null);
  protected readonly auth = inject(AuthService);
  /** The screen only greys out what the role cannot do; the server refuses it anyway (StaffRole). */
  protected readonly canRun = () => ['ADMIN', 'GAME_MASTER'].includes(this.auth.user()?.role ?? '');
  protected readonly isAdmin = () => this.auth.user()?.role === 'ADMIN';
  /** Same rules as the server's StaffRole: what the role may not read is not asked for. */
  protected readonly canSeePlayers = () => this.canRun();
  protected readonly canSeeOperations = () => ['ADMIN', 'AUDITOR'].includes(this.auth.user()?.role ?? '');
  protected readonly roleLabel = () =>
    (STAFF_LABELS as Record<string, string>)[this.auth.user()?.role ?? ''] ?? '';
  protected readonly roleScope = () => (STAFF_SCOPES as Record<string, string>)[this.auth.user()?.role ?? ''] ?? '';
  protected readonly alertLabels: Record<string, string> = { CRITICAL: 'Critique', WARNING: 'À surveiller', INFO: 'Info' };
  protected readonly jobStatusLabels: Record<string, string> = {
    SUCCESS: 'Réussie',
    PARTIAL: 'Partielle',
    FAILURE: 'Échec',
    SKIPPED: 'Sautée',
  };
  protected readonly triggerLabels: Record<string, string> = {
    SCHEDULED: 'Planifiée',
    STARTUP: 'Démarrage',
    MANUAL: 'Manuelle',
  };
  protected readonly money = formatMoney;
  protected readonly percent = (v: number | null) => (v == null ? '—' : formatPercent(v, { digits: 1 }));
  /** One decision form per market: reason shown to players, password asked again. */
  protected readonly sessionForm: Record<MarketCode, { reason: string; password: string; totpCode: string }> = {
    TN: { reason: '', password: '', totpCode: '' },
    FR: { reason: '', password: '', totpCode: '' },
    US: { reason: '', password: '', totpCode: '' },
  };
  protected readonly marketNames: Record<MarketCode, string> = {
    TN: 'Tunis (BVMT)',
    FR: 'Paris (Euronext)',
    US: 'New York',
  };
  protected newsPaused = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.load();
  }

  /** Each part is read on its own: one that fails is named, the others still show. */
  protected async load(): Promise<void> {
    const missing: string[] = [];
    const read = async <T>(label: string, ask: () => Promise<T>, keep: (value: T) => void): Promise<void> => {
      try {
        const value = await ask();
        if (!this.destroyed) keep(value);
      } catch (err) {
        if (!missing.length) this.firstFailure = describeApiError(err, 'Réessayez dans un instant.');
        missing.push(label);
      }
    };
    await Promise.all([
      read('état des modules', () => this.api.supervision(), (v) =>
        this.supervision.set({
          ...v,
          modules: v.modules.map((m) => ({ ...m, label: displayApiModuleLabel(m.label), status: displayApiStatus(m.status) })),
        }),
      ),
      read('données de marché', () => this.api.markets(this.instrumentQuery()), (v) => this.markets.set(v)),
      read('missions', () => this.api.learning(), (v) => this.learning.set(v)),
      read('actualités', () => this.api.news(), (v) => this.news.set(v)),
      read("modèles d'IA", () => this.api.ai(), (v) => this.ai.set(v as ReturnType<typeof this.ai>)),
      read('scénarios', () => this.api.stress(), (v) => this.stress.set(v as ReturnType<typeof this.stress>)),
      read('actuariat', () => this.api.actuarial(), (v) =>
        this.actuarial.set({
          ...v,
          modules: v.modules.map((m) => ({ ...m, label: displayApiModuleLabel(m.label), status: displayApiStatus(m.status) })),
        }),
      ),
      read('défis', () => this.api.challenges(), (v) => this.challenges.set(v)),
      read('paramètres de simulation', () => this.api.simulation(), (v) => {
        this.simulation.set(v);
        this.newsPaused = Boolean(v['newsPaused']);
      }),
      read('séances', () => this.api.sessions(), (v) => this.sessions.set(v)),
      this.canSeePlayers() ? read('joueurs', () => this.api.players(), (v) => this.players.set(v)) : null,
      this.canSeeOperations() ? read('tâches et alertes', () => this.api.operations(), (v) => this.operations.set(v)) : null,
    ]);
    if (this.destroyed) return;
    this.loading.set(false);
    this.error.set(missing.length ? `Non chargé : ${missing.join(', ')}. ${this.firstFailure}` : null);
  }

  /** Looks among all the instruments: the table shows only the first ones. */
  protected async searchInstruments(query: string): Promise<void> {
    this.instrumentQuery.set(query);
    try {
      const found = await this.api.markets(query);
      if (!this.destroyed && this.instrumentQuery() === query) this.markets.set(found);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'La recherche a échoué.'));
    }
  }

  /** True when the server accepted the decision; the screen is then read again. */
  private async run(action: () => Promise<unknown>, ok: string): Promise<boolean> {
    this.busy.set(true);
    this.notice.set(null);
    this.error.set(null);
    try {
      await action();
      await this.load();
      this.notice.set(ok);
      return true;
    } catch (err) {
      this.error.set(describeApiError(err, 'La décision a été refusée.'));
      return false;
    } finally {
      this.busy.set(false);
    }
  }

  /** Said before anything is sent: nothing just succeeded any more. */
  private refuse(message: string): void {
    this.notice.set(null);
    this.error.set(message);
  }

  protected toggleInstrument(symbol: string, current: string, name = symbol): Promise<boolean> {
    const next = current === 'HALTED' ? 'ACTIVE' : 'HALTED';
    return this.run(() => this.api.setInstrumentStatus(symbol, next), next === 'HALTED' ? `${name} : suspendu.` : `${name} : remis en jeu.`);
  }

  protected toggleMission(slug: string, disabled: boolean, title = slug): Promise<boolean> {
    return this.run(() => this.api.setMissionDisabled(slug, !disabled), `Mission « ${title} » ${disabled ? 'réactivée' : 'désactivée'}.`);
  }

  protected toggleAi(id: string, disabled: boolean, title = id): Promise<boolean> {
    return this.run(() => this.api.setAiDisabled(id, !disabled), `Modèle « ${title} » ${disabled ? 'réactivé' : 'désactivé'}.`);
  }

  protected toggleStress(id: string, disabled: boolean, title = id): Promise<boolean> {
    return this.run(() => this.api.setStressDisabled(id, !disabled), `Scénario « ${title} » ${disabled ? 'réactivé' : 'désactivé'}.`);
  }

  protected publishNews(): void {
    if (this.newsTitle.trim().length < 8) {
      this.refuse('Le titre doit contenir au moins 8 caractères.');
      return;
    }
    void this.run(async () => {
      await this.api.publishNews({
        title: this.newsTitle.trim(),
        summary: this.newsSummary.trim() || undefined,
        symbol: this.newsSymbol.trim() || undefined,
      });
      this.newsTitle = '';
      this.newsSummary = '';
      this.newsSymbol = '';
    }, 'Actualité publiée.');
  }

  protected removeNews(id: string): void {
    void this.run(() => this.api.deleteNews(id), 'Actualité retirée.');
  }

  protected createChallenge(): void {
    if (this.challengeTitle.trim().length < 3) {
      this.refuse('Le titre du défi doit contenir au moins 3 caractères.');
      return;
    }
    void this.run(async () => {
      await this.api.createChallenge({
        title: this.challengeTitle.trim(),
        startingCapital: this.challengeCapital,
      });
      this.challengeTitle = '';
    }, 'Défi créé.');
  }

  protected saveSimulation(): void {
    void this.run(
      () => this.api.updateSimulation({ newsPaused: this.newsPaused }),
      this.newsPaused ? "Fil d'actualités mis en pause." : "Fil d'actualités relancé.",
    );
  }

  /** Closes or reopens a market; true once the server has recorded the decision. */
  protected async decideSession(
    market: MarketCode,
    action: 'CLOSE' | 'OPEN',
    form: { reason: string; password: string; totpCode: string } = this.sessionForm[market],
  ): Promise<boolean> {
    if (form.reason.trim().length < 5) {
      this.refuse('Le motif doit faire au moins 5 caractères : il est affiché aux joueurs.');
      return false;
    }
    if (!form.password) {
      this.refuse('Saisissez à nouveau votre mot de passe pour confirmer.');
      return false;
    }
    return this.run(async () => {
      const next = await this.api.decideSession(market, {
        action,
        reason: form.reason.trim(),
        password: form.password,
        totpCode: form.totpCode.trim() || undefined,
      });
      this.sessions.set(next);
      form.reason = '';
      form.password = '';
      form.totpCode = '';
    }, action === 'CLOSE' ? 'Marché fermé.' : 'Marché rouvert.');
  }

  /** Downloads the CSV the server built (and logged); nothing leaves the browser but that file. */
  protected exportPlayers(): void {
    void this.run(async () => {
      const { fileName, csv } = await this.api.exportPlayers();
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const link = document.createElement('a');
      link.href = url;
      link.download = fileName;
      link.click();
      URL.revokeObjectURL(url);
    }, 'Export téléchargé (consigné dans le journal d\'audit).');
  }
}
