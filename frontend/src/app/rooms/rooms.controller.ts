import { DestroyRef, Directive, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { describeApiError } from '../core/api/errors';
import {
  RoomsApi,
  type CrisisEpisodeView,
  type RoomDoor,
  type RoomKind,
  type RoomSummary,
} from '../core/api/rooms-api';
import { roomKindLabel, roomStatusLabel } from './room-labels';

/** How the players hold their money: alone, each their own account, or one portfolio and votes. */
export type RoomPlay = 'SOLO' | 'EACH' | 'COMMITTEE';

/** The lobby: choose a room, join one, open one. A view extends this class and supplies its template. */
@Directive()
export abstract class RoomsController {
  private readonly api = inject(RoomsApi);
  private readonly router = inject(Router);
  private destroyed = false;

  protected readonly rooms = signal<RoomSummary[]>([]);
  protected readonly loaded = signal(false);
  protected readonly mine = computed(() => this.rooms().filter((r) => r.member));
  protected readonly others = computed(() => this.rooms().filter((r) => !r.member));
  protected readonly doors = signal<RoomDoor[]>([]);
  protected readonly crises = signal<CrisisEpisodeView[]>([]);
  protected readonly disclaimer = signal('');
  protected readonly steps = signal<string[]>([]);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly selectedKind = signal<RoomKind | null>(null);

  protected readonly joinCode = signal('');
  /** An episode id of the catalogue, or RANDOM (drawn with the room's seed). */
  protected readonly archiveMode = signal('UKRAINE_2022');
  /** Real minutes per replayed session (fixed for the game); 20: every 5-minute period is seen (4 s refresh). */
  protected readonly sessionMinutes = signal(20);
  protected readonly paces = [
    { minutes: 10, label: '10 min' },
    { minutes: 20, label: '20 min' },
    { minutes: 60, label: '1 h' },
    { minutes: 1440, label: '24 h (bureau)' },
  ];
  protected readonly visibility = signal<'PUBLIC' | 'PRIVATE'>('PUBLIC');
  protected readonly play = signal<RoomPlay>('SOLO');
  protected readonly plays: { id: RoomPlay; label: string; hint: string }[] = [
    { id: 'SOLO', label: 'Seul', hint: 'Une salle privée, à votre rythme.' },
    { id: 'EACH', label: 'Chacun son compte', hint: 'Même capital pour tous, classement au ratio de Sharpe.' },
    { id: 'COMMITTEE', label: 'En comité', hint: 'Un seul portefeuille : un ordre passe après deux votes pour.' },
  ];
  protected readonly episode = computed(() => this.crises().find((c) => c.id === this.archiveMode()) ?? null);
  protected readonly kindLabel = roomKindLabel;
  protected readonly statusLabel = roomStatusLabel;

  constructor() {
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    void this.reload();
  }

  private async reload(): Promise<void> {
    try {
      const res = await this.api.list();
      if (this.destroyed) return;
      this.rooms.set(res.rooms);
      this.doors.set(res.doors ?? []);
      this.crises.set(res.crises ?? []);
      this.disclaimer.set(res.disclaimer);
      const steps = (res.onboarding?.['steps'] as string[]) ?? [];
      this.steps.set(steps);
      this.loaded.set(true);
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
      const play = kind === 'ARCHIVE' ? this.play() : kind === 'FORECAST' ? 'SOLO' : 'EACH';
      const body: Record<string, unknown> = {
        roomKind: kind,
        // played alone, a room needs no public
        visibility: play === 'SOLO' ? 'PRIVATE' : this.visibility(),
        mode: play === 'SOLO' ? 'PRACTICE' : play === 'COMMITTEE' ? 'LEARNING' : 'COMPETITION',
        teamEnabled: play === 'COMMITTEE',
        votesRequired: play === 'COMMITTEE' ? 2 : 1,
      };
      if (play === 'SOLO') body['rules'] = { maxParticipants: 1 };
      if (kind === 'ARCHIVE') {
        const random = this.archiveMode() === 'RANDOM';
        body['archiveMode'] = random ? 'RANDOM' : 'EPISODE';
        if (!random) body['crisisEpisodeId'] = this.archiveMode();
        body['sessionMinutes'] = this.sessionMinutes();
        body['title'] = random ? 'Archive : crise surprise' : `Archive : ${this.episode()?.title ?? this.archiveMode()}`;
      }
      if (kind === 'ARENA') body['sessionMinutes'] = this.sessionMinutes();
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
      const room = await this.api.join({ code: this.joinCode().trim().toUpperCase() });
      this.notice.set(`Vous avez rejoint « ${room.title} ».`);
      await this.router.navigate(['/rooms', room.id]);
    } catch (err) {
      this.error.set(describeApiError(err, 'Impossible de rejoindre la salle.'));
    } finally {
      this.busy.set(false);
    }
  }
}
