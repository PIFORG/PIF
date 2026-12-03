// worlds4.js — Reel 3 scenes: the timer reaching zero, the lid popping with the reopening price, Inès catching the last jars,
// the Friday rebound, the orders waiting on their step (B), the ellipsis to 19 January, Léa's new video and Sami's repost,
// the consensus, Malek's buy ticket. Every word drawn here is read aloud (say / sayWrapped).
import { clamp, lerp, hash, vnoise, eo, ei, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, dot, text, g } from './toon.js';
import { hand, ines, PAL as CP } from './chars.js';
import { C2, jar, sparkle, malek, headMalek, sami, lea, headZohra, zohra, jarPile } from './chars2.js';
import { say, sayWrapped } from './worlds.js';
import { PIM, PIM_D, CHX, CHX_S, NAB, NAB_L, NAB_D, OCHRE, banknote, phone, eyeIcon, viralBg, teaGlass, coolIcon } from './worlds2.js';
import { person } from './worlds3.js';
import { eur } from './story.js';

const SKY = '#cfe6f7';
// the fire icon (replaces the emoji)
export function fireIcon(x, y, s = 1, t = 0) {
  const fl = Math.floor(t * 12) % 3;
  push(); translate(x, y); scale(s);
  shape(spline([[-30, 30], [-34, -6], [-10, -40 - fl * 3], [0, -14], [12, -50 + fl * 2], [34, -4], [30, 30]]), { fill: '#ff5a2a', lw: 5 });
  shape(spline([[-14, 30], [-14, 6], [2, -18], [16, 8], [14, 30]]), { fill: '#ffd23f', lw: 4 });
  pop();
}
// the timer (counting down to zero at tZero), the corner of the stairs behind
export function timerScene(t, tZero) {
  fillOnly(rect(-300, -300, 1700, 2600), SKY, { boil: 0 });
  for (let k = 0; k < 6; k++) fillOnly(rect(-300, 200 + k * 80, 1700, 40), '#bfdcf2', { boil: 0 });
  const left = clamp((tZero - t) / 4, 0, 1);   // the last seconds (the wedge = time left)
  push(); translate(540, 700);
  const sh = t >= tZero && t < tZero + .5 ? (hash(Math.floor(t * 24)) - .5) * 14 : 0;
  translate(sh, 0);
  shape(ell(0, 0, 300, 300, 60), { fill: '#fbf8f2', lw: 10, shade: () => { if (left > 0) fillOnly(arc(0, 0, 300, 300, -Math.PI / 2, -Math.PI / 2 + TAU * left * .25, 30).concat([[0, 0]]), 'rgba(215,38,46,.3)', { boil: 0 }); } });
  for (let k = 0; k < 12; k++) { const b = k / 12 * TAU; stroke([[Math.cos(b) * 250, Math.sin(b) * 250], [Math.cos(b) * 280, Math.sin(b) * 280]], k % 3 ? 5 : 9); }
  shape(rr(-50, -380, 100, 60, 14), { fill: PIM, lw: 7 });
  const hb = -Math.PI / 2 + TAU * left * .25;
  stroke([[0, 0], [Math.cos(hb) * 220, Math.sin(hb) * 220]], 12, { line: PIM });
  shape(ell(0, 0, 22, 22, 16), { fill: INK, lw: 4 });
  if (t >= tZero) for (let k = 0; k < 8; k++) { const a = k / 8 * TAU, r = 330 + ((t - tZero) * 300) % 80; stroke([[Math.cos(a) * r, Math.sin(a) * r], [Math.cos(a) * (r + 40), Math.sin(a) * (r + 40)]], 8, { line: PIM }); }
  pop();
}
// the big jar whose lid pops, the reopening price above it
export function popScene(t, tLid, tPrice, P, popIn, id) {
  fillOnly(rect(-300, -300, 1700, 2600), SKY, { boil: 0 });
  for (let k = 0; k < 6; k++) fillOnly(rect(-300, 1200 + k * 80, 1700, 40), '#bfdcf2', { boil: 0 });
  const u = clamp((t - tLid) / .5, 0, 1), pre = t < tLid ? clamp((t - tLid + .8) / .8, 0, 1) : 0;
  jar(540, 1500, 2.2, { t, tremble: pre, pop: eo(u) * 4.5 });
  if (u > 0 && u < 1) for (let k = 0; k < 6; k++) { const a = -Math.PI / 2 + (k - 2.5) * .35, r = 200 + u * 300; shape(ell(540 + Math.cos(a) * r, 1080 + Math.sin(a) * r * .6, 40 * (1 - u) + 10, 30 * (1 - u) + 8, 14), { fill: `rgba(255,255,255,${.9 - u * .6})`, lw: 4, line: `rgba(28,34,56,${.8 - u * .6})` }); }
  const s = popIn(t, tPrice, .2);
  if (s > 0) {
    push(); translate(540, 560); scale(s);
    shape(rr(-420, -200, 840, 400, 40), { fill: '#fff8e8', lw: 8 });
    say(id + 'L', P[0], 0, -100, { font: '800 64px "Baloo 2"', fill: INK });
    say(id, eur(P[1]), 0, 60, { font: '800 170px "Baloo 2"', fill: '#1f9a55' });
    pop();
  }
}
// the stairs (no labels), the last jars falling into Inès's arms
export function catchScene(t, t0, I) {
  fillOnly(rect(-300, -300, 1700, 2600), SKY, { boil: 0 });
  for (const [x, y] of [[40, 360], [300, 620], [560, 880]]) { shape(rect(x, y, 320, 40), { fill: NAB, lw: 7 }); shape(rect(x, y + 40, 320, 220), { fill: '#fbf8f2', lw: 7 }); }
  const n = Math.min(6, Math.floor((t - t0) / .9) + 1);
  ines(I);
  for (let k = 0; k < n; k++) jar(470 + (k % 3) * 70, 1290 - Math.floor(k / 3) * 80, .42, { t });
  const ph = ((t - t0) / .9) % 1, k = n;
  if (k < 7) jar(lerp(820, 640, ph), lerp(640, 1200, ph * ph), .42, { t });
}
// a rising price chart (Friday), with the price read aloud
export function riseChart(x, y, w, h, u, t) {
  shape(rr(x, y, w, h, 24), { fill: '#fbf8f2', lw: 7 });
  const pts = [], n = 16;
  for (let i = 0; i <= n; i++) { const v = i / n < .4 ? .25 + .03 * Math.sin(i) : .25 + u * .55 * (i / n - .4) / .6; pts.push([x + 30 + (w - 60) * i / n, y + 30 + (h - 60) * (1 - v)]); }
  stroke(pts, 9, { line: u > 0 ? '#1f9a55' : INK });
  const L = pts[n]; shape(ell(L[0], L[1], 14, 14, 16), { fill: '#1f9a55', lw: 5 });
}
// B: the step at 8,000 with the two orders waiting; the price line stays above it
export function waitScene(t, t0) {
  const y8 = 1500;
  shape(rect(-300, y8, 1700, 40), { fill: NAB, lw: 7 }); shape(rect(-300, y8 + 40, 1700, 600), { fill: '#fbf8f2', lw: 7 });
  // the two order tickets on the step: Inès (blue) and Malek (leather), with a little clock
  for (const [x, col, who] of [[300, CP.blazer, 'I'], [700, C2.leather, 'M']]) {
    push(); translate(x, y8 - 70); rotate(Math.sin(t * 2 + x) * .03);
    shape(rr(-120, -60, 240, 120, 20), { fill: '#fbf8f2', lw: 6 }); fillOnly(rect(-120, -60, 240, 30), col, { boil: .2 });
    shape(ell(-60, 14, 30, 30, 16), { fill: who === 'I' ? CP.skin : C2.mskin, lw: 4, shade: () => fillOnly(rect(-95, -20, 70, 22), who === 'I' ? CP.hair : C2.mhair, { boil: .2 }) });
    shape(ell(40, 14, 26, 26, 16), { fill: '#fbf8f2', lw: 4 }); stroke([[40, 14], [40, -2]], 3); stroke([[40, 14], [52, 20]], 3);
    pop();
  }
  // the price: opens just above, dips, never touches the step, then climbs away
  const pts = [], n = 30, prog = clamp((t - t0) / 3.5, 0, 1);
  for (let i = 0; i <= n * prog; i++) { const u = i / n; const v = u < .25 ? 1180 + u * 400 : u < .4 ? 1280 - (u - .25) * 300 : 1235 - (u - .4) * 1300; pts.push([80 + u * 920, Math.min(v, y8 - 160) + Math.sin(u * 30) * 8]); }
  if (pts.length > 1) stroke(pts, 10, { line: '#1f9a55' });
  stroke([[60, y8 - 150], [1020, y8 - 150]], 4, { line: 'rgba(215,38,46,.5)' });
}
// the ellipsis to 19 January: a wall calendar flipping, three vignettes (Zohra stores her jars, the tea goes cold, Sami's pile shrinks)
export function ellipsisScene(W, t, t0, tCal, TXT, popIn) {
  fillOnly(rect(-300, -300, 1700, 2600), W.wall, { boil: 0 });
  const flips = 6, u = clamp((t - t0) / (tCal - t0), 0, 1), k = Math.floor(u * flips), ph = (u * flips) % 1;
  push(); translate(540, 640);
  shape(rr(-260, -300, 520, 600, 26), { fill: '#fbf8f2', lw: 8, shade: () => fillOnly(rect(-270, -310, 540, 130), PIM, { boil: .2 }) });
  for (let i = 0; i < 6; i++) shape(ell(-200 + i * 80, -300, 14, 22, 12), { fill: '#9aa4b8', lw: 4 });
  if (u < 1) { push(); translate(0, -180); scale(1, Math.cos(ph * Math.PI)); shape(rect(-250, 0, 500, 470), { fill: ph < .5 ? '#fbf8f2' : '#e6dfcf', lw: 6 }); pop(); for (let j = 0; j < 4; j++) fillOnly(rect(-180, -60 + j * 80, 360 - j * 40, 24), '#d8d2c4', { boil: .2 }); }
  else { const s = popIn(t, tCal, .2); push(); scale(s); sayWrapped('date', TXT.date, 0, 40, 440, 120, { font: '800 120px "Baloo 2"', fill: INK }); pop(); }
  pop();
  // three round vignettes
  const V = [[200, 1300, 'zohra'], [540, 1500, 'tea'], [880, 1300, 'sami']];
  V.forEach(([x, y, kind], i) => {
    const s = clamp((t - t0 - .2 - i * .25) / .3, 0, 1); if (s <= 0) return;
    push(); translate(x, y); scale(s);
    shape(ell(0, 0, 170, 170, 40), { fill: i === 1 ? W.desk : i === 0 ? '#8fd0f2' : '#5a78b8', lw: 7, shade: () => {
      if (kind === 'zohra') { push(); translate(0, 210); scale(.55); zohra({ x: 0, y: 0, s: 1, face: 1, t, lid: .3, smile: .6, armR: { h: [60, -40], bend: 20, prop: (hp) => jar(hp[0], hp[1] - 20, .5, { t }) } }); pop(); }
      if (kind === 'tea') { const cool = clamp((t - t0) / 3, 0, 1); push(); translate(0, 80); scale(1.3); teaGlass(0, 0, 1, t, 1 - cool); pop(); }
      if (kind === 'sami') jarPile(0, 120, .3, Math.round(lerp(30, 18, clamp((t - t0) / 3, 0, 1))), t);
    } });
    pop();
  });
}
// Léa's new video, then Sami's repost (the hype: +50 %)
export function buzzScene(t, T, TXT, popIn) {
  viralBg(t);
  phone(540, 820, 760, 1240, (w, h) => {
    fillOnly(rect(0, 0, w, h), '#fbf8f2', { boil: 0 });
    for (let i = 0; i < 8; i++) stroke([[i * 100, 0], [i * 100, h * .6]], 3, { line: '#e3e7ee' });
    fillOnly(rect(0, h * .62, w, h), '#c8a27a', { boil: 0 });
    lea({ x: w / 2, y: h - 30, s: 1.15, t, mouth: { o: 0, sm: .6 } });
    jar(w - 120, h - 60, .8, { t });
    const s = popIn(t, T.leaTxt, .2);
    if (s > 0) { push(); translate(w / 2, 200); scale(s); shape(rr(-350, -70, 700, 140, 40), { fill: PIM, lw: 6 }); say('lea', TXT.lea, -30, 2, { font: '800 44px "Baloo 2"', fill: '#ffffff' }); fireIcon(300, -4, 1.0, t); pop(); }
  }, {});
  const r = popIn(t, T.repost, .22);
  if (r > 0) {
    push(); translate(540, 1560); scale(r); rotate(-.02);
    shape(rr(-480, -150, 960, 300, 36), { fill: '#fbf8f2', lw: 8 });
    shape(rr(-450, -120, 90, 90, 22), { fill: C2.cap, lw: 5, shade: () => fillOnly(ell(-405, -78, 26, 21, 18), '#ffffff', { boil: .3 }) });
    sayWrapped('repost', eur(TXT.repost), 0, 50, 880, 60, { font: '800 52px "Baloo 2"', fill: INK });
    pop();
  }
}
// the consensus: everybody's phone says +50 %; FELFLA at 9,000 DT already contains it
export function consensusScene(t, T, TXT, popIn) {
  viralBg(t);
  const P = [[220, 450], [540, 390], [860, 450], [220, 930], [540, 870], [860, 930]];
  P.forEach(([x, y], i) => {
    const s = clamp((t - T.plus50 - i * .08) / .2, 0, 1); if (s <= 0) return;
    push(); translate(x, y); scale(s); translate(-x, -y);
    phone(x, y, 240, 420, (w, h) => {
      fillOnly(rect(0, 0, w, h), ['#fbf8f2', '#ffe9d6', '#e6f2ff'][i % 3], { boil: 0 });
      shape(rr(20, h / 2 - 60, w - 40, 120, 30), { fill: '#1f9a55', lw: 5 });
      (i === 1 ? say : (id, ...a) => text(...a))('plus50', eur(TXT.plus50), w / 2, h / 2 + 4, { font: '800 64px "Baloo 2"', fill: '#ffffff' });
    }, {});
    pop();
  });
  const c = popIn(t, T.chip, .22);
  if (c > 0) {
    push(); translate(540, 1560); scale(c);
    shape(rr(-360, -110, 720, 220, 50), { fill: '#fbf8f2', lw: 8 });
    jar(-250, 60, .5, { t });
    say('chipName', TXT.chip[0], 40, -45, { font: '400 56px Bungee', fill: PIM });
    say('chipPrice', eur(TXT.chip[1]), 40, 50, { font: '800 100px "Baloo 2"', fill: INK });
    pop();
  }
}
// Malek's buy ticket
export function buyTicket(t, t0, TXT, popIn) {
  const s = popIn(t, t0, .2); if (s <= 0) return;
  push(); translate(540, 640); rotate(.03); scale(s);
  shape(rr(-400, -280, 800, 560, 40), { fill: '#fbf8f2', lw: 8 });
  fillOnly(rect(-400, -280, 800, 110), C2.leather, { boil: .2 });
  say('buyName', TXT.order[0], 0, -220, { font: '400 64px Bungee', fill: '#ffffff' });
  say('buyKind', eur(TXT.order[1]), 0, -70, { font: '800 64px "Baloo 2"', fill: NAB });
  say('buyPrice', eur(TXT.order[2]), 0, 110, { font: '800 140px "Baloo 2"', fill: INK });
  pop();
}
