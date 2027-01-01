// worlds3.js — Reel 2 places and screens: the queue (buyers, then sellers), the counter and its seller, the press release,
// the score card, the order book, the forced seller, the staircase avalanche, the pause timer, Malek's limit order.
// Every word drawn here is read aloud (say / sayWrapped).
import { clamp, lerp, hash, vnoise, eo, ei, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, dot, text, g } from './toon.js';
import { hand, ines, PAL as CP } from './chars.js';
import { C2, jar, sparkle, malek, headMalek, sami, bust } from './chars2.js';
import { say, sayWrapped } from './worlds.js';
import { PIM, PIM_D, CHX, CHX_S, NAB, NAB_L, NAB_D, OCHRE, banknote, phone, eyeIcon } from './worlds2.js';
import { eur } from './story.js';

export const SOUK_A = { name: 'soukA', wall: '#fff1d6', wallS: '#f2d9b0', sky: ['#ffd23f', '#ffc03a', '#ffab3a'], ground: '#ff8a5a', groundS: '#e8744a', door: PIM, paper: '#fff8e8' };
export const SOUK_B = { name: 'souk', wall: CHX, wallS: CHX_S, sky: ['#8fd0f2', '#a8dcf6', '#c4e8f8'], ground: '#e8d2a8', groundS: '#d8bc8c', door: NAB, paper: '#fff8e8' };

