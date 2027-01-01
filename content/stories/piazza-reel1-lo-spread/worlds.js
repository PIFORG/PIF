// worlds.js — the trading floor in two palettes (one per world), screens, the phone, the explainer card, the portals
// Stage coordinates: the frame is 1080×1920 at zoom 1; scenes are drawn wider than the frame for pans and push-ins.
import { clamp, lerp, hash, vnoise, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, quad, dot, text, tx, zoom, S, g } from './toon.js';
import { trader, hand, PAL as CP } from './chars.js';
import { eur } from './story.js';

// ——— one palette per world (line colour and eye white never change) ———
export const WP = {
  salle: { name: 'salle', wall: '#5d6b8a', wallB: '#55627e', wallL: '#6b7a99', ceil: '#4a5571', lamp: '#e8ecf0', sky: ['#c9d3e0', '#b9c4d4', '#aab6c9'], city: '#8d97ad',
    floor: '#8d97ad', floorB: '#7f89a0', desk: '#d6cdb0', deskS: '#bcb394', deskF: '#a89f82', screen: '#a9d98c', screenS: '#93c578', bezel: '#3d4459', chart: '#2a5a3a',
    hair: ['#3a3040', '#6a4a3a', '#c9a060', '#2a2430'], shirt: ['#d6cdb0', '#aab6c9', '#e8e2cc', '#8d97ad'], tagBg: '#a9d98c', tagFg: '#1b1422', chip: '#e8e2cc', btn: '#5d6b8a', btnTxt: '#ffffff', paper: '#e8e2cc', paperS: '#d6cdb0' },
  hype: { name: 'hype', wall: '#2d4bd6', wallB: '#2541c0', wallL: '#4a66ea', ceil: '#1f37a8', lamp: '#fff1d6', sky: ['#ffd23f', '#ffc03a', '#ffab3a'], city: '#ff5a5f',
    floor: '#ff5a5f', floorB: '#e84a55', desk: '#fff1d6', deskS: '#f2d9b0', deskF: '#e8c890', screen: '#ffd23f', screenS: '#f0b830', bezel: '#1f2f8f', chart: '#d0303a',
    hair: ['#1b1422', '#d0303a', '#fff1d6', '#1f2f8f'], shirt: ['#fff1d6', '#ffd23f', '#ff8a8e', '#4a66ea'], tagBg: '#ff5a5f', tagFg: '#ffffff', chip: '#fff1d6', btn: '#ff5a5f', btnTxt: '#fff1d6', paper: '#fff1d6', paperS: '#f2d9b0' },
  // Reel 3: the night of the Inès who kept her shares without a stop (ultraviolet and gold)
  nuit: { name: 'nuit', wall: '#2a1f5c', wallB: '#241a50', wallL: '#4b38a0', ceil: '#1d1546', lamp: '#f2b83a', sky: ['#3b2a85', '#2f2270', '#24195a'], city: '#140d36',
    floor: '#3b2a85', floorB: '#32247a', desk: '#f6efdc', deskS: '#e2d6b8', deskF: '#cbbd98', screen: '#f2b83a', screenS: '#dca232', bezel: '#160f38', chart: '#d0303a',
    hair: ['#f2b83a', '#1b1422', '#f6efdc', '#8f7ad8'], shirt: ['#f6efdc', '#f2b83a', '#8f7ad8', '#4b38a0'], tagBg: '#f2b83a', tagFg: '#1b1422', chip: '#f6efdc', btn: '#d0303a', btnTxt: '#fff1d6', paper: '#f6efdc', paperS: '#e2d6b8' },
  // Reel 4: Friday 17h30, the week is over (plum and sunset orange)
  soir: { name: 'soir', wall: '#5a3a6e', wallB: '#4e3262', wallL: '#7a4f8e', ceil: '#44284f', lamp: '#ffd6a0', sky: ['#ff8a3c', '#ff6a5a', '#c8507a'], city: '#2e1a3a',
    floor: '#7a4f8e', floorB: '#6a4480', desk: '#fff1d6', deskS: '#f2d9b0', deskF: '#e8c890', screen: '#ff9a4c', screenS: '#e8742a', bezel: '#2e1a3a', chart: '#1b1422',
    hair: ['#2e1a3a', '#ff8a3c', '#fff1d6', '#c8507a'], shirt: ['#fff1d6', '#ff8a3c', '#c8507a', '#7a4f8e'], tagBg: '#ff8a3c', tagFg: '#1b1422', chip: '#fff1d6', btn: '#ff8a3c', btnTxt: '#1b1422', paper: '#fff1d6', paperS: '#f2d9b0' },
};
export const GLOW = '#6ff7ff';   // belongs to the portals only

