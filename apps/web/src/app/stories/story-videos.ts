import type { StorySummary } from '../core/api/learning-api';

/**
 * FinStories are videos: each story is a series of animated episodes (9:16, French voices and burned-in subtitles),
 * served as static files from `public/stories/<slug>/`. The API still owns the story itself (title, progress, likes,
 * comments, A/B votes); its saved position stays on the story's own timeline (`durationMs`), so the video time is mapped
 * onto it proportionally.
 */
export interface StoryEpisode {
  /** 1-based episode number. */
  n: number;
  title: string;
  src: string;
  poster: string;
  durationMs: number;
}

const episode = (slug: string, n: number, title: string, durationMs: number): StoryEpisode => ({
  n,
  title,
  src: `stories/${slug}/ep${n}.mp4`,
  poster: `stories/${slug}/ep${n}.jpg`,
  durationMs,
});

export const STORY_EPISODES: Readonly<Record<string, readonly StoryEpisode[]>> = {
  'ines-premiere-semaine': [
    episode('ines-premiere-semaine', 1, 'La rumeur', 71_018),
    episode('ines-premiere-semaine', 2, 'Deux Inès', 105_792),
    episode('ines-premiere-semaine', 3, 'Jeudi, 14h', 101_792),
    episode('ines-premiere-semaine', 4, 'Le levier', 110_400),
  ],
  'ines-harissa-challenge': [
    episode('ines-harissa-challenge', 1, 'Le challenge', 113_002),
    episode('ines-harissa-challenge', 2, 'Qui t’a vendu tes actions ?', 102_292),
    episode('ines-harissa-challenge', 3, 'La reprise', 101_418),
    episode('ines-harissa-challenge', 4, 'Le 20 janvier', 109_583),
  ],
};

/** The episodes of a story: the local series first, else the single video the API points to; none means no video. */
export function episodesOf(story: Pick<StorySummary, 'slug' | 'durationMs' | 'media'>): readonly StoryEpisode[] {
  const local = STORY_EPISODES[story.slug];
  if (local) return local;
  const { videoUrl, posterUrl } = story.media;
  return videoUrl ? [{ n: 1, title: '', src: videoUrl, poster: posterUrl ?? '', durationMs: story.durationMs }] : [];
}

export function seriesDuration(episodes: readonly StoryEpisode[]): number {
  return episodes.reduce((sum, e) => sum + e.durationMs, 0);
}

/** Position on the story's own timeline for `timeMs` into episode `index`. */
export function toStoryPosition(episodes: readonly StoryEpisode[], index: number, timeMs: number, storyDurationMs: number): number {
  const total = seriesDuration(episodes);
  if (total <= 0 || episodes.length === 0) return 0;
  const i = Math.max(0, Math.min(episodes.length - 1, index));
  const before = seriesDuration(episodes.slice(0, i));
  const watched = before + Math.max(0, Math.min(timeMs, episodes[i].durationMs));
  return Math.round((watched / total) * storyDurationMs);
}

/** Episode and time inside it for a position on the story's own timeline. */
export function fromStoryPosition(episodes: readonly StoryEpisode[], positionMs: number, storyDurationMs: number): { index: number; timeMs: number } {
  const total = seriesDuration(episodes);
  if (total <= 0 || storyDurationMs <= 0 || episodes.length === 0) return { index: 0, timeMs: 0 };
  let watched = Math.max(0, Math.min(1, positionMs / storyDurationMs)) * total;
  for (let i = 0; i < episodes.length; i++) {
    if (watched < episodes[i].durationMs || i === episodes.length - 1) return { index: i, timeMs: Math.min(watched, episodes[i].durationMs) };
    watched -= episodes[i].durationMs;
  }
  return { index: 0, timeMs: 0 };
}
