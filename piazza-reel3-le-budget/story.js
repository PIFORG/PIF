// Le budget — Histoire 3 « Piazza Affari », Reel 3 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Italian lines are subtitled in French.
export const DUR = 82.5;
export const BEAT = 60 / 108;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recap: .15, hook: 5.6, hookTitle: 5.62,
  // branch A: buy at 2.63 % on 1 June; 23 October, the budget is rejected; the spread at 318.1; sell; the board
  aBuy: 8.95, tapA: 9.75, aDate: 12.75, flip: [12.77, 13.15], aEU: 15.5, stamp: 17.2, aThermo: 19.3, rise: [19.5, 20.6], rateCard: 19.45,
  aSell: 23.4, aBoard: 24.8, boardA: 24.9,
  rewind: [28.4, 30.0],
  // branch B: waiting for the budget; the board; « Te l'avevo detto »
  bWait: 30.0, bBoard: 31.6, boardB: 31.7, detto: 34.2,
  // the lesson and the rule
  lesson: 35.5, rule: 40.5, ruleCard: 40.6,
  // MISSION 3: 7 August 2023.1, Intesa Sanpaolo with a stop, the alert, the closed exchange, Lorenzo's stop
  mission: 45.6, slam: [45.65, 47.05, 49.09], shrink: [50.85, 51.25],
  date3: 51.25, flip3: [51.27, 51.65], intesa: 54.1, card: 54.2, alert: 60.4, notif: 60.45, night: 65.08, stop: 67.8, chute: 68.1,
  // the choice
  choice: 69.5, q0: 69.7, question: 70.9, cardA: 72, cardB: 75.85, comment: 79.8, end: DUR,
};

export const VO = {
  r1: .2, h1: 5.75, a0: 9.1, a1: 13.2, a2: 15.65, a3: 19.45, a4: 23.55, a5: 24.95,
  b0: 30.15, b1: 31.75, b2: 34.2, g1: 35.65, g2: 40.65, m0: 45.75, m1: 51.7, m2: 54.25, m3: 60.55, m4: 65.2, m5: 67.95,
  q0: 69.7, q1: 70.9, ca: 72, cb: 75.85, cm: 79.8,
};
export const SUB_CUTS = [8.95, 12.75, 15.5, 19.3, 23.4, 24.8, 28.4, 30.0, 31.6, 35.5, 40.5, 45.6, 51.25, 54.1, 60.4, 65.08, 67.8, 69.5];

export const SHOTS = [
  [0, T.hook, 'recap', 'desk'], [T.hook, T.aBuy, 'hook', 'table'],
  [T.aBuy, T.aDate, 'aBuy', 'desk'], [T.aDate, T.aEU, 'aDate', 'desk'], [T.aEU, T.aThermo, 'aEU', 'desk'], [T.aThermo, T.aSell, 'aThermo', 'desk'],
  [T.aSell, T.aBoard, 'aSell', 'desk'], [T.aBoard, T.rewind[0], 'aBoard', 'desk'], [T.rewind[0], T.rewind[1], 'rewind', 'desk'],
  [T.bWait, T.bBoard, 'bWait', 'desk'], [T.bBoard, T.lesson, 'bBoard', 'desk'],
  [T.lesson, T.rule, 'lesson', 'desk'], [T.rule, T.mission, 'rule', 'desk'],
  [T.mission, T.date3, 'mission', 'desk'], [T.date3, T.intesa, 'date3', 'desk'], [T.intesa, T.alert, 'intesa', 'desk'],
  [T.alert, T.night, 'alert', 'desk'], [T.night, T.stop, 'night', 'piazza'], [T.stop, T.choice, 'stop', 'desk'], [T.choice, DUR, 'choice', 'table'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.hook },
  { name: 'hook', t0: T.hook, t1: T.aBuy },
  { name: 'branchA', t0: T.aBuy, t1: T.rewind[0], tap: T.tapA, flip: T.flip, eu: T.aEU, stamp: T.stamp, thermo: T.aThermo, rise: T.rise, sell: T.aSell, board: T.boardA },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'branchB', t0: T.bWait, t1: T.lesson, board: T.boardB, detto: T.detto },
  { name: 'lesson', t0: T.lesson, t1: T.mission, rule: T.rule },
  { name: 'mission', t0: T.mission, t1: T.date3, slam: T.slam, shrink: T.shrink },
  { name: 'mission3', t0: T.date3, t1: T.choice, flip: T.flip3, intesa: T.intesa, alert: T.alert, night: T.night, stop: T.stop, chute: T.chute },
  { name: 'choice', t0: T.choice, t1: DUR },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : le gouvernement est formé. Tout le monde est soulagé.',
  hook: 'Deux Inès, deux choix : regarde.',
  clock: [['1er juin · J’achète des BTP à 2,63 %', 9.05, 12.75]],
  date: '23 octobre 2018',
  rate: 'Taux : 3,59 % · Spread : 318',
  boardA: [['INÈS', '−732'], ['LORENZO', '0']], boardB: [['INÈS', '0'], ['LORENZO', '0']],
  rule: 'Quand le taux monte, le prix baisse. Le spread mesure la peur.',
  mission2: 'MISSION 2', mission: 'MISSION 3', score: [['INÈS', '0'], ['LORENZO', '0']],
  date3: '7 août 2023, 20h',
  card: 'Intesa Sanpaolo · 10 000 € · stop à −5 %',
  notif: 'Le gouvernement taxe à 40 % les surprofits des banques.',
  q0: 'Lundi soir.', question: 'Tu fais quoi ?',
  cardA: 'Je garde mon stop à −5 % : il limitera la casse.',
  cardB: 'J’annule le stop et je garde : je déciderai quand j’en saurai plus.',
  comment: 'Commente A ou B',
  spread: 'SPREAD', btp: '',
};
