// screens3.js — Reel 3 screens (flat style). Every word drawn here is read aloud.
import { clamp, lerp, hash, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, dot, text } from './toon.js';
import { say, sayWrapped } from './worlds.js';
import { eur } from './story.js';

export const RED = '#d0303a';
function frameScreen(W, x, y, w, h, inner) {
  shape(rr(x - 40, y - 40, w + 80, h + 80, 30), { fill: W.bezel, lw: 9 });
  shape(rr(x, y, w, h, 18), { fill: W.screen, lw: 7, shade: () => { fillOnly(rect(x + w * .78, y - 20, w * .3, h + 40), W.screenS, { boil: .3 }); inner(); } });
}
const popS = s => s < 1 ? 1 + Math.sin(s * Math.PI) * .12 - (1 - s) * .45 : 1;
// 14h00: the results card, then the price sliding 45 → 44 → 43 (each price read aloud on its tick)
export function resultsScreen(W, x, y, w, h, t, T, TXT) {
  frameScreen(W, x, y, w, h, () => {
    const k = T.ticks.filter(a => t >= a).length;
    // chart: flat, then a step down on each tick
    const pts = []; for (let i = 0; i <= 20; i++) { const u = i / 20; let v = .66 + .03 * Math.sin(i * 1.4); for (let j = 0; j < k; j++) if (u > .55 + j * .13) v -= .12 * eo(clamp((t - T.ticks[j]) / .4)); pts.push([x + 60 + (w - 120) * u, y + 560 + 380 * (1 - v)]); }
    shape(rect(x + 50, y + 520, w - 100, 440), { fill: W.chip, lw: 6 });
    stroke(pts, 10, { line: k ? RED : INK });
    if (k > 0) {
      say('tick' + k, eur(TXT.ticks[k - 1]), x + 50, y + 300, { font: '800 200px "Baloo 2"', fill: RED, align: 'left' });
      const ax = x + w - 80, ay = y + 300; shape([[ax - 40, ay - 36], [ax, ay + 42], [ax + 40, ay - 36]], { fill: RED, lw: 7 });
    }
    if (t >= T.card && k === 0) {
      push(); translate(x + w / 2, y + h / 2); scale(popS(clamp((t - T.card) / .2))); translate(-(x + w / 2), -(y + h / 2));
      shape(rr(x + 30, y + 120, w - 60, 760, 40), { fill: '#fbf8f2', lw: 9 });
      shape(rect(x + 30, y + 120, w - 60, 150), { fill: W.bezel, lw: 7 });
      sayWrapped('resHead', TXT.results[0], x + w / 2, y + 195, w - 120, 54, { font: '800 56px "Baloo 2"', fill: '#ffffff' });
      sayWrapped('resText', eur(TXT.results[1]), x + w / 2, y + 560, w - 150, 110, { font: '800 100px "Baloo 2"', fill: INK });
      pop();
    }
  });
}
// a single big price (no name: only the price is read)
export function priceScreen(W, x, y, w, h, value, { col = INK, id = 'price', label = '', on = 1 } = {}) {
  frameScreen(W, x, y, w, h, () => {
    if (on <= 0) return;
    push(); translate(x + w / 2, y + h / 2); scale(on); translate(-(x + w / 2), -(y + h / 2));
    if (label) say(id + 'L', eur(label), x + w / 2, y + h * .3, { font: '800 90px "Baloo 2"', fill: INK });
    say(id, eur(value), x + w / 2, y + h * (label ? .62 : .5), { font: `800 ${Math.round(Math.min(200, w * .22))}px "Baloo 2"`, fill: col });
    pop();
  });
}
// the stop-loss notification and the execution price
export function stopScreen(W, x, y, w, h, t, t0) {
  frameScreen(W, x, y, w, h, () => {
    const s = clamp((t - t0) / .22); if (s <= 0) return;
    push(); translate(x + w / 2, y + h / 2); scale(popS(s)); translate(-(x + w / 2), -(y + h / 2));
    shape(rr(x + 40, y + 140, w - 80, 640, 44), { fill: '#fbf8f2', lw: 9 });
    // a little bell
    shape(spline([[x + w / 2 - 50, y + 300], [x + w / 2 - 40, y + 220], [x + w / 2, y + 200], [x + w / 2 + 40, y + 220], [x + w / 2 + 50, y + 300]]), { fill: '#ffd23f', lw: 6 });
    shape(ell(x + w / 2, y + 310, 16, 12, 12), { fill: '#ffd23f', lw: 5 });
    say('stop', 'Stop-loss déclenché', x + w / 2, y + 420, { font: '800 76px "Baloo 2"', fill: INK });
    say('stopPrice', eur('42,60 €'), x + w / 2, y + 610, { font: '800 190px "Baloo 2"', fill: RED });
    pop();
  });
}
// the phone with Sami's screenshot
export function coolIcon(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(ell(0, 0, 30, 30, 24), { fill: '#ffd23f', lw: 5 });
  shape(rr(-26, -12, 22, 14, 5), { fill: '#1b1422', lw: 3 }); shape(rr(4, -12, 22, 14, 5), { fill: '#1b1422', lw: 3 }); stroke([[-4, -6], [4, -6]], 3);
  stroke(arc(0, 6, 14, 10, Math.PI * .15, Math.PI * .85, 8), 4);
  pop();
}
export function phone3(W, t, o = {}) {
  fillOnly(rect(-600, -400, 2300, 2800), W.desk, { boil: 0 });
  for (let k = 0; k < 7; k++) fillOnly(rect(-600, 200 + k * 260, 2300, 10), W.deskS, { boil: 0 });
  const jit = o.jit || [0, 0];
  push(); translate(540 + jit[0], 960 - (o.hop || 0) + jit[1]); scale(1 / Math.sqrt(o.sq || 1), o.sq || 1); rotate(-.03);
  shape(rr(-330, -620, 660, 1240, 80), { fill: '#1e1c26', lw: 9 });
  shape(rr(-298, -588, 596, 1176, 60), { fill: W.wallL, lw: 6, shade: () => {
    if (o.card > 0) {
      const cy = -300 + (1 - Math.min(1, o.card)) * -80;
      shape(rr(-268, cy - 200, 536, 560, 40), { fill: '#fbf8f2', lw: 7 });
      shape(rr(-240, cy - 172, 86, 86, 22), { fill: '#2bb673', lw: 5, shade: () => fillOnly(ell(-197, cy - 132, 26, 21, 18), '#ffffff', { boil: .3 }) });
      say('samiName', 'Sami', -130, cy - 126, { font: '800 56px "Baloo 2"', fill: INK, align: 'left' });
      const n = sayWrapped('sami', eur(o.msg), -240, cy + 90, 470, 66, { font: '800 56px "Baloo 2"', fill: INK, align: 'left' });
      coolIcon(190, cy + 90 + (n - 1) * 33 + 40, 1.6);
    }
  } });
  dot(0, -560, 9, '#0c0b10');
  pop();
  if (o.buzz) for (const s of [-1, 1]) for (let k = 0; k < 3; k++) stroke([[540 + s * (380 + k * 26), 760 + k * 160], [540 + s * (420 + k * 26), 720 + k * 160]], 7);
}
// AERIS: name, the kind of company, the price, a little plane
export function planeIcon(x, y, s = 1) {
  push(); translate(x, y); rotate(-.35); scale(s);
  shape(spline([[-80, 0], [-60, -14], [70, -14], [92, 0], [70, 14], [-60, 14]]), { fill: '#fbf8f2', lw: 6 });
  shape([[-10, -10], [-40, -70], [-20, -70], [30, -10]], { fill: '#2d4bd6', lw: 5 }); shape([[-10, 10], [-40, 70], [-20, 70], [30, 10]], { fill: '#2d4bd6', lw: 5 });
  shape([[-70, -6], [-92, -40], [-78, -40], [-56, -6]], { fill: '#ff5a5f', lw: 4 });
  pop();
}
export function aerisScreen(W, x, y, w, h, TXT) {
  frameScreen(W, x, y, w, h, () => {
    planeIcon(x + w - 170, y + 180, 1.3);
    say('aerisName', TXT.aeris[0], x + 50, y + 200, { font: '800 120px "Baloo 2"', fill: INK, align: 'left' });
    say('aerisKind', TXT.aeris[1], x + 50, y + 320, { font: '800 64px "Baloo 2"', fill: INK, align: 'left' });
    stroke([[x + 50, y + 400], [x + w - 50, y + 400]], 6);
    say('aerisPrice', eur(TXT.aeris[2]), x + w / 2, y + 650, { font: '800 210px "Baloo 2"', fill: INK });
  });
}
// a mug of coffee (the sleepless night)
export function mug(x, y, s = 1, steam = 0) {
  push(); translate(x, y); scale(s);
  shape(spline([[30, -22], [58, -20], [60, 10], [30, 16]], false).concat([[30, 8], [48, 6], [48, -12], [30, -12]]), { fill: '#f6efdc', lw: 6 });
  shape(rr(-32, -38, 64, 72, 10), { fill: '#f6efdc', lw: 6, shade: () => fillOnly(rect(12, -40, 30, 80), '#e2d6b8', { boil: .3 }) });
  shape(ell(0, -38, 32, 8, 20), { fill: '#5a3a26', lw: 5 });
  for (let k = 0; k < 2; k++) { const ph = (steam + k * .5) % 1, y0 = -54 - ph * 40, x0 = -10 + k * 22; stroke(spline([[x0, y0], [x0 + 8, y0 - 14], [x0 - 4, y0 - 28]], false), 4, { line: `rgba(255,255,255,${.7 * (1 - ph)})` }); }
  pop();
}
