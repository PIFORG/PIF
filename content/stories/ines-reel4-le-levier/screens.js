// screens.js — Reel 2 screens, drawn in the same flat style as worlds.js. Nothing is written that isn't read aloud
// (UI button labels ACHETER / VENDRE excepted, as in Reel 1).
import { clamp, lerp, hash, eo, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, dot, text } from './toon.js';
import { say, sayWrapped } from './worlds.js';
import { hand, eye, mouth, PAL as CP } from './chars.js';
import { eur } from './story.js';

const RED = '#d0303a', GREEN = '#1f9a55';
function frameScreen(W, x, y, w, h, inner) {
  shape(rr(x - 40, y - 40, w + 80, h + 80, 30), { fill: W.bezel, lw: 9 });
  shape(rr(x, y, w, h, 18), { fill: W.screen, lw: 7, shade: () => { fillOnly(rect(x + w * .78, y - 20, w * .3, h + 40), W.screenS, { boil: .3 }); inner(); } });
}
// a big single number (the training-account counter, no label): col = ink | green | red
export function counterScreen(W, x, y, w, h, value, { col = INK, on = 1, id = 'counter' } = {}) {
  frameScreen(W, x, y, w, h, () => {
    if (on <= 0) return;
    push(); translate(x + w / 2, y + h / 2); scale(on); translate(-(x + w / 2), -(y + h / 2));
    say(id, eur(value), x + w / 2, y + h / 2, { font: `800 ${Math.round(Math.min(190, w * .2))}px "Baloo 2"`, fill: col });
    pop();
  });
}
// the order panel: ACHETER pressed, then the execution card with the price
export function execScreen(W, x, y, w, h, { press = 0, exec = 0 } = {}) {
  frameScreen(W, x, y, w, h, () => {
    const by = y + 260 + press * 10;
    shape(rr(x + 60, by, w - 120, 300, 40), { fill: press > 0 ? '#c8454a' : W.btn, lw: 9, shade: () => fillOnly(rect(x + 60, by + 220, w - 120, 90), 'rgba(27,20,34,.18)', { boil: .3 }) });
    text('ACHETER', x + w / 2, by + 155, { font: '800 150px "Baloo 2"', fill: W.btnTxt });
    shape(rr(x + 60, y + 640, w - 120, 200, 40), { fill: W.chip, lw: 7 });
    text('VENDRE', x + w / 2, y + 742, { font: '800 100px "Baloo 2"', fill: 'rgba(27,20,34,.45)' });
    if (exec > 0) {
      const s = exec < 1 ? 1 + Math.sin(exec * Math.PI) * .1 - (1 - exec) * .5 : 1;
      push(); translate(x + w / 2, y + h / 2); scale(s); translate(-(x + w / 2), -(y + h / 2));
      shape(rr(x + 40, y + 200, w - 80, 560, 44), { fill: '#fbf8f2', lw: 9 });
      shape(ell(x + w / 2, y + 330, 62, 62, 30), { fill: GREEN, lw: 7 });
      stroke([[x + w / 2 - 30, y + 330], [x + w / 2 - 8, y + 354], [x + w / 2 + 34, y + 306]], 12, { line: '#ffffff' });
      say('exec', eur('52,30 €'), x + w / 2, y + 560, { font: '800 190px "Baloo 2"', fill: INK });
      pop();
    }
  });
}
// the official website of NovaTech: a logo and « Aucune annonce. »
export function siteScreen(W, x, y, w, h, t) {
  frameScreen(W, x, y, w, h, () => {
    shape(rect(x - 10, y - 10, w + 20, 170), { fill: W.bezel, lw: 6 });
    for (let i = 0; i < 3; i++) dot(x + 50 + i * 40, y + 50, 11, ['#ff5a5f', '#ffd23f', '#2bb673'][i]);
    // the NovaTech logo: a star in a circle + the name (read aloud: « Novatek »)
    shape(ell(x + 150, y + 290, 70, 70, 30), { fill: W.wallL, lw: 7 });
    shape([[x + 150, y + 238], [x + 165, y + 276], [x + 205, y + 278], [x + 174, y + 302], [x + 186, y + 342], [x + 150, y + 318], [x + 114, y + 342], [x + 126, y + 302], [x + 95, y + 278], [x + 135, y + 276]], { fill: '#ffd23f', lw: 5 });
    say('siteName', 'NOVATECH', x + 250, y + 292, { font: '800 96px "Baloo 2"', fill: INK, align: 'left' });
    stroke([[x + 60, y + 400], [x + w - 60, y + 400]], 6);
    // an empty news list + the line
    for (let i = 0; i < 3; i++) shape(rr(x + 60, y + 460 + i * 120, w - 120, 90, 16), { fill: W.chip, lw: 5, alpha: .55 });
    say('site', 'Aucune annonce.', x + w / 2, y + 900, { font: '800 104px "Baloo 2"', fill: INK });
  });
}
// the common 10h30 scene: the press release, then the price falling to 46,00 €
export function commScreen(W, x, y, w, h, t, c0, C) {
  const lt = t - c0;
  frameScreen(W, x, y, w, h, () => {
    // price + chart (dives during the fall)
    const fall = eo(clamp((lt - C.fall0) / (C.fall1 - C.fall0)));
    const n = 22, pts = [];
    for (let i = 0; i <= n; i++) { const u = i / n; let v = .62 + .04 * Math.sin(i * 1.3); if (u > .7) v -= fall * (u - .7) / .3 * .58; pts.push([x + 60 + (w - 120) * u, y + 560 + 380 * (1 - v)]); }
    shape(rect(x + 50, y + 520, w - 100, 440), { fill: W.chip, lw: 6 });
    stroke(pts, 10, { line: RED });
    // the price only shows once it starts falling (the 54,00 € was read on the shot before); 46,00 € is read aloud
    const price = lerp(54, 46, fall);
    if (lt >= C.fall1) say('fall', eur('46,00 €'), x + 50, y + 300, { font: '800 200px "Baloo 2"', fill: RED, align: 'left' });
    else if (lt >= C.fall0) text(eur(price.toFixed(2).replace('.', ',') + ' €'), x + 50, y + 300, { font: '800 200px "Baloo 2"', fill: RED, align: 'left' });
    if (lt >= C.fall0) { const ax = x + w - 80, ay = y + 300; shape([[ax - 40, ay - 36], [ax, ay + 42], [ax + 40, ay - 36]], { fill: RED, lw: 7 }); }
    // the press release card, on top until the fall
    if (lt >= C.card && lt < C.fall0 + .15) {
      const s = clamp((lt - C.card) / .2); const sc = s < 1 ? 1 + Math.sin(s * Math.PI) * .12 - (1 - s) * .4 : 1;
      push(); translate(x + w / 2, y + h / 2); scale(sc); translate(-(x + w / 2), -(y + h / 2));
      shape(rr(x + 30, y + 120, w - 60, 760, 40), { fill: '#fbf8f2', lw: 9 });
      shape(rect(x + 30, y + 120, w - 60, 150), { fill: W.bezel, lw: 7 });
      sayWrapped('commHead', 'NovaTech · Communiqué officiel', x + w / 2, y + 195, w - 120, 54, { font: '800 56px "Baloo 2"', fill: '#ffffff' });
      sayWrapped('commText', eur('« Cette information est fausse. »'), x + w / 2, y + 560, w - 150, 108, { font: '800 96px "Baloo 2"', fill: INK });
      pop();
    }
  });
}
// a quote with an optional note line
export function quoteNote(W, x, y, w, h, price, note) {
  frameScreen(W, x, y, w, h, () => {
    say('qName', 'NOVATECH', x + 50, y + 170, { font: '800 96px "Baloo 2"', fill: INK, align: 'left' });
    say('qPrice' + price, eur(price), x + 50, y + 380, { font: '800 200px "Baloo 2"', fill: INK, align: 'left' });
    if (note) { shape(rr(x + 40, y + 520, w - 80, 230, 30), { fill: W.chip, lw: 6 }); sayWrapped('note', eur(note), x + w / 2, y + 635, w - 140, 80, { font: '800 72px "Baloo 2"', fill: INK }); }
  });
}
// the order of 50 shares: the line, then one big total
export function order2Screen(W, x, y, w, h, t, t0) {
  frameScreen(W, x, y, w, h, () => {
    say('order', eur('50 actions × 46,00 €'), x + w / 2, y + 260, { font: '800 80px "Baloo 2"', fill: INK });
    stroke([[x + 80, y + 360], [x + w - 80, y + 360]], 7);
    const s = clamp((t - t0 - 1.0) / .22);
    if (s > 0) { push(); translate(x + w / 2, y + 580); scale(s < 1 ? 1 + Math.sin(s * Math.PI) * .12 - (1 - s) * .5 : 1); say('total', eur('2 300 €'), 0, 0, { font: '800 200px "Baloo 2"', fill: INK }); pop(); }
  });
}
// laughing-to-tears face (replaces 😂)
export function laughIcon(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(ell(0, 0, 30, 30, 24), { fill: '#ffd23f', lw: 5 });
  stroke(arc(-11, -6, 7, 5, Math.PI * 1.1, Math.PI * 1.9, 6), 4); stroke(arc(11, -6, 7, 5, Math.PI * 1.1, Math.PI * 1.9, 6), 4);
  shape([[-16, 6], [16, 6], [10, 20], [-10, 20]], { fill: '#4a1a2a', lw: 4 });
  shape(spline([[-26, -4], [-20, 8], [-30, 14]]), { fill: '#5ad8ff', lw: 3 }); shape(spline([[26, -4], [20, 8], [30, 14]]), { fill: '#5ad8ff', lw: 3 });
  pop();
}
// the phone with Sami's message (no time label: every word on screen is read)
export function phone2(W, t, o = {}) {
  fillOnly(rect(-600, -400, 2300, 2800), W.desk, { boil: 0 });
  for (let k = 0; k < 7; k++) fillOnly(rect(-600, 200 + k * 260, 2300, 10), W.deskS, { boil: 0 });
  shape(rr(-100, -120, 1300, 300, 30), { fill: W.bezel, lw: 8, shade: () => { for (let i = 0; i < 14; i++) for (let j = 0; j < 3; j++) fillOnly(rr(-60 + i * 90, -80 + j * 80, 74, 62, 8), W.wallL, { boil: .3 }); } });
  const jit = o.jit || [0, 0];
  push(); translate(540 + jit[0], 960 - (o.hop || 0) + jit[1]); scale(1 / Math.sqrt(o.sq || 1), o.sq || 1); rotate(.03);
  shape(rr(-330, -620, 660, 1240, 80), { fill: '#1e1c26', lw: 9 });
  shape(rr(-298, -588, 596, 1176, 60), { fill: W.wallL, lw: 6, shade: () => {
    if (o.card > 0) {
      const cy = -260 + (1 - Math.min(1, o.card)) * -80;
      shape(rr(-268, cy - 200, 536, 380, 40), { fill: '#fbf8f2', lw: 7 });
      shape(rr(-240, cy - 172, 86, 86, 22), { fill: '#2bb673', lw: 5, shade: () => fillOnly(ell(-197, cy - 132, 26, 21, 18), '#ffffff', { boil: .3 }) });
      say('samiName', 'Sami', -130, cy - 126, { font: '800 56px "Baloo 2"', fill: INK, align: 'left' });
      say('sami', 'T’as raté le train', -240, cy + 40, { font: '800 60px "Baloo 2"', fill: INK, align: 'left' });
      laughIcon(150, cy + 110, 1.5);
    }
  } });
  dot(0, -560, 9, '#0c0b10');
  pop();
  if (o.buzz) for (const s of [-1, 1]) for (let k = 0; k < 3; k++) stroke([[540 + s * (380 + k * 26), 760 + k * 160], [540 + s * (420 + k * 26), 720 + k * 160]], 7);
}
// the red stamp « Interdit »
export function stamp(x, y, s, a = 1) {
  push(); translate(x, y); rotate(-.18); scale(s);
  shape(rr(-300, -90, 600, 180, 24), { fill: 'rgba(208,48,58,.12)', lw: 12, line: RED, alpha: a });
  shape(rr(-276, -66, 552, 132, 16), { fill: 'rgba(0,0,0,0)', lw: 5, line: RED, alpha: a });
  say('stamp', 'INTERDIT', 0, 6, { font: '400 104px Bungee', fill: RED });
  pop();
}
// the rewind icon ⏪ (two left-pointing triangles)
export function rewindIcon(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape([[0, -40], [0, 40], [-60, 0]], { fill: '#ffffff', lw: 6 });
  shape([[64, -40], [64, 40], [4, 0]], { fill: '#ffffff', lw: 6 });
  pop();
}
