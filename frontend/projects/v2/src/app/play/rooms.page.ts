import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import type { RoomSummary } from '@pif/core/api/rooms-api';
import { RoomsController } from '@pif/rooms/rooms.controller';
import { frDate } from '@pif/trading/options.controller';
import { keepInView } from '../shared/keep-in-view';
import { initialsOf } from '../shell/initials';

/** /rooms: the four rooms to open, the rooms to go back to and those to join. */
@Component({
  selector: 'mtr-rooms-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink],
  templateUrl: './rooms.page.html',
  styleUrls: ['../shared/accounts.css', '../learn/learn.css', '../learn/missions.page.css', './play.css'],
})
export class RoomsPage extends RoomsController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly frDate = frDate;

  private readonly setup = viewChild<ElementRef<HTMLElement>>('setup');

  constructor() {
    super();
    // on a phone the settings open under the four rooms: bring them on screen when a room is chosen
    keepInView(this.setup, this.selectedKind);
  }

  protected players(r: RoomSummary): string {
    if (r.maxParticipants === 1) return 'Seul';
    return `${r.participantCount} ${r.participantCount > 1 ? 'joueurs' : 'joueur'} sur ${r.maxParticipants}`;
  }
}
