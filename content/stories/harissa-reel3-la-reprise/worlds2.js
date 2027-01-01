// worlds2.js — the places of « Harissa Challenge » in chili red, lime white and Nabeul blue:
// the viral videos (phone frames), the trading room in Tunis, the queue in Nabeul, Khalti Zohra's terrace, the FELFLA factory,
// plus the fixed motifs (the corner jar, the duel board) and the screens. Every word drawn here is read aloud (say / sayWrapped).
import { clamp, lerp, hash, vnoise, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, dot, text, g } from './toon.js';
import { hand, PAL as CP } from './chars.js';
import { C2, jar, chili, sparkle, bust, sami, jarPile, lea } from './chars2.js';
import { say, sayWrapped, REG } from './worlds.js';
import { eur } from './story.js';

export const PIM = '#d7262e', PIM_D = '#b01e26', CHX = '#f6f1e6', CHX_S = '#e6dfcf', NAB = '#1f5fae', NAB_L = '#3f80cc', NAB_D = '#174a8a', OCHRE = '#f2b33d';
export const WP2 = {
  viral: { name: 'viral', bg: PIM, bgB: '#e2403a', paper: '#fbf8f2' },
  desk: { name: 'desk', wall: CHX, wallB: '#ebe4d4', sky: ['#9fd6f5', '#86c8ef', '#6fb9e8'], floor: NAB, floorB: NAB_D, desk: '#f3e3c3', deskS: '#e2cda4', deskF: '#d9c49c',
    screen: '#d8f0f6', screenS: '#bfe2ec', bezel: '#24304f', chart: PIM, chip: '#fbf8f2', paper: '#fff8e8', tagBg: NAB, tagFg: '#ffffff' },
  souk: { name: 'souk', wall: CHX, wallS: CHX_S, sky: ['#8fd0f2', '#a8dcf6', '#c4e8f8'], ground: '#e8d2a8', groundS: '#d8bc8c', door: NAB, paper: '#fff8e8', tagBg: NAB, tagFg: '#ffffff' },
  nabeul: { name: 'nabeul', wall: CHX, wallS: CHX_S, sky: ['#8fd0f2', '#a8dcf6', '#c4e8f8'], dusk: ['#1d3a78', '#2d5ca8', '#f09a60'], sea: '#2f7fc8', tile: '#d98a5a', tileS: '#c4744a', door: NAB, paper: '#fff8e8', tagBg: NAB, tagFg: '#ffffff' },
};
const mixCol = (a, b, u) => { const p = s => [1, 3, 5].map(i => parseInt(s.slice(i, i + 2), 16)); const A = p(a), B = p(b); return '#' + A.map((v, i) => Math.round(lerp(v, B[i], u)).toString(16).padStart(2, '0')).join(''); };

// ——— small icons (no emoji) ———
export function eyeIcon(x, y, s = 1) { push(); translate(x, y); scale(s); shape(spline([[-30, 0], [0, -18], [30, 0], [0, 18]]), { fill: '#fbf8f2', lw: 4 }); shape(ell(0, 0, 9, 9, 12), { fill: INK, lw: 2 }); pop(); }
export function pinIcon(x, y, s = 1) { push(); translate(x, y); scale(s); shape(spline([[0, 26], [-18, 0], [-14, -18], [0, -24], [14, -18], [18, 0]]), { fill: PIM, lw: 4 }); shape(ell(0, -8, 6, 6, 10), { fill: '#fbf8f2', lw: 2.5 }); pop(); }
export function coolIcon(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(ell(0, 0, 30, 30, 24), { fill: '#ffd23f', lw: 5 });
  shape(rr(-26, -12, 22, 14, 5), { fill: INK, lw: 3 }); shape(rr(4, -12, 22, 14, 5), { fill: INK, lw: 3 }); stroke([[-4, -6], [4, -6]], 3);
  stroke(arc(0, 6, 14, 10, Math.PI * .15, Math.PI * .85, 8), 4);
  pop();
}
export function teaGlass(x, y, s = 1, t = 0, steam = 1) {   // Karim's mint tea: a small glass, amber tea, mint leaves, steam
  push(); translate(x, y); scale(s);
  shape([[-34, -96], [34, -96], [26, 0], [-26, 0]], { fill: 'rgba(214,236,255,.5)', lw: 6, shade: () => { fillOnly([[-31, -70], [31, -70], [26, 0], [-26, 0]], '#c9822a', { boil: .2 }); fillOnly([[-31, -70], [31, -70], [30, -60], [-30, -60]], '#f2d27a', { boil: .2 }); } });
  for (const [lx, a] of [[-8, -.5], [10, .4]]) { push(); translate(lx, -100); rotate(a); shape(spline([[0, 0], [12, -14], [0, -32], [-12, -14]]), { fill: '#3f8a3a', lw: 4 }); pop(); }
  for (let k = 0; k < 2; k++) { const ph = (t * .7 + k * .5) % 1, y0 = -120 - ph * 50, x0 = -10 + k * 20; if (steam > 0) stroke(spline([[x0, y0], [x0 + 8, y0 - 14], [x0 - 4, y0 - 28]], false), 4, { line: `rgba(255,255,255,${.75 * (1 - ph) * steam})` }); }
  pop();
}
export function banknote(x, y, s = 1, ang = 0) { push(); translate(x, y); rotate(ang); scale(s); shape(rr(-34, -18, 68, 36, 4), { fill: '#7cc47a', lw: 4, shade: () => fillOnly(ell(0, 0, 10, 10, 10), '#4f9a4e', { boil: .2 }) }); pop(); }