// —— text registry for the reading-time check (readcheck.mjs): every text the viewer must read registers its screen box ——
export const REG = [];
export function say(id, str, x, y, o = {}) {
  text(str, x, y, o);
  const font = o.font || '800 40px "Baloo 2"', size = parseFloat(font.match(/(\d+(?:\.\d+)?)px/)[1]);
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = font; const w = g.measureText(str).width; g.restore();
  const [sx, sy] = tx(x, y), z = zoom(), al = o.align || 'center';
  const x0 = al === 'center' ? sx - w * z / 2 : al === 'left' ? sx : sx - w * z, yh = size * z;
  REG.push({ id, text: str, x0: Math.round(x0), y0: Math.round(sy - yh * .55), x1: Math.round(x0 + w * z), y1: Math.round(sy + yh * .45), pass: !!o.pass });
}
export function sayWrapped(id, str, x, y, maxW, lh, o = {}) {
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = o.font; const words = str.split(' '), lines = []; let cur = '';
  for (const w of words) { const n = cur ? cur + ' ' + w : w; if (g.measureText(n).width > maxW && cur) { lines.push(cur); cur = w; } else cur = n; }
  if (cur) lines.push(cur); g.restore();
  const y0 = y - (lines.length - 1) * lh / 2;
  const boxes = [];
  lines.forEach((L, i) => { text(L, x, y0 + i * lh, o); });
  // one registry entry for the whole block (the check wants the full text in one piece)
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = o.font; const w = Math.max(...lines.map(L => g.measureText(L).width)); g.restore();
  const size = parseFloat(o.font.match(/(\d+(?:\.\d+)?)px/)[1]), z = zoom(), [sx, sy] = tx(x, y0), al = o.align || 'center';
  const x0 = al === 'center' ? sx - w * z / 2 : al === 'left' ? sx : sx - w * z;
  REG.push({ id, text: str, x0: Math.round(x0), y0: Math.round(sy - size * z * .55), x1: Math.round(x0 + w * z), y1: Math.round(sy + ((lines.length - 1) * lh + size * .45) * z), pass: !!o.pass });
  return lines.length;
}

// ——— small monitor on a desk (flat screen, ink chart) ———
function monitor(x, y, w, h, W, seed, { chart = true, lw = 5 } = {}) {
  shape(rr(x, y, w, h, Math.min(10, w * .1)), { fill: W.bezel, lw });
  shape(rr(x + w * .08, y + h * .1, w * .84, h * .72, Math.min(6, w * .06)), { fill: W.screen, lw: lw * .7, shade: () => fillOnly(rect(x + w * .6, y, w * .5, h), W.screenS, { boil: .3 }) });
  if (chart && w > 40) {
    const pts = []; let v = .5;
    for (let i = 0; i <= 6; i++) { v = clamp(v + (hash(seed * 7.1 + i) - .5) * .5, .1, .9); pts.push([x + w * (.14 + .72 * i / 6), y + h * (.15 + .62 * (1 - v))]); }
    stroke(pts, Math.max(2.5, lw * .6), { line: W.chart });
  }
  shape(rect(x + w * .42, y + h, w * .16, h * .16), { fill: W.bezel, lw: lw * .7 });
}
// simple seated trader seen at a distance: head + shoulders (back = turned toward the wall screen)
function smallTrader(x, y, k, W, i, { back = false, bob = 0, pop: up = 0 } = {}) {
  const hc = W.hair[i % 4], sc = W.shirt[(i + 1) % 4], skin = ['#f2c4a2', '#c48a64', '#8a5a3c', '#e8b48c'][i % 4];
  push(); translate(x, y - up * 40 * k + bob); scale(k);
  shape(spline([[-46, 30], [-40, -20], [-14, -36], [14, -36], [40, -20], [46, 30]]), { fill: sc, lw: 6 });
  shape(ell(0, -66, 30, 32, 24), { fill: back ? hc : skin, lw: 6, shade: back ? null : () => fillOnly(spline([[-34, -70], [-30, -100], [30, -100], [34, -70], [10, -86], [-10, -86]]), hc, { boil: .3 }) });
  if (!back) { dot(-9, -64, 3.4); dot(9, -64, 3.4); }
  pop();
}

