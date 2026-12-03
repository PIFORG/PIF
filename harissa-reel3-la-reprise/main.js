// La reprise — Histoire 2, Reel 3 · Sitcom Toon Tunis · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import { C2, malek, jar } from './chars2.js';
import * as Wd from './worlds.js';
import * as V from './worlds2.js';
import * as X from './worlds3.js';
import * as Y from './worlds4.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, T, CUES, TXT, eur } from './story.js';

init(document.getElementById('c'));
const qs = new URLSearchParams(location.search);
const J = async f => { try { const r = await fetch(f); if (r.ok) return await r.json(); } catch (e) { } return null; };
const LINES = await J('lines.json'), DURS = (await J('voices/dur.json')) || {}, LIPS = (await J('voices/lips.json')) || {};
const LINE = Object.fromEntries(LINES.map(l => [l.id, l]));
const vdur = id => DURS[id] ?? LINE[id].text.length * .07;
const REG = Wd.REG, say = Wd.say, Wk = V.WP2.desk;

function talk(id, t) {
  const tq = q(t), t0 = VO[id];
  if (t0 == null || tq < t0 || tq >= t0 + vdur(id)) return { o: 0, w: 1, talking: false };
  const k = Math.floor((tq - t0) * 24), lp = LIPS[id], o = lp ? (lp.o[k] ?? 0) : .5, b = lp ? (lp.b[k] ?? .5) : .5;
  return { o, w: .8 + .45 * b - .2 * o, talking: true };
}
const talkWho = (who, t) => { for (const id of Object.keys(VO)) if (LINE[id].who === who) { const m = talk(id, t); if (m.talking) return m; } return { o: 0, w: 1, talking: false }; };
const autoBlink = (t, seed) => { const k = Math.floor(t * 12); return k % 34 === 0 && hash(Math.floor(k / 34) * 7.1 + seed) > .3; };
const popOpen = x => x <= 0 ? 0 : back(clamp(x / .32), 1.7);
const popIn = (t, t0, d = .22) => t < t0 ? 0 : back(clamp((q(t) - t0) / d), 2.2);
function cam(cx, cy, z) { reset(); translate(W / 2, H / 2); scale(z); translate(-cx, -cy); }
function I(t, o = {}) {
  const m = talkWho('INÈS', t), tq = q(t);
  return { t: tq, x: 300, y: 1560, s: 1.2, face: 1, look: [.5, 0], blink: autoBlink(tq, 3), nerv: .08, swing: Math.sin(tq * 2.1) * .04, mouth: { o: m.o, w: m.w, sm: .2 }, headTilt: Math.sin(tq * 1.3) * .02, sq: 1 + .01 * Math.sin(tq * 3), ...o };
}
function K(t, o = {}) {
  const m = talkWho('KARIM', t), tq = q(t);
  return { t: tq, x: 760, y: 1460, s: 1.18, face: -1, lid: .5, look: [.3, 0], blink: autoBlink(tq, 11), mouth: { o: m.o * .85, w: m.w, sm: -.15 }, headTilt: m.talking ? (m.o - .3) * .05 : 0, sq: 1 + .006 * Math.sin(tq * 2.2), ...o };
}
function Mk(t, o = {}) {
  const m = talkWho('MALEK', t), tq = q(t);
  return { t: tq, x: 760, y: 1700, s: 1.0, face: -1, lid: .38, look: [.4, 0], blink: autoBlink(tq, 17), mouth: { o: m.o, w: m.w, sm: .35, skew: .5 }, headTilt: Math.sin(tq * 1.1) * .02 - .03, sq: 1 + .008 * Math.sin(tq * 2.6), ...o };
}
const dim = a => { reset(); fillOnly(rect(-10, -10, W + 20, H + 20), `rgba(18,24,48,${a})`, { boil: 0 }); };

