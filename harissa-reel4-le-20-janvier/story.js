// Le 20 janvier — Histoire 2, Reel 4 (final) timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Darija lines are subtitled in French.
export const DUR = 109.6;
export const BEAT = 60 / 112;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recapText: [.1, 6.6], hook: 4.6, calendar: 5.3, hookTitle: 7.0,
  thermo: 9.9, label50: 10.05, fill: [10.0, 11.4], comm: 12.1, drop: [14.6, 15.6], react: 15.6,
  fork: 23.2, forkOpen: 23.3, rushA: [24.2, 24.6],
  // A
  aChart: 24.6, lab1: 24.75, dipA: [24.9, 27.6], lab2: 29.6, riseA: [29.6, 31.0], aBoard: 33.1, boardA: 33.15,
  rewind: [38.4, 40.2],
  // B
  bBuy: 40.2, ticket: 40.3, labB: 44.35, riseB: [44.4, 45.8], bBoard: 47.7, boardB: 47.75,
  // lesson, rules
  lesson: 53.9, lessonCard: 58.7, card: 58.75, rules: 65.4, ruleT: [65.5, 67.7, 70.1],
  // the verdict
  verdict: 73.6, total: 73.65, table: 76.9, rowB: 83.5, winner: 86.6,
  question: 91.1, qTxt: 91.15, zohra: 96.8, sami: 99.0, teaser: 99.0, endCard: 104.7, brand: 104.75, end: DUR,
};

export const VO = {
  r1: .15, h1: 5.3, c1: 10.1, c2: 12.15, c3: 15.75, c4: 19.3,
  a1: 24.8, a2: 33.25, a3: 36.6,
  b1: 40.4, b2: 44.4, b3: 47.85, b4: 51.3,
  l1: 54.1, l2: 58.85, s1: 65.6, s2: 67.8, s3: 70.2,
  v1: 73.75, v2: 76.95, v3: 86.7, f1: 91.25, z1: 97.5, t1: 99.1, e1: 104.85,
};
export const SUB_CUTS = [23.2, 58.7];

export const SHOTS = [
  [0, T.hook, 'recap', 'viral'], [T.hook, T.thermo, 'hook', 'desk'],
  [T.thermo, T.react, 'thermo', 'desk'], [T.react, T.fork, 'react', 'desk'], [T.fork, T.aChart, 'fork', 'desk'],
  [T.aChart, T.aBoard, 'aChart', 'desk'], [T.aBoard, T.rewind[0], 'aBoard', 'desk'],
  [T.rewind[0], T.rewind[1], 'rewind', 'desk'],
  [T.bBuy, T.bBoard, 'bBuy', 'desk'], [T.bBoard, T.lesson, 'bBoard', 'desk'],
  [T.lesson, T.lessonCard, 'lesson', 'desk'], [T.lessonCard, T.rules, 'lessonCard', 'desk'], [T.rules, T.verdict, 'rules', 'desk'],
  [T.verdict, T.question, 'verdict', 'desk'], [T.question, T.zohra, 'question', 'desk'],
  [T.zohra, T.endCard, 'zohra', 'nabeul'], [T.endCard, DUR, 'endCard', 'nabeul'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.thermo, hit: T.hookTitle },
  { name: 'thermo', t0: T.thermo, t1: T.fork, comm: T.comm, drop: T.drop },
  { name: 'fork', t0: T.fork, t1: T.aChart },
  { name: 'aChart', t0: T.aChart, t1: T.aBoard, dip: T.dipA, rise: T.riseA },
  { name: 'aRes', t0: T.aBoard, t1: T.rewind[0], res: T.boardA },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'bBuy', t0: T.bBuy, t1: T.bBoard, rise: T.riseB },
  { name: 'bRes', t0: T.bBoard, t1: T.lesson, res: T.boardB },
  { name: 'lesson', t0: T.lesson, t1: T.rules },
  { name: 'rules', t0: T.rules, t1: T.verdict, pops: T.ruleT },
  { name: 'verdict', t0: T.verdict, t1: T.question, total: T.total, winner: T.winner },
  { name: 'final', t0: T.question, t1: DUR, zohra: T.zohra, fin: T.endCard },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : FELFLA publie ses ventes demain. Les réseaux attendent +50 %.',
  plus50: '+50 %',
  date: '20 janvier', hookTitle: 'Les chiffres tombent.',
  clock: [['8h00', 6.1, 8.2]],
  expected: 'Attendu : +50 %', comm: 'Exportations du trimestre : +35 %',
  labA: ['20 janvier', '8,640 → 8,600 DT'], lab2: ['22 janvier', '9,000 DT'],
  boardA: ['MISSION 3', [['INÈS', '−180'], ['MALEK', '−180']]],
  ticket: ['20 janvier', 'Achat : 1 000 actions', 'à 8,600 DT'],
  boardB: ['MISSION 3', [['INÈS', '+224'], ['MALEK', '−180']]],
  card: '+35 % publié, +50 % attendu : déception. FELFLA l’avait dit dès la mission 1.',
  rules: ['1. Regarde ce que tu paies.', '2. Regarde qui est en face.', '3. Regarde ce qui est attendu.'],
  total: ['MALEK', 'Total des 3 missions', '+624 DT'],
  table: { title: 'Compare ton parcours', A: ['−1 028', '+421', '−180'], B: ['0', '0', '+224'] },
  winner: ['Un seul parcours bat Malek :', 'B A B', '+645 DT'],
  question: 'Quel parcours as-tu choisi ? Commente tes 3 lettres (ex. ABA)',
  teaser: 'Histoire 3 : le jour où toute la Bourse de Tunis s’est arrêtée.',
  brand: 'Entraîne-toi sans risque dans nos simulateurs.',
};
