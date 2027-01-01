import { STORY_EPISODES, episodesOf, fromStoryPosition, seriesDuration, themeOf, toStoryPosition, type StoryEpisode } from './story-videos';

const ep = (n: number, durationMs: number): StoryEpisode => ({ n, title: `E${n}`, src: `e${n}.mp4`, poster: `e${n}.jpg`, durationMs });
const series = [ep(1, 60_000), ep(2, 30_000), ep(3, 30_000)]; // 120 s of video

describe('story videos', () => {
  it('has the three series of four episodes, with their files', () => {
    for (const slug of ['ines-premiere-semaine', 'ines-harissa-challenge', 'ines-piazza-affari']) {
      const episodes = STORY_EPISODES[slug];
      expect(episodes.map((e) => e.n)).toEqual([1, 2, 3, 4]);
      expect(episodes[3].src).toBe(`stories/${slug}/ep4.mp4`);
      expect(episodes[3].poster).toBe(`stories/${slug}/ep4.jpg`);
    }
    expect(seriesDuration(STORY_EPISODES['ines-harissa-challenge'])).toBe(426_295);
    expect(seriesDuration(STORY_EPISODES['ines-piazza-affari'])).toBe(296_437);
  });

  it('gives the Milan story its Italian theme and leaves the Tunis stories alone', () => {
    expect(themeOf('ines-piazza-affari')).toEqual({ id: 'milano', place: 'Bourse de Milan' });
    expect(themeOf('ines-harissa-challenge')).toBeNull();
  });

  it('uses the local series first, else the video the API points to, else nothing', () => {
    const media = { videoUrl: null, posterUrl: null, format: 'MOTION_GRAPHICS' as const };
    expect(episodesOf({ slug: 'ines-premiere-semaine', durationMs: 1, media }).length).toBe(4);
    expect(episodesOf({ slug: 'other', durationMs: 50_000, media })).toEqual([]);
    expect(episodesOf({ slug: 'other', durationMs: 50_000, media: { videoUrl: '/v.mp4', posterUrl: null, format: 'VIDEO' } })).toEqual([
      { n: 1, title: '', src: '/v.mp4', poster: '', durationMs: 50_000 },
    ]);
  });

  it('maps video time onto the story timeline and back', () => {
    // The story timeline is 12 s long: one tenth of the video.
    expect(toStoryPosition(series, 0, 0, 12_000)).toBe(0);
    expect(toStoryPosition(series, 1, 15_000, 12_000)).toBe(7500);
    expect(toStoryPosition(series, 2, 30_000, 12_000)).toBe(12_000);
    expect(toStoryPosition(series, 2, 99_000, 12_000)).toBe(12_000);
    expect(fromStoryPosition(series, 7500, 12_000)).toEqual({ index: 1, timeMs: 15_000 });
    expect(fromStoryPosition(series, 6000, 12_000)).toEqual({ index: 1, timeMs: 0 });
    expect(fromStoryPosition(series, 12_000, 12_000)).toEqual({ index: 2, timeMs: 30_000 });
    expect(fromStoryPosition(series, 0, 0)).toEqual({ index: 0, timeMs: 0 });
  });
});
