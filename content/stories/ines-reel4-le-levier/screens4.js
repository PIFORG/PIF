// screens4.js — Reel 4 scenes and screens (flat style). Every word drawn here is read aloud.
import { clamp, lerp, hash, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, dot, text } from './toon.js';
import { say, sayWrapped } from './worlds.js';
import { planeIcon } from './screens3.js';
import { eur } from './story.js';

export const RED = '#d0303a';
function frameScreen(W, x, y, w, h, inner) {
  shape(rr(x - 40, y - 40, w + 80, h + 80, 30), { fill: W.bezel, lw: 9 });
  shape(rr(x, y, w, h, 18), { fill: W.screen, lw: 7, shade: () => { fillOnly(rect(x + w * .78, y - 20, w * .3, h + 40), W.screenS, { boil: .3 }); inner(); } });
}
const popS = s => s < 1 ? 1 + Math.sin(s * Math.PI) * .12 - (1 - s) * .45 : 1;
// 11h00 on the tarmac: a plane, the kerosene truck, a barrel of oil in flames with a price arrow going up
export function oilScene(W, t) {
  const bands = W.sky; for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 420, 1700, 430), bands[k], { boil: 0 });
  for (let i = 0; i < 9; i++) { const bh = 140 + hash(i * 3.7) * 260; fillOnly(rect(-120 + i * 150, 960 - bh, 140, bh), W.city, { boil: .3 }); }
  shape(rect(-300, 960, 1700, 1300), { fill: '#8d97ad', lw: 7 });
  for (let i = 0; i < 6; i++) fillOnly(rect(-200 + i * 260, 1180, 150, 18), '#fff1d6', { boil: .3 });
  // the plane (big, nose to the left)
  push(); translate(600, 860); scale(1.0);
  shape(spline([[-420, 20], [-380, -40], [300, -50], [380, -20], [400, 30], [300, 60], [-380, 60]]), { fill: '#fbf8f2', lw: 8 });
  shape([[60, -40], [180, -40], [260, -190], [210, -190]], { fill: W.wallL, lw: 7 });
  shape([[-40, 20], [140, 20], [40, 190], [-30, 190]], { fill: W.wallL, lw: 7 });
  for (let i = 0; i < 8; i++) shape(ell(-300 + i * 62, -8, 14, 16, 12), { fill: W.wallL, lw: 4 });
  shape(rr(-30, 120, 90, 46, 20), { fill: '#d6cdb0', lw: 6 });
  pop();
  // the kerosene truck and its hose
  push(); translate(260, 1380);
  shape(rr(-200, -170, 300, 170, 30), { fill: '#ffd23f', lw: 8 }); shape(rr(100, -130, 130, 130, 20), { fill: '#ff5a5f', lw: 8 });
  shape(ell(-120, 10, 46, 46, 20), { fill: '#1b1422', lw: 6 }); shape(ell(150, 10, 46, 46, 20), { fill: '#1b1422', lw: 6 });
  stroke(spline([[-60, -170], [20, -330], [240, -420], [330, -480]], false), 14, { line: '#1b1422' });
  pop();
  // the barrel in flames, price arrow up
  const fl = Math.floor(t * 12) % 3;
  push(); translate(820, 1420);
  for (let k = 0; k < 3; k++) { const s = [1, .7, .45][k], c = ['#ff5a5f', '#ff9a3c', '#ffd23f'][k]; shape(spline([[-70 * s, 0], [-50 * s, -100 * s - fl * 6], [0, -170 * s - (2 - fl) * 8], [50 * s, -100 * s - fl * 5], [70 * s, 0]]), { fill: c, lw: 6 }); }
  shape(rr(-90, -10, 180, 220, 20), { fill: '#2b2d40', lw: 8, shade: () => { fillOnly(rect(-100, 50, 200, 16), '#50546e', { boil: .2 }); fillOnly(rect(-100, 130, 200, 16), '#50546e', { boil: .2 }); } });
  const ay = -260 - eo(clamp((t % 2) / .6)) * 30;
  shape([[130, ay + 70], [190, ay - 20], [250, ay + 70]], { fill: RED, lw: 7 }); stroke([[190, ay + 40], [190, ay + 170]], 16, { line: RED });
  pop();
}
// AERIS: the price falls from 20 to 18 (−10 %)
export function dropScreen(W, x, y, w, h, t, T, TXT) {
  frameScreen(W, x, y, w, h, () => {
    planeIcon(x + w - 170, y + 180, 1.3);
    say('aerisName', TXT.drop[0], x + 50, y + 200, { font: '800 120px "Baloo 2"', fill: INK, align: 'left' });
    const u = eo(clamp((t - T.fall[0]) / (T.fall[1] - T.fall[0])));
    const pts = []; for (let i = 0; i <= 20; i++) { const v = i / 20 < .6 ? .7 + .03 * Math.sin(i) : .7 - u * .45 * (i / 20 - .6) / .4; pts.push([x + 60 + (w - 120) * i / 20, y + 640 + 300 * (1 - v)]); }
    shape(rect(x + 50, y + 600, w - 100, 340), { fill: W.chip, lw: 6 });
    stroke(pts, 10, { line: u > 0 ? RED : INK });
    if (t >= T.fall[1]) {
      say('drop', eur(TXT.drop[2]), x + 50, y + 420, { font: '800 200px "Baloo 2"', fill: RED, align: 'left' });
      say('pct', eur(TXT.drop[1]), x + 50, y + 530, { font: '800 76px "Baloo 2"', fill: RED, align: 'left' });
    } else text(eur((20 - 2 * u).toFixed(2).replace('.', ',') + ' €'), x + 50, y + 420, { font: '800 200px "Baloo 2"', fill: u > 0 ? RED : INK, align: 'left' });
  });
}
// a line + one big result
export function resultScreen(W, x, y, w, h, line, value, { id = 'res', on = 1, col = RED } = {}) {
  frameScreen(W, x, y, w, h, () => {
    say(id + 'L', eur(line), x + w / 2, y + h * .24, { font: '800 62px "Baloo 2"', fill: INK });
    stroke([[x + 70, y + h * .36], [x + w - 70, y + h * .36]], 6);
    if (on > 0) { push(); translate(x + w / 2, y + h * .66); scale(on); say(id, eur(value), 0, 0, { font: '800 190px "Baloo 2"', fill: col }); pop(); }
  });
}
// the forced close notification
export function closedScreen(W, x, y, w, h, t, t0, txt) {
  frameScreen(W, x, y, w, h, () => {
    const s = clamp((t - t0) / .22); if (s <= 0) return;
    push(); translate(x + w / 2, y + h / 2); scale(popS(s)); translate(-(x + w / 2), -(y + h / 2));
    shape(rr(x + 40, y + 140, w - 80, 560, 44), { fill: '#fbf8f2', lw: 9 });
    shape(ell(x + w / 2, y + 290, 70, 70, 30), { fill: RED, lw: 7 });
    stroke([[x + w / 2 - 30, y + 260], [x + w / 2 + 30, y + 320]], 12, { line: '#ffffff' }); stroke([[x + w / 2 + 30, y + 260], [x + w / 2 - 30, y + 320]], 12, { line: '#ffffff' });
    sayWrapped('closed', txt, x + w / 2, y + 520, w - 140, 84, { font: '800 76px "Baloo 2"', fill: INK });
    pop();
  });
}
// the « both ways » card: one arrow up (+500 €) and one down (−500 €) drawn without numbers, the text says it
export function bothWays(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape([[-120, 40], [-60, -60], [0, 40]], { fill: '#1f9a55', lw: 7 }); stroke([[-60, 10], [-60, 120]], 18, { line: '#1f9a55' });
  shape([[0, -40], [60, 60], [120, -40]], { fill: RED, lw: 7 }); stroke([[60, -10], [60, -120]], 18, { line: RED });
  pop();
}
// the ghost counter: a translucent outline of the training counter
export function ghostCounter(x, y, w, h, t) {
  const a = .45 + .1 * Math.sin(t * 2);
  shape(rr(x, y, w, h, 30), { fill: `rgba(255,241,214,${.12 * a})`, lw: 8, line: `rgba(255,241,214,${a})` });
  for (let i = 0; i < 3; i++) shape(rr(x + 40 + i * 12, y - 30 - i * 26, w - 80 - i * 24, 14, 7), { fill: `rgba(255,241,214,${.25 * a})`, line: null, stroke: false });
}
// the end card: the brand line, and the teaser with a phone
export function endCard(W, t, T, TXT) {
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 900, 1700, 910), W.sky[k], { boil: 0 });
  const s = clamp((t - T.brand) / .25);
  if (s > 0) {
    push(); translate(540, 650); scale(popS(s)); translate(-540, -650);
    shape(rr(60, 430, 960, 420, 46), { fill: W.paper, lw: 9 });
    sayWrapped('brand', TXT.brand, 540, 650, 860, 92, { font: '800 80px "Baloo 2"', fill: INK });
    pop();
  }
  const ts = clamp((t - T.teaser) / .25);
  if (ts > 0) {
    push(); translate(540, 1250); scale(popS(ts)); translate(-540, -1250);
    shape(rr(150, 1120, 130, 230, 26), { fill: '#1e1c26', lw: 7 }); shape(rr(166, 1140, 98, 180, 16), { fill: W.wallL, lw: 4 });
    sayWrapped('teaser', TXT.teaser, 640, 1235, 640, 66, { font: '800 56px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
    pop();
  }
}