// ——— the phone frame (videos and stories) ———
export function phone(x, y, w, h, inner, o = {}) {
  push(); translate(x, y); rotate(o.rot || 0); scale(o.s || 1);
  shape(rr(-w / 2 - 26, -h / 2 - 26, w + 52, h + 52, 64), { fill: '#1e1c26', lw: 9 });
  shape(rr(-w / 2, -h / 2, w, h, 46), { fill: o.screen || '#fbf8f2', lw: 6, shade: () => {
    push(); translate(-w / 2, -h / 2); inner(w, h); pop();
    if (o.story) for (let k = 0; k < 3; k++) fillOnly(rr(-w / 2 + 30 + k * (w - 60) / 3, -h / 2 + 26, (w - 60) / 3 - 10, 8, 4), k < o.story ? '#ffffff' : 'rgba(255,255,255,.45)', { boil: 0 });
  } });
  dot(0, -h / 2 - 12, 7, '#0c0b10');
  pop();
}
// red background with chilis drifting (the viral world)
export function viralBg(t) {
  fillOnly(rect(-300, -300, 1700, 2600), PIM, { boil: 0 });
  for (let k = 0; k < 9; k++) fillOnly([[-300 + k * 300 - 600, -300], [-180 + k * 300 - 600, -300], [1300 + k * 300 - 600, 2300], [1180 + k * 300 - 600, 2300]].map(([a, b2]) => [a, b2]), '#e2403a', { boil: 0 });
  for (let i = 0; i < 14; i++) { const x = hash(i * 3.1) * 1080, y = ((hash(i * 7.7) * 1920 + t * 40 * (1 + hash(i))) % 2100) - 100; chili(x, y, hash(i * 5.3) * TAU + t * .3, .7); }
}
// the city tag inside a video (read aloud: the city name)
function cityTag(id, str, w) {
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 54px "Baloo 2"'; const tw = g.measureText(str).width; g.restore();
  shape(rr(30, 70, tw + 110, 84, 40), { fill: 'rgba(28,34,56,.78)', lw: 5 });
  pinIcon(80, 110, 1);
  say(id, str, 116, 114, { font: '800 54px "Baloo 2"', fill: '#ffffff', align: 'left' });
}
// ——— the inside of each challenge video (w×h local) ———
export function leaVideo(w, h, t, T) {
  fillOnly(rect(0, 0, w, h), '#fbf8f2', { boil: 0 });
  for (let i = 0; i < 8; i++) stroke([[i * 100, 0], [i * 100, h * .62]], 3, { line: '#e3e7ee' });
  for (let j = 0; j < 9; j++) stroke([[0, j * 100], [w, j * 100]], 3, { line: '#e3e7ee' });
  shape(rect(40, 300, 300, 220), { fill: '#bcd2ea', lw: 6, shade: () => { for (let i = 0; i < 4; i++) fillOnly(rect(40 + i * 80, 440 - (i % 2) * 40, 70, 100), '#8aa0bc', { boil: .2 }); } });
  fillOnly(rect(0, h * .62, w, h), '#c8a27a', { boil: 0 }); stroke([[0, h * .62], [w, h * .62]], 6);
  const sp = clamp((t - T.spoon + .9) / .9, 0, 1), bu = clamp((t - T.burn) / .5, 0, 1);
  lea({ x: w / 2, y: h - 40, s: 1.25, t, spoon: t < T.burn ? sp : 0, burn: bu, mouth: { o: 0 } });
  jar(w - 120, h - 60, .9, { t });
}
export function clipMilan(w, h, t) {
  fillOnly(rect(0, 0, w, h), '#b7c6d8', { boil: 0 });
  for (let i = 0; i < 6; i++) { const bh = 300 + hash(i * 2.3) * 300; fillOnly(rect(i * 140 - 20, h * .55 - bh, 120, bh), '#93a6bf', { boil: .3 }); for (let k = 0; k < 5; k++) fillOnly(rect(i * 140 + 10, h * .55 - bh + 40 + k * 60, 20, 34), '#dbe6f2', { boil: .2 }); }
  fillOnly(rect(0, h * .55, w, h), '#7a8aa0', { boil: 0 });
  bust(w / 2, h - 20, 1.5, { t, skin: '#f2c4a2', hair: '#4a2c20', style: 'curly', glasses: true, scarf: '#f2b33d', top: '#5a7ab0', eyes: 'pop', o: .6, red: .7 });
  jar(w - 130, h - 70, .85, { t });
}
export function clipLyon(w, h, t) {
  fillOnly(rect(0, 0, w, h), '#f3e3c3', { boil: 0 });
  for (let i = 0; i < 4; i++) { shape(ell(120 + i * 170, 260, 60, 60, 20), { fill: '#d0763c', lw: 6 }); stroke([[120 + i * 170, 200], [120 + i * 170, 120]], 6); }
  fillOnly(rect(0, h * .7, w, h), '#9c6a44', { boil: 0 });
  bust(w / 2, h - 20, 1.5, { t, skin: '#e8b48c', hair: '#3a2c2a', style: 'none', toque: true, mustache: true, top: '#fbf8f2', eyes: 'closed', o: .5, red: .9 });
  for (let k = 0; k < 3; k++) { const ph = (t * 1.5 + k / 3) % 1; shape(ell(w / 2 - 60 + k * 60, h - 640 - ph * 160, 26 + ph * 20, 20 + ph * 14, 14), { fill: `rgba(255,255,255,${.9 - ph * .7})`, lw: 4, line: `rgba(28,34,56,${.8 - ph * .6})` }); }
  jar(120, h - 70, .85, { t });
}
export function clipMarseille(w, h, t) {
  fillOnly(rect(0, 0, w, h), '#f2a65a', { boil: 0 });
  shape(rect(80, 180, 220, 160), { fill: '#fbf8f2', lw: 6, shade: () => fillOnly(rect(100, 260, 180, 70), NAB_L, { boil: .2 }) });
  fillOnly(rect(0, h * .72, w, h), '#8a5a3c', { boil: 0 });
  const sh = Math.floor(t * 12) % 2 ? 4 : -4;
  bust(200, h - 330 + sh, 1.2, { t, skin: '#c48a64', hair: '#1b1422', style: 'short', mustache: true, top: NAB, eyes: 'pop', o: .7, red: .8 });
  bust(w - 200, h - 330 - sh, 1.2, { t, skin: '#c99068', hair: '#2a1a14', style: 'bun', top: PIM, eyes: 'closed', o: .8, red: .8 });
  bust(w / 2, h - 160, 1.0, { t, skin: '#b97c56', hair: '#1b1422', style: 'curly', top: OCHRE, eyes: 'pop', o: .9, red: .9 });
  jar(w / 2 + 200, h - 60, .85, { t });
}
export function clipSousse(w, h, t, fire) {
  const S = ['#7fd0f5', '#9fdcf8', '#c4ecfb'];
  for (let k = 0; k < 3; k++) fillOnly(rect(0, k * h * .15, w, h * .15 + 2), S[k], { boil: 0 });
  fillOnly(rect(0, h * .45, w, h * .12), '#2f7fc8', { boil: 0 }); fillOnly(rect(0, h * .57, w, h), '#efd6a0', { boil: 0 });
  shape(ell(w - 140, 200, 70, 70, 24), { fill: '#ffd23f', lw: 6 });
  bust(w / 2 - 120, h - 20, 1.4, { t, skin: '#a8704c', hair: '#1b1422', style: 'short', top: '#fbf8f2', eyes: fire > 0 ? 'closed' : 'pop', o: fire > 0 ? .9 : .3, red: .6, fire });
  jar(w - 120, h - 60, .85, { t });
}
// the four videos in one strip (Inès: « Et sur chaque pot, le même logo : FELFLA. »)
export function gridScene(t, T, tagFn) {
  viralBg(t);
  const C = [[290, 510, clipMilan], [790, 510, clipLyon], [290, 1160, clipMarseille], [790, 1160, (w, h, tt) => clipSousse(w, h, tt, .6)]];
  const hl = clamp((t - T.felfla) / .25, 0, 1);
  C.forEach(([x, y, f], i) => phone(x, y, 760, 1120, (w, h) => {
    f(w, h, t);
    if (tagFn) tagFn(i, w);
    if (hl > 0) { fillOnly(rect(0, 0, w, h), `rgba(28,34,56,${.45 * hl})`, { boil: 0 }); const jx = [w - 130, 120, w / 2 + 200, w - 120][i], jy = [h - 70, h - 70, h - 60, h - 60][i]; jar(jx, jy, .85 + .25 * Math.sin(clamp((t - T.felfla) / .3, 0, 1) * Math.PI), { t }); }
  }, { s: .58 }));
}
export function samiStory(t, T, TXT, n) {
  viralBg(t);
  phone(540, 900, 820, 1420, (w, h) => {
    fillOnly(rect(0, 0, w, h), '#5a78b8', { boil: 0 });
    shape(rect(60, 140, 200, 260), { fill: OCHRE, lw: 6 });
    fillOnly(rect(0, h * .78, w, h), '#3f5a90', { boil: 0 });
    jarPile(w / 2, h * .74, .5, n, t);
    sami({ x: w / 2 - 40, y: h + 10, s: 1.25, mouth: { o: 0 } });
    const cs = clamp((t - T.samiCap) / .2, 0, 1);
    if (cs > 0) {
      push(); translate(w / 2, 300); scale(cs); translate(-w / 2, -300);
      shape(rr(50, 210, w - 100, 190, 30), { fill: '#fbf8f2', lw: 6 });
      sayWrapped('sami', TXT.sami, w / 2 - 30, 305, w - 260, 62, { font: '800 54px "Baloo 2"', fill: INK });
      coolIcon(w - 110, 305, 1.4);
      pop();
    }
  }, { story: 2 });
}

