// worlds3.js — the places of « Piazza Affari » in stone grey, ochre, brick red, green and coffee black (no blue):
// Piazza Affari and Palazzo Mezzanotte, Giulia's desk with the roofs of Milan, the empty palace room, the spread thermometer,
// the seesaw, the checked tablecloth of the choice, plus the fixed motifs (the corner moka, the duel board, the MISSION slam).
// Every word drawn here is read aloud (say / sayWrapped).
import { clamp, lerp, hash, vnoise, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, dot, text, g, tx } from './toon.js';
import { hand } from './chars.js';
import { C3, moka, espresso, euroCoin, velvetChair, bond } from './chars3.js';
import { say, sayWrapped, REG } from './worlds.js';
import { eur } from './story.js';

export const MI = {
  stone: '#bdb5a8', stoneS: '#a59d90', stoneL: '#d3ccc0', stoneD: '#8c8478', ochre: '#e3a647', ochreS: '#c98d34', brick: C3.brick, brickS: C3.brickS,
  green: C3.green, greenS: C3.greenS, coffee: C3.coffee, cream: '#f3e6cf', creamS: '#e6d3b3', sky: ['#f6e7cf', '#f0dcbc', '#ead0a8'],
  wall: '#f1e3c8', wallB: '#e6d3b0', walnut: '#7a5236', walnutS: '#5e3f29', walnutL: '#96694a', terrazzo: '#d6c9b1', terrazzoS: '#c4b597',
  screen: '#f7efe0', screenS: '#eadfc8', bezel: '#3a2a22', chart: C3.brick, paper: '#fff6e6', tagBg: C3.green, tagFg: '#ffffff', tram: '#e8862a', tramS: '#c96d1c',
  cloth: '#c8362e', clothL: '#fbf6ee',
};

// ——— Piazza Affari: Palazzo Mezzanotte (the stock exchange) in the morning ———
function pigeon(x, y, s, t, i) {
  const peck = Math.floor(t * 4 + i * 1.7) % 3 === 0 ? 10 : 0;
  push(); translate(x, y); scale(s * (i % 2 ? -1 : 1), s);
  shape(spline([[-36, -10], [-20, -34], [16, -36], [36, -20], [30, 0], [-30, 2]]), { fill: '#9a96a0', lw: 5, shade: () => fillOnly(spline([[-10, -30], [20, -30], [10, -6], [-20, -8]]), '#7c7882', { boil: .2 }) });
  shape(ell(34, -40 + peck, 13, 12, 12), { fill: '#7c7882', lw: 4 }); dot(38, -43 + peck, 2.6);
  shape([[46, -40 + peck], [58, -36 + peck], [46, -34 + peck]], { fill: MI.ochre, lw: 3 });
  stroke([[-4, 2], [-6, 14]], 4, { line: MI.brick }); stroke([[8, 2], [8, 14]], 4, { line: MI.brick });
  pop();
}
function sideBuilding(x, w, top, col, colS, t, seed) {
  shape(rect(x, top, w, 1260 - top), { fill: col, lw: 6, shade: () => {
    fillOnly(rect(x + w * .7, top, w * .3, 1260 - top), colS, { boil: .2 });
    for (let j = 0; j < 4; j++) for (let i = 0; i < 2; i++) {
      const wx = x + 34 + i * (w - 100) / 1, wy = top + 70 + j * 190;
      if (wy > 1100) continue;
      fillOnly(rect(wx, wy, 60, 110), '#5a4636', { boil: .2 });
      fillOnly(rect(wx - 22, wy, 20, 110), MI.green, { boil: .2 }); fillOnly(rect(wx + 62, wy, 20, 110), MI.green, { boil: .2 });
    }
  } });
}
export function piazzaScene(t, o = {}) {
  for (let k = 0; k < 3; k++) fillOnly(rect(-400, -400 + k * 340, 1900, 342), MI.sky[k], { boil: 0 });
  // the plane that brought Inès: it crosses the sky, a dotted trail behind it
  if (o.plane) {
    const u = clamp(t / 3.2, 0, 1), px = lerp(-200, 1300, u), py = lerp(240, 150, u);
    for (let k = 1; k < 14; k++) { const qx = px - k * 70; if (qx > -200) shape(ell(qx, py + k * 6, 12, 6, 10), { fill: '#fbf6ee', lw: 3 }); }
    push(); translate(px, py); rotate(-.06);
    shape(rr(-110, -24, 220, 48, 24), { fill: '#fbf6ee', lw: 6, shade: () => { fillOnly(rect(-110, 6, 220, 18), '#e6d3b3', { boil: .2 }); for (let i = 0; i < 5; i++) fillOnly(ell(-50 + i * 26, -6, 7, 7, 10), '#5a4636', { boil: .2 }); } });
    shape([[-20, 0], [40, 0], [-30, 70], [-60, 70]], { fill: MI.brick, lw: 5 });
    shape([[-96, -10], [-70, -10], [-110, -60], [-126, -60]], { fill: MI.green, lw: 5 });
    pop();
  }
  // side buildings (ochre on the left, brick on the right)
  sideBuilding(-380, 420, 200, MI.ochre, MI.ochreS, t, 1);
  sideBuilding(1040, 420, 160, MI.brick, MI.brickS, t, 2);
  // Palazzo Mezzanotte: stone block, attic frieze, four giant columns in a dark central bay, tall windows
  shape(rect(40, 250, 1000, 1010), { fill: MI.stone, lw: 8, shade: () => {
    fillOnly(rect(40, 250, 1000, 110), MI.stoneL, { boil: .2 });
    for (let i = 0; i < 12; i++) fillOnly(rect(70 + i * 82, 280, 50, 50), MI.stoneS, { boil: .2 });
    fillOnly(rect(300, 400, 480, 860), MI.stoneD, { boil: .2 });
    for (const wx of [90, 190, 830, 930]) for (const wy of [430, 720]) { fillOnly(rr(wx, wy, 64, 220, 30), '#4e463e', { boil: .2 }); fillOnly(rect(wx, wy + 110, 64, 8), MI.stoneS, { boil: .2 }); }
    for (let k = 0; k < 9; k++) fillOnly(rect(40, 380 + k * 100, 1000, 4), MI.stoneS, { boil: .2 });
  } });
  stroke([[40, 362], [1040, 362]], 7);
  for (let i = 0; i < 4; i++) {
    const cx = 340 + i * 133;
    shape(rect(cx - 34, 420, 68, 760), { fill: MI.stoneL, lw: 7, shade: () => { fillOnly(rect(cx + 6, 420, 28, 760), MI.stone, { boil: .2 }); for (let k = 0; k < 5; k++) fillOnly(rect(cx - 20 + k * 9, 440, 3, 720), MI.stoneS, { boil: .2 }); } });
    shape(rect(cx - 46, 400, 92, 30), { fill: MI.stoneL, lw: 6 });
    shape(rect(cx - 46, 1170, 92, 30), { fill: MI.stoneL, lw: 6 });
  }
  // steps
  for (let k = 0; k < 3; k++) shape(rect(200 - k * 40, 1200 + k * 22, 680 + k * 80, 24), { fill: k % 2 ? MI.stoneL : MI.stone, lw: 5 });
  // the piazza: stone pavement in perspective
  fillOnly(rect(-400, 1266, 1900, 1200), MI.stoneL, { boil: 0 }); stroke([[-400, 1266], [1500, 1266]], 6);
  for (let k = 1; k < 9; k++) stroke([[-400, 1266 + k * k * 9], [1500, 1266 + k * k * 9]], 4, { line: MI.stoneS });
  for (let i = -8; i < 16; i++) stroke([[540 + i * 70, 1266], [540 + i * 240, 2400]], 4, { line: MI.stoneS });
  // the orange tram crossing far left
  if (o.tram !== false) {
    const tx_ = ((t * 90) % 1900) - 600;
    push(); translate(tx_, 1150); scale(.6);
    shape(rr(-260, -200, 520, 200, 26), { fill: MI.tram, lw: 7, shade: () => { fillOnly(rect(-260, -60, 520, 60), MI.tramS, { boil: .2 }); for (let i = 0; i < 5; i++) fillOnly(rr(-230 + i * 96, -170, 76, 80, 10), '#fff3dc', { boil: .2 }); } });
    stroke([[-60, -200], [-20, -280], [40, -280]], 5);
    for (const wx of [-170, 170]) shape(ell(wx, 4, 26, 26, 16), { fill: INK, lw: 4 });
    pop();
  }
  // pigeons
  for (let i = 0; i < 5; i++) pigeon([140, 860, 330, 700, 960][i], [1420, 1460, 1700, 1820, 1690][i], [.9, .8, 1.1, 1.2, 1.0][i], t, i);
}

