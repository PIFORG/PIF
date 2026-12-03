// Le soulagement — Histoire 3 « Piazza Affari », Reel 2 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Italian lines are subtitled in French.
export const DUR = 75.85;
export const BEAT = 60 / 108;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recap: .15, hook: 4.8, hookTitle: 4.82,
  // branch A: buy at 3.1 %, Friday 1 June, the seesaw tips back, sell, the board
  aBuy: 8.2, tapA: 9.0, aDate: 12.45, aSee: 15.1, tiltA: 15.9, pop263: 17.95, aSell: 19.9, coins: 20.05, aBoard: 21.1, boardA: 21.2, pareggio: 26.05,
  rewind: [27.1, 28.7],
  // branch B: waiting, the rebound bounces away, the board
  bWait: 28.7, bLate: 30.8, fall: [30.9, 32.1], ball: 31.5, bBoard: 33.8, boardB: 33.9,
  // the lesson, Greece
  lesson: 37.7, greece: 43.1, snip: 44.8,
  // MISSION 2: 1 June 2018.45, Sami, Lorenzo and the autumn
  mission: 47.3, slam: [47.35, 48.79, 50.79], shrink: [52.45, 52.85],
  date2: 52.85, fall2: 55.8, sami: 57.35, autumn: 60.25, leaf: 60.35,
  // the choice
  choice: 62.75, q0: 62.95, question: 64.35, cardA: 65.45, cardB: 69.25, comment: 73.05, end: DUR,
};

export const VO = {
  r1: .2, h1: 4.95, a0: 8.35, a1: 12.55, a2: 15.25, a3: 20.0, a4: 21.25, a5: 26.05,
  b0: 28.85, b1: 30.95, b2: 33.95, g1: 37.85, g2: 43.25, m0: 47.45, m1: 53, m3: 57.5, m4: 60.4,
  q0: 62.95, q1: 64.35, ca: 65.45, cb: 69.25, cm: 73.05,
};
export const SUB_CUTS = [8.2, 12.45, 15.1, 19.9, 21.1, 27.1, 28.7, 30.8, 33.8, 37.7, 43.1, 47.3, 52.85, 57.35, 60.25, 62.75];

export const SHOTS = [
  [0, T.hook, 'recap', 'desk'], [T.hook, T.aBuy, 'hook', 'table'],
  [T.aBuy, T.aDate, 'aBuy', 'desk'], [T.aDate, T.aSee, 'aDate', 'desk'], [T.aSee, T.aSell, 'aSee', 'desk'], [T.aSell, T.aBoard, 'aSell', 'desk'],
  [T.aBoard, T.rewind[0], 'aBoard', 'desk'], [T.rewind[0], T.rewind[1], 'rewind', 'desk'],
  [T.bWait, T.bLate, 'bWait', 'desk'], [T.bLate, T.bBoard, 'bLate', 'desk'], [T.bBoard, T.lesson, 'bBoard', 'desk'],
  [T.lesson, T.greece, 'lesson', 'desk'], [T.greece, T.mission, 'greece', 'desk'],
  [T.mission, T.date2, 'mission', 'desk'], [T.date2, T.sami, 'date2', 'desk'], [T.sami, T.autumn, 'sami', 'phone'],
  [T.autumn, T.choice, 'autumn', 'desk'], [T.choice, DUR, 'choice', 'table'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.hook },
  { name: 'hook', t0: T.hook, t1: T.aBuy },
  { name: 'branchA', t0: T.aBuy, t1: T.rewind[0], tap: T.tapA, date: T.aDate, tilt: T.tiltA, pop: T.pop263, coins: T.coins, board: T.boardA, pareggio: T.pareggio },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'branchB', t0: T.bWait, t1: T.lesson, fall: T.fall, ball: T.ball, board: T.boardB },
  { name: 'lesson', t0: T.lesson, t1: T.mission, snip: T.snip },
  { name: 'mission', t0: T.mission, t1: T.date2, slam: T.slam, shrink: T.shrink },
  { name: 'mission2', t0: T.date2, t1: T.choice, fall2: T.fall2, sami: T.sami, leaf: T.leaf },
  { name: 'choice', t0: T.choice, t1: DUR },
];

export const NB = '\u00a0', NNB = '\u202f';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : le spread dépasse 300. Lorenzo achète.',
  hook: 'Deux Inès, deux choix : regarde.',
  clock: [['Mardi 17h30 · J’achète des BTP à 3,1 %', 8.3, 12.45]],
  aDate: ['VENDREDI', '1er', 'juin', 'Vendredi 1er juin'],
  pop263: '2,63 %',
  boardA: [['INÈS', '+399'], ['LORENZO', '+399']], boardB: [['INÈS', '0'], ['LORENZO', '+399']],
  mission1: 'MISSION 1', mission: 'MISSION 2', score: [['INÈS', '0'], ['LORENZO', '0']],
  date2: '1er juin 2018 · Spread : 225',
  sami: 'L’Italie est sauvée !',
  q0: 'Tout le monde est soulagé.', question: 'Tu fais quoi ?',
  cardA: 'J’achète 10 000 € de BTP à dix ans : le pire est passé.',
  cardB: 'J’attends le budget de l’automne : le soulagement peut ne pas durer.',
  comment: 'Commente A ou B',
  spread: 'SPREAD',
  btp: 'BTP',   // on the bond: Inès says « des BTP » in her first line
};
