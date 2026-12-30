// Lo spread — Histoire 3 « Piazza Affari », Reel 1 · Sitcom Toon, palette Milano · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, rr, rect, dot, text, screenRect, reset } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import { C3, lorenzo, giulia, tinyCup, suitcase, bond, pinchHand } from './chars3.js';
import * as Wd from './worlds.js';
import { teaGlass } from './worlds2.js';
import * as M3 from './worlds3.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, T, CUES, TXT, eur } from './story.js';

init(document.getElementById('c'));
const qs = new URLSearchParams(location.search);
const J = async f => { try { const r = await fetch(f); if (r.ok) return await r.json(); } catch (e) { } return null; };
const LINES = await J('lines.json'), DURS = (await J('voices/dur.json')) || {}, LIPS = (await J('voices/lips.json')) || {};
const LINE = Object.fromEntries(LINES.map(l => [l.id, l]));
const vdur = id => DURS[id] ?? LINE[id].text.length * .07;
const REG = Wd.REG, say = Wd.say, MI = M3.MI;

function talk(id, t) {
  const tq = q(t), t0 = VO[id];
  if (t0 == null || tq < t0 || tq >= t0 + vdur(id)) return { o: 0, w: 1, talking: false };
  const k = Math.floor((tq - t0) * 24), lp = LIPS[id], o = lp ? (lp.o[k] ?? 0) : .5, b = lp ? (lp.b[k] ?? .5) : .5;
  return { o, w: .8 + .45 * b - .2 * o, talking: true };
}
const talkWho = (who, t, all = false) => { for (const id of Object.keys(VO)) if (LINE[id].who === who && (all || LINE[id].sub !== false)) { const m = talk(id, t); if (m.talking) return m; } return { o: 0, w: 1, talking: false }; };
const autoBlink = (t, seed) => { const k = Math.floor(t * 12); return k % 34 === 0 && hash(Math.floor(k / 34) * 7.1 + seed) > .3; };
const popOpen = x => x <= 0 ? 0 : back(clamp(x / .32), 1.7);
const popIn = (t, t0, d = .22) => t < t0 ? 0 : back(clamp((q(t) - t0) / d), 2.2);
function cam(cx, cy, z) { reset(); translate(W / 2, H / 2); scale(z); translate(-cx, -cy); }
function I(t, o = {}) {
  const m = talkWho('INÈS', t, true), tq = q(t);
  return { t: tq, x: 300, y: 1560, s: 1.2, face: 1, look: [.5, 0], blink: autoBlink(tq, 3), nerv: .05, swing: Math.sin(tq * 2.1) * .04, mouth: { o: m.o, w: m.w, sm: .25 }, headTilt: Math.sin(tq * 1.3) * .02, sq: 1 + .01 * Math.sin(tq * 3), ...o };
}
function K(t, o = {}) {
  const m = talkWho('KARIM', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1460, s: 1.18, face: -1, lid: .5, look: [.3, 0], blink: autoBlink(tq, 11), mouth: { o: m.o * .85, w: m.w, sm: -.1 }, headTilt: m.talking ? (m.o - .3) * .05 : 0, ...o };
}
function L(t, o = {}) {
  const m = talkWho('LORENZO', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1800, s: 1.3, face: -1, lid: .3, look: [.4, 0], blink: autoBlink(tq, 17), mouth: { o: m.o, w: m.w, sm: .5, skew: .4 }, headTilt: Math.sin(tq * 1.2) * .03 - .02, sq: 1 + .008 * Math.sin(tq * 2.6), ...o };
}
function G(t, o = {}) {
  const m = talkWho('GIULIA', t, true), tq = q(t);
  return { t: tq, x: 560, y: 1500, s: 1.4, face: -1, lid: .38, look: [.3, 0], blink: autoBlink(tq, 23), mouth: { o: m.o * .9, w: m.w, sm: .1 }, headTilt: m.talking ? (m.o - .3) * .05 : Math.sin(tq * .9) * .02, ...o };
}
const dim = a => { reset(); fillOnly(rect(-10, -10, W + 20, H + 20), `rgba(42,29,24,${a})`, { boil: 0 }); };
const walk = (t, t0, f = 8, a = 14) => { const w = Math.max(0, t - t0); return [[Math.sin(w * f) * a, 0], [-Math.sin(w * f) * a, 0]]; };

