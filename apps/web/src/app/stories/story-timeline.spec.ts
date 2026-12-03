import { formatClock, resumePosition } from './story-timeline';

describe('story timeline', () => {
  it('resumes from the saved position unless the story was finished', () => {
    expect(resumePosition({ positionMs: 4000, completed: false }, 12_000)).toBe(4000);
    expect(resumePosition({ positionMs: 11_500, completed: false }, 12_000)).toBe(0);
    expect(resumePosition({ positionMs: 4000, completed: true }, 12_000)).toBe(0);
    expect(resumePosition({ positionMs: 99_000, completed: false }, 200_000)).toBe(99_000);
  });

  it('formats the clock', () => {
    expect(formatClock(65_400)).toBe('1:05');
    expect(formatClock(-5)).toBe('0:00');
  });
});