// ——— Giulia's desk: cream wall, the window on the roofs of Milan (the Duomo spires), terrazzo floor ———
function duomo(x, y, k) {
  push(); translate(x, y); scale(k);
  fillOnly(rect(-220, -170, 440, 170), '#f6ead6', { boil: .3 });
  for (let i = 0; i < 13; i++) { const sx = -210 + i * 35, h = 70 + (i % 3) * 40 + (i === 6 ? 160 : 0); fillOnly([[sx - 7, -170], [sx + 7, -170], [sx + 2, -170 - h], [sx - 2, -170 - h]], '#f6ead6', { boil: .3 }); }
  fillOnly(ell(0, -360, 8, 10, 10), MI.ochre, { boil: .2 });
  for (let i = 0; i < 5; i++) fillOnly(arc(-160 + i * 80, -60, 26, 50, Math.PI, TAU, 10), '#e2cfae', { boil: .2 });
  pop();
}
export function deskMilan(t, o = {}) {
  const X0 = -400, X1 = 1500;
  fillOnly(rect(X0, -300, X1 - X0, 2600), MI.wall, { boil: 0 });
  // the window: warm sky, roofs, the Duomo, a tall tower
  shape(rect(-200, 110, 1500, 440), { fill: MI.sky[0], lw: 7, shade: () => {
    for (let k = 1; k < 3; k++) fillOnly(rect(-200, 110 + k * 147, 1500, 147), MI.sky[k], { boil: 0 });
    for (let i = 0; i < 14; i++) { const bx = -200 + i * 115, bh = 80 + hash(i * 5.1) * 120; fillOnly(rect(bx, 550 - bh, 105, bh), i % 2 ? '#e2b27c' : '#d99b6c', { boil: .3 }); fillOnly([[bx - 6, 550 - bh], [bx + 52, 550 - bh - 34], [bx + 111, 550 - bh]], MI.brick, { boil: .3 }); }
    duomo(560, 550, .95);
    fillOnly(rect(1000, 180, 90, 370), '#c9b9a0', { boil: .3 }); fillOnly(rect(980, 170, 130, 60), '#b9a88f', { boil: .3 });
    for (let x = -200; x < 1300; x += 250) fillOnly(rect(x, 110, 12, 440), MI.creamS, { boil: 0 });
  } });
  stroke([[X0, 570], [X1, 570]], 6);
  // the back row: colleagues at their desks
  for (let j = 0; j < 9; j++) {
    const cx = -260 + j * 200, i = j + 3;
    const sk = ['#e0ad86', '#c48a64', '#f2c4a2', '#a8704c'][i % 4], hc = ['#3b2418', '#1b1422', '#6a4a3a', '#bdb9b2'][i % 4], sc = [MI.cream, MI.ochre, '#e8d8b6', MI.green][(i + 1) % 4];
    push(); translate(cx + 40, 730); scale(.7);
    shape(spline([[-46, 30], [-40, -20], [-14, -36], [14, -36], [40, -20], [46, 30]]), { fill: sc, lw: 6 });
    shape(ell(0, -66, 30, 32, 24), { fill: sk, lw: 6, shade: () => fillOnly(spline([[-34, -70], [-30, -100], [30, -100], [34, -70], [10, -86], [-10, -86]]), hc, { boil: .3 }) });
    dot(-9, -64, 3.4); dot(9, -64, 3.4);
    pop();
    for (const mx of [cx - 30, cx + 70]) { shape(rr(mx, 660, 90, 66, 8), { fill: MI.bezel, lw: 4.5 }); shape(rr(mx + 7, 667, 76, 46, 5), { fill: MI.screen, lw: 3, shade: () => { const pts = []; let v = .5; for (let k = 0; k <= 6; k++) { v = clamp(v + (hash(mx * .7 + k) - .5) * .5, .1, .9); pts.push([mx + 10 + k * 11, 670 + 40 * (1 - v)]); } stroke(pts, 3, { line: MI.chart }); } }); }
  }
  fillOnly(rect(X0, 760, X1 - X0, 60), MI.walnutL, { boil: 0 }); stroke([[X0, 760], [X1, 760]], 5);
  // terrazzo floor
  fillOnly(rect(X0, 820, X1 - X0, 1700), MI.terrazzo, { boil: 0 }); stroke([[X0, 820], [X1, 820]], 5);
  for (let i = 0; i < 90; i++) dot(hash(i * 3.3) * 1900 - 400, 830 + hash(i * 7.9) * 1200, 3 + hash(i) * 4, [MI.terrazzoS, MI.brick, MI.ochre, '#8c8478'][i % 4]);
}
// the near desk (walnut), drawn after the characters: the moka sits on it when o.moka
export function deskFrontMi(t, o = {}) {
  const top = o.top ?? 1400, x0 = o.x0 ?? -300;
  if (o.monitor) {
    shape(rr(880, top - 470, 360, 420, 16), { fill: MI.bezel, lw: 8 });
    shape(rr(910, top - 440, 300, 330, 10), { fill: MI.screen, lw: 6, shade: () => { const pts = []; for (let i = 0; i <= 8; i++) pts.push([930 + i * 32, top - 200 - 120 * vnoise(i * .9 + 1)]); stroke(pts, 7, { line: MI.chart }); } });
    shape(rect(1020, top - 50, 80, 50), { fill: MI.bezel, lw: 6 });
  }
  shape(rect(x0, top, 1700, 60), { fill: MI.walnutL, lw: 8, shade: () => fillOnly(rect(x0, top + 34, 1700, 30), MI.walnut, { boil: .3 }) });
  shape(rect(x0, top + 60, 1700, 900), { fill: MI.walnut, lw: 8, shade: () => { for (let k = 0; k < 6; k++) stroke(spline([[x0, top + 140 + k * 90], [x0 + 600, top + 120 + k * 90], [x0 + 1700, top + 150 + k * 90]], false), 3, { line: MI.walnutS }); } });
  if (o.moka) moka(o.mokaX ?? 160, top + 6, o.mokaS ?? .9, { state: o.mokaState || 0, t });
}