// ——— the trading room in Tunis ———
function monitorT(x, y, w, h, W, seed, lw = 5) {
  shape(rr(x, y, w, h, Math.min(10, w * .1)), { fill: W.bezel, lw });
  shape(rr(x + w * .08, y + h * .1, w * .84, h * .72, Math.min(6, w * .06)), { fill: W.screen, lw: lw * .7, shade: () => fillOnly(rect(x + w * .6, y, w * .5, h), W.screenS, { boil: .3 }) });
  const pts = []; let v = .5;
  for (let i = 0; i <= 6; i++) { v = clamp(v + (hash(seed * 7.1 + i) - .5) * .5, .1, .9); pts.push([x + w * (.14 + .72 * i / 6), y + h * (.15 + .62 * (1 - v))]); }
  stroke(pts, Math.max(2.5, lw * .6), { line: W.chart });
  shape(rect(x + w * .42, y + h, w * .16, h * .16), { fill: W.bezel, lw: lw * .7 });
}
function headSmall(x, y, k, i) {
  const hc = ['#1b1422', '#4a2c20', '#2a1a14', '#6a4a3a'][i % 4], sc = [CHX, NAB_L, OCHRE, '#9fd6f5'][(i + 1) % 4], skin = ['#c48a64', '#e8b48c', '#a8704c', '#d9a07c'][i % 4];
  push(); translate(x, y); scale(k);
  shape(spline([[-46, 30], [-40, -20], [-14, -36], [14, -36], [40, -20], [46, 30]]), { fill: sc, lw: 6 });
  shape(ell(0, -66, 30, 32, 24), { fill: skin, lw: 6, shade: () => fillOnly(spline([[-34, -70], [-30, -100], [30, -100], [34, -70], [10, -86], [-10, -86]]), hc, { boil: .3 }) });
  dot(-9, -64, 3.4); dot(9, -64, 3.4);
  pop();
}
export function tunisWindow(W, x0, y0, w, h) {
  shape(rect(x0, y0, w, h), { fill: W.sky[0], lw: 7, shade: () => {
    for (let k = 1; k < 3; k++) fillOnly(rect(x0, y0 + k * h / 3, w, h / 3), W.sky[k], { boil: 0 });
    for (let i = 0; i < 12; i++) {
      const bx = x0 + i * 130 - 20, bw = 110 + hash(i * 3.3) * 40, bh = 90 + hash(i * 7.7) * 150, by = y0 + h - bh;
      fillOnly(rect(bx, by, bw, bh), i % 3 ? '#fbf8f2' : '#f0ead8', { boil: .3 });
      if (i % 4 === 1) fillOnly(arc(bx + bw / 2, by, bw * .32, bw * .32, Math.PI, TAU, 12), '#fbf8f2', { boil: .3 });
      fillOnly(rect(bx + bw * .4, by + bh * .55, bw * .2, bh * .45), NAB, { boil: .2 });
      fillOnly(rect(bx + bw * .15, by + bh * .25, bw * .16, bh * .16), NAB_L, { boil: .2 }); fillOnly(rect(bx + bw * .65, by + bh * .25, bw * .16, bh * .16), NAB_L, { boil: .2 });
    }
    for (const px of [x0 + 200, x0 + 900]) { stroke(spline([[px, y0 + h], [px + 6, y0 + h - 120], [px + 4, y0 + h - 220]], false), 10, { line: '#7a5a3a' }); for (let k = 0; k < 5; k++) { const a = -Math.PI / 2 + (k - 2) * .55; fillOnly(spline([[px + 4, y0 + h - 220], [px + 4 + Math.cos(a) * 60, y0 + h - 230 + Math.sin(a) * 40], [px + 4 + Math.cos(a) * 110, y0 + h - 200 + Math.sin(a) * 50]], false).concat([[px + 4 + Math.cos(a) * 60, y0 + h - 212 + Math.sin(a) * 40]]), '#3f8a3a', { boil: .3 }); } }
  } });
}
export function deskTunis(W, t, o = {}) {
  const X0 = -400, X1 = 1500;
  fillOnly(rect(X0, -300, X1 - X0, 2600), W.wall, { boil: 0 });
  // a Nabeul-blue tile frieze under the window
  tunisWindow(W, -200, 120, 1500, 420);
  for (let i = 0; i < 20; i++) { const x = -200 + i * 80; shape(rect(x, 560, 80, 44), { fill: i % 2 ? NAB : '#fbf8f2', lw: 4, shade: () => fillOnly(ell(x + 40, 582, 14, 14, 10), i % 2 ? '#fbf8f2' : NAB, { boil: .2 }) }); }
  for (let j = 0; j < 9; j++) { const cx = -260 + j * 200; headSmall(cx + 40, 730, .7, j + 3); monitorT(cx - 30, 660, 90, 66, W, j * 3.3, 4.5); monitorT(cx + 70, 660, 90, 66, W, j * 4.1, 4.5); }
  fillOnly(rect(X0, 760, X1 - X0, 60), W.desk, { boil: 0 }); stroke([[X0, 760], [X1, 760]], 5);
  fillOnly(rect(X0, 820, X1 - X0, 1600), W.floor, { boil: 0 }); stroke([[X0, 820], [X1, 820]], 5);
  for (let k = 1; k < 9; k++) { const y = 820 + k * k * 16; fillOnly(rect(X0, y, X1 - X0, 5 + k), W.floorB, { boil: 0 }); }
  for (let i = -6; i < 14; i++) stroke([[540 + i * 60, 820], [540 + i * 260, 2400]], 4, { line: W.floorB });
}
// Karim's desk in front (drawn after him): his monitor (right), the mint tea, the desk top and front
export function deskFrontT(W, t, o = {}) {
  const top = o.top ?? 1380, x0 = o.x0 ?? -300;
  if (!o.noMonitor) {
    shape(rr(880, top - 470, 360, 420, 16), { fill: W.bezel, lw: 8 });
    shape(rr(910, top - 440, 300, 330, 10), { fill: W.screen, lw: 6, shade: () => { const pts = []; for (let i = 0; i <= 8; i++) pts.push([930 + i * 32, top - 200 - 120 * vnoise(i * .9 + 1)]); stroke(pts, 7, { line: W.chart }); } });
    shape(rect(1020, top - 50, 80, 50), { fill: W.bezel, lw: 6 });
  }
  shape(rect(x0, top, 1700, 60), { fill: W.desk, lw: 8, shade: () => fillOnly(rect(x0, top + 34, 1700, 30), W.deskS, { boil: .3 }) });
  shape(rect(x0, top + 60, 1700, 900), { fill: W.deskF, lw: 8 });
  if (o.tea !== false) teaGlass(o.teaX ?? 640, top + 4, 1.1, t);
}

