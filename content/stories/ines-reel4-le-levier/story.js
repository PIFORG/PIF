// Le levier — Reel 4 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud (Inès or Karim); read-aloud lines carry "sub": false in lines.json.
export const DUR = 110.4;
export const BEAT = .5;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recapText: [.2, 4.5], hook: 3.9, hookWords: [3.95, 5.07],
  oil: 7.7, oilCard: 7.71, drop: 13.3, fall: [13.4, 14.2], fork: 17.4, rush: [18.2, 18.7],
  aStart: 18.7, aCounter: 18.9, aClosed: 24.2, closedCard: 24.3, aBubble: 26.2, aCard: 32.2, rewind: [38.7, 40.9],
  bStart: 40.9, bCounter: 41.0, lesson: 47.3, lessonCard: 53.05,
  sum: 57.7, rules: [59.8, 64, 68.6], ghost: 72.5, ghostQ: 72.6, risky: 74.8, prudent: 78.2, kEnd: 81.7,
  choice: 91.1, question: 91.2, cardA: 93.55, cardB: 96.4, comment: 100.5, endCard: 103, brand: 103.1, teaser: 105.75, end: DUR,
};

export const VO = {
  r1: .25, h1: 3.95, x1: 7.9, x2: 14.25,
  a1: 19.0, a2: 22.45, a3: 24.4, a4: 26.25, a5: 32.25,
  b1: 41.05, b2: 44.1, l1: 47.4, l2: 53.1,
  s0: 57.75, s1: 59.85, s2: 64.05, s3: 68.8, g1: 72.65, g2: 74.85, g3: 78.25, g4: 81.8, g5: 87.6,
  q1: 91.25, c1: 93.6, c2: 96.45, cm: 100.55, e1: 103.15, t1: 105.8,
};
export const SUB_CUTS = [47.3, 57.7, 91.1];

export const SHOTS = [
  [0, 3.9, 'recap', 'nuit'], [3.9, 7.7, 'hook', 'nuit'], [7.7, 13.3, 'oil', 'hype'], [13.3, 18.7, 'drop', 'hype'],
  [18.7, 24.2, 'aCount', 'hype'], [24.2, 32.2, 'aClosed', 'hype'], [32.2, 38.7, 'aCard', 'hype'], [38.7, 40.9, 'rewind', 'hype'],
  [40.9, 47.3, 'bCount', 'salle'], [47.3, 57.7, 'lesson', 'salle'],
  [57.7, 72.5, 'rules', 'soir'], [72.5, 81.7, 'ghost', 'soir'], [81.7, 91.1, 'kEnd', 'soir'],
  [91.1, 103, 'choice', 'soir'], [103, DUR, 'endCard', 'soir'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: 7.7, hits: [3.95, 5.07] },
  { name: 'surf', t0: 7.7, t1: 13.4 },
  { name: 'drop', t0: 13.4, t1: 17.4 },
  { name: 'surfA', t0: 18.7, t1: 24.2, res: 24.2, t2: 38.7 },
  { name: 'rewind', t0: 38.7, t1: 40.9 },
  { name: 'holdB', t0: 40.9, t1: 47.3, res: 41.0 },
  { name: 'lesson', t0: 47.3, t1: 57.7 },
  { name: 'summary', t0: 57.7, t1: 91.1, rules: [59.8, 64, 68.6], hush: [87.2, 87.6] },
  { name: 'final', t0: 91.1, t1: DUR, fin: 103 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ €/g, `${NB}€`).replace(/ %/g, `${NB}%`).replace(/ \?/g, `${NB}?`).replace(/ !/g, `${NB}!`).replace(/ :/g, `${NB}:`).replace(/ ≠/g, `${NB}≠`).replace(/ =/g, `${NB}=`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : Inès mise 1 000 € sur Aeris, à 20 €.',
  hook: ['11h00.', 'Le pétrole flambe.'],
  clock: [['Vendredi 17h30', 57.75, 61.5]],
  oil: 'Pétrole plus cher = carburant plus cher pour les compagnies aériennes.',
  drop: ['AERIS', '−10 %', '18,00 €'],
  aLine: '250 actions × 2 € de baisse', aValue: '−500 €',
  closed: 'Position fermée automatiquement.',
  aBubble: 'Quand tu as perdu la moitié de ta mise, le courtier ferme ta position tout seul.',
  aCard: 'Si Aeris avait pris +10 %, elle aurait gagné 500 €. Le levier marche dans les deux sens.',
  bLine: '50 actions × 2 € de baisse', bValue: '−100 €',
  lessonCard: 'Et Sami ? Il n’a jamais envoyé la capture de ses pertes.',
  rules: ['1. Rumeur ≠ info : attends l’annonce officielle.', '2. Ta sortie avant ton entrée : fixe ta perte maximale à froid.', '3. Le levier multiplie aussi les pertes.'],
  ghostQ: 'Et si le compteur n’était jamais reparti ?',
  risky: ['Semaine la plus risquée :', '7 847 €'], prudent: ['Semaine la plus prudente :', '9 730 €'],
  question: 'Et toi, lundi, tu fais quoi ?',
  cardA: 'J’ai compris les 3 règles, je passe en réel.',
  cardB: 'Je refais la semaine sur le simulateur pour voir si je tiens les règles.',
  comment: 'Commente A ou B',
  brand: 'Entraîne-toi sans risque dans nos simulateurs.',
  teaser: 'Histoire 2 : on ouvre enfin le téléphone de Sami…',
};