// ———————————————————— shots ————————————————————
const SH = {};
SH.piazza = (t) => {
  cam(540, 1000, lerp(1.0, 1.07, ss(seg(t, 0, T.call)))); M3.piazzaScene(t, { plane: true });
  // Inès walks in from the right, rolling her suitcase
  const u = ss(clamp(t / 2.6, 0, 1)), x = lerp(1180, 640, u), moving = u < 1;
  suitcase(x + 150, 1838, .9, -.12);
  ines(I(t, { x, y: 1840, s: .9, face: -1, look: [-.2, -.3], legs: moving ? walk(t, 0) : [[0, 0], [0, 0]], armR: { h: [90, 120], bend: 20, kind: 'fist' }, brow: -.1, mouth: { o: talkWho('INÈS', t, true).o, sm: .5 } }));
  const s = popIn(t, T.title, .24);
  if (s > 0) { reset(); push(); translate(540, 560); scale(s); rotate(-.03); Wd.sayWrapped('title', TXT.title, 0, 0, 900, 116, { font: '800 100px "Baloo 2"', fill: '#ffffff', outlineW: 18, outlineCol: INK }); pop(); }
};
SH.call = (t) => {
  cam(540, 1150, 1.5); M3.piazzaScene(t, { tram: false }); dim(.25);
  cam(540, 960, 1);
  ines(I(t, { x: 250, y: 2200, s: 1.8, face: 1, look: [.9, -.2], noLegs: true, brow: .2, armR: { h: [190, -60], bend: -30, kind: 'fist' } }));
  M3.videoCall(790, 860, 430, 760, (w, h) => {
    fillOnly(rect(0, 0, w, h), '#f6ecd8', { boil: 0 });
    fillOnly(rect(0, h * .72, w, h), '#e9d7b4', { boil: 0 });
    karim(K(t, { x: w / 2 + 10, y: h * .45 + 330 * 1.05, s: 1.05, face: -1, look: [-.4, 0], armR: { h: [-60, 40], bend: 20, kind: 'fist' } }));
    teaGlass(w * .22, h * .9, .9, t);
  }, { rot: .05 });
  hand(640, 1300, -1.2, 40, PAL.skin, { kind: 'fist' });
};
function deskBack(t) { M3.deskMilan(t); }
SH.lorenzo = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.lorenzo, T.giulia)))); deskBack(t);
  const u = eo(clamp((t - T.enter[0]) / (T.enter[1] - T.enter[0]), 0, 1)), x = lerp(1320, 770, u), moving = u < 1;
  const pinching = t >= T.pinch && t < T.pinch + 1.6, bob = pinching ? Math.sin((t - T.pinch) * 14) * 12 : 0;
  ines(I(t, { x: 270, y: 1880, s: 1.36, look: [.9, -.1], brow: t > T.enter[1] ? .45 : 0, mouth: { o: 0, sm: t > T.wink ? .5 : .1 } }));
  lorenzo(L(t, {
    x, y: 1880, s: 1.36, legs: moving ? walk(t, T.enter[0], 10, 18) : [[0, 0], [0, 0]], lean: moving ? -.06 : 0, wink: t >= T.wink && t < T.wink + .7,
    armL: { h: [40, 120], bend: -30, kind: 'fist', prop: (hp) => tinyCup(hp[0] + 6, hp[1] - 24, 1.1) },
    armR: pinching ? { h: [60, -60 + bob], bend: 40, kind: 'pinch' } : { h: [20, 150], bend: 14 },
  }));
};
SH.giulia = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.giulia, T.mission)))); deskBack(t);
  const talking = talkWho('GIULIA', t).talking;
  giulia(G(t, { x: 600, y: 1520, s: 1.5, look: [-.6, .05], armR: talking ? { h: [70, -30 + Math.sin(t * 5) * 14], bend: 30, kind: 'open' } : { h: [10, 140], bend: 16 } }));
  M3.deskFrontMi(t, { top: 1450, moka: true, mokaX: 230, mokaS: 1.0 });
};
function juniorsFrame(t) {
  cam(540, 960, 1.0); deskBack(t);
  ines(I(t, { x: 290, y: 1760, s: 1.42, look: [.9, 0], brow: -.3, mouth: { o: 0, sm: -.1 } }));
  lorenzo(L(t, { x: 790, y: 1780, s: 1.42, look: [.9, 0], raise: 1, armL: { h: [40, 120], bend: -30, kind: 'fist', prop: (hp) => tinyCup(hp[0] + 6, hp[1] - 24, 1.1) } }));
}
SH.mission = (t) => { juniorsFrame(t); dim(.55 * (1 - clamp((t - T.shrink[0]) / .4, 0, 1))); };
SH.date = (t) => { cam(540, 960, 1.0); deskBack(t); dim(.55); cam(540, 960, 1); M3.calendar(t, T.date, T.flip, TXT.date); };
SH.rome = (t) => { cam(540, lerp(980, 940, ss(seg(t, T.rome, T.thermo))), lerp(1.0, 1.05, ss(seg(t, T.rome, T.thermo)))); M3.romeScene(t, T); };
SH.thermo = (t) => {
  cam(540, 960, 1.0);
  const lv = lerp(115 / 330, 300 / 330, ss(clamp((t - T.rise[0]) / (T.rise[1] - T.rise[0]), 0, 1)));
  M3.thermoScene(t, T, TXT, { level: lv, bars: (t - T.bars) / .6, sweat: t >= T.fear ? 1 : 0 });
};
SH.seesaw = (t) => {
  cam(540, 960, 1.0);
  const u = clamp((t - T.tilt) / .7, 0, 1), tilt = .22 * back(u, 1.6);
  M3.seesawScene(t, T, TXT, tilt, { arrows: (t - T.tilt - .4) / .3 });
};
SH.ines3 = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.ines3, T.buy)))); deskBack(t);
  ines(I(t, { x: 430, y: 2160, s: 1.95, noLegs: true, look: [.5, -.2], brow: -.2, armR: { h: [170, -170], bend: -40, kind: 'fist' } }));
  bond(880, 900, .62, { ang: .1 });
};
SH.buy = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.buy, T.choice)))); deskBack(t);
  const pressed = t >= T.tap && t < T.tap + .25;
  lorenzo(L(t, { x: 520, y: 2180, s: 1.9, noLegs: true, look: [.6, .3], raise: 1, armL: { h: [40, 120], bend: -30, kind: 'fist', prop: (hp) => tinyCup(hp[0] + 6, hp[1] - 24, 1.1) },
    armR: t < T.tap + .5 ? { h: [150, lerp(-40, 40, clamp((t - T.buy) / .6, 0, 1)) + (pressed ? 20 : 0)], bend: 30, kind: 'point' } : { h: [40, -60 + Math.sin((t - T.tap) * 14) * 10], bend: 40, kind: 'pinch' } }));
  // the big green button on the desk
  reset(); cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.buy, T.choice))));
  M3.deskFrontMi(t, { top: 1640 });
  shape(ell(860, 1650 + (pressed ? 10 : 0), 120, 44, 30), { fill: MI.greenS, lw: 7 });
  shape(ell(860, 1630 + (pressed ? 10 : 0), 110, 40, 30), { fill: pressed ? '#5fb37d' : MI.green, lw: 7 });
};
SH.choice = (t) => { cam(540, 960, 1.0); M3.tableScene(t, { open: popOpen(t - T.choice) }); };

