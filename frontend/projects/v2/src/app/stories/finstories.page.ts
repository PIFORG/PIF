import { ChangeDetectionStrategy, Component, ViewEncapsulation, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@pif/core/auth/auth.service';
import { IconComponent } from '@pif/shared/icon/icon.component';
import { StoryFeedController } from '@pif/stories/story-feed.controller';
import { StorySocialComponent } from '@pif/stories/story-social.component';
import { StoryVideoPlayerComponent } from '@pif/stories/story-video-player.component';
import { initialsOf } from '../shell/initials';

/**
 * /stories: every story with its episodes as posters, and the full-screen reader the current front already has.
 * The reader keeps its own style sheet (page-stories.css); this page only hands it the kit's colours, which is why
 * its styles are not encapsulated: every rule starts with the page's tag.
 */
@Component({
  selector: 'mtr-finstories-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  encapsulation: ViewEncapsulation.None,
  imports: [RouterLink, IconComponent, StoryVideoPlayerComponent, StorySocialComponent],
  templateUrl: './finstories.page.html',
  styleUrl: './finstories.page.css',
})
export class FinstoriesPage extends StoryFeedController {
  private readonly user = inject(AuthService).user;
  protected readonly initials = computed(() => initialsOf(this.user()));
  protected readonly statusText = { NEW: 'Nouveau', IN_PROGRESS: 'En cours', DONE: 'Vu' } as const;
}