// ——— the calendar flying back to 29 May 2018 ———
export function calendar(t, t0, flip, str) {
  // pages fly off (dates going back), then the page of the day stays
  const fl = clamp((t - flip[0]) / (flip[1] - flip[0]), 0, 1);
  push(); translate(540, 900);
  for (let k = 0; k < 6; k++) {
    const u = clamp(fl * 6 - k, 0, 1); if (u <= 0 || u >= 1) continue;
    push(); translate(lerp(0, k % 2 ? 700 : -700, eo(u)), lerp(0, -900, eo(u))); rotate((k % 2 ? 1 : -1) * u * 2.4);
    shape(rr(-300, -380, 600, 760, 30), { fill: MI.paper, lw: 7, shade: () => fillOnly(rect(-300, -380, 600, 160), MI.brick, { boil: .2 }) });
    pop();
  }
  if (t >= flip[1] - .1) {
    const s = t < flip[1] + .25 ? eo(clamp((t - flip[1] + .1) / .35)) : 1;
    push(); scale(.85 + .15 * s);
    shape(rr(-320, -400, 640, 800, 34), { fill: MI.paper, lw: 8, shade: () => { fillOnly(rect(-320, -400, 640, 170), MI.brick, { boil: .2 }); fillOnly(rect(-320, 330, 640, 70), MI.creamS, { boil: .2 }); } });
    for (const rx of [-200, 200]) { shape(ell(rx, -400, 26, 26, 16), { fill: MI.creamS, lw: 6 }); stroke([[rx, -440], [rx, -380]], 8); }
    const parts = str.split(' ');   // « 29 » big, « mai 2018 » under it: one block for the reading check
    const top = parts.slice(1).join(' ');
    g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 76px Bungee'; const tw = g.measureText(top).width; g.restore();
    push(); translate(0, -300); scale(Math.min(1, 560 / tw)); text(top, 0, 0, { font: '400 76px Bungee', fill: '#ffffff' }); pop();
    text(parts[0], 0, 60, { font: '800 300px "Baloo 2"', fill: INK });
    pop();
    // one registry entry for the whole date block (« mai 2018 » over « 29 »)
    const [ax, ay] = tx(-260, -350), [bx, by] = tx(260, 200);
    REG.push({ id: 'date', text: str, x0: Math.round(ax), y0: Math.round(ay), x1: Math.round(bx), y1: Math.round(by) });
  }
  pop();
}

// ——— the empty palace room: a velvet chair under a spotlight, a euro coin rolling to the door ———
export function romeScene(t, T) {
  fillOnly(rect(-300, -300, 1700, 2600), '#5c3a2a', { boil: 0 });
  for (let i = 0; i < 8; i++) fillOnly(rect(-300 + i * 220, -300, 110, 1500), '#654131', { boil: 0 });
  stroke([[-300, 1200], [1400, 1200]], 7);
  fillOnly(rect(-300, 1200, 1700, 1400), '#7a4a32', { boil: 0 });
  for (let k = 1; k < 8; k++) stroke([[-300, 1200 + k * k * 14], [1400, 1200 + k * k * 14]], 4, { line: '#663c28' });
  // the door, ajar, light coming through (right)
  shape(rect(860, 640, 260, 560), { fill: '#3a241a', lw: 8 });
  fillOnly([[880, 660], [1000, 660], [1000, 1190], [880, 1190]], '#fff3d6', { boil: .2 });
  fillOnly([[880, 1190], [1000, 1190], [1100, 1500], [700, 1500]], 'rgba(255,243,214,.25)', { boil: 0 });
  shape([[1000, 650], [1110, 620], [1110, 1230], [1000, 1200]], { fill: '#4a2e20', lw: 7 });
  // the spotlight on the empty chair, the question mark above it
  fillOnly([[360, -100], [560, -100], [760, 1300], [160, 1300]], 'rgba(255,246,224,.22)', { boil: 0 });
  fillOnly(ell(460, 1290, 300, 50, 30), 'rgba(255,246,224,.3)', { boil: 0 });
  velvetChair(460, 1290, 1.25);
  const qm = Math.sin(t * 3) * 10;
  push(); translate(460, 430 + qm);
  shape(spline([[-60, -60], [-40, -120], [30, -130], [70, -80], [50, -20], [12, 10], [10, 60], [-20, 60], [-22, 0], [20, -40], [30, -80], [0, -100], [-24, -70]]), { fill: '#fff6e6', lw: 7 });
  shape(ell(-5, 110, 24, 24, 16), { fill: '#fff6e6', lw: 7 });
  pop();
  // the coin rolls from the left to the door, and out
  const u = clamp((t - T.coin) / 1.4, 0, 1);
  if (t > T.coin - .2) { const x = lerp(-80, 960, eo(u)), r = 60; euroCoin(x, 1220 - r + 6, r, x / r); }
}