// ——— the wide trading floor ———
// o: { big: 'index' | 'nova', back: traders turned to the wall screen, door: draw the entrance at the bottom, t }
export function floorScene(W, t, o = {}) {
  const X0 = -500, X1 = 1580;
  fillOnly(rect(X0, -400, X1 - X0, 700), W.ceil, { boil: 0 });
  for (const lx of [80, 420, 760]) { shape(rr(lx, 120, 260, 34, 8), { fill: W.lamp, lw: 6 }); stroke([[lx + 30, 90], [lx + 30, 120]], 4); stroke([[lx + 230, 90], [lx + 230, 120]], 4); }
  fillOnly(rect(X0, 270, X1 - X0, 560), W.wall, { boil: 0 });
  for (let x = -480; x < 1600; x += 180) stroke([[x, 270], [x, 830]], 4, { line: W.wallB });
  stroke([[X0, 270], [X1, 270]], 6);
  // windows (flat sky bands + city silhouettes + blinds)
  for (const [wx, ww] of [[-430, 520], [990, 520]]) {
    shape(rect(wx, 330, ww, 420), { fill: W.sky[0], lw: 7, shade: () => {
      for (let k = 1; k < 3; k++) fillOnly(rect(wx, 330 + k * 140, ww, 140), W.sky[k], { boil: 0 });
      for (let i = 0; i < 7; i++) { const bx = wx + i * ww / 7, bh = 80 + hash(i * 3.3 + wx) * 180; fillOnly(rect(bx, 750 - bh, ww / 7 - 6, bh), W.city, { boil: .3 }); }
      for (let y = 350; y < 750; y += 34) fillOnly(rect(wx, y, ww, 6), 'rgba(27,20,34,.22)', { boil: 0 });
    } });
  }
  // the big wall screen
  shape(rr(220, 320, 640, 440, 16), { fill: W.bezel, lw: 8 });
  shape(rr(248, 346, 584, 380, 10), { fill: W.screen, lw: 6, shade: () => {
    if (o.big === 'nova') {
      say('wallName', 'NOVATECH', 540, 420, { font: '800 64px "Baloo 2"', fill: INK });
      say('wallPrice', eur('52,00 €'), 540, 545, { font: '800 150px "Baloo 2"', fill: INK });
      say('wallPct', eur('+8 %'), 540, 670, { font: '800 74px "Baloo 2"', fill: W.chart });
    } else {
      const pts = []; for (let i = 0; i <= 12; i++) pts.push([280 + i * 43, 640 - 140 * vnoise(i * .7 + 3) - i * 6]);
      stroke(pts, 7, { line: W.chart });
      text('INDICE', 540, 400, { font: '800 44px "Baloo 2"', fill: INK });
    }
  } });
  // floor + perspective stripes
  fillOnly(rect(X0, 830, X1 - X0, 1600), W.floor, { boil: 0 });
  stroke([[X0, 830], [X1, 830]], 6);
  for (let k = 1; k < 9; k++) { const y = 830 + k * k * 15; fillOnly(rect(X0, y, X1 - X0, 6 + k), W.floorB, { boil: 0 }); }
  // rows of desks: far → near
  const rows = [[900, .42], [1000, .52], [1135, .66], [1310, .84], [1530, 1.06]];
  rows.forEach(([y, k], r) => {
    const aisle = 80 * k, unit = 230 * k;
    for (const side of [-1, 1]) {
      for (let j = 0; j < 9; j++) {
        const cx = 540 + side * (aisle + unit * (j + .5));
        if (cx < X0 - 100 || cx > X1 + 100) continue;
        const id = r * 20 + j * 2 + (side > 0 ? 1 : 0);
        if (hash(id * 1.7) > (o.empty ? .93 : .18)) smallTrader(cx, y - 40 * k, k, W, id, { back: o.back, bob: o.back ? Math.sin(t * 7 + id) * 3 * k : 0, pop: o.back ? .3 : 0 });
        monitor(cx - unit * .42, y - 92 * k, unit * .38, 70 * k, W, id, { lw: Math.max(3.5, 6 * k) });
        monitor(cx + unit * .02, y - 92 * k, unit * .38, 70 * k, W, id + .5, { lw: Math.max(3.5, 6 * k) });
        shape(rect(cx - unit * .48, y, unit * .96, 26 * k), { fill: W.desk, lw: Math.max(3.5, 6 * k) });
        shape(rect(cx - unit * .48, y + 26 * k, unit * .96, 70 * k), { fill: W.deskF, lw: Math.max(3.5, 6 * k) });
        if (o.ring && hash(id * 3.1) > .55) { const on = Math.floor(t * 12 + id) % 4 < 2; if (on) for (const s of [-1, 1]) stroke(arc(cx + unit * .3, y - 20 * k, 30 * k, 30 * k, s > 0 ? -.6 : Math.PI - .6, s > 0 ? .6 : Math.PI + .6, 6), Math.max(3, 5 * k)); }
      }
    }
  });
  // the entrance: a door frame at the bottom with the corridor light
  if (o.door) {
    shape(rect(300, 1460, 480, 640), { fill: W.lamp, lw: 9 });
    shape(rect(260, 1420, 560, 50), { fill: W.bezel, lw: 8 });
    fillOnly(rect(300, 1470, 480, 60), W.sky[1], { boil: 0 });
  }
}

