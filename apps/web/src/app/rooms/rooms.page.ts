import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeApiError } from '../core/api/errors';
import {
  RoomsApi,
  type CrisisEpisodeView,
  type RoomDoor,
  type RoomKind,
  type RoomSummary,
} from '../core/api/rooms-api';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';

@Component({
  selector: 'mtr-rooms-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [...WORKSPACE_PRIMITIVES, FormsModule, RouterLink],
  host: { style: 'display: contents' },
  templateUrl: './rooms.page.html',
  styleUrl: './rooms.page.css',
})
export class RoomsPage {
  private readonly api = inject(RoomsApi);
  private readonly router = inject(Router);
  private destroyed = false;

  protected readonly rooms = signal<RoomSummary[]>([]);
  protected readonly doors = signal<RoomDoor[]>([]);
  protected readonly crises = signal<CrisisEpisodeView[]>([]);
  protected readonly disclaimer = signal('');
  protected readonly steps = signal<string[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly selectedKind = signal<RoomKind | null>(null);

  protected joinCode = '';
  protected archiveMode: 'COVID' | 'RANDOM' = 'COVID';
  protected visibility: 'PUBLIC' | 'PRIVATE' = 'PUBLIC';
  protected mode: 'PRACTICE' | 'LEARNING' | 'COMPETITION' | 'CLASSROOM' = 'PRACTICE';
  protected committee = false;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.reload();
  }

  private async reload(): Promise<void> {
    try {
      const res = await this.api.list();
      if (this.destroyed) return;
      this.rooms.set(res.rooms);
      this.doors.set(
        res.doors?.length
          ? res.doors
          : [
              {
                id: 'ARCHIVE',
                title: 'Archive',
                subtitle: 'Time machine des krachs',
                promise: 'Rejouez le COVID 2020 ou tirez une crise historique au hasard.',
                durationHint: 'Session guidée · horloge jour par jour',
                accent: 'archive',
              },
              {
                id: 'ARENA',
                title: 'Arena',
                subtitle: 'Multijoueur sous perturbations',
                promise: 'Affrontez d’autres joueurs pendant qu’un agent injecte fake news et chocs.',
                durationHint: 'Compétition live · fiction pédagogique',
                accent: 'arena',
              },
              {
                id: 'FORECAST',
                title: 'Forecast',
                subtitle: 'Stratégies anti-adaptation',
                promise: 'Un scénario généré depuis votre profil — différent à chaque run.',
                durationHint: 'Entraînement solo · générateur procédural',
                accent: 'forecast',
              },
            ],
      );
      this.crises.set(res.crises ?? []);
      this.disclaimer.set(res.disclaimer);
      const steps = (res.onboarding?.['steps'] as string[]) ?? [];
      this.steps.set(steps);
      this.error.set(null);
    } catch (err) {
      if (!this.destroyed) this.error.set(describeApiError(err, 'Impossible de charger les salles.'));
    }
  }

  protected selectDoor(kind: RoomKind): void {
    this.selectedKind.set(kind);
    this.notice.set(null);
    this.error.set(null);
  }

  protected clearDoor(): void {
    this.selectedKind.set(null);
  }

  protected async enterSelected(): Promise<void> {
    const kind = this.selectedKind();
    if (!kind) return;
    this.busy.set(true);
    this.error.set(null);
    try {
      const mode =
        kind === 'ARENA' ? 'COMPETITION' : kind === 'FORECAST' ? 'PRACTICE' : this.mode;
      const body: Record<string, unknown> = {
        roomKind: kind,
        visibility: this.visibility,
        mode,
        teamEnabled: this.committee || mode === 'CLASSROOM',
        committee: this.committee || mode === 'CLASSROOM',
        votesRequired: this.committee || mode === 'CLASSROOM' ? 2 : 1,
      };
      if (kind === 'ARCHIVE') {
        body['archiveMode'] = this.archiveMode;
        body['title'] =
          this.archiveMode === 'COVID' ? 'Archive — Krach COVID-19' : 'Archive — crise surprise';
      }
      const room = await this.api.create(body);
      this.notice.set(`Salle ouverte. Code : ${room.code}`);
      await this.router.navigate(['/rooms', room.id]);
    } catch (err) {
      this.error.set(describeApiError(err, 'Création impossible.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected async join(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const room = await this.api.join({ code: this.joinCode.trim().toUpperCase() });
      this.notice.set(`Vous avez rejoint « ${room.title} ».`);
      await this.router.navigate(['/rooms', room.id]);
    } catch (err) {
      this.error.set(describeApiError(err, 'Impossible de rejoindre la session.'));
    } finally {
      this.busy.set(false);
    }
  }

  protected statusLabel(status: string): string {
    switch (status) {
      case 'LOBBY':
        return 'En attente';
      case 'ACTIVE':
        return 'En cours';
      case 'PAUSED':
        return 'En pause';
      case 'ENDED':
        return 'Terminée';
      default:
        return status;
    }
  }

  protected kindLabel(kind: string | null | undefined): string {
    switch (kind) {
      case 'ARCHIVE':
        return 'Archive';
      case 'ARENA':
        return 'Arena';
      case 'FORECAST':
        return 'Forecast';
      default:
        return 'Session';
    }
  }
}
