// Qui t'a vendu tes actions ? — Histoire 2, Reel 2 · Sitcom Toon Tunis · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import { C2, malek, jar, sparkle, sami, goldWatch } from './chars2.js';
import * as Wd from './worlds.js';
import * as V from './worlds2.js';
import * as X from './worlds3.js';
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
SH.recap = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, 0, T.hook))));
  if (t < 1.3) V.soukScene(V.WP2.souk, t, {}); else V.factoryScene(V.WP2.nabeul, t, 1);
  dim(.45);
};
function hookFrame(t) {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.7);
  const op = popOpen(t - T.hook - .1);
  Wd.portal(285, 780, 120, t, { open: op }); Wd.portal(795, 780, 120, t, { open: op, spin: -1 });
  ines(I(t, { x: 300, y: 2060, s: 1.05, look: [.7, -.2], brow: -.2, armR: { h: [60, 60], bend: 30, kind: 'fist' } }));
  ines(I(t, { x: 780, y: 2060, s: 1.05, face: -1, look: [.7, -.2], brow: .3, armR: { h: [-30, 140], bend: 20 }, armL: { h: [30, 140], bend: -20 } }));
}
SH.hook = (t) => {
  if (t < T.rushA[0]) { hookFrame(t); return; }
  const u = ei(seg(t, T.rushA[0], T.rushA[1]));
  hookFrame(t); cam(lerp(540, 285, u), lerp(960, 780, u), lerp(1, 7, u)); Wd.portal(285, 780, 120, t, { open: 1 });
};
SH.aQueue = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.aQueue, T.aServed)))); X.street(X.SOUK_A, t, { dispenser: true });
  X.queue(t, { n: 12, back: [420, 1180] });
  const wk = q(t);
  malek(Mk(t, { x: 600, y: 880, s: .4, face: 1, look: [.3, 0], glint: .7 + .3 * Math.sin(t * 9) }));
  ines(I(t, { x: 250, y: 1320, s: .62, look: [.6, -.3], brow: .5, armR: { h: [70, 40], bend: 30, kind: 'fist' } }));
  reset(); X.ticketCard(800, 1060, .9, TXT.ticket, popIn, t, T.ticket);
  V.bubble(t, T.bubbleA, 'bubbleA', TXT.bubbleA, 1470, X.SOUK_A, popIn, { h: 340, size: 52, lh: 64 });
};
SH.aServed = (t) => {
  cam(540, 960, 1); X.counter(X.SOUK_A, t, { seller: 'shadow', lit: 0 });
  for (let k = 0; k < 3; k++) { const u = clamp((t - T.served - .2 - k * .35) / .6, 0, 1); if (u > 0) jar(540 + (k - 1) * 160, lerp(1150, 1260, u), lerp(.5, .8, u), { t }); }
  const s = popIn(t, T.served, .2);
  reset(); push(); translate(540, 1560); scale(s);
  shape(rr(-420, -230, 840, 460, 40), { fill: '#fff8e8', lw: 8 });
  say('servedL', TXT.served[0], 0, -150, { font: '800 56px "Baloo 2"', fill: INK });
  say('servedV', eur(TXT.served[1]), 0, -20, { font: '800 150px "Baloo 2"', fill: INK });
  shape(rr(-170, 80, 340, 100, 30), { fill: V.OCHRE, lw: 6 }); say('servedP', eur(TXT.served[2]), 0, 132, { font: '800 62px "Baloo 2"', fill: INK });
  pop();
};
SH.aReveal = (t) => {
  const lit = clamp((t - T.aReveal - .15) / .35, 0, 1);
  cam(540, 960, lerp(1.0, 1.08, ss(seg(t, T.aReveal, T.aComm))));
  X.counter(X.SOUK_A, t, { seller: lit < 1 ? 'shadow' : 'malek', lit, mk: Mk(t, { look: [0, .05], wink: t >= T.wink && t < T.wink + .5 }) });
  goldWatch(700, 1180, -.2, 1.6, t >= T.glint ? Math.max(0, 1 - (q(t) - T.glint) / .7) + .3 : 0);
};
SH.aComm = (t) => {
  cam(540, 960, 1); X.street(X.SOUK_A, t, {}); X.queue(t, { n: 12, back: [420, 1180] }); dim(.5);
  reset(); X.pressCard(t, T.comm, TXT.comm, popIn, X.SOUK_A);
};
SH.aTurn = (t) => {
  cam(540, 960, 1); X.street(X.SOUK_A, t, {});
  const sw = clamp((t - T.turn[0]) / (T.turn[1] - T.turn[0]), 0, 1);
  X.queue(t, { n: 12, back: [420, 1180], seller: sw });
  ines(I(t, { x: 250, y: 1320, s: .62, look: [.3, -.4], brow: 1, sweat: t, nerv: .4, armR: { h: [80, -60], bend: 40, kind: 'open' } }));
  for (let k = 0; k < 3; k++) { const u = clamp((t - T.close - .2 - k * .25) / .8, 0, 1); if (u > 0 && u < 1) jar(330 + u * 300, 1080 - Math.sin(u * Math.PI) * 300, .35, { t }); }
  reset(); X.fallChart(120, 380, 840, 420, clamp((t - T.turn[0]) / .9, 0, 1), true, t);
  if (t >= T.close) { const s = popIn(t, T.close, .18); reset(); push(); translate(780, 720); scale(s); shape(rr(-190, -70, 380, 140, 30), { fill: V.PIM, lw: 7 }); say('close', eur(TXT.close), 0, 4, { font: '800 92px "Baloo 2"', fill: '#ffffff' }); pop(); }
};
function boardShot(t, W_, t0, B) { cam(540, 960, 1); X.street(W_, t, {}); X.queue(t, { n: 12, back: [420, 1180], seller: W_ === X.SOUK_A ? 1 : 0 }); dim(.55); reset(); X.scoreCard(540, 900, 1, B[0], B[1], { pops: [1, popIn(t, t0, .2), popIn(t, t0 + .1, .2)] }); }
SH.aBoard = (t) => boardShot(t, X.SOUK_A, T.boardA, TXT.boardA);
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .5;
  if (t < r1) {
    const ts = (T.rewind[0] - .01) - (t - r0) * 22, tt = Math.max(T.aQueue + .2, ts), [, , nm] = shotAt(tt);
    SH[nm](tt); REG.length = 0;
    reset(); for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    reset(); translate(0, (hash(Math.floor(t * 24)) - .5) * 10); push(); translate(130, 470); scale(1.2);
    shape([[0, -40], [0, 40], [-60, 0]], { fill: '#ffffff', lw: 6 }); shape([[64, -40], [64, 40], [4, 0]], { fill: '#ffffff', lw: 6 }); pop();
  } else {
    const u = ei(seg(t, r1, T.rewind[1]));
    hookFrame(T.rushA[0] - .01); REG.length = 0;
    cam(lerp(540, 795, u), lerp(960, 780, u), lerp(1, 7, u)); Wd.portal(795, 780, 120, t, { open: 1, spin: -1 });
  }
};
SH.bOut = (t) => {
  cam(540, 960, 1); X.street(X.SOUK_B, t, {}); X.queue(t, { n: 12, back: [420, 1180] });
  const w = clamp((t - T.bOut) / 1.2, 0, 1);
  ines(I(t, { x: lerp(330, 220, w), y: lerp(1500, 1880, w), s: lerp(.8, 1.1, w), look: t >= T.samiPhone ? [.2, .5] : [.8, 0], brow: .1, legs: [[Math.sin(t * 9) * 16 * (1 - w), 0], [-Math.sin(t * 9) * 16 * (1 - w), 0]] }));
  malek(Mk(t, { x: 840, y: 1880, s: 1.1, face: -1, look: [.6, 0], raise: 1, armL: { h: [60, 110], bend: -50 }, armR: { h: [-50, 120], bend: 50 } }));
  if (t >= T.samiPhone) {
    const s = popIn(t, T.samiPhone, .2);
    reset(); push(); translate(540, 760); scale(s); translate(-540, -760);
    V.phone(540, 760, 460, 820, (w_, h_) => {
      fillOnly(rect(0, 0, w_, h_), X.SOUK_B.sky[0], { boil: 0 }); fillOnly(rect(0, h_ * .55, w_, h_), X.SOUK_B.ground, { boil: 0 });
      for (let k = 0; k < 4; k++) X.person(80 + k * 110, h_ * .62, .55, k + 3, t);
      sami({ x: w_ / 2, y: h_ + 20, s: .9, mouth: { o: .3 } });
      for (let k = 0; k < 5; k++) jar(w_ / 2 - 120 + k * 60, h_ - 150 - (k % 2) * 40, .38, { t });
    }, { story: 1 });
    pop();
  }
};
SH.bSell = (t) => {
  cam(540, 960, 1); X.counter(X.SOUK_B, t, { seller: 'malek', lit: 1, mk: Mk(t, { look: [0, .1], mouth: { o: .2, sm: .6, skew: .5 } }) });
  for (let k = 0; k < 6; k++) { const u = ((t - T.bSell) * 1.4 + k / 6) % 1; V.banknote(540 + (k - 2.5) * 140 + Math.sin(u * 6) * 20, lerp(1700, 1100, u), 1.6, Math.sin(k) * .3); }
  const cs = popIn(t, T.commB, .2);
  if (cs > 0) { reset(); push(); translate(260, 420); rotate(-.1); scale(.35 * cs); shape(rect(-420, -520, 840, 1000), { fill: '#fbf8f2', lw: 14 }); fillOnly(rect(-420, -520, 840, 150), V.PIM, { boil: .2 }); for (let k = 0; k < 9; k++) fillOnly(rect(-340, -280 + k * 80, 600 - (k % 3) * 120, 26), '#d8d2c4', { boil: .2 }); pop(); }
  reset(); if (t >= T.fallB[0]) X.fallChart(560, 300, 440, 260, clamp((t - T.fallB[0]) / (T.fallB[1] - T.fallB[0]), 0, 1), false, t);
};
SH.bBoard = (t) => boardShot(t, X.SOUK_B, T.boardB, TXT.boardB);
SH.lesson = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.lesson, T.lessonCard)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, tea: false });
  const u = clamp((t - T.teaDown + .4) / .4, 0, 1); V.teaGlass(880, lerp(1500, 1724, eo(u)), 1.3, t);
};
SH.lessonCard = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55);
  V.bubble(t, T.card, 'card', TXT.card, 900, Wk, popIn, { h: 520, size: 66, lh: 82, tail: 'none' });
};
function juniorsAtDesks(t) {
  cam(540, 960, 1.0); V.deskTunis(Wk, t);
  ines(I(t, { x: 290, y: 1740, s: 1.42, look: [.2, -.1], brow: .2 }));
  malek(Mk(t, { x: 790, y: 1760, s: 1.42, face: -1, look: [-.2, -.1], armL: { h: [60, 110], bend: -50 }, armR: { h: [-50, 120], bend: 50 } }));
}
SH.mission = (t) => { juniorsAtDesks(t); dim(.55 * (1 - clamp((t - T.shrink[0]) / .4, 0, 1))); };
SH.book = (t) => { cam(540, 960, 1); V.deskTunis(Wk, t); dim(.3); reset(); X.bookScreen(Wk, t, TXT, popIn, T.bookTxt); };
SH.fund = (t) => { cam(540, 960, 1); X.fundScreen(Wk, t, TXT, popIn, T.fundTxt); };
SH.aval = (t) => { cam(540, 960, 1); X.avalanche(t, T, TXT); };
SH.pause = (t) => {
  cam(540, 960, 1); X.pauseScene(t, T.pause);
  V.blockedBanner(t, { blocked: T.pause }, { blocked: TXT.pause }, popIn, { y: 1110 });
  V.bubble(t, T.bubbleP, 'bubbleP', TXT.bubbleP, 1500, Wk, popIn, { h: 380, size: 52, lh: 64, tail: 'none' });
};
SH.order = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t);
  const ty = Math.floor(t * 12) % 2 ? 8 : -8;
  malek(Mk(t, { x: 540, y: 2150, s: 1.8, face: 1, noLegs: true, look: [0, .6], raise: .7, armR: { h: [20, 150 + ty], bend: 30, kind: 'fist' }, armL: { h: [-20, 150 - ty], bend: -30, kind: 'fist' } }));
  V.deskFrontT(Wk, t, { top: 1700, noMonitor: true, tea: false });
  reset(); X.orderTicket(t, T.orderTxt, TXT, popIn);
};
SH.choice = (t) => {
  cam(540, 960, 1.0); V.deskTunis(Wk, T.choice); REG.length = 0; dim(.78);
  const op = popOpen(t - T.choice);
  Wd.portal(285, 700, 130, t, { open: op, letter: 'A' }); Wd.portal(795, 700, 130, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
function corner(t) {
  const nm = shotAt(t)[2];
  reset(); V.cornerJar(t, 0);
  if (t >= T.pause) { reset(); jar(126, 330, .55, { t, steam: 1 }); }
  if (nm === 'aBoard' || nm === 'bBoard' || nm === 'choice' && false) return;
  if (t >= T.slam[0]) {
    const s0 = popIn(t, T.slam[0], .18), u = eo(clamp((t - T.shrink[0]) / (T.shrink[1] - T.shrink[0]), 0, 1));
    const cx = lerp(540, 880, u), cy = lerp(820, 248, u), k = lerp(1, .42, u);
    reset();
    if (u < 1) { push(); translate(cx, cy); rotate(t * .4); for (let i = 0; i < 16; i++) { const a = i / 16 * TAU; fillOnly([[0, 0], [Math.cos(a) * 1400, Math.sin(a) * 1400], [Math.cos(a + .12) * 1400, Math.sin(a + .12) * 1400]], `rgba(255,255,255,${.12 * (1 - u)})`, { boil: 0 }); } pop(); }
    X.scoreCard(cx, cy, k * s0, TXT.mission[0], TXT.mission[2], { date: TXT.mission[1], reg: u < 1, pops: [1, popIn(t, T.slam[1], .16), popIn(t, T.slam[2], .16)], rot: -.05 * (1 - u) });
    return;
  }
  let rows = [['INÈS', '0'], ['MALEK', '0']];
  if (t >= T.rewind[0] - .01 && t < T.rewind[0]) rows = TXT.boardA[1];
  if (t >= T.boardB + .5 && t < T.slam[0]) rows = TXT.boardB[1];
  reset(); X.scoreCard(880, 248, .42, 'MISSION 1', rows, { reg: false });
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
  reset(); push(); translate(540, 500); scale(s); translate(-540, -500);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 500, 940, 70, { font: '800 60px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitles(t) {
  if (t < T.hookWords[0] || t >= T.aQueue) return;
  TXT.hook.forEach((str, i) => {
    const t0 = T.hookWords[i]; if (t < t0) return;
    const s = popIn(t, t0, .25), y = 1080 + i * 140, size = 96;
    reset(); push(); translate(540, y); scale(s); rotate(-.03); translate(-540, -y);
    text(str.toUpperCase(), 548, y + 9, { font: `400 ${size}px Bungee`, fill: V.PIM, outlineW: 20, outlineCol: INK });
    text(str.toUpperCase(), 540, y, { font: `400 ${size}px Bungee`, fill: '#fff3d6', outlineW: 20, outlineCol: INK });
    pop();
    REG.push({ id: 'hook' + i, text: str, x0: 60, y0: y - 50, x1: 1020, y1: y + 50 });
  });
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
const SUB_Y = { bOut: 1000 };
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
    reset(); push(); translate(x + 230, 1110); scale(s); translate(-230, -230);
    shape(rr(0, 0, 460, 460, 32), { fill: '#fff8e8', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 }); text(L, 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 240, 400, 54, { font: '800 44px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1450); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
}

function render(t) {
  REG.length = 0;
  frame(t, { amp: .85 }); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  corner(t); tag(t); recapText(t); hookTitles(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('pop', T.recapText[0], { v: .5 }); add('swish', T.hook - .05, { v: .5 }); add('portalOpen', T.hook + .1, { v: .7 });
  T.hookWords.forEach(x => add('slam', x, { v: .6 })); add('whoosh', T.rushA[0], { v: .8 });
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('ticket', T.ticket - .05); add('pop', T.ticket, { v: .5 }); add('pop', T.bubbleA, { v: .6 });
  add('swish', T.aServed - .05, { v: .5 }); for (let k = 0; k < 3; k++) add('clink', T.served + .2 + k * .35, { v: .5 }); add('pop', T.served, { v: .5 });
  add('lamp', T.aReveal + .15); add('ting', T.glint); add('pop', T.wink, { v: .4 });
  add('paper', T.comm); add('fall', T.turn[0] + .2, { d: 1.2 }); add('pop', T.close, { v: .6 });
  add('pop', T.boardA, { v: .7 }); add('blip', T.boardA + .1, { v: .6 });
  add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .5 }); add('whoosh', T.rewind[1] - .5, { v: .7 });
  add('buzz', T.samiPhone - .1, { d: .5 }); add('pop', T.samiPhone, { v: .5 });
  add('swish', T.bSell - .05, { v: .5 }); for (let k = 0; k < 5; k++) add('cash', T.bSell + .2 + k * .3, { v: .4 }); add('paper', T.commB); add('fall', T.fallB[0], { d: 1.0, v: .6 });
  add('pop', T.boardB, { v: .7 }); add('blip', T.boardB + .1, { v: .6 });
  add('clink', T.teaDown, { v: .7 }); add('pop', T.card, { v: .6 });
  add('slam', T.slam[0]); add('pop', T.slam[1], { v: .6 }); add('pop', T.slam[2], { v: .6 }); add('whoosh', T.shrink[0], { v: .6 });
  add('pop', T.bookTxt, { v: .6 }); add('alarm', T.fund, { d: 2.4 }); add('pop', T.fundTxt, { v: .6 });
  add('avalanche', T.aval, { d: T.gap - T.aval + .3 }); T.sweep.forEach(x => add('thud', x, { v: .6 })); add('slam', T.pause, { v: .8 });
  add('clock', T.pause + .3, { d: T.order - T.pause - .3 }); add('pop', T.bubbleP, { v: .6 });
  add('keys', T.order, { d: 1.2 }); add('pop', T.orderTxt, { v: .6 });
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .4 });
  add('pop', T.q0); add('pop', T.cards); add('pop', T.cards + .1); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
