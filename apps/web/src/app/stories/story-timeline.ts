/** Where playback starts: saved position, unless the story was finished or almost finished. */
export function resumePosition(progress: { positionMs: number; completed: boolean }, durationMs: number): number {
  if (progress.completed || progress.positionMs >= durationMs * 0.95) return 0;
  return Math.max(0, Math.min(progress.positionMs, durationMs));
}

export function formatClock(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(total / 60)}:${String(total % 60).padStart(2, '0')}`;
}