// ——— the spread thermometer, Italy and Germany in two columns ———
export function flag(x, y, w, h, cols, vertical = true) {
  shape(rect(x, y, w, h), { fill: cols[0], lw: 6, shade: () => { cols.forEach((c, i) => vertical ? fillOnly(rect(x + i * w / 3, y, w / 3 + 1, h), c, { boil: .2 }) : fillOnly(rect(x, y + i * h / 3, w, h / 3 + 1), c, { boil: .2 })); } });
}
export function thermoScene(t, T, TXT, o = {}) {
  fillOnly(rect(-300, -300, 1700, 2600), MI.wall, { boil: 0 });
  for (let k = 0; k < 20; k++) fillOnly(rect(-300, 140 + k * 100, 1700, 4), MI.wallB, { boil: 0 });
  // the thermometer (left)
  const x = 250, y0 = 1330, y1 = 330, lv = o.level ?? 0;   // level 0..1 between the 0 mark (y0 − 100) and the top
  const sw = o.sweat || 0, jig = sw > 0 ? Math.sin(t * 30) * 6 * sw : 0;
  push(); translate(jig, 0);
  shape(rr(x - 70, y1 - 70, 140, y0 - y1 + 70, 70), { fill: '#fbf6ee', lw: 8 });
  const yTop = lerp(y0 - 140, y1 + 20, lv);
  fillOnly(rr(x - 34, yTop, 68, y0 - yTop, 34), MI.cloth, { boil: .2 });
  shape(ell(x, y0 + 40, 120, 120, 36), { fill: MI.cloth, lw: 8, shade: () => fillOnly(ell(x - 40, y0, 34, 34, 18), 'rgba(255,255,255,.35)', { boil: .2 }) });
  for (let k = 0; k <= 10; k++) { const yy = lerp(y0 - 140, y1 + 20, k / 10); stroke([[x + 70, yy], [x + (k % 5 ? 100 : 130), yy]], 5); }
  if (o.label !== false) say('spread', TXT.spread, x, y0 + 46, { font: '400 52px Bungee', fill: '#ffffff', outlineW: 10, outlineCol: INK });
  if (sw > 0) for (const sx of [-1, 1]) { const ph = (t * 1.5 + (sx > 0 ? .5 : 0)) % 1; shape(spline([[x + sx * 90, 700 + ph * 260], [x + sx * 100, 724 + ph * 260], [x + sx * 90, 740 + ph * 260], [x + sx * 80, 724 + ph * 260]]), { fill: '#d8f0ff', lw: 4 }); }
  pop();
  // the two marks (read aloud by Inès): 115 at the end of April, 300 today
  const mk = (id, str, lvl, t0) => {
    if (t < t0) return; const s = t < t0 + .2 ? eo(clamp((t - t0) / .2)) : 1, yy = lerp(y0 - 140, y1 + 20, lvl);
    push(); translate(x + 150, yy); scale(s);
    shape(rr(0, -46, 460, 92, 24), { fill: MI.paper, lw: 6 }); shape([[0, -20], [-30, 0], [0, 20]], { fill: MI.paper, lw: 6 });
    say(id, eur(str), 24, 2, { font: '800 52px "Baloo 2"', fill: INK, align: 'left' });
    pop();
  };
  if (o.marks !== false) { mk('n115', TXT.n115, 115 / 330, T.n115); mk('n300', TXT.n300, 300 / 330, T.n300); }
  // Italy vs Germany: two columns, the gap between them
  if (o.bars > 0) {
    const b = eo(clamp(o.bars, 0, 1)), bx = 440, wi = 560 * b, wg = 180 * b;
    flag(bx, 1150, Math.max(1, wi), 78, [MI.green, '#fbf6ee', MI.cloth]);
    flag(bx, 1250, Math.max(1, wg), 78, ['#1c1a18', '#c8362e', '#e8b84a'], false);
    stroke([[bx, 1125], [bx, 1355]], 7);
    if (b >= 1) {
      const gx0 = bx + wg, gx1 = bx + wi;
      stroke([[gx0, 1350], [gx0, 1370], [gx1, 1370], [gx1, 1245]], 7, { line: MI.cloth });
    }
  }
}

// ——— the seesaw: a % on one seat, the BTP bond on the other ———
export function seesawScene(t, T, TXT, tilt, o = {}) {
  fillOnly(rect(-300, -300, 1700, 2600), MI.wall, { boil: 0 });
  for (let k = 0; k < 20; k++) fillOnly(rect(-300, 140 + k * 100, 1700, 4), MI.wallB, { boil: 0 });
  fillOnly(rect(-300, 1460, 1700, 900), MI.terrazzo, { boil: 0 }); stroke([[-300, 1460], [1400, 1460]], 6);
  // fulcrum
  shape([[540, 1180], [620, 1460], [460, 1460]], { fill: MI.brick, lw: 8 });
  push(); translate(540, 1180); rotate(tilt);
  shape(rr(-470, -24, 940, 48, 20), { fill: MI.walnutL, lw: 8, shade: () => fillOnly(rect(-480, 6, 960, 20), MI.walnut, { boil: .2 }) });
  // left seat: the rate (a big % sign), right seat: the bond
  push(); translate(-380, -24); rotate(-tilt);
  push(); translate(0, -150);
  shape(ell(-50, -60, 44, 44, 20), { fill: MI.green, lw: 8 }); shape(ell(50, 60, 44, 44, 20), { fill: MI.green, lw: 8 });
  shape([[50, -110], [80, -90], [-50, 110], [-80, 90]], { fill: MI.green, lw: 8 });
  pop();
  pop();
  push(); translate(380, -24); rotate(-tilt); bond(0, -210, .55, { label: TXT.btp, sayFn: say }); pop();
  pop();
  // arrows: dir 1 = the rate goes up and the price down; dir −1 = the rate falls back and the price rises
  if (o.arrows > 0) {
    const a = eo(clamp(o.arrows, 0, 1)), up = (x, y, col) => { push(); translate(x, y); scale(a); shape([[-40, 60], [0, -40], [40, 60]], { fill: col, lw: 7 }); shape(rect(-14, 50, 28, 90), { fill: col, lw: 7 }); pop(); },
      down = (x, y, col) => { push(); translate(x, y); scale(a); shape([[-40, -60], [0, 40], [40, -60]], { fill: col, lw: 7 }); shape(rect(-14, -150, 28, 90), { fill: col, lw: 7 }); pop(); };
    if ((o.dir ?? 1) > 0) { up(160, 640, MI.green); down(920, 760, MI.cloth); } else { down(160, 900, MI.cloth); up(920, 520, MI.green); }
  }
  const pp = o.pop || { t0: T.minus, id: 'minus', str: TXT.minus, col: MI.cloth, x: 830, y: 470 };
  if (t >= pp.t0) {
    const s = t < pp.t0 + .2 ? eo(clamp((t - pp.t0) / .2)) : 1;
    push(); translate(pp.x ?? 830, pp.y ?? 470); scale(s); rotate(-.05);
    shape(rr(-210, -96, 420, 192, 40), { fill: MI.paper, lw: 8 });
    say(pp.id, eur(pp.str), 0, 6, { font: '800 120px "Baloo 2"', fill: pp.col });
    pop();
  }
}