// ——— the fixed motifs ———
// the corner jar (top left): calm, or its lid shut tight and trembling when FELFLA is blocked
export function cornerJar(t, tremble) { jar(126, 330, .55, { t, tremble }); }
// the duel board (top right): MISSION 1 · INÈS 0 / MALEK 0
export function duelBoard(x, y, s, TXT, { reg = false } = {}) {
  push(); translate(x, y); scale(s);
  shape(rr(-170, -86, 340, 172, 26), { fill: NAB, lw: 7 });
  const R = (id, str, xx, yy, o) => reg ? say(id, str, xx, yy, o) : text(str, xx, yy, o);
  R('mission', TXT.mission, 0, -48, { font: '400 40px Bungee', fill: '#ffffff' });
  TXT.score.forEach(([n, v], i) => {
    const yy = 4 + i * 46;
    shape(rr(-150, yy - 20, 300, 40, 12), { fill: '#fbf8f2', lw: 4 });
    text(n, -130, yy + 1, { font: '800 30px "Baloo 2"', fill: INK, align: 'left' });
    text(v, 130, yy + 1, { font: '800 32px "Baloo 2"', fill: i ? NAB : PIM, align: 'right' });
  });
  pop();
}
// the « MISSION 1 » command word: slams in over a sunburst, the two scores slam under it, then the whole card flies to the corner
export function missionSlam(t, T, TXT, popIn) {
  const s0 = popIn(t, T.slam[0], .18); if (s0 <= 0) return;
  const u = eo(clamp((t - T.shrink[0]) / (T.shrink[1] - T.shrink[0]), 0, 1));
  const cx = lerp(540, 880, u), cy = lerp(820, 248, u), k = lerp(1, .42, u);
  push(); translate(cx, cy); scale(k);
  if (u < 1) {
    push(); rotate(t * .4); for (let i = 0; i < 16; i++) { const a = i / 16 * TAU; fillOnly([[0, 0], [Math.cos(a) * 1400, Math.sin(a) * 1400], [Math.cos(a + .12) * 1400, Math.sin(a + .12) * 1400]], `rgba(255,255,255,${.12 * (1 - u)})`, { boil: 0 }); } pop();
  }
  const R = u >= 1 ? (id, ...a) => text(...a) : say;   // in the corner: drawn, not registered again
  push(); scale(s0); rotate(-.05 * (1 - u));
  shape(rr(-400, -200, 800, 420, 50), { fill: NAB, lw: 9 });
  text(TXT.mission, 8, -92 + 8, { font: '400 120px Bungee', fill: PIM, outlineW: 18, outlineCol: INK });
  R('mission', TXT.mission, 0, -92, { font: '400 120px Bungee', fill: '#ffffff', outlineW: 18, outlineCol: INK });
  TXT.score.forEach(([n, v], i) => {
    const si = popIn(t, T.slam[1 + i], .16); if (si <= 0) return;
    push(); translate(i ? 190 : -190, 90); scale(si);
    shape(rr(-170, -64, 340, 128, 26), { fill: '#fbf8f2', lw: 7 });
    R('score' + i, n + ' ' + v, 0, 2, { font: '800 72px "Baloo 2"', fill: i ? NAB : PIM });
    pop();
  });
  pop();
  pop();
}

