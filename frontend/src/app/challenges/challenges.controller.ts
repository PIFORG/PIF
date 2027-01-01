import { DestroyRef, Directive, inject, signal } from '@angular/core';
import { ChallengesApi, type ChallengeDetail, type ChallengeSummary } from '../core/api/challenges-api';
import { describeApiError } from '../core/api/errors';
import { AuthService } from '../core/auth/auth.service';
import { formatMoney, formatNumber } from '../core/format/finance';

/** Challenges: read, join, trade with the account opened for it, submit once. A view supplies the template. */
@Directive()
export abstract class ChallengesController {
  private readonly api = inject(ChallengesApi);
  private readonly auth = inject(AuthService);
  private destroyed = false;

  protected readonly list = signal<ChallengeSummary[]>([]);
  protected readonly note = signal<string | null>(null);
  protected readonly selected = signal<ChallengeDetail | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly loaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly title = signal('');
  protected readonly formatMoney = formatMoney;
  protected readonly formatNumber = formatNumber;

  /** A percentage frozen by the server, « 2,05 % », or a dash. */
  protected pct(v: number | null | undefined): string {
    return v === null || v === undefined ? '—' : `${formatNumber(v, 2)} %`;
  }
  protected readonly isAdmin = () => ['ADMIN', 'GAME_MASTER'].includes(this.auth.user()?.role ?? '');

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.reload();
  }

  private async reload(): Promise<void> {
    try {
      const res = await this.api.list();
      if (this.destroyed) return;
      this.list.set(res.challenges);
      this.note.set(res.note);
      this.loaded.set(true);
      if (res.challenges[0]) await this.open(res.challenges[0].id);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger les défis.'));
    }
  }

  protected async open(id: string): Promise<void> {
    try {
      const detail = await this.api.detail(id);
      if (!this.destroyed) this.selected.set(detail);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger le défi.'));
    }
  }

  protected async join(): Promise<void> {
    const id = this.selected()?.id;
    if (!id) return;
    await this.act(async () => this.selected.set(await this.api.join(id)), 'Inscription au défi impossible.');
  }

  protected async submit(): Promise<void> {
    const id = this.selected()?.id;
    if (!id) return;
    await this.act(async () => this.selected.set(await this.api.submit(id)), 'Soumission impossible.');
  }

  protected async create(): Promise<void> {
    await this.act(async () => {
      await this.api.create({ title: this.title() });
      this.title.set('');
      await this.reload();
    }, 'Création du défi refusée.');
  }

  private async act(action: () => Promise<void>, failure: string): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (err) {
      this.error.set(describeApiError(err, failure));
    } finally {
      this.busy.set(false);
    }
  }
}