// ——— the choice: a red and white checked tablecloth, two giant espressos A and B ———
export function tableScene(t, o = {}) {
  const N = 9, sz = 1900 / N;
  for (let i = 0; i < N + 2; i++) for (let j = 0; j < 14; j++) fillOnly(rect(-400 + i * sz, -200 + j * sz, sz + 1, sz + 1), (i + j) % 2 ? MI.cloth : MI.clothL, { boil: 0 });
  for (let i = 0; i < N + 2; i++) for (let j = 0; j < 14; j++) if ((i + j) % 2 === 0) fillOnly(rect(-400 + i * sz + sz * .45, -200 + j * sz, sz * .1, sz), 'rgba(200,54,46,.18)', { boil: 0 });
  fillOnly(rect(-400, -200, 1900, 2600), 'rgba(42,29,24,.38)', { boil: 0 });   // dimmed so the cards read
  const s = o.open ?? 1;
  if (s > 0) {
    espresso(270, 880, 1.1 * s, { letter: 'A', col: MI.brick, t, sayFn: say });
    espresso(810, 880, 1.1 * s, { letter: 'B', col: MI.green, t: t + .4, sayFn: say });
  }
}

// ——— fixed motifs ———
export function cornerMoka(t, state) { moka(120, 380, .55, { state, t }); }
export function duelBoard(x, y, s, TXT) {
  push(); translate(x, y); scale(s);
  shape(rr(-170, -86, 340, 172, 26), { fill: MI.green, lw: 7 });
  text(TXT.mission, 0, -48, { font: '400 40px Bungee', fill: '#ffffff' });
  TXT.score.forEach(([n, v], i) => {
    const yy = 4 + i * 46;
    shape(rr(-150, yy - 20, 300, 40, 12), { fill: '#fbf6ee', lw: 4 });
    text(n, -130, yy + 1, { font: '800 30px "Baloo 2"', fill: INK, align: 'left' });
    text(v, 130, yy + 1, { font: '800 32px "Baloo 2"', fill: i ? MI.green : MI.brick, align: 'right' });
  });
  pop();
}
// the « MISSION 1 » command word: slams in over a sunburst, the two scores slam under it, then the whole card flies to the corner
export function missionSlam(t, T, TXT, popIn) {
  const s0 = popIn(t, T.slam[0], .18); if (s0 <= 0) return;
  const u = eo(clamp((t - T.shrink[0]) / (T.shrink[1] - T.shrink[0]), 0, 1));
  if (u >= 1) { duelBoard(880, 248, .9, TXT); return; }
  const cx = lerp(540, 880, u), cy = lerp(820, 248, u), k = lerp(1, .42, u);
  push(); translate(cx, cy); scale(k);
  push(); rotate(t * .4); for (let i = 0; i < 16; i++) { const a = i / 16 * TAU; fillOnly([[0, 0], [Math.cos(a) * 1400, Math.sin(a) * 1400], [Math.cos(a + .12) * 1400, Math.sin(a + .12) * 1400]], `rgba(255,246,224,${.14 * (1 - u)})`, { boil: 0 }); } pop();
  push(); scale(s0); rotate(-.05 * (1 - u));
  shape(rr(-400, -200, 800, 420, 50), { fill: MI.green, lw: 9 });
  text(TXT.mission, 8, -92 + 8, { font: '400 120px Bungee', fill: MI.cloth, outlineW: 18, outlineCol: INK });
  say('mission', TXT.mission, 0, -92, { font: '400 120px Bungee', fill: '#ffffff', outlineW: 18, outlineCol: INK });
  TXT.score.forEach(([n, v], i) => {
    const si = popIn(t, T.slam[1 + i], .16); if (si <= 0) return;
    push(); translate(i ? 190 : -190, 90); scale(si);
    shape(rr(-180, -64, 360, 128, 26), { fill: '#fbf6ee', lw: 7 });
    say('score' + i, n + ' ' + v, 0, 2, { font: '800 66px "Baloo 2"', fill: i ? MI.green : MI.brick });
    pop();
  });
  pop();
  pop();
}
// a phone held up for a video call, with whoever is on the other end inside (inner draws in w×h local coordinates)
export function videoCall(x, y, w, h, inner, o = {}) {
  push(); translate(x, y); rotate(o.rot || 0);
  shape(rr(-w / 2 - 24, -h / 2 - 24, w + 48, h + 48, 60), { fill: '#1e1a18', lw: 9 });
  shape(rr(-w / 2, -h / 2, w, h, 44), { fill: MI.cream, lw: 6, shade: () => { push(); translate(-w / 2, -h / 2); inner(w, h); pop(); } });
  dot(0, -h / 2 - 12, 7, '#0c0b10');
  pop();
}