// ——— the FELFLA quote screen, the price ticks, the « BLOQUÉE À +6 % » banner ———
export function quoteScreen(W, x, y, w, h, t, T, TXT, popIn) {
  shape(rr(x - 40, y - 40, w + 80, h + 80, 30), { fill: W.bezel, lw: 9 });
  shape(rr(x, y, w, h, 18), { fill: W.screen, lw: 7, shade: () => {
    fillOnly(rect(x + w * .78, y - 20, w * .3, h + 40), W.screenS, { boil: .3 });
    jar(x + w - 130, y + 230, .7, { t, tremble: t >= T.blocked ? 1 : 0 });
    say('qName', TXT.quote[0], x + 50, y + 150, { font: '400 110px Bungee', fill: PIM, align: 'left' });
    const live = t >= T.ticks[0];
    if (!live) say('qLabel', TXT.quote[1], x + 50, y + 290, { font: '800 72px "Baloo 2"', fill: INK, align: 'left' });
    stroke([[x + 50, y + 360], [x + w - 50, y + 360]], 6);
    let val = TXT.quote[2], id = 'qPrice0', k = -1;
    T.ticks.forEach((tk, i) => { if (t >= tk) { val = TXT.prices[i]; id = 'qPrice' + (i + 1); k = i; } });
    const s = k >= 0 ? popIn(t, T.ticks[k], .16) : 1;
    push(); translate(x + w / 2, y + 600); scale(s);
    say(id, eur(val), 0, 0, { font: '800 200px "Baloo 2"', fill: k >= 0 ? PIM : INK, pass: k === 0 || k === 1 });
    pop();
    if (k >= 0) { const ax = x + 120, ay = y + 820; shape([[ax - 50, ay + 40], [ax, ay - 50], [ax + 50, ay + 40]], { fill: '#2bb673', lw: 7 }); }
  } });
}
export function blockedBanner(t, T, TXT, popIn, { y = 1180, reg = true } = {}) {
  const s = popIn(t, T.blocked, .16); if (s <= 0) return;
  push(); translate(540, y); rotate(-.06); scale(s);
  shape(rect(-640, -90, 1280, 180), { fill: PIM, lw: 9, shade: () => { for (let i = -8; i < 9; i++) fillOnly([[i * 160, -100], [i * 160 + 60, -100], [i * 160 - 20, 100], [i * 160 - 80, 100]], PIM_D, { boil: 0 }); } });
  (reg ? say : text)(...(reg ? ['blocked'] : []), eur(TXT.blocked), 0, 6, { font: '400 92px Bungee', fill: '#ffffff', outlineW: 14, outlineCol: INK });
  pop();
}

