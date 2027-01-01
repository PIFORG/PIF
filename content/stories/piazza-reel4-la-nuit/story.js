// La nuit — Histoire 3 « Piazza Affari », Reel 4 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Italian lines are subtitled in French.
export const DUR = 75.75;
export const BEAT = 60 / 108;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  recap: .15,
  // common scene: Tuesday 9:00, Intesa opens at −8 %, the volatility auction
  open: 5.0, quote: 6.75, drop: 6.9, banner: 8.6,
  hook: 12.5, hookTitle: 12.52,
  // branch A: the stop goes off at the open, at −8 % not −5 %; the board; « Mamma mia »
  aStop: 15.9, fall: [16.6, 21.6], m5: 19.67, m8: 20.99, aBoard: 22.8, boardA: 22.9, mamma: 26.5,
  rewind: [27.7, 29.3],
  // branch B: Inès holds, Tuesday close −8.7 %; the board, Inès' result to follow
  bHold: 29.3, closeCard: 29.4, bBoard: 34.1, boardB: 34.2,
  // MISSION 4: Tuesday 17:29, 9 billion lost vs a tax of 4.9; Lorenzo buys
  mission: 38.3, slam: [38.35, 40.37, 42.25], shrink: [43.95, 44.4],
  banks: 44.4, banksCard: 46.55, stacks: 46.65, napkin: 51.25, napkinCard: 51.35, bubble: 54.0, andiamo: 58.15, tap: 58.35,
  // the choice
  choice: 60.25, q0: 60.45, question: 62.4, cardA: 63.5, cardB: 68.45, comment: 72.95, end: DUR,
};

export const VO = {
  r1: .2, c0: 5.15, c1: 6.75, c2: 8.7, h1: 12.65, a0: 16.05, a1: 22.95, a2: 26.5,
  b0: 29.45, b1: 32.65, b2: 34.25, m0: 38.45, m1: 44.55, m2: 46.6, m3: 51.4, m4: 54.15, m5: 58.45,
  q0: 60.45, q1: 62.4, ca: 63.5, cb: 68.45, cm: 72.95,
};
export const SUB_CUTS = [5.0, 12.5, 15.9, 22.8, 27.7, 29.3, 34.1, 38.3, 44.4, 51.25, 58.15, 60.25];

export const SHOTS = [
  [0, T.open, 'recap', 'piazza'], [T.open, T.hook, 'open', 'desk'], [T.hook, T.aStop, 'hook', 'table'],
  [T.aStop, T.aBoard, 'aStop', 'desk'], [T.aBoard, T.rewind[0], 'aBoard', 'desk'], [T.rewind[0], T.rewind[1], 'rewind', 'desk'],
  [T.bHold, T.bBoard, 'bHold', 'desk'], [T.bBoard, T.mission, 'bBoard', 'desk'],
  [T.mission, T.banks, 'mission', 'desk'], [T.banks, T.napkin, 'banks', 'desk'], [T.napkin, T.andiamo, 'napkin', 'desk'],
  [T.andiamo, T.choice, 'andiamo', 'desk'], [T.choice, DUR, 'choice', 'table'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'recap', t0: 0, t1: T.open },
  { name: 'open', t0: T.open, t1: T.hook, drop: T.drop, banner: T.banner },
  { name: 'hook', t0: T.hook, t1: T.aStop },
  { name: 'branchA', t0: T.aStop, t1: T.rewind[0], fall: T.fall, m5: T.m5, m8: T.m8, board: T.boardA, mamma: T.mamma },
  { name: 'rewind', t0: T.rewind[0], t1: T.rewind[1] },
  { name: 'branchB', t0: T.bHold, t1: T.mission, close: T.closeCard, board: T.boardB },
  { name: 'mission', t0: T.mission, t1: T.banks, slam: T.slam, shrink: T.shrink },
  { name: 'mission4', t0: T.banks, t1: T.choice, stacks: T.stacks, napkin: T.napkin, bubble: T.bubble, tap: T.tap },
  { name: 'choice', t0: T.choice, t1: DUR },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  recap: 'Précédemment : une taxe surprise, annoncée Bourse fermée.',
  clock: [['Mardi, 9h00', 5.05, 12.5], ['Mardi, 17h29', 44.45, 51.25]],
  quote: 'Intesa ouvre à −8 %',
  banner: 'ENCHÈRE · 2 MIN',
  hook: 'Deux Inès, deux choix : regarde.',
  m5: '−5 %', m8: '−8 %',
  boardA: [['INÈS', '−810'], ['LORENZO', '−810']], boardB: [['INÈS', 'à suivre'], ['LORENZO', '−810']],
  close: 'Mardi, clôture : −8,7 %',
  mission3: 'MISSION 3', mission: 'MISSION 4', score: [['INÈS', '0'], ['LORENZO', '0']],
  banks: 'Les banques ont perdu 9 milliards en Bourse aujourd’hui.',
  napkin: 'Taxe estimée : 4,9 milliards.',
  bubble: 'La Bourse a effacé presque deux fois la taxe.',
  q0: 'Dernière minute avant la clôture.', question: 'Tu fais quoi ?',
  cardA: 'J’achète 10 000 € d’Intesa maintenant : la Bourse a effacé presque deux fois la taxe.',
  cardB: 'J’attends le texte officiel : un gouvernement peut encore durcir sa taxe.',
  comment: 'Commente A ou B',
  spread: 'SPREAD', btp: '',
};