// ———————————————————— shots ————————————————————
const SH = {};
SH.recap = (t) => { cam(540, 960, lerp(1.0, 1.05, ss(seg(t, 0, T.hook)))); X.pauseScene(t + 80, 76.3); dim(.35); };   // the pause of Reel 2: the timer, the jar simmering
function hookFrame(t) {
  cam(540, 960, 1); Y.timerScene(t, T.zero);
  const op = popOpen(t - T.forkOpen);
  Wd.portal(285, 1380, 130, t, { open: op }); Wd.portal(795, 1380, 130, t, { open: op, spin: -1 });
}
SH.hook = (t) => {
  if (t < T.rushA[0]) { hookFrame(t); return; }
  const u = ei(seg(t, T.rushA[0], T.rushA[1]));
  hookFrame(t); cam(lerp(540, 285, u), lerp(960, 1380, u), lerp(1, 7, u)); Wd.portal(285, 1380, 130, t, { open: 1 });
};
SH.aPop = (t) => { cam(540, 960, 1); Y.popScene(t, T.lidA, T.priceA, TXT.priceA, popIn, 'priceA'); };
SH.aCatch = (t) => {
  cam(540, 960, 1);
  Y.catchScene(t, T.aCatch, I(t, { x: 540, y: 1330, s: .95, look: [.2, -.6], brow: -.2, mouth: { o: .2, sm: .8 }, armR: { h: [40, 40], bend: 40 }, armL: { h: [-40, 40], bend: -40 } }));
  V.bubble(t, T.bubbleA, 'bubbleA', TXT.bubbleA, 1560, Wk, popIn, { h: 400, size: 54, lh: 66, tail: 'none' });
};
SH.aFri = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.3);
  reset(); Y.riseChart(120, 420, 840, 560, clamp((t - T.rise[0]) / (T.rise[1] - T.rise[0]), 0, 1), t);
  const s = popIn(t, T.fri, .18); if (s > 0) { reset(); push(); translate(720, 860); scale(s); shape(rr(-200, -80, 400, 160, 34), { fill: '#1f9a55', lw: 7 }); say('fri', eur(TXT.fri), 0, 4, { font: '800 100px "Baloo 2"', fill: '#ffffff' }); pop(); }
  ines(I(t, { x: 330, y: 1980, s: 1.25, look: [.6, -.3], brow: -.3, mouth: { o: talkWho('INÈS', t).o, sm: .8 }, armR: { h: [120, -60], bend: 40, kind: 'open' } }));
  for (let k = 0; k < 4; k++) { const u = ((t - T.aFri) * 1.2 + k / 4) % 1; jar(lerp(480, 1100, u), 1300 - Math.sin(u * Math.PI) * 260, .4, { t }); }
};
function board(t, t0, B, frown) {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55);
  reset(); X.scoreCard(540, 760, 1, B[0], B[1], { pops: [1, popIn(t, t0, .2), popIn(t, t0 + .1, .2)] });
  malek(Mk(t, { x: 760, y: 2150, s: 1.6, face: -1, noLegs: true, look: [-.4, -.2], brow: frown ? 1.2 : .2, raise: frown ? 0 : .8, mouth: { o: talkWho('MALEK', t).o, sm: frown ? -.6 : .1, skew: frown ? -.3 : .3 }, armL: { h: [60, 110], bend: -50 }, armR: { h: [-50, 120], bend: 50 } }));
}
SH.aBoard = (t) => board(t, T.boardA, TXT.boardA, true);
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .5;
  if (t < r1) {
    const ts = (T.rewind[0] - .01) - (t - r0) * 18, tt = Math.max(T.aPop + .2, ts), [, , nm] = shotAt(tt);
    SH[nm](tt); REG.length = 0;
    reset(); for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    reset(); translate(0, (hash(Math.floor(t * 24)) - .5) * 10); push(); translate(130, 470); scale(1.2);
    shape([[0, -40], [0, 40], [-60, 0]], { fill: '#ffffff', lw: 6 }); shape([[64, -40], [64, 40], [4, 0]], { fill: '#ffffff', lw: 6 }); pop();
  } else {
    const u = ei(seg(t, r1, T.rewind[1]));
    hookFrame(T.rushA[0] - .01); REG.length = 0;
    cam(lerp(540, 795, u), lerp(960, 1380, u), lerp(1, 7, u)); Wd.portal(795, 1380, 130, t, { open: 1, spin: -1 });
  }
};
SH.bPop = (t) => {
  cam(540, 960, 1);
  if (t < T.riseB) { Y.popScene(t, T.lidB, T.priceB, TXT.priceB, popIn, 'priceB'); return; }
  fillOnly(rect(-300, -300, 1700, 2600), '#cfe6f7', { boil: 0 });
  // the price card moves up, the step with the waiting orders comes in
  reset(); push(); translate(540, 600); scale(.7); shape(rr(-420, -200, 840, 400, 40), { fill: '#fff8e8', lw: 8 }); say('priceBL', TXT.priceB[0], 0, -100, { font: '800 64px "Baloo 2"', fill: INK }); say('priceB', eur(TXT.priceB[1]), 0, 60, { font: '800 170px "Baloo 2"', fill: '#1f9a55' }); pop();
  reset(); Y.waitScene(t, T.riseB);
};
SH.bBoard = (t) => board(t, T.boardB, TXT.boardB, false);
SH.lesson = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.lesson, T.lessonCard)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, teaX: 880 });
};
SH.lessonCard = (t) => { cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55); V.bubble(t, T.card, 'card', TXT.card, 900, Wk, popIn, { h: 440, size: 70, lh: 86, tail: 'none' }); };
SH.ellipsis = (t) => { cam(540, 960, 1); Y.ellipsisScene(Wk, t, T.ellipsis, T.calendar, TXT, popIn); };
function juniorsAtDesks(t) {
  cam(540, 960, 1.0); V.deskTunis(Wk, t);
  ines(I(t, { x: 290, y: 1740, s: 1.42, look: [.2, -.1], brow: .2 }));
  malek(Mk(t, { x: 790, y: 1760, s: 1.42, face: -1, look: [-.2, -.1], armL: { h: [60, 110], bend: -50 }, armR: { h: [-50, 120], bend: 50 } }));
}
SH.mission = (t) => { juniorsAtDesks(t); dim(.55 * (1 - clamp((t - T.shrink[0]) / .4, 0, 1))); };
SH.news = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.news, T.buzz)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .5, look: [.25, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, tea: false }); V.teaGlass(880, 1724, 1.3, t, 0);   // the tea has gone cold
};
SH.buzz = (t) => { cam(540, 960, 1); Y.buzzScene(t, T, TXT, popIn); };
SH.consensus = (t) => { cam(540, 960, 1); Y.consensusScene(t, T, TXT, popIn); };
SH.buy = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t);
  const ty = Math.floor(t * 12) % 2 ? 8 : -8;
  malek(Mk(t, { x: 540, y: 2150, s: 1.8, face: 1, noLegs: true, look: [0, .6], raise: .7, armR: { h: [20, 150 + ty], bend: 30, kind: 'fist' }, armL: { h: [-20, 150 - ty], bend: -30, kind: 'fist' } }));
  V.deskFrontT(Wk, t, { top: 1700, noMonitor: true, tea: false });
  reset(); Y.buyTicket(t, T.ticket, TXT, popIn);
};
SH.choice = (t) => {
  cam(540, 960, 1.0); V.deskTunis(Wk, T.choice); REG.length = 0; dim(.78);
  const op = popOpen(t - T.choice);
  Wd.portal(285, 700, 130, t, { open: op, letter: 'A' }); Wd.portal(795, 700, 130, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
function corner(t) {
  const nm = shotAt(t)[2];
  reset(); jar(126, 330, .55, { t, steam: t < T.zero ? 1 : 0, tremble: t > T.zero - 1 && t < T.zero ? 1 : 0 });
  if (nm === 'aBoard' || nm === 'bBoard') return;
  if (t >= T.slam[0]) {
    const s0 = popIn(t, T.slam[0], .18), u = eo(clamp((t - T.shrink[0]) / (T.shrink[1] - T.shrink[0]), 0, 1));
    const cx = lerp(540, 880, u), cy = lerp(820, 248, u), k = lerp(1, .42, u);
    reset();
    if (u < 1) { push(); translate(cx, cy); rotate(t * .4); for (let i = 0; i < 16; i++) { const a = i / 16 * TAU; fillOnly([[0, 0], [Math.cos(a) * 1400, Math.sin(a) * 1400], [Math.cos(a + .12) * 1400, Math.sin(a + .12) * 1400]], `rgba(255,255,255,${.12 * (1 - u)})`, { boil: 0 }); } pop(); }
    X.scoreCard(cx, cy, k * s0, TXT.mission[0], TXT.mission[1], { reg: u < 1, pops: [1, popIn(t, T.slam[1], .16), popIn(t, T.slam[2], .16)], rot: -.05 * (1 - u) });
    return;
  }
  reset(); X.scoreCard(880, 248, .42, 'MISSION 2', [['INÈS', '0'], ['MALEK', '0']], { reg: false });
}
function tag(t) {
  for (const [str, a, b] of TXT.clock) {
    if (t < a || t >= b) continue;
    const n = Math.min(str.length, Math.floor((t - a) / .045) + 1);
    g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 64px VT323'; const w = g.measureText(str).width;
    reset(); shape(rr(214, 236, w + 48, 78, 10), { fill: Wk.tagBg, lw: 6 });
    text(str.slice(0, n), 238, 278, { font: '400 64px VT323', fill: Wk.tagFg, align: 'left' });
    REG.push({ id: 'tag' + str, text: str, x0: 238, y0: 245, x1: Math.round(238 + w), y1: 305 });
  }
}
function recapText(t) {
  const [a, b] = T.recapText; if (t < a || t >= b) return;
  const s = popIn(t, a);
  reset(); push(); translate(540, 1240); scale(s); translate(-540, -1240);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 1240, 940, 70, { font: '800 60px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitle(t) {
  if (t < T.hookTitle || t >= T.aPop) return;
  const s = popIn(t, T.hookTitle, .25), y = 1130;
  reset(); push(); translate(540, y); scale(s); rotate(-.03); translate(-540, -y);
  const L = ['LE MINUTEUR', 'ARRIVE À ZÉRO.'];
  L.forEach((str, i) => { text(str, 548, y - 50 + i * 110 + 9, { font: '400 92px Bungee', fill: V.PIM, outlineW: 20, outlineCol: INK }); text(str, 540, y - 50 + i * 110, { font: '400 92px Bungee', fill: '#fff3d6', outlineW: 20, outlineCol: INK }); });
  pop();
  REG.push({ id: 'hookTitle', text: TXT.hookTitle, x0: 60, y0: y - 100, x1: 1020, y1: y + 110 });
}
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], MALEK: ['#5a3424', '#ffffff'] };
export const SUBS = Object.entries(VO).filter(([id]) => LINE[id].sub !== false).map(([id, t0]) => {
  const L = LINE[id], txt = eur(L.text.replace(/'/g, '’')), d = vdur(id);
  let t1 = t0 + Math.max(1.8, d + .6);
  const cut = SUB_CUTS.find(c => c > t0 + .1); if (cut && t1 > cut) t1 = Math.max(cut - .02, t0 + d + .2);
  return { id, t0, t1: +t1.toFixed(3), who: L.who, text: txt };
});
function wrapSub(str, maxW) {
  g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 52px "Baloo 2"';
  if (g.measureText(str).width < maxW) return [str];
  const words = str.split(' '), out = []; let cur = '';
  for (const w of words) { const n = cur ? cur + ' ' + w : w; if (g.measureText(n).width > maxW && cur) { out.push(cur); cur = w; } else cur = n; }
  if (cur) out.push(cur); return out;
}
const SUB_Y = { bBoard: 1100, consensus: 1300, buy: 990 };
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
  for (const [x, t0, str, id, L] of [[60, T.cards, TXT.cardA, 'cardA', 'A'], [560, T.cards + .1, TXT.cardB, 'cardB', 'B']]) {
    const s = popIn(t, t0); if (s <= 0) continue;
    reset(); push(); translate(x + 230, 1110); scale(s); translate(-230, -240);
    shape(rr(0, 0, 460, 480, 32), { fill: '#fff8e8', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 }); text(L, 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 250, 400, 52, { font: '800 42px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) {
    reset(); push(); translate(500, 1450); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop();
    reset(); push(); translate(540, 1560); scale(cs); say('last', TXT.last, 0, 0, { font: '800 56px "Baloo 2"', fill: '#ffffff', outlineW: 11 }); pop();
  }
}

function render(t) {
  REG.length = 0;
  frame(t, { amp: .85 }); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  corner(t); tag(t); recapText(t); hookTitle(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('pop', T.recapText[0], { v: .5 }); add('clock', .2, { d: T.zero - .2 }); add('swish', T.hook - .05, { v: .5 });
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('slam', T.hookTitle, { v: .6 }); add('ring', T.zero, { d: .5 }); add('portalOpen', T.forkOpen, { v: .7 }); add('whoosh', T.rushA[0], { v: .8 });
  add('rattle', T.lidA - .8, { d: .8 }); add('lidpop', T.lidA); add('pop', T.priceA, { v: .6 });
  add('pop', T.bubbleA, { v: .6 }); for (let k = 0; k < 6; k++) add('clink', T.aCatch + .9 * k + .7, { v: .5 });
  add('swish', T.aFri - .05, { v: .5 }); add('rise', T.rise[0], { d: T.rise[1] - T.rise[0] }); add('pop', T.fri, { v: .6 });
  add('pop', T.boardA, { v: .7 }); add('blip', T.boardA + .1, { v: .6 });
  add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .5 }); add('whoosh', T.rewind[1] - .5, { v: .7 });
  add('rattle', T.lidB - .8, { d: .8 }); add('lidpop', T.lidB); add('pop', T.priceB, { v: .6 }); add('rise', T.riseB + 1.2, { d: 2.0, v: .6 });
  add('pop', T.boardB, { v: .7 }); add('blip', T.boardB + .1, { v: .6 });
  add('pop', T.card, { v: .6 });
  for (let k = 0; k < 6; k++) add('paper', T.ellipsis + k * (T.calendar - T.ellipsis) / 6, { v: .6 }); add('pop', T.calendar, { v: .6 });
  add('slam', T.slam[0]); add('pop', T.slam[1], { v: .6 }); add('pop', T.slam[2], { v: .6 }); add('whoosh', T.shrink[0], { v: .6 });
  add('swish', T.buzz - .05, { v: .6 }); add('pop', T.leaTxt, { v: .6 }); add('buzz', T.repost - .15, { d: .4 }); add('pop', T.repost, { v: .6 });
  for (let k = 0; k < 6; k++) add('blip', T.plus50 + k * .08, { v: .35 }); add('pop', T.chip, { v: .7 });
  add('keys', T.buy, { d: 1.2 }); add('pop', T.ticket, { v: .6 }); add('ding', T.ticket + .3, { v: .5 });
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .4 });
  add('pop', T.q0); add('pop', T.cards); add('pop', T.cards + .1); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
