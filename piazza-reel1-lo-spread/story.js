// Lo spread — Histoire 3 « Piazza Affari », Reel 1 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Italian lines are subtitled in French.
export const DUR = 62.35;
export const BEAT = 60 / 108;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  // hook: Piazza Affari, Inès arrives with her suitcase
  title: .25, ring: 3.35,
  // Karim on the phone, Lorenzo walks in, Giulia
  call: 3.5, lorenzo: 7.4, enter: [7.4, 8.4], pinch: 8.75, wink: 11.4, giulia: 12.9,
  // MISSION 1
  mission: 17.3, slam: [17.35, 18.79, 20.85], shrink: [22.55, 22.95],
  // 29.55 May 2018.55: the calendar flies back, the empty chair, the euro rolling out
  date: 22.95, flip: [22.97, 23.35], rome: 25.5, coin: 26.7,
  // the spread thermometer, Italy vs Germany, the seesaw
  thermo: 28.55, n115: 29.6, n300: 30.92, rise: [29.55, 31.15], bars: 32.15, fear: 35.05,
  seesaw: 36.35, tilt: 36.85, minus: 38.15, ines3: 41.45, buy: 44.15, tap: 44.85,
  // the choice
  choice: 46.55, q0: 46.85, question: 49.75, cardA: 50.85, cardB: 56.05, comment: 59.55, end: DUR,
};

export const VO = {
  h1: .4, k1: 3.75, l1: 7.7, l2: 10.5, g1: 13.05, g2: 17.45, d1: 23.15, g3: 25.55, s1: 28.7, g4: 32.05, g5: 36.5, i1: 41.6, l3: 44.3,
  q0: 46.85, q1: 49.75, ca: 50.85, cb: 56.05, cm: 59.55,
};
export const SUB_CUTS = [7.4, 12.9, 17.3, 22.95, 28.55, 36.35, 41.45, 44.15, 46.55];

export const SHOTS = [
  [0, T.call, 'piazza', 'piazza'], [T.call, T.lorenzo, 'call', 'piazza'], [T.lorenzo, T.giulia, 'lorenzo', 'desk'],
  [T.giulia, T.mission, 'giulia', 'desk'], [T.mission, T.date, 'mission', 'desk'], [T.date, T.rome, 'date', 'desk'],
  [T.rome, T.thermo, 'rome', 'rome'], [T.thermo, T.seesaw, 'thermo', 'desk'], [T.seesaw, T.ines3, 'seesaw', 'desk'],
  [T.ines3, T.buy, 'ines3', 'desk'], [T.buy, T.choice, 'buy', 'desk'], [T.choice, DUR, 'choice', 'table'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'hook', t0: 0, t1: T.lorenzo, title: T.title, ring: T.ring },
  { name: 'lorenzo', t0: T.lorenzo, t1: T.giulia, pinch: T.pinch, wink: T.wink },
  { name: 'giulia', t0: T.giulia, t1: T.mission },
  { name: 'mission', t0: T.mission, t1: T.date, slam: T.slam, shrink: T.shrink },
  { name: 'date', t0: T.date, t1: T.thermo, flip: T.flip, coin: T.coin },
  { name: 'spread', t0: T.thermo, t1: T.seesaw, rise: T.rise, fear: T.fear },
  { name: 'seesaw', t0: T.seesaw, t1: T.choice, tilt: T.tilt, minus: T.minus, tap: T.tap },
  { name: 'choice', t0: T.choice, t1: DUR },
];

export const NB = '\u00a0', NNB = '\u202f';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  title: 'Inès et son voyage à Milan',
  mission: 'MISSION 1', score: [['INÈS', '0'], ['LORENZO', '0']],
  date: '29 mai 2018',
  spread: 'SPREAD', n115: '115 · fin avril', n300: '300 · aujourd’hui',
  btp: 'BTP', minus: '−8,5 %',
  q0: '32 parcours. Un seul bat Lorenzo.',
  question: 'Tu fais quoi ?',
  cardA: 'J’achète 10 000 € de BTP à dix ans : plus de 3 %, la peur est déjà dans le prix.',
  cardB: 'J’attends un gouvernement : le spread peut encore monter.',
  comment: 'Commente A ou B',
};