// ——— Karim's desk: background wall, window, out-of-focus floor, the desk and the two monitors ———
export function deskScene(W, t, o = {}) {
  const X0 = -400, X1 = 1500;
  fillOnly(rect(X0, -300, X1 - X0, 2600), W.wall, { boil: 0 });
  // window band with blinds at the top
  shape(rect(-200, 120, 1500, 420), { fill: W.sky[0], lw: 7, shade: () => {
    for (let k = 1; k < 3; k++) fillOnly(rect(-200, 120 + k * 140, 1500, 140), W.sky[k], { boil: 0 });
    for (let i = 0; i < 10; i++) { const bh = 90 + hash(i * 7.7) * 170; fillOnly(rect(-200 + i * 150, 540 - bh, 140, bh), W.city, { boil: .3 }); }
    for (let y = 140; y < 540; y += 36) fillOnly(rect(-200, y, 1500, 6), 'rgba(27,20,34,.22)', { boil: 0 });
  } });
  stroke([[X0, 560], [X1, 560]], 6);
  // far row of desks (simple shapes, thinner line)
  for (let j = 0; j < 9; j++) {
    const cx = -260 + j * 200;
    smallTrader(cx + 40, 720, .7, W, j + 3, { back: o.back });
    monitor(cx - 30, 660, 90, 66, W, j * 3.3, { lw: 4.5 });
    monitor(cx + 70, 660, 90, 66, W, j * 4.1, { lw: 4.5 });
  }
  fillOnly(rect(X0, 760, X1 - X0, 60), W.desk, { boil: 0 }); stroke([[X0, 760], [X1, 760]], 5);
  fillOnly(rect(X0, 820, X1 - X0, 1600), W.floor, { boil: 0 }); stroke([[X0, 820], [X1, 820]], 5);
}
// the near desk (drawn after the characters): desk top + front + Inès's portrait monitor (left) + Karim's monitor (right)
export function deskFront(W, t, o = {}) {
  const top = o.top ?? 1380;
  // Karim's monitor (right, half out of frame)
  shape(rr(900, top - 470, 360, 420, 16), { fill: W.bezel, lw: 8 });
  shape(rr(930, top - 440, 300, 330, 10), { fill: W.screen, lw: 6, shade: () => { const pts = []; for (let i = 0; i <= 8; i++) pts.push([950 + i * 32, top - 200 - 120 * vnoise(i * .9 + 1)]); stroke(pts, 7, { line: W.chart }); } });
  shape(rect(1040, top - 50, 80, 50), { fill: W.bezel, lw: 6 });
  // Inès's monitor (left), pivoted upright
  shape(rr(-120, top - 560, 330, 520, 16), { fill: W.bezel, lw: 8 });
  shape(rr(-92, top - 530, 274, 440, 10), { fill: W.screen, lw: 6, shade: () => { if (o.on) text(eur('10 000 €'), 45, top - 330, { font: '800 46px "Baloo 2"', fill: INK }); } });
  shape(rect(10, top - 40, 70, 40), { fill: W.bezel, lw: 6 });
  // desk
  shape(rect(-300, top, 1700, 60), { fill: W.desk, lw: 8, shade: () => fillOnly(rect(-300, top + 34, 1700, 30), W.deskS, { boil: .3 }) });
  shape(rect(-300, top + 60, 1700, 900), { fill: W.deskF, lw: 8 });
  // keyboard + mug on the desk top
  shape(rr(560, top - 22, 260, 34, 6), { fill: W.bezel, lw: 6 });
}