// ———————————————————— overlays ————————————————————
function corner(t) {
  if (t < T.giulia) return;
  reset(); M3.cornerMoka(t, t >= T.rise[0] && t < T.ines3 ? 1 : 0);
  if (t >= T.slam[0]) { reset(); M3.missionSlam(t, T, TXT, popIn); }
}
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], LORENZO: [C3.suit, INK], GIULIA: [C3.scarf, '#ffffff'] };
export const SUBS = Object.entries(VO).filter(([id]) => LINE[id].sub !== false).map(([id, t0]) => {
  const Ln = LINE[id], txt = eur(Ln.text.replace(/'/g, '’')), d = vdur(id);
  let t1 = t0 + Math.max(1.8, d + .6);
  const cut = SUB_CUTS.find(c => c > t0 + .1); if (cut && t1 > cut) t1 = Math.max(cut - .02, t0 + d + .2);
  return { id, t0, t1: +t1.toFixed(3), who: Ln.who, text: txt };
});
function wrapSub(str, maxW) {
  g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 52px "Baloo 2"';
  if (g.measureText(str).width < maxW) return [str];
  const words = str.split(' '), out = []; let cur = '';
  for (const w of words) { const n = cur ? cur + ' ' + w : w; if (g.measureText(n).width > maxW && cur) { out.push(cur); cur = w; } else cur = n; }
  if (cur) out.push(cur); return out;
}
const SUB_Y = { call: 1480, thermo: 1820, seesaw: 1700, ines3: 1440 };
function subs(t) {
  const act = SUBS.filter(s => t >= s.t0 && t < s.t1).slice(-2);
  let y = SUB_Y[shotAt(t)[2]] ?? 1440;
  for (let i = act.length - 1; i >= 0; i--) {
    const s = act[i], a = i === act.length - 1 ? 1 : .7, lines = wrapSub(s.text, 700);
    const pop_ = back(seg(t, s.t0, s.t0 + .12), 2);
    g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 52px "Baloo 2"';
    const tw = Math.max(...lines.map(l => g.measureText(l).width)); g.font = '800 26px "Baloo 2"'; const nw = g.measureText(s.who).width + 34;
    const total = nw + 20 + tw, x0 = Math.max(40, 495 - total / 2), y0 = y - (lines.length - 1) * 64;
    reset(); g.globalAlpha = a;
    push(); translate(x0 + nw / 2, y0 - 4); scale(pop_); translate(-nw / 2, 0);
    shape(rr(0, -22, nw, 44, 14), { fill: WHO[s.who][0], lw: 5 }); text(s.who, nw / 2, 2, { font: '800 26px "Baloo 2"', fill: WHO[s.who][1] });
    pop();
    lines.forEach((l, k) => text(l, x0 + nw + 20, y0 + k * 64, { font: '800 52px "Baloo 2"', fill: '#fff', align: 'left', outlineW: 11 }));
    g.globalAlpha = 1; y = y0 - 84;
  }
}
function choiceOverlay(t) {
  if (t < T.choice) return;
  const s0 = popIn(t, T.q0);
  if (s0 > 0) { reset(); push(); translate(540, 430); scale(s0); Wd.sayWrapped('q0', eur(TXT.q0), 0, 0, 920, 76, { font: '800 64px "Baloo 2"', fill: '#ffffff', outlineW: 13 }); pop(); }
  const qa = popIn(t, T.question);
  if (qa > 0) { reset(); push(); translate(540, 590); scale(qa); say('question', eur(TXT.question), 0, 0, { font: '800 80px "Baloo 2"', fill: '#ffd23f', outlineW: 14 }); pop(); }
  for (const [x, t0, str, id, Lt, col] of [[60, T.cardA, TXT.cardA, 'cardA', 'A', MI.brick], [560, T.cardB, TXT.cardB, 'cardB', 'B', MI.green]]) {
    const s = popIn(t, t0); if (s <= 0) continue;
    reset(); push(); translate(x + 230, 1360); scale(s); translate(-230, -250);
    shape(rr(0, 0, 460, 500, 32), { fill: MI.paper, lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: col, lw: 6 }); text(Lt, 56, 4, { font: '400 48px Bungee', fill: '#ffffff' });
    Wd.sayWrapped(id, eur(str), 230, 262, 410, 50, { font: '800 41px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1730); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
}

function render(t) {
  REG.length = 0;
  frame(t, { amp: .85 }); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  corner(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('roll', 0.05, { d: 2.6 }); add('pop', T.title, { v: .6 }); add('jet', 0.0, { d: 3.2 });
  add('ring', T.ring - .5, { d: .9 }); add('swish', T.call - .05, { v: .5 });
  add('swish', T.lorenzo - .05, { v: .6 }); add('slide', T.enter[0], { d: T.enter[1] - T.enter[0] }); add('snap', T.pinch + .05); add('ting', T.wink + .05);
  add('swish', T.giulia - .05, { v: .5 }); add('clink', T.giulia + .4, { v: .5 });
  add('slam', T.slam[0]); add('pop', T.slam[1], { v: .7 }); add('pop', T.slam[2], { v: .7 }); add('whoosh', T.shrink[0], { v: .6 });
  for (let k = 0; k < 6; k++) add('flip', T.flip[0] + k * (T.flip[1] - T.flip[0]) / 6, { v: .6 }); add('pop', T.flip[1], { v: .5 });
  add('swish', T.rome - .05, { v: .5 }); add('coin', T.coin, { d: 1.5 });
  add('swish', T.thermo - .05, { v: .5 }); add('pop', T.n115, { v: .5 }); add('pop', T.n300, { v: .6 }); add('rise', T.rise[0], { d: T.rise[1] - T.rise[0] });
  add('gurgle', T.rise[0], { d: T.ines3 - T.rise[0] }); add('pop', T.bars + .1, { v: .5 });
  add('swish', T.seesaw - .05, { v: .5 }); add('creak', T.tilt, { d: .8 }); add('pop', T.minus, { v: .7 });
  add('swish', T.ines3 - .05, { v: .4 }); add('swish', T.buy - .05, { v: .4 }); add('click', T.tap); add('snap', T.tap + .55);
  add('clink', T.choice + .05, { v: .7 }); add('clink', T.choice + .2, { v: .6 });
  for (const x of [T.q0, T.question, T.cardA, T.cardB]) add('pop', x); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
