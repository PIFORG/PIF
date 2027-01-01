// La reprise — Histoire 2, Reel 3 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. The one darija line is subtitled in French.
export const DUR = 101.4;
export const BEAT = 60 / 112;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recapText: [.1, 5.6], hook: 3.3, hookTitle: 5.6, zero: 7.0, forkOpen: 7.2, rushA: [8.4, 8.8],
  // A
  aPop: 8.8, lidA: 9.0, priceA: 9.1, aCatch: 14.8, bubbleA: 14.9, aFri: 23.3, rise: [23.4, 24.3], fri: 23.9, aBoard: 27.4, boardA: 27.45,
  rewind: [30.8, 32.6],
  // B
  bPop: 32.6, lidB: 32.8, priceB: 32.9, riseB: 35.3, bBoard: 39.1, boardB: 39.15,
  // lesson
  lesson: 42.6, lessonCard: 49.5, card: 49.55,
  // mission 3
  ellipsis: 54.2, calendar: 55.6, mission: 57.8, slam: [57.85, 58.05, 58.2], shrink: [60.5, 60.9],
  news: 60.9, buzz: 66.6, leaTxt: 66.7, repost: 68.8, consensus: 73.4, plus50: 73.45, chip: 78.5, buy: 80.8, ticket: 80.85,
  // choice
  choice: 85.6, q0: 85.75, cards: 85.95, comment: 98.2, end: DUR,
};

export const VO = {
  r1: .15, h1: 4.0,
  a1: 9.2, a2: 15.0, a3: 23.4, a4: 27.55,
  b1: 33.0, b2: 39.25, b3: 40.4,
  l1: 42.8, l2: 49.65,
  e1: 55.7, m1: 57.95, m2: 61.05, m3: 66.75, m4: 68.9, m5: 73.5, m6: 80.95, m7: 84.05,
  q0: 85.8, ca: 88.55, cb: 94.0, cm: 98.25, de: 99.35,
};
export const SUB_CUTS = [42.6, 49.5];

export const SHOTS = [
  [0, T.hook, 'recap', 'stairs'], [T.hook, T.aPop, 'hook', 'stairs'],
  [T.aPop, T.aCatch, 'aPop', 'stairs'], [T.aCatch, T.aFri, 'aCatch', 'stairs'], [T.aFri, T.aBoard, 'aFri', 'desk'], [T.aBoard, T.rewind[0], 'aBoard', 'desk'],
  [T.rewind[0], T.rewind[1], 'rewind', 'stairs'],
  [T.bPop, T.bBoard, 'bPop', 'stairs'], [T.bBoard, T.lesson, 'bBoard', 'desk'],
  [T.lesson, T.lessonCard, 'lesson', 'desk'], [T.lessonCard, T.ellipsis, 'lessonCard', 'desk'],
  [T.ellipsis, T.mission, 'ellipsis', 'desk'], [T.mission, T.news, 'mission', 'desk'], [T.news, T.buzz, 'news', 'desk'],
  [T.buzz, T.consensus, 'buzz', 'viral'], [T.consensus, T.buy, 'consensus', 'viral'], [T.buy, T.choice, 'buy', 'desk'],
  [T.choice, DUR, 'choice', 'desk'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.aPop, zero: T.zero },
  { name: 'aGroove', t0: T.aPop, t1: T.aBoard, lid: T.lidA, rise: T.rise },
  { name: 'aRes', t0: T.aBoard, t1: T.rewind[0], res: T.boardA },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'bLight', t0: T.bPop, t1: T.bBoard, lid: T.lidB },
  { name: 'bRes', t0: T.bBoard, t1: T.lesson, res: T.boardB },
  { name: 'lesson', t0: T.lesson, t1: T.ellipsis },
  { name: 'ellipsis', t0: T.ellipsis, t1: T.mission },
  { name: 'mission', t0: T.mission, t1: T.consensus, slam: T.slam[0] },
  { name: 'consensus', t0: T.consensus, t1: T.buy },
  { name: 'buy', t0: T.buy, t1: T.choice },
  { name: 'choice', t0: T.choice, t1: DUR, fin: 98.2 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : un fonds vend 10 000 FELFLA d’un coup. Pause.',
  hookTitle: 'Le minuteur arrive à zéro.',
  clock: [['10h12', 4.0, 6.1], ['Vendredi', 23.35, 25.4]],
  priceA: ['Prix de reprise', '8,150 DT'], priceB: ['Prix de reprise', '8,080 DT'],
  bubbleA: 'Ta limite est un maximum : au fixing, tout le monde paie le même prix. Ton ordre l’a même fait monter.',
  fri: '8,740 DT',
  boardA: ['MISSION 2', [['INÈS', '+421'], ['MALEK', '0']]],
  boardB: ['MISSION 2', [['INÈS', '0'], ['MALEK', '0']]],
  steps: ['8,300', '8,250', '8,200', '8,000'],
  card: 'Place ta limite là où tu acceptes d’être servi.',
  date: '19 janvier',
  mission: ['MISSION 3', [['INÈS', '0'], ['MALEK', '0']]],
  lea: 'Harissa Challenge 2, bientôt',
  repost: 'Leurs exportations vont faire +50 %, c’est sûr !',
  plus50: '+50 %',
  chip: ['FELFLA', '9,000 DT'],
  order: ['MALEK', 'Achat · 1 000 actions', '9,000 DT'],
  q0: 'La veille des chiffres. Tu fais quoi ?',
  cardA: 'J’achète à 9,000 DT, comme Malek : les chiffres seront bons, peut-être au-dessus du consensus.',
  cardB: 'J’attends les chiffres : si le consensus est trop optimiste, le prix baissera.',
  comment: 'Commente A ou B', last: 'Dernier épisode demain.',
};