// ——— the street and the little shop (no queue) ———
export function street(W, t, o = {}) {
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 260, 1700, 262), W.sky[k], { boil: 0 });
  fillOnly(rect(-300, 480, 1700, 2000), W.ground, { boil: 0 });
  for (let i = 0; i < 4; i++) shape(rect(-260 + i * 180, 220 + i * 40, 200, 600 - i * 40), { fill: i % 2 ? W.wall : W.wallS, lw: 6, shade: () => fillOnly(rect(-200 + i * 180, 520, 60, 120), W.door, { boil: .2 }) });
  shape(rect(560, 260, 520, 520), { fill: W.wall, lw: 7 });
  for (let i = 0; i < 6; i++) shape([[560 + i * 88, 330], [648 + i * 88, 330], [640 + i * 88, 420], [568 + i * 88, 420]], { fill: i % 2 ? '#fbf8f2' : PIM, lw: 5 });
  shape(rect(640, 450, 360, 240), { fill: '#3a2c2a', lw: 7 });
  shape(rect(640, 450, 360, 70), { fill: W.door, lw: 6 });
  shape(rect(620, 680, 400, 40), { fill: '#c8a27a', lw: 6 });
  // the ticket machine by the door
  if (o.dispenser) { shape(rr(980, 760, 90, 150, 14), { fill: PIM, lw: 6 }); shape(rect(1000, 790, 50, 30), { fill: '#fbf8f2', lw: 4 }); stroke([[1025, 910], [1025, 1100]], 10); }
}
// one person in the queue: buyer (banknote up) or seller (jar held out, turned away)
export function person(x, y, k, i, t, { seller = 0, glint = 0 } = {}) {
  const sk = ['#c48a64', '#e8b48c', '#a8704c', '#d9a07c', '#b97c56'][i % 5], hc = ['#1b1422', '#4a2c20', '#2a1a14', '#6a4a3a'][i % 4], top = [NAB, OCHRE, CHX, PIM, '#7cc47a', NAB_L][i % 6];
  const bob = Math.sin(t * 6 + i) * 4, f = seller > .5 ? -1 : 1;
  push(); translate(x, y + bob); scale(k * f, k);
  shape(spline([[-50, 0], [-48, -110], [-30, -150], [30, -150], [48, -110], [50, 0]]), { fill: top, lw: 6 });
  shape(ell(0, -196, 40, 44, 24), { fill: sk, lw: 6, shade: () => fillOnly(spline([[-44, -200], [-40, -240], [40, -240], [44, -200], [20, -226], [-20, -226]]), hc, { boil: .3 }) });
  dot(10, -196, 3.6); dot(26, -198, 3.2);
  const up = (Math.floor(t * 3 + i) % 2) * 12;
  stroke([[34, -130], [64, -200 - up]], 14, { line: top });
  hand(64, -210 - up, -1.4, 13, sk, { kind: 'fist', lw: 5 });
  if (seller > .5) jar(70, -230 - up, .32, { t });
  else banknote(70, -250 - up, 1.5, -.2);
  if (glint > 0) sparkle(-40, -130, 26 * glint);
  pop();
}
// the queue from the counter (front) to the back; seller: 0 → 1 turns everybody into a seller
export function queue(t, { n = 14, back = [380, 1400], seller = 0, skip = -1 } = {}) {
  for (let i = n - 1; i >= 0; i--) {
    if (i === skip) continue;
    const u = i / (n - 1), x = lerp(640, back[0], u) + Math.sin(u * 6.5) * 170 * (1 - u * .4), y = lerp(860, back[1], u), k = lerp(.62, 1.15, u);
    person(x, y, k, i + 2, t, { seller: seller > (i % 5) / 5 ? 1 : 0 });
  }
}
// the paper ticket (« N° 2 340 »)
export function ticketCard(x, y, s, str, popIn, t, t0) {
  const p = popIn(t, t0, .2); if (p <= 0) return;
  push(); translate(x, y); rotate(-.08); scale(s * p);
  shape(spline([[-170, -110], [170, -110], [170, 110], [140, 124], [110, 110], [80, 124], [50, 110], [20, 124], [-10, 110], [-40, 124], [-70, 110], [-100, 124], [-130, 110], [-170, 124]]), { fill: '#fbf8f2', lw: 7 });
  fillOnly(rect(-170, -110, 340, 40), PIM, { boil: .2 });
  say('ticket', eur(str), 0, 30, { font: '400 92px Bungee', fill: INK });
  pop();
}
// the counter seen from the customer's side: the shop window, the wooden counter, the seller (silhouette until the light comes on)
export function counter(W, t, o = {}) {
  fillOnly(rect(-300, -300, 1700, 2600), W.wall, { boil: 0 });
  for (let i = 0; i < 7; i++) shape([[-40 + i * 170, 120], [130 + i * 170, 120], [120 + i * 170, 300], [-30 + i * 170, 300]], { fill: i % 2 ? '#fbf8f2' : PIM, lw: 6 });
  shape(rect(60, 340, 960, 820), { fill: '#3a2c2a', lw: 8 });
  const lit = o.lit ?? 0;
  fillOnly(rect(60, 340, 960, 820), `rgba(255,214,140,${.35 * lit})`, { boil: 0 });
  // shelves of jars
  for (let r = 0; r < 2; r++) { stroke([[80, 520 + r * 200], [1000, 520 + r * 200]], 8, { line: '#7a5a3a' }); for (let i = 0; i < 7; i++) jar(150 + i * 130, 510 + r * 200, .38, { t }); }
  // the seller
  if (o.seller === 'shadow' || o.seller === 'malek') {
    push(); translate(540, 1240);
    if (o.seller === 'shadow' && lit < 1) {
      shape(spline([[-200, 0], [-190, -170], [-110, -240], [110, -240], [190, -170], [200, 0]]), { fill: '#1c2238', lw: 7 });
      shape(ell(0, -380, 110, 125, 30), { fill: '#1c2238', lw: 7 });
    }
    if (o.seller === 'malek' || lit >= 1) {
      shape(spline([[-200, 0], [-190, -170], [-110, -240], [110, -240], [190, -170], [200, 0]]), { fill: C2.leather, lw: 7, shade: () => fillOnly([[-30, -250], [30, -250], [34, 0], [-34, 0]], C2.tee, { boil: .3 }) });
      shape(noodle([0, -230], [0, -270], 0, 56, 56), { fill: C2.mskin, lw: 6 });
      push(); translate(10, -380); scale(1.15); headMalek({ ...o.mk, lid: .38 }); pop();
    }
    pop();
  }
  // the counter top (wood) in front
  shape(rect(-300, 1180, 1700, 70), { fill: '#c8a27a', lw: 8 });
  shape(rect(-300, 1250, 1700, 900), { fill: '#a8825a', lw: 8, shade: () => { for (let i = 0; i < 9; i++) stroke([[-300 + i * 220, 1250], [-300 + i * 220, 2200]], 5, { line: '#8a6a44' }); } });
  if (o.watchArm) { const a = o.watchArm; push(); translate(a.x, a.y); shape(noodle([0, 120], [0, -40], 0, 90, 80), { fill: C2.leather, lw: 7 }); hand(0, -70, -Math.PI / 2, 40, C2.mskin, { kind: 'open' }); pop(); }
}
// the press release on FELFLA's letterhead
export function pressCard(t, t0, str, popIn, W) {
  const s = popIn(t, t0, .22); if (s <= 0) return;
  push(); translate(540, 900); rotate(-.03); scale(s);
  shape(rect(-420, -520, 840, 1000), { fill: '#fbf8f2', lw: 8 });
  fillOnly(rect(-420, -520, 840, 150), PIM, { boil: .2 });
  jar(-300, -390, .45, { t }); text('FELFLA', 40, -440, { font: '400 100px Bungee', fill: '#ffffff' });
  for (let k = 0; k < 3; k++) fillOnly(rect(-340, -320 + k * 36, 520 - k * 90, 12), '#d8d2c4', { boil: .2 });
  sayWrapped('comm', eur(str), 0, 60, 700, 96, { font: '800 80px "Baloo 2"', fill: INK });
  for (let k = 0; k < 2; k++) fillOnly(rect(-340, 330 + k * 36, 600 - k * 160, 12), '#d8d2c4', { boil: .2 });
  pop();
}
// a small price chart falling (with the closing price, read aloud, as the last point)
export function fallChart(x, y, w, h, u, label, t) {
  shape(rr(x, y, w, h, 24), { fill: '#fbf8f2', lw: 7 });
  const pts = [], n = 16;
  for (let i = 0; i <= n; i++) { const v = i / n < .45 ? .82 + .03 * Math.sin(i) : .82 - u * .6 * (i / n - .45) / .55; pts.push([x + 30 + (w - 60) * i / n, y + 30 + (h - 60) * (1 - v)]); }
  stroke(pts, 9, { line: u > 0 ? PIM : INK });
  if (label) { const L = pts[n]; shape(ell(L[0], L[1], 14, 14, 16), { fill: PIM, lw: 5 }); }
}
// the score card (mission, two rows); reg: register the texts for the reading check
export function scoreCard(cx, cy, k, title, rows, { date = null, reg = true, pops = [1, 1, 1], rot = 0 } = {}) {
  const R = reg ? say : (id, ...a) => text(...a);
  push(); translate(cx, cy); scale(k); rotate(rot);
  shape(rr(-400, date ? -250 : -200, 800, date ? 490 : 420, 50), { fill: NAB, lw: 9 });
  text(title, 8, -92 + 8 - (date ? 30 : 0), { font: '400 120px Bungee', fill: PIM, outlineW: 18, outlineCol: INK });
  R('scTitle', title, 0, -92 - (date ? 30 : 0), { font: '400 120px Bungee', fill: '#ffffff', outlineW: 18, outlineCol: INK });
  if (date) R('scDate', date, 0, -10, { font: '800 56px "Baloo 2"', fill: '#ffffff' });
  rows.forEach(([n, v], i) => {
    const si = pops[1 + i] ?? 1; if (si <= 0) return;
    push(); translate(i ? 190 : -190, date ? 120 : 90); scale(si);
    shape(rr(-180, -64, 360, 128, 26), { fill: '#fbf8f2', lw: 7 });
    R('sc' + i, eur(n + ' ' + v), 0, 2, { font: '800 64px "Baloo 2"', fill: v.startsWith('−') ? PIM : v.startsWith('+') ? '#1f9a55' : INK });
    pop();
  });
  pop();
}
// the order book: best buyer / best seller, the spread bracket
export function bookScreen(W, t, TXT, popIn, t0) {
  shape(rr(70, 360, 940, 1000, 30), { fill: W.bezel, lw: 9 });
  shape(rr(110, 400, 860, 920, 18), { fill: W.screen, lw: 7, shade: () => {
    jar(880, 560, .55, { t });
    const s = popIn(t, t0, .2);
    TXT.book.slice(0, 2).forEach(([lab, v], i) => {
      const y = 620 + i * 260;
      shape(rr(160, y - 90, 640, 180, 26), { fill: i ? '#ffd6d6' : '#d6f2dc', lw: 6 });
      say('bookL' + i, lab, 200, y - 30, { font: '800 52px "Baloo 2"', fill: INK, align: 'left' });
      say('bookV' + i, eur(v), 200, y + 40, { font: '800 80px "Baloo 2"', fill: i ? PIM : '#1f9a55', align: 'left' });
    });
    // the bracket between the two prices
    stroke([[830, 640], [870, 640], [870, 880], [830, 880]], 7);
    shape(rr(150, 1080, 780, 130, 30), { fill: OCHRE, lw: 6 });
    say('spread', eur(TXT.book[2]), 540, 1146, { font: '800 64px "Baloo 2"', fill: INK });
  } });
}
// the forced seller: a red alarm screen with a big sell button
export function fundScreen(W, t, TXT, popIn, t0) {
  const fl = Math.floor(t * 4) % 2;
  fillOnly(rect(-300, -300, 1700, 2600), fl ? '#ffd6d6' : '#fbeaea', { boil: 0 });
  shape(rr(70, 400, 940, 960, 30), { fill: PIM, lw: 9 });
  const s = popIn(t, t0, .2);
  push(); translate(540, 880); scale(s);
  // a small Paris building (the fund)
  shape(rect(-120, -420, 240, 200), { fill: '#fbf8f2', lw: 6, shade: () => { for (let i = 0; i < 3; i++) for (let j = 0; j < 2; j++) fillOnly(rect(-96 + i * 70, -400 + j * 90, 44, 60), NAB_L, { boil: .2 }); } });
  shape([[-140, -420], [140, -420], [100, -480], [-100, -480]], { fill: '#7a8aa0', lw: 6 });
  say('fundName', TXT.fund[0], 0, -150, { font: '800 72px "Baloo 2"', fill: '#ffffff' });
  shape(rr(-360, -60, 720, 220, 60), { fill: '#fbf8f2', lw: 8 });
  say('fundSell', TXT.fund[1], 0, 50, { font: '400 72px Bungee', fill: PIM });
  say('fundQty', eur(TXT.fund[2]), 0, 300, { font: '800 110px "Baloo 2"', fill: '#ffffff', outlineW: 14 });
  pop();
}
// the staircase of buyers; the avalanche of jars takes the first three steps one by one; the fourth is far below
const STEPS = [[40, 560, 3], [300, 820, 2], [560, 1080, 4], [700, 1580, 6]];
export function avalanche(t, T, TXT) {
  fillOnly(rect(-300, -300, 1700, 2600), '#cfe6f7', { boil: 0 });
  for (let k = 0; k < 6; k++) fillOnly(rect(-300, 200 + k * 80, 1700, 40), '#bfdcf2', { boil: 0 });
  STEPS.forEach(([x, y, n], i) => {
    // the step (Nabeul-blue tiles), its riser with the price
    shape(rect(x, y, i === 3 ? 520 : 320, 40), { fill: NAB, lw: 7 });
    shape(rect(x, y + 40, i === 3 ? 520 : 320, i === 3 ? 400 : 220), { fill: '#fbf8f2', lw: 7, shade: () => { for (let k = 0; k < 6; k++) fillOnly(rect(x + k * 60, y + 40, 30, 14), NAB_L, { boil: .2 }); } });
    say('step' + i, eur(TXT.steps[i]), x + (i === 3 ? 260 : 160), y + 140, { font: '800 64px "Baloo 2"', fill: NAB_D });
    // the buyers waiting on the step (more people = more shares)
    const gone = i < 3 ? clamp((t - T.sweep[i]) / .5, 0, 1) : 0;
    for (let k = 0; k < n; k++) {
      const px = x + 50 + (k % 4) * 66 + (k > 3 ? 30 : 0), py = y - (k > 3 ? 30 : 0);
      if (gone <= 0) person(px, py, .44, k + i * 3, t);
      else if (gone < 1) { push(); translate(px + gone * 300, py + gone * 220); rotate(gone * 4); scale(1 - gone * .6); translate(-px, -py); person(px, py, .44, k + i * 3, t); pop(); }
    }
  });
  // the avalanche: a rolling mass of jars, stepping down with each sweep, stopping at the edge of the gap
  const tt = clamp((t - T.aval) / (T.sweep[2] + .6 - T.aval), 0, 1);
  const path = [[-200, 320], [160, 500], [420, 760], [680, 1020], [900, 1080]];
  const seg = tt * (path.length - 1), k0 = Math.min(path.length - 2, Math.floor(seg)), u = seg - k0;
  const ax = lerp(path[k0][0], path[k0 + 1][0], u), ay = lerp(path[k0][1], path[k0 + 1][1], u);
  for (let j = 0; j < 14; j++) { const a = j * 2.4 + t * 9, r = 40 + (j % 5) * 26; jar(ax + Math.cos(a) * r - 60, ay + Math.sin(a) * r * .6 - 40, .3, { t, label: j % 3 === 0 }); }
  // the gap down to 8,000 (highlighted)
  if (t >= T.gap) { const s = clamp((t - T.gap) / .3, 0, 1); stroke([[860, 1150], [860, 1530]], 8, { line: PIM }); shape([[840, 1520], [880, 1520], [860, 1560]], { fill: PIM, lw: 5 }); fillOnly(rect(700, 1540, 520 * s, 40), 'rgba(215,38,46,.25)', { boil: 0 }); }
}
// the pause: a giant timer, the jar simmering
export function pauseScene(t, t0) {
  fillOnly(rect(-300, -300, 1700, 2600), '#cfe6f7', { boil: 0 });
  const a = (t - t0) / 600 * TAU;   // the hand turns as real time passes (one turn = 10 minutes, so it barely moves)
  push(); translate(540, 760);
  shape(ell(0, 0, 300, 300, 60), { fill: '#fbf8f2', lw: 10, shade: () => fillOnly(arc(0, 0, 300, 300, -Math.PI / 2, -Math.PI / 2 + TAU * clamp((t - t0) / 9, 0, 1) * .12, 30).concat([[0, 0]]), 'rgba(215,38,46,.25)', { boil: 0 }) });
  for (let k = 0; k < 12; k++) { const b = k / 12 * TAU; stroke([[Math.cos(b) * 250, Math.sin(b) * 250], [Math.cos(b) * 280, Math.sin(b) * 280]], k % 3 ? 5 : 9); }
  shape(rr(-50, -380, 100, 60, 14), { fill: PIM, lw: 7 });
  const hb = -Math.PI / 2 + (t - t0) * .9;
  stroke([[0, 0], [Math.cos(hb) * 220, Math.sin(hb) * 220]], 12, { line: PIM });
  shape(ell(0, 0, 22, 22, 16), { fill: INK, lw: 4 });
  pop();
  jar(540, 1280, 1.4, { t, steam: 1 });
  for (let k = 0; k < 5; k++) { const ph = (t * 1.3 + k / 5) % 1; shape(ell(470 + k * 30, 1040 - ph * 60, 10 + ph * 8, 10 + ph * 8, 12), { fill: `rgba(255,255,255,${.9 - ph})`, lw: 3, line: `rgba(28,34,56,${.7 - ph * .7})` }); }
}
// Malek's limit order (a ticket on his screen)
export function orderTicket(t, t0, TXT, popIn) {
  const s = popIn(t, t0, .2); if (s <= 0) return;
  push(); translate(540, 640); rotate(.03); scale(s);
  shape(rr(-380, -260, 760, 520, 40), { fill: '#fbf8f2', lw: 8 });
  fillOnly(rect(-380, -260, 760, 110), C2.leather, { boil: .2 });
  say('orderName', TXT.order[0], 0, -200, { font: '400 64px Bungee', fill: '#ffffff' });
  say('orderKind', TXT.order[1], 0, -60, { font: '400 72px Bungee', fill: NAB });
  say('orderPrice', eur(TXT.order[2]), 0, 110, { font: '800 140px "Baloo 2"', fill: INK });
  pop();
}
