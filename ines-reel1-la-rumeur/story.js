// La rumeur — timeline (single source of truth for picture, subtitles, foley and music cues)
// 120 BPM, 4/4: 1 bar = 2 s, 1 beat = 0.5 s. Characters step at 12 fps; camera, portals and wipes run every frame.
// Every text on screen is also read aloud (Inès or Karim); those read-aloud lines get no subtitle (the text is already on screen).
export const DUR = 71.0;
export const BEAT = .5;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;

export const T = {
  title: [.35, 2.05, 3.05], titleOff: 5.4, inesLook: 2.4, gulp0: 3.6,
  turn: 6.17, gesture: [7.4, 9.4], nods: [15.0, 15.17, 15.33], kcu: 16.0, icu: 19.15,
  blinks: [19.3, 19.52], gulp: 19.72, bell: 19.8,
  bubble: 22.6,
  buzz: [31.0, 32.15], world: 31.0, grin: 36.6,
  tick: [38.0, 40.0, 42.0],
  floor: 44.0, gun: 47.9, pops: [47.9, 48.7, 49.2, 49.5], panic: 49.7, shake: 51.2, hush: 52.7,
  choice: 57.7, question: 57.9, cardA: 59.8, cardB: 63.8, comment: 67.85, end: 71.0,
};

// spoken lines: id → start (text, speaker and voice in lines.json)
export const VO = {
  t1: .35, t2: 2.05, t3: 3.05, c1: 4.25,
  k1: 6.5, k2: 10.2, k3: 13.1, k4: 16.5,
  c2: 20.15, b1: 22.8,
  c3: 30.05, s1: 31.45,
  p1: 38.1, p2: 40.1, p3: 42.1, c4: 44.1,
  n1: 47.95, n2: 48.73, n3: 49.22, n4: 49.52,
  i1: 54.3,
  q1: 57.95, a1: 59.85, a2: 63.85, m1: 67.9,
};
// subtitles are clipped before these cuts so the silences play on a clean screen
export const SUB_CUTS = [19.15, 30.0, 52.7, 57.7];

// shots: [start, end, name, world]
export const SHOTS = [
  [0, 6.0, 'open', 'salle'],
  [6.0, 10.0, 'two', 'salle'],
  [10.0, 13.0, 'counter', 'salle'],
  [13.0, 16.0, 'two', 'salle'],
  [16.0, 19.15, 'kcu', 'salle'],
  [19.15, 20.0, 'icu', 'salle'],
  [20.0, 30.0, 'screen', 'salle'],
  [30.0, 36.0, 'phone', 'mixed'],
  [36.0, 38.0, 'icu2', 'hype'],
  [38.0, 44.0, 'climb', 'hype'],
  [44.0, 47.9, 'floor', 'hype'],
  [47.9, 49.7, 'gun', 'hype'],
  [49.7, 52.7, 'panic', 'hype'],
  [52.7, 57.7, 'button', 'hype'],
  [57.7, DUR, 'choice', 'hype'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];
export const worldAt = t => t < T.world ? 'salle' : 'hype';

// music cues (music/score.py): each cue's t0 is its first beat
export const CUES = [
  { name: 'theme', t0: .35, t1: 4.0, hits: [.35, 2.05, 3.05] },
  { name: 'hold', t0: 4.0, t1: 16.0 },
  { name: 'market', t0: 20.0, t1: 30.0 },
  { name: 'surf', t0: 31.0, t1: 49.7, ticks: [38.0, 40.0, 42.0], pops: [47.9, 48.7, 49.2, 49.5] },
  { name: 'panic', t0: 49.7, t1: 52.7 },
  { name: 'portals', t0: 57.7, t1: DUR, fin: 69.0 },
];

// French typography: narrow no-break space for thousands, no-break space before € % ? ! :
export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ €/g, `${NB}€`).replace(/ %/g, `${NB}%`).replace(/ \?/g, `${NB}?`).replace(/ !/g, `${NB}!`).replace(/ :/g, `${NB}:`);

// on-screen texts, exactly as written in the brief
export const TXT = {
  title: ['Premier jour en salle de marché.', '10 000 €.', '1 rumeur.'],
  clock: [['Lundi 8h55', 4.2, 7.2], ['9h00', 20.1, 23.0], ['9h20', 30.0, 32.8], ['9h35', 44.05, 47.0]],
  bubble: 'Une action = un petit morceau d’une entreprise. Plus les gens veulent l’acheter, plus son prix monte.',
  sami: 'NovaTech va signer avec un géant de la tech !! Ça va exploser',
  question: 'À sa place, tu fais quoi ?',
  cardA: 'J’achète maintenant avec mes 10 000 €, avant que ça monte encore.',
  cardB: 'J’attends une annonce officielle de NovaTech, quitte à rater la hausse.',
  comment: 'Commente A ou B',
};
