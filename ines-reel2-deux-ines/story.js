// Deux Inès — Reel 2 timeline (single source of truth). 120 BPM grid; characters on twos (12 fps).
// Every text on screen is read aloud (Inès or Karim); read-aloud lines carry "sub": false in lines.json.
export const DUR = 105.8;
export const BEAT = .5;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

// the common 10h30 scene, the same framing in both worlds: offsets from its start
export const COMMON = { tag: .05, x1: .1, cut: 1.05, card: 1.35, x2: 1.4, fall0: 5.1, fall1: 6.0, x3: 6.15, end: 8.0 };
const CA = 23.7, CB = 48.4;
export const T = {
  recapText: [.2, 4.9], hook: 3.6, hookWords: [3.65, 5.19, 6.99], rush: [8.55, 9.05],
  // branch A (hype world)
  aStart: 9.05, tapPrep: 10.2, tap: 10.4, exec: 10.55, aBubble: 12.2, aUp: 18.0, aGain: 21.0, aSmile: 23.0,
  commonA: CA, aRes: CA + COMMON.end, rewind: [33.8, 36.0],
  // branch B (normal world)
  bStart: 36.0, bUp: 39.6, bPhone: 42.6, bDoubt: 45.2, bKarim: 45.8, commonB: CB, bRes: CB + COMMON.end,
  // lesson, mission 2, choice
  lesson: 58.4, lessonTitle: 58.45, stamp: 66.8, m2: 68.9, m2quote: 73.0, two1: 77.8, order: 81.2, two2: 84.3,
  choice: 91.0, cardA: 91.2, bubble: 96.25, cardB: 100.0, comment: 103.2, end: DUR,
};

export const VO = {
  r1: .25, h1: 3.65,
  a1: 9.15, a2: 10.6, a3: 12.3, a4: 18.1, a5: 21.05,
  x1: CA + COMMON.x1, x2: CA + COMMON.x2, x3: CA + COMMON.x3, a6: 31.8,
  b1: 36.1, b2: 39.65, b3: 42.85, b4: 45.9,
  y1: CB + COMMON.x1, y2: CB + COMMON.x2, y3: CB + COMMON.x3, b5: 56.5,
  l1: 58.5, l2: 60.4,
  w1: 69.0, w2: 71.85, w3: 73.05, w4: 77.9, w5: 81.25, w6: 84.4, w7: 87.1, w8: 88.4,
  c1: 91.25, c2: 96.3, c3: 100.05, cm: 103.25,
};
export const SUB_CUTS = [23.7, 58.4, 68.9, 91.0];

export const SHOTS = [
  [0, 3.6, 'recap', 'hype'], [3.6, 9.05, 'hook', 'hype'],
  [9.05, 18.0, 'aExec', 'hype'], [18.0, 21.0, 'aUp', 'hype'], [21.0, 23.0, 'aGain', 'hype'], [23.0, 23.7, 'aSmile', 'hype'],
  [CA, CA + COMMON.end, 'common', 'hype'], [31.7, 33.8, 'aRes', 'hype'], [33.8, 36.0, 'rewind', 'hype'],
  [36.0, 39.6, 'bSite', 'salle'], [39.6, 42.6, 'bUp', 'salle'], [42.6, 45.2, 'bPhone', 'salle'], [45.2, 45.8, 'bDoubt', 'salle'], [45.8, CB, 'bKarim', 'salle'],
  [CB, CB + COMMON.end, 'common', 'salle'], [56.4, 58.4, 'bRes', 'salle'],
  [58.4, 68.9, 'lesson', 'salle'], [68.9, 73.0, 'm2', 'salle'], [73.0, 77.8, 'm2quote', 'salle'],
  [77.8, 81.2, 'two1', 'salle'], [81.2, 84.3, 'order', 'salle'], [84.3, 91.0, 'two2', 'salle'], [91.0, DUR, 'choice', 'salle'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: 8.55, hits: [3.65, 5.19, 6.99] },
  { name: 'surfA', t0: 9.05, t1: CA + COMMON.cut },
  { name: 'fallA', t0: CA + COMMON.fall0, t1: 33.8, res: 31.7 },
  { name: 'rewind', t0: 33.8, t1: 36.0 },
  { name: 'holdB', t0: 36.0, t1: CB + COMMON.cut },
  { name: 'fallB', t0: CB + COMMON.fall0, t1: 58.4, res: 56.4 },
  { name: 'lesson', t0: 58.4, t1: 68.9, stamp: 66.8 },
  { name: 'mission', t0: 68.9, t1: 91.0 },
  { name: 'portals', t0: 91.0, t1: DUR, fin: DUR - 2.0 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ €/g, `${NB}€`).replace(/ %/g, `${NB}%`).replace(/ \?/g, `${NB}?`).replace(/ !/g, `${NB}!`).replace(/ :/g, `${NB}:`).replace(/ ÷/g, `${NB}÷`).replace(/ =/g, `${NB}=`);

// texts on screen, from the brief (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : une rumeur fait grimper NovaTech à 52 €.',
  hook: ['Deux Inès.', 'Deux choix.', 'Regarde.'],
  clock: [['9h36', 9.1, 12.0], ['9h50', 18.05, 21.0], ['10h30', CA + COMMON.tag, CA + 3.0], ['9h36', 36.05, 39.0], ['9h50', 39.65, 42.5], ['10h30', CB + COMMON.tag, CB + 3.0], ['Mercredi 9h00', 68.95, 72.6]],
  aBubble: 'Acheter au prix du marché, c’est choisir combien tu achètes, pas à quel prix.',
  comm: ['NovaTech · Communiqué officiel', '« Cette information est fausse. »'],
  site: 'Aucune annonce.',
  sami: 'T’as raté le train',
  lesson: 'Une rumeur n’est pas une information.',
  stamp: 'Interdit',
  mission: 'Mission 2',
  note: 'Résultats officiels : jeudi 14h',
  order: '50 actions × 46,00 €',
  cardA: 'Je place un stop-loss à 43 € : si l’action descend jusque-là, elle est vendue automatiquement.',
  bubble: '150 € ÷ 50 actions = 3 € sous mon prix d’achat.',
  cardB: 'Pas de stop : je surveille moi-même et je décide sur le moment.',
  comment: 'Commente A ou B',
};
