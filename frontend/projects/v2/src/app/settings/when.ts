/** Dates of the settings and administration pages, in French, in the browser's time zone. */
const RELATIVE = new Intl.RelativeTimeFormat('fr', { numeric: 'auto' });
const DAY = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium' });
const FULL = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium', timeStyle: 'short' });
const STEPS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['minute', 60],
  ['hour', 3600],
  ['day', 86_400],
];

/** « il y a 3 heures »; the date itself beyond a week. */
export function ago(iso: string | null | undefined, now = Date.now()): string {
  if (!iso) return 'jamais';
  const seconds = (new Date(iso).getTime() - now) / 1000;
  if (Math.abs(seconds) < 60) return "à l'instant";
  if (Math.abs(seconds) >= 7 * 86_400) return `le ${DAY.format(new Date(iso))}`;
  let [unit, size] = STEPS[0];
  for (const step of STEPS) if (Math.abs(seconds) >= step[1]) [unit, size] = step;
  return RELATIVE.format(Math.trunc(seconds / size), unit);
}

export function onDay(iso: string | null | undefined): string {
  return iso ? DAY.format(new Date(iso)) : '—';
}

export function atTime(iso: string | null | undefined): string {
  return iso ? FULL.format(new Date(iso)) : '—';
}