// ——— Nabeul: the queue in front of the little shop ———
function person(x, y, k, i, t, { note = true, glint = 0 } = {}) {
  const sk = ['#c48a64', '#e8b48c', '#a8704c', '#d9a07c', '#b97c56'][i % 5], hc = ['#1b1422', '#4a2c20', '#2a1a14', '#6a4a3a'][i % 4], top = [NAB, OCHRE, CHX, PIM, '#7cc47a', NAB_L][i % 6];
  const bob = Math.sin(t * 6 + i) * 4;
  push(); translate(x, y + bob); scale(k);
  shape(spline([[-50, 0], [-48, -110], [-30, -150], [30, -150], [48, -110], [50, 0]]), { fill: top, lw: 6 });
  shape(ell(0, -196, 40, 44, 24), { fill: sk, lw: 6, shade: () => fillOnly(spline([[-44, -200], [-40, -240], [40, -240], [44, -200], [20, -226], [-20, -226]]), hc, { boil: .3 }) });
  dot(10, -196, 3.6); dot(26, -198, 3.2);
  const up = (Math.floor(t * 3 + i) % 2) * 12;
  stroke([[34, -130], [64, -200 - up]], 14, { line: top });
  hand(64, -210 - up, -1.4, 13, sk, { kind: 'fist', lw: 5 });
  if (note) banknote(70, -250 - up, 1.5, -.2);
  if (glint > 0) sparkle(-40, -130, 26 * glint);
  pop();
}
export function soukScene(W, t, o = {}) {
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 260, 1700, 262), W.sky[k], { boil: 0 });
  // houses on the left, the little shop at the top right
  fillOnly(rect(-300, 480, 1700, 2000), W.ground, { boil: 0 });
  for (let i = 0; i < 4; i++) shape(rect(-260 + i * 180, 220 + i * 40, 200, 600 - i * 40), { fill: i % 2 ? W.wall : W.wallS, lw: 6, shade: () => fillOnly(rect(-200 + i * 180, 520, 60, 120), NAB, { boil: .2 }) });
  shape(rect(560, 260, 520, 520), { fill: W.wall, lw: 7 });
  for (let i = 0; i < 6; i++) shape([[560 + i * 88, 330], [648 + i * 88, 330], [640 + i * 88, 420], [568 + i * 88, 420]], { fill: i % 2 ? '#fbf8f2' : PIM, lw: 5 });
  shape(rect(640, 450, 360, 240), { fill: '#3a2c2a', lw: 7 });
  shape(rect(640, 450, 360, 70), { fill: NAB, lw: 6, shade: () => { for (let k = 0; k < 4; k++) fillOnly(rect(640, 460 + k * 16, 360, 6), NAB_D, { boil: 0 }); } });
  shape(rect(620, 680, 400, 40), { fill: '#c8a27a', lw: 6 });
  // the only seller, one jar
  push(); translate(820, 690); scale(.55); bust(0, 0, 1, { t, skin: '#a8704c', hair: '#1b1422', style: 'short', top: OCHRE, eyes: 'normal', o: 0 }); pop();
  jar(890, 676, .3, { t });
  // the queue: a long winding line, a banknote in every hand
  const n = 16;
  for (let i = n - 1; i >= 0; i--) {
    const u = i / (n - 1), x = lerp(640, 420, u) + Math.sin(u * 6.5) * 200, y = lerp(860, 1780, u), k = lerp(.62, 1.3, u);
    person(x, y, k, i + 2, t);
  }
  if (o.malek) person(560, 840, .6, 0, t, { note: false, glint: .8 + .2 * Math.sin(t * 9) });
}
export function receiptCard(W, t, t0, TXT, popIn) {
  const s = popIn(t, t0, .2); if (s <= 0) return;
  push(); translate(700, 1040); rotate(.05); scale(s);
  shape(spline([[-220, -300], [220, -300], [220, 280], [180, 300], [140, 280], [100, 300], [60, 280], [20, 300], [-20, 280], [-60, 300], [-100, 280], [-140, 300], [-180, 280], [-220, 300]]), { fill: '#fbf8f2', lw: 7 });
  say('rcName', TXT.receipt[0], 0, -220, { font: '400 72px Bungee', fill: INK });
  stroke([[-180, -160], [180, -160]], 4, { line: '#b8b0a0' });
  sayWrapped('rcLabel', TXT.receipt[1], 0, -70, 380, 60, { font: '800 52px "Baloo 2"', fill: INK });
  stroke([[-180, 30], [180, 30]], 4, { line: '#b8b0a0' });
  say('rcPrice', eur(TXT.receipt[2]), 0, 150, { font: '800 112px "Baloo 2"', fill: PIM });
  pop();
}

