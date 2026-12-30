// Qui t'a vendu tes actions ? — Histoire 2, Reel 2 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. The three darija lines are subtitled in French.
export const DUR = 102.3;
export const BEAT = 60 / 112;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recapText: [.1, 5.25], hook: 2.6, hookWords: [3.5, 4.2, 4.85], rushA: [6.5, 6.9],
  // A
  aQueue: 6.9, ticket: 7.0, bubbleA: 9.95, aServed: 16.7, served: 16.75, aReveal: 20.8, glint: 21.2, wink: 21.55,
  aComm: 23.9, comm: 24.0, aTurn: 29.4, turn: [29.4, 30.0], close: 29.95, aBoard: 32.6, boardA: 32.65,
  rewind: [36.1, 37.9],
  // B
  bOut: 37.9, samiPhone: 40.2, bSell: 41.8, commB: 42.3, fallB: [42.6, 43.6], bBoard: 43.8, boardB: 43.85,
  // lesson
  lesson: 47.0, teaDown: 47.15, lessonCard: 51.5, card: 51.55,
  // mission 2
  mission: 57.7, slam: [57.75, 57.95, 58.1], shrink: [60.9, 61.3],
  book: 61.3, bookTxt: 61.35, fund: 66.4, fundTxt: 66.45, aval: 70.7, sweep: [71.1, 71.85, 72.9], gap: 74.15,
  pause: 76.3, bubbleP: 77.85, order: 85.6, orderTxt: 85.65,
  // choice
  choice: 88.3, q0: 88.45, cards: 91.95, comment: 99.85, end: DUR,
};

export const VO = {
  r1: .15, h1: 3.45,
  a0: 7.05, a1: 10.0, a2: 16.85, a3: 21.6, a4: 24.05, a5: 30.0, a6: 32.75,
  b0: 38.4, b2: 43.95,
  l0: 47.3, l1: 48.45, l2: 51.65,
  t1: 57.85, t2: 61.45, t3: 66.55, t4: 70.85, t5: 76.4, t6: 77.9, t8: 85.75,
  q0: 88.5, ca: 92.05, cb: 96.0, cm: 99.9,
};
export const SUB_CUTS = [41.8, 51.5];

export const SHOTS = [
  [0, T.hook, 'recap', 'souk'], [T.hook, T.aQueue, 'hook', 'desk'],
  [T.aQueue, T.aServed, 'aQueue', 'soukA'], [T.aServed, T.aReveal, 'aServed', 'soukA'], [T.aReveal, T.aComm, 'aReveal', 'soukA'],
  [T.aComm, T.aTurn, 'aComm', 'soukA'], [T.aTurn, T.aBoard, 'aTurn', 'soukA'], [T.aBoard, T.rewind[0], 'aBoard', 'soukA'],
  [T.rewind[0], T.rewind[1], 'rewind', 'soukA'],
  [T.bOut, T.bSell, 'bOut', 'souk'], [T.bSell, T.bBoard, 'bSell', 'souk'], [T.bBoard, T.lesson, 'bBoard', 'souk'],
  [T.lesson, T.lessonCard, 'lesson', 'desk'], [T.lessonCard, T.mission, 'lessonCard', 'desk'],
  [T.mission, T.book, 'mission', 'desk'], [T.book, T.fund, 'book', 'desk'], [T.fund, T.aval, 'fund', 'desk'],
  [T.aval, T.pause, 'aval', 'stairs'], [T.pause, T.order, 'pause', 'stairs'], [T.order, T.choice, 'order', 'desk'],
  [T.choice, DUR, 'choice', 'desk'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.aQueue, hits: T.hookWords },
  { name: 'aGroove', t0: T.aQueue, t1: T.aTurn, reveal: T.glint, comm: T.comm },
  { name: 'aFall', t0: T.aTurn, t1: T.aBoard },
  { name: 'aRes', t0: T.aBoard, t1: T.rewind[0], res: T.boardA },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'bLight', t0: T.bOut, t1: T.bBoard, fall: T.fallB },
  { name: 'bRes', t0: T.bBoard, t1: T.lesson, res: T.boardB },
  { name: 'lesson', t0: T.lesson, t1: T.mission },
  { name: 'mission', t0: T.mission, t1: T.aval, slam: T.slam[0], fund: T.fund },
  { name: 'aval', t0: T.aval, t1: T.pause, sweep: T.sweep, gap: T.gap },
  { name: 'pause', t0: T.pause, t1: T.order },
  { name: 'order', t0: T.order, t1: T.choice },
  { name: 'choice', t0: T.choice, t1: DUR, fin: 99.85 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : FELFLA bloquée, et une usine déjà pleine.',
  hook: ['Deux Inès,', 'deux choix :', 'regarde.'],
  clock: [['Lundi', 7.0, 9.0], ['Mercredi', 16.75, 18.8], ['10h00', 24.0, 25.9]],
  ticket: 'N° 2 340',
  bubbleA: 'Le meilleur prix d’abord, puis le premier arrivé. Malek était là dimanche soir.',
  served: ['Servie à', '9,300 DT', 'PER 11,6'],
  comm: 'usine déjà à plein, +35 % de ventes au mieux.',
  close: '8,450 DT',
  boardA: ['MISSION 1', [['INÈS', '−1 028'], ['MALEK', '+804']]],
  boardB: ['MISSION 1', [['INÈS', '0'], ['MALEK', '+804']]],
  card: 'Des vues ne sont pas des ventes. Une usine pleine plafonne le bénéfice.',
  mission: ['MISSION 2', 'Jeudi 10h00', [['INÈS', '0'], ['MALEK', '0']]],
  book: [['Acheteur', '8,300 DT'], ['Vendeur', '8,320 DT'], 'Fourchette : 0,020 DT'],
  fund: ['Fonds parisien', 'Vente au marché', '10 000 actions'],
  steps: ['8,300', '8,250', '8,200', '8,000'],
  pause: 'PAUSE 10 MIN',
  bubbleP: 'Plus de 2 % d’un coup : pause. À la reprise, le prix sera celui qui échange le plus d’actions.',
  order: ['MALEK', 'Achat limité', '8,000 DT'],
  q0: 'Il reste 10 minutes. Où places-tu ta limite ?',
  cardA: 'Limite à 8,200 DT pour 1 000 actions : le prix d’avant la pause.',
  cardB: 'Comme Malek, limite à 8,000 DT : le fonds doit encore vendre.',
  comment: 'Commente A ou B',
};