// ——— a portrait monitor filling a rect (inserts): mode 'counter' | 'quote' | 'order' ———
export function bigScreen(W, x, y, w, h, mode, o = {}) {
  shape(rr(x - 40, y - 40, w + 80, h + 80, 30), { fill: W.bezel, lw: 9 });
  shape(rr(x, y, w, h, 18), { fill: W.screen, lw: 7, shade: () => {
    fillOnly(rect(x + w * .78, y - 20, w * .3, h + 40), W.screenS, { boil: .3 });
    if (mode === 'counter' && o.on) {
      say('counterLabel', 'COMPTE D’ENTRAÎNEMENT', x + w / 2, y + h * .34, { font: '800 50px "Baloo 2"', fill: INK, pass: true });
      stroke([[x + w * .2, y + h * .38], [x + w * .8, y + h * .38]], 6);
      say('counter', eur('10 000 €'), x + w / 2, y + h * .52, { font: '800 170px "Baloo 2"', fill: INK });
    }
    if (mode === 'quote') {
      shape(rr(x + 40, y + 40, 220, 64, 14), { fill: W.chip, lw: 5 });
      text(o.status || 'OUVERT', x + 150, y + 74, { font: '800 40px "Baloo 2"', fill: INK });
      const ps = Math.round(Math.min(200, w * .25)), ns = Math.round(Math.min(96, w * .12));
      say('qName', 'NOVATECH', x + 50, y + 210, { font: `800 ${ns}px "Baloo 2"`, fill: INK, align: 'left' });
      say('qPrice' + (o.price || ''), eur(o.price || '48,00 €'), x + 50, y + 210 + ps * .95, { font: `800 ${ps}px "Baloo 2"`, fill: INK, align: 'left' });
      if (o.up) { const ax = x + w - 90, ay = y + 200; shape([[ax - 46, ay + 40], [ax, ay - 46], [ax + 46, ay + 40]], { fill: W.chart, lw: 7 }); }
      // chart
      const cx = x + 50, cy = y + 520, cw = w - 100, ch = h - 620;
      shape(rect(cx, cy, cw, ch), { fill: W.chip, lw: 6 });
      for (let k = 1; k < 4; k++) stroke([[cx, cy + ch * k / 4], [cx + cw, cy + ch * k / 4]], 3, { line: W.screenS });
      const S_ = o.series || [.3, .3];
      const pts = S_.map((v, i) => [cx + 10 + (cw - 20) * i / (S_.length - 1), cy + ch - 10 - (ch - 20) * v]);
      stroke(pts, 9, { line: W.chart });
      const L = pts[pts.length - 1]; shape(ell(L[0], L[1], 14, 14, 16), { fill: W.chart, lw: 5 });
    }
    if (mode === 'order') {
      say('orderTitle', 'ORDRE · NOVATECH', x + w / 2, y + 150, { font: '800 64px "Baloo 2"', fill: INK, pass: true });
      shape(rr(x + 60, y + 300, w - 120, 300, 40), { fill: W.btn, lw: 9, shade: () => fillOnly(rect(x + 60, y + 520, w - 120, 90), 'rgba(27,20,34,.18)', { boil: .3 }) });
      say('buy', 'ACHETER', x + w / 2, y + 455, { font: '800 150px "Baloo 2"', fill: W.btnTxt, outlineW: 0 });
      shape(rr(x + 60, y + 680, w - 120, 200, 40), { fill: W.chip, lw: 7 });
      text('VENDRE', x + w / 2, y + 782, { font: '800 100px "Baloo 2"', fill: 'rgba(27,20,34,.45)' });
    }
  } });
}