// ——————————————— Reel 2 additions ———————————————
// a calendar page: band text on top, a big middle, a small bottom line; registered as one block (full)
export function calendar2(t, t0, [top, big, bottom, full]) {
  const s = t < t0 + .3 ? eo(clamp((t - t0) / .3)) : 1;
  push(); translate(540, 900); scale(.8 + .2 * s);
  shape(rr(-320, -400, 640, 800, 34), { fill: MI.paper, lw: 8, shade: () => { fillOnly(rect(-320, -400, 640, 170), MI.green, { boil: .2 }); fillOnly(rect(-320, 330, 640, 70), MI.creamS, { boil: .2 }); } });
  for (const rx of [-200, 200]) { shape(ell(rx, -400, 26, 26, 16), { fill: MI.creamS, lw: 6 }); stroke([[rx, -440], [rx, -380]], 8); }
  text(top, 0, -300, { font: '400 76px Bungee', fill: '#ffffff' });
  text(big, 0, 20, { font: '800 280px "Baloo 2"', fill: INK });
  text(bottom, 0, 250, { font: '800 96px "Baloo 2"', fill: MI.brick });
  const [ax, ay] = tx(-280, -360), [bx, by] = tx(280, 310);
  REG.push({ id: 'cal', text: full, x0: Math.round(ax), y0: Math.round(ay), x1: Math.round(bx), y1: Math.round(by) });
  pop();
}
// the big score card of a branch: two pills, no title (Karim reads the two scores)
export function scorePills(cx, cy, k, rows, pops = [1, 1]) {
  push(); translate(cx, cy); scale(k);
  shape(rr(-420, -150, 840, 300, 50), { fill: MI.green, lw: 9 });
  rows.forEach(([n, v], i) => {
    const si = pops[i] ?? 1; if (si <= 0) return;
    push(); translate(i ? 200 : -200, 0); scale(si);
    shape(rr(-190, -80, 380, 160, 30), { fill: '#fbf6ee', lw: 7 });
    text(n, 0, -34, { font: '800 44px "Baloo 2"', fill: INK });
    text(eur(v), 0, 30, { font: '800 80px "Baloo 2"', fill: v.startsWith('+') ? MI.green : v.startsWith('−') ? MI.cloth : INK });
    const [ax, ay] = tx(-180, -70), [bx, by] = tx(180, 70);
    REG.push({ id: 'sc' + i, text: n + ' ' + v, x0: Math.round(ax), y0: Math.round(ay), x1: Math.round(bx), y1: Math.round(by) });
    pop();
  });
  pop();
}
// euro coins raining down (Inès sells)
export function coinShower(t, t0) {
  if (t < t0) return;
  for (let i = 0; i < 16; i++) { const d = t - t0 - hash(i * 3.3) * .8; if (d < 0) continue; const x = 80 + hash(i * 7.1) * 920, y = -100 + d * (900 + hash(i) * 500); if (y > 2100) continue; euroCoin(x, y, 34 + hash(i * 2.2) * 16, d * 6 + i); }
}
// the rebound that got away: a green ball bouncing out of frame
export function bounceBall(t, t0) {
  if (t < t0) return;
  const d = t - t0, x = 300 + d * 520, h = Math.abs(Math.sin(d * 5.5)) * 420 * Math.exp(-d * .35);
  if (x > 1250) return;
  const y = 1420 - h; push(); translate(x, y); rotate(d * 8);
  shape(ell(0, 0, 60, 60, 24), { fill: MI.green, lw: 7, shade: () => { fillOnly(ell(-18, -18, 18, 14, 14), 'rgba(255,255,255,.4)', { boil: .2 }); stroke(arc(0, 0, 60, 30, 0, Math.PI, 12), 5, { line: MI.greenS }); } });
  pop();
}
// a Greek bond snipped in half (2012: more than half of the private debt written off)
export function greekBond(t, tSnip) {
  const cut = clamp((t - tSnip) / .25, 0, 1), fall = Math.max(0, t - tSnip - .25);
  const half = (side) => {
    push();
    if (side > 0 && fall > 0) { translate(fall * 160, fall * fall * 900); rotate(fall * 1.2); }
    const x0 = side < 0 ? -300 : 0;
    shape(rect(x0, -380, 300, 760), { fill: MI.paper, lw: 8, shade: () => {
      fillOnly(rect(-300, -380, 600, 40), C3.coinS, { boil: .2 });
      for (let k = 0; k < 9; k++) fillOnly(rect(-250, -300 + k * 26, 230, 13), k % 2 ? '#fbf6ee' : '#2f62a8', { boil: .2 });   // the Greek stripes
      fillOnly(rect(-250, -300, 100, 130), '#2f62a8', { boil: .2 }); fillOnly(rect(-212, -300, 24, 130), '#fbf6ee', { boil: .2 }); fillOnly(rect(-250, -247, 100, 24), '#fbf6ee', { boil: .2 });
      for (let k = 0; k < 6; k++) fillOnly(rect(-250, 60 + k * 50, 500, 12), C3.paperS, { boil: .2 });
      fillOnly(ell(170, 260, 50, 50, 20), MI.brick, { boil: .2 });
    } });
    pop();
  };
  push(); translate(540, 980);
  half(-1); half(1);
  if (cut > 0 && fall < .4) stroke([[0, -380], [0, lerp(-380, 380, cut)]], 6, { line: MI.cloth });
  // the scissors
  const sy = lerp(-460, 420, cut);
  if (fall < .6) {
    push(); translate(0, sy); const o = .35 * Math.abs(Math.sin(t * 22)) * (cut < 1 ? 1 : 0);
    for (const sd of [-1, 1]) { push(); rotate(sd * (.2 + o)); shape(rr(-12, -150, 24, 150, 10), { fill: C3.alu, lw: 6 }); shape(ell(sd * 34, 60, 34, 26, 16), { fill: MI.brick, lw: 7, shade: () => fillOnly(ell(sd * 34, 60, 16, 11, 12), MI.paper, { boil: .1 }) }); pop(); }
    pop();
  }
  pop();
}
// an autumn leaf drifting down
export function autumnLeaf(t, t0, x0 = 900) {
  if (t < t0) return;
  const d = t - t0, x = x0 - d * 160 + Math.sin(d * 3) * 90, y = 300 + d * 420;
  if (y > 2100) return;
  push(); translate(x, y); rotate(Math.sin(d * 3) * .8);
  shape(spline([[0, -60], [30, -30], [50, -40], [40, 0], [60, 20], [20, 30], [0, 60], [-20, 30], [-60, 20], [-40, 0], [-50, -40], [-30, -30]]), { fill: MI.ochre, lw: 6, shade: () => fillOnly(spline([[0, -60], [30, -30], [40, 0], [20, 30], [0, 60]]), MI.brick, { boil: .2 }) });
  stroke([[0, -50], [0, 80]], 5);
  pop();
}

