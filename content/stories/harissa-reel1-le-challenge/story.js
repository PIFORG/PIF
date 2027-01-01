// Le challenge — Histoire 2, Reel 1 timeline (single source of truth). Characters on twos (12 fps).
// Every text on screen is read aloud; read-aloud lines carry "sub": false in lines.json. Darija lines are subtitled in French.
export const DUR = 113.0;
export const BEAT = 60 / 112;
export const q = t => Math.floor(t * 12 + 1e-6) / 12;
const b = n => +(n * BEAT).toFixed(3);

export const T = {
  // hook: Léa's video, the view counter
  hashtag: .1, spoon: 1.85, burn: 2.15, views: [2.05, 2.83, 3.57],
  // the montage, cut on the beat
  cuts: [b(8), b(10), b(12), b(18), b(20)], fire: 10.0, felfla: 13.06,
  sami: b(25.5), samiCap: 13.8,
  // Monday 8h30
  desk: 17.75, k1: 19.5, juniors: 25.35, face: 29.0, mission: 31.5, slam: [31.55, 33.14, 35.14], shrink: [36.75, 37.15],
  watch: 36.8, glint: 37.0,
  // the rush
  price: 39.4, priceTxt: 39.45, nine: 42.95, ticks: [43.9, 45.3, 46.7], blocked: 48.4,
  queue: 49.0, bubbleB: 49.25, receipt: 55.5, call: 60.0,
  // the clue
  terrace: 61.5, lift: [61.6, 62.4], point: 65.5, night: [66.2, 67.6], split: 68.2,
  postit: 71.5, notes: [72.75, 74.95, 78.6], per: 81.9, perBubble: 81.95,
  // the choice
  choice: 89.6, q0: 89.75, question: 95.1, cardA: 96.05, cardB: 103.45, comment: 109.5, end: DUR,
};

export const VO = {
  l1: .1, v1: 2.05, m1: 4.35, m2: 5.42, m3: 6.48, fm: 7.35, m4: 9.7, f1: 10.8, s1: 13.9,
  c0: 17.9, k1: 19.65, k2: 25.45, k3: 31.6, mk: 37.3,
  p1: 39.5, c1: 43.0, p2: 43.9, p3: 45.3, p4: 46.7, b1: 49.3, r1: 55.6,
  i1: 60.15, z1: 62.4, z2: 65.8, i2: 68.35, k4: 71.65, k5: 82.0,
  q0: 89.8, q1: 95.15, ca: 96.1, cb: 103.5, cm: 109.55,
};
export const SUB_CUTS = [10.71, 17.75, 31.5, 39.4, 61.5, 71.5, 81.9];

export const SHOTS = [
  [0, T.cuts[0], 'lea', 'viral'], [T.cuts[0], T.cuts[1], 'milan', 'viral'], [T.cuts[1], T.cuts[2], 'lyon', 'viral'],
  [T.cuts[2], T.cuts[3], 'marseille', 'viral'], [T.cuts[3], T.cuts[4], 'sousse', 'viral'], [T.cuts[4], T.sami, 'grid', 'viral'],
  [T.sami, T.desk, 'sami', 'viral'],
  [T.desk, T.k1, 'deskWide', 'desk'], [T.k1, T.juniors, 'karimCU', 'desk'], [T.juniors, T.mission, 'juniors', 'desk'],
  [T.mission, T.watch, 'mission', 'desk'], [T.watch, T.price, 'watch', 'desk'],
  [T.price, T.queue, 'price', 'desk'], [T.queue, T.receipt, 'queue', 'souk'], [T.receipt, T.call, 'receipt', 'souk'],
  [T.call, T.terrace, 'call', 'desk'], [T.terrace, T.point, 'terrace', 'nabeul'], [T.point, T.split, 'factory', 'nabeul'],
  [T.split, T.postit, 'split', 'nabeul'], [T.postit, T.per, 'postit', 'desk'], [T.per, T.choice, 'per', 'desk'],
  [T.choice, DUR, 'choice', 'desk'],
];
export const shotAt = t => SHOTS.find(s => t >= s[0] && t < s[1]) || SHOTS[SHOTS.length - 1];

export const CUES = [
  { name: 'hook', t0: 0, t1: T.desk, hits: [T.views[2]], cuts: T.cuts, sami: T.sami },
  { name: 'desk', t0: T.desk, t1: T.mission },
  { name: 'mission', t0: T.mission, t1: T.price, slam: T.slam, glint: T.glint },
  { name: 'rush', t0: T.price, t1: T.blocked, ticks: T.ticks },
  { name: 'queue', t0: T.queue, t1: T.call },
  { name: 'call', t0: T.call, t1: T.postit, night: T.night },
  { name: 'calc', t0: T.postit, t1: T.choice },
  { name: 'choice', t0: T.choice, t1: DUR, fin: 110.6 },
];

export const NB = ' ', NNB = ' ';
export const eur = s => s.replace(/(\d) (\d{3})/g, `$1${NNB}$2`).replace(/ (€|DT|%|\?|!|:|=|÷|→|×)/g, `${NB}$1`);

// texts on screen (each one is read aloud)
export const TXT = {
  hashtag: '#HarissaChallenge',
  views: ['1 M', '5 M', '12 M'],
  cities: ['Milan', 'Lyon', 'Marseille', 'Sousse'],
  sami: 'Je vais les revendre 3 fois plus cher',
  clock: [['Lundi 8h30', 17.85, 20.2], ['9h00', 42.95, 44.85]],
  mission: 'MISSION 1', score: [['INÈS', '0'], ['MALEK', '0']],
  quote: ['FELFLA', 'Clôture vendredi', '8,000 DT'], prices: ['8,320 DT', '8,400 DT', '8,480 DT'],
  blocked: 'BLOQUÉE À +6 %',
  bubbleB: 'Bloquée à +6 % : tout le monde veut acheter, presque personne ne vend.',
  receipt: ['MALEK', 'Servi à l’ouverture', '8,320 DT'],
  views12: '12 M',
  notes: ['0,800 DT / action', '8,000 → × 10', '8,480 → × 10,6'],
  per: 'PER = prix ÷ bénéfice par action. Plus il monte, plus tu paies cher chaque dinar de bénéfice.',
  q0: '8 parcours possibles. Un seul bat Malek. Le trouveras-tu ?',
  question: 'Tu fais quoi ?',
  cardA: 'J’achète 1 000 actions au marché, ordre valable jusqu’à annulation : le buzz va faire exploser les ventes, le PER va vite redescendre.',
  cardB: 'J’attends : si l’usine est déjà pleine, le bénéfice ne peut pas suivre, et chaque hausse rend FELFLA plus chère.',
  comment: 'Commente A ou B',
};