// ——— Nabeul: Khalti Zohra's terrace, the chili strings, the factory ———
export function chiliStrings(x0, y0, n, t, { lift = 0, few = true } = {}) {
  for (let s = 0; s < n; s++) {
    const x = x0 + s * 120, L = 520, up = s === 1 ? lift : 0;
    stroke(spline([[x, y0 - up * 120], [x + 6, y0 + L * .5 - up * 100], [x, y0 + L - up * 60]], false), 5, { line: '#8a6a4a' });
    const keep = few ? [[0, .12], [1, .3], [2, .7], [3, .2]][s % 4] : null;
    for (let k = 0; k < 10; k++) { if (few && k / 10 > keep[1] && !(k === 9 && s % 2)) continue; chili(x + (k % 2 ? 10 : -10), y0 + k * 52 - up * (120 - k * 6), (k % 2 ? .4 : -.4), .55); }
  }
  stroke([[x0 - 80, y0], [x0 + n * 120, y0]], 7, { line: '#8a6a4a' });
}
export function terraceScene(W, t, o = {}) {
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 300, 1700, 302), W.sky[k], { boil: 0 });
  fillOnly(rect(-300, 560, 1700, 120), W.sea, { boil: 0 });
  for (let i = 0; i < 6; i++) { const bx = -80 + i * 220; fillOnly(rect(bx, 480 - hash(i) * 80, 160, 200), '#fbf8f2', { boil: .3 }); fillOnly(rect(bx + 60, 600 - hash(i) * 40, 40, 80), NAB, { boil: .2 }); }
  // parapet + blue railing + terracotta floor
  shape(rect(-300, 820, 1700, 260), { fill: W.wall, lw: 7, shade: () => fillOnly(rect(-300, 1040, 1700, 40), W.wallS, { boil: .2 }) });
  for (let i = 0; i < 18; i++) stroke([[-260 + i * 90, 700], [-260 + i * 90, 820]], 10, { line: NAB });
  stroke([[-300, 700], [1400, 700]], 12, { line: NAB });
  fillOnly(rect(-300, 1080, 1700, 1400), W.tile, { boil: 0 });
  for (let i = 0; i < 12; i++) stroke([[-300 + i * 160, 1080], [-600 + i * 260, 2200]], 4, { line: W.tileS });
  for (let k = 1; k < 8; k++) stroke([[-300, 1080 + k * k * 18], [1400, 1080 + k * k * 18]], 4, { line: W.tileS });
  // the drying rope with the chili strings (almost empty)
  chiliStrings(o.sx ?? 120, o.y0 ?? 220, 4, t, { lift: o.lift || 0 });
  // terracotta pots with a plant
  for (const [px, s] of [[960, 1.1], [80, .9]]) { push(); translate(px, 1260); scale(s); shape([[-70, -120], [70, -120], [50, 0], [-50, 0]], { fill: '#c8643c', lw: 7 }); for (let k = 0; k < 5; k++) { const a = -Math.PI / 2 + (k - 2) * .4; shape(spline([[0, -120], [Math.cos(a) * 60, -150 + Math.sin(a) * 60], [Math.cos(a) * 30, -130 + Math.sin(a) * 40]]), { fill: '#3f8a3a', lw: 5 }); } pop(); }
}
// the street to the factory, day to night (u: 0 day → 1 night)
export function factoryScene(W, t, u) {
  const sky = W.sky.map((c, i) => mixCol(c, W.dusk[i], u));
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 360, 1700, 362), sky[k], { boil: 0 });
  if (u > .6) for (let i = 0; i < 18; i++) dot(hash(i * 3.7) * 1080, hash(i * 9.1) * 600 + 40, 3 + hash(i) * 3, `rgba(255,248,214,${(u - .6) / .4})`);
  // the factory at the end of the street
  const fy = 760;
  shape(rect(220, fy - 260, 640, 260), { fill: mixCol('#fbf8f2', '#c8d0e8', u * .6), lw: 7 });
  for (let i = 0; i < 5; i++) shape([[220 + i * 128, fy - 260], [348 + i * 128, fy - 260], [348 + i * 128, fy - 340]], { fill: NAB, lw: 6 });
  shape(rect(760, fy - 470, 60, 220), { fill: mixCol('#e6dfcf', '#a8b0c8', u * .6), lw: 6 });
  for (let k = 0; k < 3; k++) { const ph = (t * .5 + k / 3) % 1; shape(ell(790 + ph * 60, fy - 500 - ph * 180, 30 + ph * 40, 24 + ph * 30, 16), { fill: `rgba(255,255,255,${.85 - ph * .6})`, lw: 4, line: `rgba(28,34,56,${.7 - ph * .5})` }); }
  shape(rr(380, fy - 230, 320, 70, 14), { fill: PIM, lw: 6 }); text('FELFLA', 540, fy - 192, { font: '400 54px Bungee', fill: '#ffffff' });
  for (let i = 0; i < 6; i++) shape(rect(250 + i * 100, fy - 130, 60, 60), { fill: mixCol('#8fc0e0', '#ffd66a', clamp(u * 1.6 - .2, 0, 1)), lw: 5 });
  if (u > .4) fillOnly(rect(200, fy - 140, 680, 100), `rgba(255,214,106,${.18 * (u - .4) / .6})`, { boil: 0 });
  // the street, white houses on both sides with blue doors
  fillOnly(rect(-300, fy, 1700, 1600), mixCol('#e8d2a8', '#7a6a8a', u * .7), { boil: 0 });
  for (const sd of [-1, 1]) for (let i = 0; i < 4; i++) {
    const k = 1 + i * .55, w = 140 * k, x = sd < 0 ? 200 - i * 150 - w : 880 + i * 150, h = 300 * k, y = fy + 40 * k * k;
    shape(rect(x, y - h, w, h), { fill: mixCol('#fbf8f2', '#b8c0dc', u * .6), lw: 6, shade: () => {
      fillOnly(rect(x + w * .35, y - h * .45, w * .3, h * .45), NAB, { boil: .2 });
      fillOnly(rect(x + w * .1, y - h * .85, w * .22, h * .2), mixCol(NAB_L, '#ffd66a', clamp(u * 1.4 - .3, 0, 1)), { boil: .2 });
    } });
  }
}

