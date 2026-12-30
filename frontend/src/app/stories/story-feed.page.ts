import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import '../../styles/lazy-stories';
import { FR } from '../core/i18n/fr';
import { IconComponent } from '../shared/icon/icon.component';
import { WORKSPACE_PRIMITIVES } from '../shared/workspace/workspace.components';
import { StoryFeedController } from './story-feed.controller';
import { StorySocialComponent } from './story-social.component';
import { StoryVideoPlayerComponent } from './story-video-player.component';

/**
 * /stories: FinStories as Reels. "For you" rings, then each story's episodes as vertical posters. A poster opens its
 * episode full screen: swipe up / down (or the arrow keys, or the wheel) for the next / previous reel — the next
 * episode, then the next story — tap left / right to change episode, hold to pause, Escape to close. The like /
 * comment rail and the A/B vote live in StorySocialComponent. `?story=<slug>` opens that story directly. Only stories
 * that have their videos are listed.
 */
@Component({
  selector: 'mtr-story-feed-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, ...WORKSPACE_PRIMITIVES, StoryVideoPlayerComponent, StorySocialComponent, IconComponent],
  host: { style: 'display: contents' },
  templateUrl: './story-feed.page.html',
})
export class StoryFeedPage extends StoryFeedController {
  protected readonly copy = FR.learn;
}