// ——— the phone on the desk, seen from above ———
export function phoneScene(W, t, o = {}) {
  fillOnly(rect(-600, -400, 2300, 2800), W.desk, { boil: 0 });
  for (let k = 0; k < 7; k++) fillOnly(rect(-600, 200 + k * 260, 2300, 10), W.deskS, { boil: 0 });
  // keyboard edge at the top, a pen, a sticky note
  shape(rr(-100, -120, 1300, 300, 30), { fill: W.bezel, lw: 8, shade: () => { for (let i = 0; i < 14; i++) for (let j = 0; j < 3; j++) fillOnly(rr(-60 + i * 90, -80 + j * 80, 74, 62, 8), W.wallL, { boil: .3 }); } });
  push(); translate(880, 1500); rotate(.5); shape(rr(-12, -150, 24, 300, 10), { fill: '#e8392b', lw: 6 }); pop();
  shape(rr(40, 1480, 200, 200, 8), { fill: W.paper, lw: 6 });
  // phone
  const hop = o.hop || 0, sq = o.sq || 1, jit = o.jit || [0, 0];
  push(); translate(540 + jit[0], 960 - hop + jit[1]); scale(1 / Math.sqrt(sq), sq); rotate(o.rot || 0);
  shape(rr(-330, -620, 660, 1240, 80), { fill: '#1e1c26', lw: 9 });
  shape(rr(-298, -588, 596, 1176, 60), { fill: o.wake ? W.wallL : '#2a2834', lw: 6, shade: () => {
    if (o.wake && o.card > 0) {
      const cy = -300 + (1 - Math.min(1, o.card)) * -80;
      shape(rr(-268, cy - 200, 536, 470, 40), { fill: '#fbf8f2', lw: 7 });
      shape(rr(-240, cy - 172, 86, 86, 22), { fill: '#2bb673', lw: 5, shade: () => { fillOnly(ell(-197, cy - 132, 26, 21, 18), '#ffffff', { boil: .3 }); } });
      say('samiName', 'Sami', -130, cy - 126, { font: '800 56px "Baloo 2"', fill: INK, align: 'left' });
      text('maintenant', 240, -300 + (1 - Math.min(1, o.card)) * -80 - 126, { font: '700 34px "Baloo 2"', fill: '#6a6880', align: 'right' });
      const n = sayWrapped('sami', eur(o.msg), -240, cy + 40, 470, 64, { font: '800 52px "Baloo 2"', fill: INK, align: 'left' });
      rocketIcon(170, cy + 40 + (n - 1) * 32 + 20, 1.25);
    }
    if (o.glint != null) { const gx = -500 + o.glint * 1100; fillOnly([[gx, -600], [gx + 110, -600], [gx - 190, 600], [gx - 300, 600]], 'rgba(255,255,255,.12)', { boil: 0 }); }
  } });
  dot(0, -560, 9, '#0c0b10');
  pop();
  // buzz marks around the phone
  if (o.buzz) for (const s of [-1, 1]) for (let k = 0; k < 3; k++) stroke([[540 + s * (380 + k * 26), 760 + k * 160], [540 + s * (420 + k * 26), 720 + k * 160]], 7);
}

// ——— the explainer card: « Une action = … » with a small illustration (a building cut into tiles, one tile, hands reaching) ———
export function explainCard(W, t, t0, x, y, w, h, str) {
  const u = clamp((t - t0) / .22), s = u < 1 ? 1 + (Math.sin(u * Math.PI) * .12) - (1 - u) * .4 : 1;
  if (t < t0) return;
  push(); translate(x + w / 2, y + h / 2); scale(s); translate(-w / 2, -h / 2);
  shape(rr(0, 0, w, h, 34), { fill: W.paper, lw: 8 });
  // illustration (left column, x 30–270): the company as a building cut into tiles; one tile pops out (one share),
  // hands reach for it, a little arrow rises (more demand, higher price)
  const bx = 60, by = 170, k = (t - t0);
  shape(rect(bx, by, 150, 200), { fill: W.wallL, lw: 6, shade: () => { for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) if (!(i === 1 && j === 0)) fillOnly(rect(bx + 12 + i * 44, by + 14 + j * 60, 36, 50), W.screen, { boil: .3 }); } });
  text('NOVATECH', bx + 75, by + 226, { font: '800 28px "Baloo 2"', fill: INK });
  const sl = eo(clamp((k - .6) / .5)), tx_ = bx + 56, ty_ = by + 14 - sl * 100;
  shape(rect(tx_, ty_, 36, 50), { fill: W.screen, lw: 5 });
  const hk = eo(clamp((k - 3.2) / .5));
  if (hk > 0) for (const [a, c] of [[Math.PI * .95, '#f2c4a2'], [Math.PI * 1.5, '#c48a64'], [Math.PI * .05, '#8a5a3c']]) { const d = 110 - hk * 52; hand(tx_ + 18 + Math.cos(a) * d, ty_ + 25 + Math.sin(a) * d * .7, a + Math.PI, 13, c); }
  const ar = clamp((k - 4.2) / .5);
  if (ar > 0) { const ax = bx + 196, ay = by - 20 - ar * 40; shape([[ax - 18, ay + 10], [ax, ay - 16], [ax + 18, ay + 10]], { fill: W.chart, lw: 5 }); stroke([[ax, ay], [ax, ay + 44]], 7, { line: W.chart }); }
  sayWrapped('bubble', str, 300, h / 2, w - 340, 60, { font: '800 46px "Baloo 2"', fill: INK, align: 'left' });
  pop();
}