// ——————————————— Reel 3 additions ———————————————
// the Italian budget (a document under the tricolour, no words) gets a big red cross stamped on it
export function budgetDoc(t, tStamp) {
  fillOnly(rect(-300, -300, 1700, 2600), MI.wall, { boil: 0 });
  for (let k = 0; k < 20; k++) fillOnly(rect(-300, 140 + k * 100, 1700, 4), MI.wallB, { boil: 0 });
  push(); translate(540, 1000); rotate(-.04);
  shape(rr(-330, -480, 660, 960, 20), { fill: MI.paper, lw: 8, shade: () => {
    for (let k = 0; k < 3; k++) fillOnly(rect(-330 + k * 220, -480, 221, 90), [MI.green, '#fbf6ee', MI.cloth][k], { boil: .2 });
    for (let k = 0; k < 14; k++) fillOnly(rect(-260, -320 + k * 50, k % 4 === 3 ? 300 : 520, 14), C3.paperS, { boil: .2 });
    for (let k = 0; k < 5; k++) fillOnly(rect(-260 + k * 110, 400 - [60, 120, 90, 160, 200][k], 70, [60, 120, 90, 160, 200][k]), MI.ochre, { boil: .2 });
  } });
  pop();
  // the stamp comes down, lifts, and leaves the cross
  const d = t - tStamp;
  if (d > 0) {
    push(); translate(540, 1000); rotate(.12); const sc = d < .12 ? 1.3 - 2.5 * d : 1;
    scale(sc);
    stroke([[-260, -260], [260, 260]], 60, { line: 'rgba(200,54,46,.92)' }); stroke([[260, -260], [-260, 260]], 60, { line: 'rgba(200,54,46,.92)' });
    pop();
  }
  const sy = d < -.4 ? -300 : d < 0 ? lerp(-300, 760, eo((d + .4) / .4)) : d < .4 ? 760 : lerp(760, -400, eo(clamp((d - .4) / .5, 0, 1)));
  push(); translate(560, sy);
  shape(rr(-170, 40, 340, 90, 18), { fill: MI.brick, lw: 8 });
  shape(rr(-60, -160, 120, 210, 30), { fill: MI.walnut, lw: 8 });
  shape(ell(0, -170, 90, 60, 24), { fill: MI.walnutL, lw: 8 });
  pop();
}
// the night over Piazza Affari: the exchange is closed
export function nightOver(t) {
  fillOnly(rect(-400, -400, 1900, 2800), 'rgba(28,18,36,.62)', { boil: 0 });
  shape(ell(860, 230, 70, 70, 28), { fill: '#fff3d6', lw: 6, shade: () => fillOnly(ell(890, 210, 60, 60, 24), 'rgba(28,18,36,.55)', { boil: .2 }) });
  for (let i = 0; i < 14; i++) dot(hash(i * 3.7) * 1080, 60 + hash(i * 9.1) * 300, 3 + hash(i) * 3, `rgba(255,243,214,${.6 + .4 * Math.sin(t * 2 + i)})`);
}
// the portfolio card of mission 3: a classical bank front (no logo) and the three facts Giulia gives
export function bankCard(t, t0, str) {
  const s = t < t0 + .25 ? eo(clamp((t - t0) / .25)) : 1;
  push(); translate(540, 640); scale(s); rotate(-.02);
  shape(rr(-440, -330, 880, 660, 40), { fill: MI.paper, lw: 8 });
  push(); translate(0, -150);
  shape([[-180, -40], [0, -130], [180, -40]], { fill: MI.stoneL, lw: 7 });
  shape(rect(-170, -40, 340, 30), { fill: MI.stone, lw: 6 });
  for (let i = 0; i < 5; i++) shape(rect(-150 + i * 70, -10, 30, 120), { fill: MI.stoneL, lw: 6 });
  shape(rect(-190, 110, 380, 30), { fill: MI.stone, lw: 6 });
  pop();
  sayWrapped('card', eur(str), 0, 150, 800, 74, { font: '800 62px "Baloo 2"', fill: INK });
  pop();
}
// Giulia's phone with the alert (read by Giulia)
export function alertPhone(t, t0, str) {
  const s = t < t0 + .25 ? eo(clamp((t - t0) / .25)) : 1, buzz = t > t0 && t < t0 + .6 ? Math.sin(t * 70) * 6 : 0;
  push(); translate(540 + buzz, 1000); scale(s);
  shape(rr(-330, -620, 660, 1240, 80), { fill: '#1e1a18', lw: 9 });
  shape(rr(-298, -588, 596, 1176, 60), { fill: '#3a2a22', lw: 6, shade: () => {
    shape(rr(-268, -470, 536, 520, 40), { fill: '#fbf6ee', lw: 7 });
    shape(rr(-240, -440, 86, 86, 22), { fill: MI.cloth, lw: 5, shade: () => { fillOnly(rect(-224, -410, 54, 10), '#fbf6ee', { boil: .2 }); fillOnly(rect(-224, -388, 40, 10), '#fbf6ee', { boil: .2 }); } });
    sayWrapped('notif', eur(str), 0, -180, 470, 64, { font: '800 52px "Baloo 2"', fill: INK });
  } });
  dot(0, -560, 9, '#0c0b10');
  pop();
  if (t > t0 && t < t0 + .8) for (const sd of [-1, 1]) for (let k = 0; k < 3; k++) stroke([[540 + sd * (380 + k * 26), 800 + k * 160], [540 + sd * (420 + k * 26), 760 + k * 160]], 7);
}
// a thought bubble with a parachute: « the stop protects me »
export function chuteBubble(t, t0, x, y) {
  const s = t < t0 + .25 ? eo(clamp((t - t0) / .25)) : 1; if (t < t0) return;
  push(); translate(x, y); scale(s);
  for (const [cx, cy, r] of [[-170, 210, 16], [-140, 170, 24]]) shape(ell(cx, cy, r, r, 14), { fill: '#fbf6ee', lw: 5 });
  shape(spline([[-150, 40], [-170, -60], [-90, -150], [40, -170], [150, -110], [170, 10], [100, 110], [-60, 120]]), { fill: '#fbf6ee', lw: 7 });
  const sw = Math.sin(t * 2.4) * .12;
  push(); rotate(sw);
  shape(arc(0, -10, 120, 90, Math.PI, 2 * Math.PI, 20).concat([[120, -10], [-120, -10]]), { fill: MI.cloth, lw: 6, shade: () => { for (let k = 0; k < 3; k++) fillOnly([[-120 + k * 80, -10], [-80 + k * 80, -10], [-60 + k * 60, -100], [-90 + k * 60, -100]], '#fbf6ee', { boil: .2 }); } });
  for (const lx of [-110, -40, 40, 110]) stroke([[lx, -10], [0, 80]], 4);
  shape(rr(-24, 70, 48, 40, 8), { fill: MI.walnut, lw: 5 });
  pop();
  pop();
}

