// Jeudi, 14h — Reel 3 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud (Inès or Karim); read-aloud lines carry "sub": false in lines.json.
export const DUR = 101.8;
export const BEAT = .5;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recapText: [.2, 7.0], hook: 6.9, hookWords: [6.95, 8.09],
  common: 10.9, card: 11.0, ticks: [14.7, 16.7, 18.7], fork: 20.7, rush: [21.5, 22.0],
  aStart: 22.0, stopCard: 22.2, aBubble: 24.98, aRes: 31.4, aClose: 33.5, rewind: [36.0, 38.2],
  bStart: 38.2, b41: 40.7, bClose: 43.4, bFri: 45.9, bKarim: 50.0, bRes: 52.0,
  lesson: 54.0, lessonCard: 59.9, m3: 67.6, m3counter: 69.65, sami: 71.7, aeris: 75.7, two3: 78.4, kBubble: 80.1,
  choice: 86.3, cardA: 86.5, cardB: 94.4, comment: 97.6, teaser: 98.7, end: DUR,
};

export const VO = {
  r1: .25, h1: 6.95, x1: 11.05, p1: 14.75, p2: 16.75, p3: 18.75,
  a1: 22.3, a2: 25.15, a3: 31.5, a4: 33.55,
  b1: 38.3, b2: 39.45, b3: 40.75, b4: 41.9, b5: 43.45, b6: 45.95, b7: 50.1, b8: 52.1,
  l1: 54.1, l2: 59.95,
  m1: 67.65, m2: 70.55, m3: 71.95, m4: 75.75, m5: 78.5, m6: 80.15,
  c1: 86.55, c2: 94.45, cm: 97.65, dn: 98.75,
};
export const SUB_CUTS = [54.0, 67.6, 86.3];

export const SHOTS = [
  [0, 6.9, 'recap', 'salle'], [6.9, 10.9, 'hook', 'salle'], [10.9, 22.0, 'common', 'salle'],
  [22.0, 31.4, 'aStop', 'salle'], [31.4, 33.5, 'aRes', 'salle'], [33.5, 36.0, 'aClose', 'salle'], [36.0, 38.2, 'rewind', 'salle'],
  [38.2, 40.7, 'bWatch', 'nuit'], [40.7, 43.4, 'b41', 'nuit'], [43.4, 45.9, 'bClose', 'nuit'], [45.9, 50.0, 'bFri', 'nuit'],
  [50.0, 52.0, 'bKarim', 'nuit'], [52.0, 54.0, 'bRes', 'nuit'],
  [54.0, 67.6, 'lesson', 'salle'], [67.6, 71.7, 'm3', 'hype'], [71.7, 75.7, 'sami', 'hype'], [75.7, 78.4, 'aeris', 'hype'],
  [78.4, 86.3, 'two3', 'hype'], [86.3, DUR, 'choice', 'hype'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: 10.9, hits: [6.95, 8.09] },
  { name: 'slide', t0: 10.9, t1: 20.7 },
  { name: 'fork', t0: 20.7, t1: 22.0 },
  { name: 'holdA', t0: 22.0, t1: 36.0, res: 31.4 },
  { name: 'rewind', t0: 36.0, t1: 38.2 },
  { name: 'night', t0: 38.2, t1: 54.0, res: 52.0 },
  { name: 'lesson', t0: 54.0, t1: 67.6 },
  { name: 'surf', t0: 67.6, t1: 86.3 },
  { name: 'portals', t0: 86.3, t1: DUR, fin: DUR - 2.0 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ €/g, `${NB}€`).replace(/ %/g, `${NB}%`).replace(/ \?/g, `${NB}?`).replace(/ !/g, `${NB}!`).replace(/ :/g, `${NB}:`).replace(/ ÷/g, `${NB}÷`).replace(/ =/g, `${NB}=`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : Inès a acheté 50 actions NovaTech à 46 €. Résultats jeudi 14h.',
  hook: ['14h00.', 'Les chiffres tombent.'],
  clock: [['Vendredi 9h00', 45.95, 49.9], ['Vendredi 10h00', 67.65, 71.6]],
  results: ['NovaTech · Résultats officiels', 'Ventes : moins que prévu.'],
  ticks: ['45,00 €', '44,00 €', '43,00 €'],
  stop: 'Stop-loss déclenché',
  aBubble: 'Un stop-loss ne garantit pas le prix exact. Quand ça chute vite, tu vends un peu plus bas.',
  close: 'Clôture : 39,00 €',
  open: 'Ouverture : 37,00 €',
  lessonCard: 'Parfois, le stop te fait sortir et l’action remonte juste après. Ça arrive. Tu gardes la règle quand même.',
  mission: 'MISSION 3',
  sami: '+400 € en une heure grâce au levier, essaie !',
  aeris: ['AERIS', 'Compagnie aérienne', '20,00 €'],
  kBubble: 'Levier x5 : ton courtier te prête 4 000 €. Avec 1 000 €, tu joues 5 000 €.',
  cardA: 'Levier x5 : je joue 5 000 € avec mes 1 000 € (250 actions). Si ça monte, je gagne 5 fois plus.',
  cardB: 'Sans levier : 1 000 €, soit 50 actions.',
  comment: 'Commente A ou B',
  teaser: 'Dernier épisode demain',
};
