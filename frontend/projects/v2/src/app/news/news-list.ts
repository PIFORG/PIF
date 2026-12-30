import type { NewsFeed } from '@pif/core/api/news-api';

export type Headline = NewsFeed['items'][number];

/** Six at a time: enough to know the day, few enough to be read. */
export const PAGE = 6;

const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

/** The same article often comes from two sources: one line per title, newest first. */
export function distinct(items: Headline[]): Headline[] {
  const seen = new Set<string>();
  return [...items]
    .sort((a, b) => Date.parse(b.publishedAt) - Date.parse(a.publishedAt))
    .filter((n) => !seen.has(n.title) && seen.add(n.title));
}

/** What each picture stands for; the first subject found in the title wins. */
const SUBJECTS: [picture: string, words: RegExp][] = [
  ['energie', /p[ée]trole|p[ée]trolier|\bgaz\b|[ée]nerg|baril|opep|nucl[ée]aire|[ée]lectricit|carburant|\boil\b|\bcrude\b/i],
  ['technologie', /\bia\b|\bai\b|intelligence artificielle|\bpuces?\b|semi-?conducteur|nvidia|logiciel|\bcloud\b|donn[ée]es|robot|\bapple\b|microsoft|google|openai|m[ée]moire|\bchips?\b|cyber|num[ée]rique/i],
  ['banque', /banque|banqu|\bfed\b|\bbce\b|\btaux\b|inflation|obligation|cr[ée]dit|dette|dollar|\beuros?\b|monna|bitcoin|crypto|budget|imp[ôo]t|[ée]pargne|\bbank/i],
  ['monde', /guerre|pr[ée]sident|[ée]lection|ministre|gouvernement|ukrain|russ|chin|isra[ëe]l|gaza|\biran|trump|europ[ée]en|\bue\b|\bonu\b|s[ée]isme|temp[êe]te|migra|police|tariff|douane/i],
  ['entreprise', /entreprise|groupe|usine|patron|\bpdg\b|directeur|rachat|acqui[sè]|fusion|ventes?\b|clients?\b|salari|emploi|immobilier|maison|magasin|b[ée]n[ée]fice/i],
];

/** A picture of the subject, for the headlines whose source gives no photo. */
export function subjectPicture(title: string): string {
  return `/news/${SUBJECTS.find(([, words]) => words.test(title))?.[0] ?? 'bourse'}.jpg`;
}

export function ago(iso: string, now: number): string {
  const age = now - Date.parse(iso);
  if (age < MINUTE) return "à l'instant";
  if (age < HOUR) return `il y a ${Math.floor(age / MINUTE)} min`;
  if (age < DAY) return `il y a ${Math.floor(age / HOUR)} h`;
  const days = Math.floor(age / DAY);
  return `il y a ${days} jour${days > 1 ? 's' : ''}`;
}

/** How many days old the newest headline is, when the feed has fallen behind; 0 when it is fresh. */
export function staleDays(items: Headline[], now: number): number {
  if (items.length === 0) return 0;
  const days = Math.floor((now - Date.parse(items[0].publishedAt)) / DAY);
  return days >= 2 ? days : 0;
}