// ——— icons that replace emoji ———
export function rocketIcon(x, y, s = 1, ang = -.6) {
  push(); translate(x, y); rotate(ang); scale(s);
  shape(spline([[0, -40], [14, -18], [14, 18], [-14, 18], [-14, -18]]), { fill: '#fbf8f2', lw: 5, shade: () => fillOnly(rect(4, -50, 20, 80), '#d8d2c4', { boil: .2 }) });
  shape(spline([[0, -40], [10, -26], [-10, -26]]), { fill: '#e8392b', lw: 4 });
  shape(ell(0, -8, 6, 6, 12), { fill: '#5ad8ff', lw: 3.5 });
  shape([[-14, 4], [-26, 22], [-14, 18]], { fill: '#e8392b', lw: 4 }); shape([[14, 4], [26, 22], [14, 18]], { fill: '#e8392b', lw: 4 });
  shape(spline([[-8, 20], [8, 20], [0, 42]]), { fill: '#ffd23f', lw: 4 });
  pop();
}
export function handDownIcon(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(rr(-22, -60, 44, 40, 8), { fill: CP.blazer, lw: 5 });
  hand(0, -6, Math.PI / 2, 22, CP.skin, { kind: 'point', lw: 5 });
  pop();
}

// ——— the portals (the only thing that glows): lumpy rim, spiral arms, pale core, orbiting sparks ———
export function portal(cx, cy, r, t, { open = 1, spin = 1, letter = '' } = {}) {
  if (open <= .001) return;
  const R = r * open;
  push(); translate(cx, cy);
  fillOnly(ell(0, 0, R * 1.5, R * 1.5, 48), 'rgba(111,247,255,.13)', { boil: .6 });
  fillOnly(ell(0, 0, R * 1.24, R * 1.24, 48), 'rgba(111,247,255,.18)', { boil: .6 });
  const rim = []; const N = 22;
  for (let i = 0; i < N; i++) { const a = i / N * TAU, k = 1 + .08 * (vnoise(i * 1.9 + t * 3 + cx) - .5) * 2 + .04 * Math.sin(a * 6 + t * 7); rim.push([Math.cos(a) * R * k, Math.sin(a) * R * k]); }
  shape(spline(rim), {
    fill: '#18a9c2', lw: 8, shade: () => {
      fillOnly(ell(0, 0, R * .9, R * .9, 40), '#2fd3e6', { boil: .3 });
      for (let k = 0; k < 5; k++) {
        const p1 = [], p2 = [];
        for (let j = 0; j <= 22; j++) { const u = j / 22, rr_ = R * (1 - u) * .95, a = k / 5 * TAU + u * 3.4 + t * 2.4 * spin; p1.push([Math.cos(a) * rr_, Math.sin(a) * rr_]); const a2 = a + .55 * (1 - u * .7); p2.push([Math.cos(a2) * rr_, Math.sin(a2) * rr_]); }
        fillOnly([...p1, ...p2.reverse()], k % 2 ? GLOW : '#0f8fa8', { boil: .4 });
      }
      fillOnly(ell(0, 0, R * .42, R * .42, 28), '#e8feff', { boil: .5 });
    }
  });
  for (let i = 0; i < 10; i++) { const a = hash(i + cx) * TAU + t * (1.4 + hash(i + 4) * 2), d = R * (1.06 + .22 * ((t * .8 + hash(i + 9)) % 1)); dot(Math.cos(a) * d, Math.sin(a) * d, 4 + hash(i + 2) * 4, i % 3 ? GLOW : '#ffffff'); }
  if (letter && open > .5) say('portal' + letter, letter, 0, 6, { font: `400 ${Math.round(R * .62)}px Bungee`, fill: INK });
  pop();
}