// ——— the post-it (Karim's sums) and the explainer bubble ———
export function postit(x, y, t, T, TXT) {
  push(); translate(x, y); rotate(.04);
  shape(rect(-230, -230, 460, 460), { fill: '#ffe066', lw: 7, shade: () => fillOnly(rect(-240, -240, 480, 60), '#f5d23e', { boil: .2 }) });
  TXT.notes.forEach((s, i) => { if (t < T.notes[i]) return; say('note' + i, eur(s), -200, -120 + i * 120, { font: '800 56px "Baloo 2"', fill: INK, align: 'left' }); });
  pop();
}
export function bubble(t, t0, id, str, cy, W, popIn, { h = 560, size = 56, lh = 70, tail = 'down' } = {}) {
  const s = popIn(t, t0); if (s <= 0) return;
  push(); translate(540, cy); scale(s); translate(-540, -cy);
  shape(rr(50, cy - h / 2, 980, h, 40), { fill: W.paper, lw: 8 });
  if (tail === 'down') shape([[170, cy + h / 2 - 4], [250, cy + h / 2 - 4], [180, cy + h / 2 + 70]], { fill: W.paper, lw: 8 });
  fillOnly(rect(150, cy + h / 2 - 14, 120, 18), W.paper, { boil: 0 });
  sayWrapped(id, eur(str), 540, cy, 900, lh, { font: `800 ${size}px "Baloo 2"`, fill: INK });
  pop();
}