// ——————————————— Reel 4 additions ———————————————
// a stock card: the text block (read aloud) and a red arrow going down
export function quoteCard(t, t0, id, str, { y = 620, col = MI.cloth, arrow = true, size = 84, lh = 92, h = 340 } = {}) {
  const s = t < t0 + .25 ? eo(clamp((t - t0) / .25)) : 1; if (t < t0) return;
  push(); translate(540, y); scale(s); rotate(-.02);
  shape(rr(-440, -h / 2, 880, h, 40), { fill: MI.paper, lw: 8 });
  if (arrow) { push(); translate(-330, 0); shape([[-46, -70], [0, 30], [46, -70]].map(([a, b]) => [a, b + 40]), { fill: col, lw: 7 }); shape(rect(-16, -110, 32, 80), { fill: col, lw: 7 }); pop(); }
  sayWrapped(id, eur(str), arrow ? 60 : 0, 0, arrow ? 660 : 800, lh, { font: `800 ${size}px "Baloo 2"`, fill: col });
  pop();
}
// the volatility auction banner, with an hourglass
export function auctionBanner(t, t0, str, y = 1180) {
  const s = t < t0 + .2 ? eo(clamp((t - t0) / .2)) : 1; if (t < t0) return;
  push(); translate(540, y); rotate(-.06); scale(s);
  shape(rect(-640, -90, 1280, 180), { fill: MI.ochre, lw: 9, shade: () => { for (let i = -8; i < 9; i++) fillOnly([[i * 160, -100], [i * 160 + 60, -100], [i * 160 - 20, 100], [i * 160 - 80, 100]], MI.ochreS, { boil: 0 }); } });
  say('banner', str, 40, 6, { font: '400 84px Bungee', fill: '#ffffff', outlineW: 14, outlineCol: INK });
  push(); translate(-400, 0); rotate(Math.sin(t * 3) * .2);
  shape([[-34, -60], [34, -60], [0, 0]], { fill: '#fbf6ee', lw: 6 }); shape([[-34, 60], [34, 60], [0, 0]], { fill: '#fbf6ee', lw: 6 });
  const u = ((t - t0) / 2) % 1; fillOnly([[-20 * (1 - u), -40 * (1 - u)], [20 * (1 - u), -40 * (1 - u)], [0, 0]], MI.ochreS, { boil: .1 }); fillOnly([[-28 * u, 56], [28 * u, 56], [0, 56 - 30 * u]], MI.ochreS, { boil: .1 });
  stroke([[-40, -64], [40, -64]], 8); stroke([[-40, 64], [40, 64]], 8);
  pop();
  pop();
}
// the stop as a parachute: the crate of shares drops past −5 % and the parachute only opens at −8 %
export function stopGauge(t, T, TXT) {
  fillOnly(rect(-300, -300, 1700, 2600), MI.wall, { boil: 0 });
  for (let k = 0; k < 20; k++) fillOnly(rect(-300, 140 + k * 100, 1700, 4), MI.wallB, { boil: 0 });
  const y0 = 420, y5 = 980, y8 = 1360, x = 640;
  // the gauge: a tall ruler on the left
  shape(rr(120, 340, 90, 1300, 20), { fill: MI.paper, lw: 7 });
  for (let k = 0; k <= 12; k++) stroke([[210, 380 + k * 100], [k % 2 ? 180 : 160, 380 + k * 100]], 5);
  // the −5 % line (where the stop was meant to open) and the −8 % line (where it opens)
  for (const [yy, id, str, col, dash] of [[y5, 'm5', TXT.m5, MI.green, true], [y8, 'm8', TXT.m8, MI.cloth, false]]) {
    for (let k = 0; k < 14; k++) if (!dash || k % 2 === 0) stroke([[230 + k * 60, yy], [270 + k * 60, yy]], 6, { line: col });
    push(); translate(130, yy); shape(rr(-40, -44, 230, 88, 22), { fill: MI.paper, lw: 6 }); say(id, eur(str), 75, 4, { font: '800 60px "Baloo 2"', fill: col }); pop();
  }
  // the crate falls; the parachute stays packed until −8 %, then opens and slows it down
  const f = clamp((t - T.fall[0]) / (T.fall[1] - T.fall[0]), 0, 1);
  const tOpen = (T.m8 - T.fall[0]) / (T.fall[1] - T.fall[0]);
  let y;
  if (f < tOpen) y = lerp(y0, y8, Math.pow(f / tOpen, 1.6));
  else y = y8 + (f - tOpen) * 260;
  const open = f >= tOpen ? eo(clamp((f - tOpen) / .06, 0, 1)) : 0;
  push(); translate(x, y);
  if (open > 0) {
    push(); scale(open);
    shape(arc(0, -210, 190, 140, Math.PI, 2 * Math.PI, 24).concat([[190, -210], [-190, -210]]), { fill: MI.cloth, lw: 7, shade: () => { for (let k = 0; k < 3; k++) fillOnly([[-190 + k * 130, -210], [-125 + k * 130, -210], [-90 + k * 90, -350], [-140 + k * 90, -350]], '#fbf6ee', { boil: .2 }); } });
    for (const lx of [-180, -60, 60, 180]) stroke([[lx, -210], [0, -70]], 4);
    pop();
  } else {
    shape(rr(-40, -150, 80, 70, 14), { fill: MI.cloth, lw: 6 });   // the packed parachute
    if (t > T.m5 - .2 && t < T.m5 + .8) { for (const sd of [-1, 1]) stroke([[sd * 60, -160], [sd * 90, -200]], 6); }   // it tugs, nothing happens
  }
  shape(rr(-110, -80, 220, 160, 16), { fill: MI.walnutL, lw: 8, shade: () => { stroke([[-110, -80], [110, 80]], 5, { line: MI.walnut }); stroke([[110, -80], [-110, 80]], 5, { line: MI.walnut }); } });
  pop();
  // speed lines while it falls fast
  if (f > .05 && f < tOpen) for (let k = 0; k < 4; k++) stroke([[x - 80 + k * 50, y - 140 - (t * 600 + k * 70) % 200], [x - 80 + k * 50, y - 230 - (t * 600 + k * 70) % 200]], 5, { line: MI.stoneS });
}
// two stacks of coins: what the exchange wiped out (tall, brick) against the estimated tax (about half, green)
export function coinStacks(t, t0, x = 540, y = 1560) {
  if (t < t0) return;
  const g = eo(clamp((t - t0) / 1.0, 0, 1));
  const stack = (cx, n, col, colS) => {
    for (let k = 0; k < Math.round(n * g); k++) {
      push(); translate(cx, y - k * 34);
      shape(ell(0, 0, 110, 30, 28), { fill: col, lw: 6, shade: () => fillOnly(ell(0, 10, 110, 24, 28), colS, { boil: .1 }) });
      pop();
    }
  };
  stack(x - 170, 18, MI.cloth, '#a42a23'); stack(x + 170, 10, MI.green, MI.greenS);
}
// Giulia's paper napkin with her handwriting
export function napkinCard(t, t0, str) {
  const s = t < t0 + .25 ? eo(clamp((t - t0) / .25)) : 1; if (t < t0) return;
  push(); translate(540, 640); scale(s); rotate(.04);
  const pts = []; for (let i = 0; i < 48; i++) { const a = i / 48 * Math.PI * 2, r = 400 + 14 * Math.sin(i * 3.9); pts.push([Math.cos(a) * Math.min(r, 420 / Math.max(Math.abs(Math.cos(a)), .01) ** 0) * (Math.abs(Math.cos(a)) > .7 ? 1 : 1), Math.sin(a) * 250]); }
  shape(rr(-400, -230, 800, 460, 30), { fill: '#fbf6ee', lw: 7, shade: () => { for (let k = 0; k < 9; k++) stroke([[-400 + k * 100, -230], [-400 + k * 100, 230]], 2, { line: 'rgba(42,29,24,.07)' }); } });
  sayWrapped('napkin', eur(str), 0, 0, 720, 96, { font: '700 84px "Baloo 2"', fill: MI.greenS });
  stroke([[-300, 120], [300, 110]], 6, { line: MI.green });
  pop();
}
