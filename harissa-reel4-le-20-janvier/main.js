// Le 20 janvier — Histoire 2, Reel 4 (final) · Sitcom Toon Tunis · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import { C2, malek, jar, zohra } from './chars2.js';
import * as Wd from './worlds.js';
import * as V from './worlds2.js';
import * as X from './worlds3.js';
import * as Y from './worlds4.js';
import * as Z5 from './worlds5.js';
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
function Zh(t, o = {}) {
  const m = talkWho('ZOHRA', t), tq = q(t);
  return { t: tq, x: 700, y: 1720, s: 1.25, face: -1, lid: .3, look: [.3, 0], blink: autoBlink(tq, 23), mouth: { o: m.o * .9, w: m.w, sm: .5 }, headTilt: Math.sin(tq * 1.0) * .03, ...o };
}
const dim = a => { reset(); fillOnly(rect(-10, -10, W + 20, H + 20), `rgba(18,24,48,${a})`, { boil: 0 }); };

// ———————————————————— shots ————————————————————
const SH = {};
SH.recap = (t) => { cam(540, 960, lerp(1.0, 1.04, ss(seg(t, 0, T.hook)))); Y.consensusScene(t, { plus50: -1, chip: 1e9 }, TXT, popIn); dim(.35); };
SH.hook = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55);
  const s = popIn(t, T.calendar, .22);
  if (s > 0) {
    reset(); push(); translate(540, 640); scale(s);
    shape(rr(-260, -300, 520, 600, 26), { fill: '#fbf8f2', lw: 8, shade: () => fillOnly(rect(-270, -310, 540, 130), V.PIM, { boil: .2 }) });
    for (let i = 0; i < 6; i++) shape(ell(-200 + i * 80, -300, 14, 22, 12), { fill: '#9aa4b8', lw: 4 });
    Wd.sayWrapped('date', TXT.date, 0, 40, 440, 120, { font: '800 120px "Baloo 2"', fill: INK });
    pop();
  }
};
function thermoLevel(t) { const f = clamp((t - T.fill[0]) / (T.fill[1] - T.fill[0]), 0, 1), d = clamp((t - T.drop[0]) / (T.drop[1] - T.drop[0]), 0, 1); return lerp(0, 50, eo(f)) - 15 * eo(d); }
SH.thermo = (t) => { cam(540, 960, 1); Z5.thermo(t, thermoLevel(t), T, TXT, popIn); };
SH.react = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t);
  if (t < VO.c4 - .1) ines(I(t, { x: 380, y: 2010, s: 1.6, noLegs: true, look: [.5, -.1], brow: .9, eyeS: 1.08, armR: { h: [90, -10], bend: 40, kind: 'open' } }));
  else { karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 })); V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, teaX: 880 }); }
};
function forkFrame(t) { cam(540, 960, 1); V.deskTunis(Wk, t); dim(.75); const op = popOpen(t - T.forkOpen); Wd.portal(285, 900, 140, t, { open: op }); Wd.portal(795, 900, 140, t, { open: op, spin: -1 }); }
SH.fork = (t) => {
  if (t < T.rushA[0]) { forkFrame(t); return; }
  const u = ei(seg(t, T.rushA[0], T.rushA[1])); forkFrame(t); cam(lerp(540, 285, u), lerp(960, 900, u), lerp(1, 7, u)); Wd.portal(285, 900, 140, t, { open: 1 });
};
SH.aChart = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.35);
  const p = t < T.lab2 ? .5 * clamp((t - T.dipA[0]) / (T.dipA[1] - T.dipA[0]), 0, 1) : .5 + .5 * clamp((t - T.riseA[0]) / (T.riseA[1] - T.riseA[0]), 0, 1);
  reset(); Z5.chart(90, 360, 900, 640, p, t);
  reset(); Z5.label('labA', TXT.labA, 440, 1160, popIn(t, T.lab1, .2), V.PIM);
  reset(); Z5.label('lab2', TXT.lab2, 440, 1400, popIn(t, T.lab2, .2), '#1f9a55');
  ines(I(t, { x: 880, y: 2120, s: 1.2, face: -1, noLegs: true, look: [.5, -.6], brow: t < T.lab2 ? .9 : -.2, armR: { h: [60, 60], bend: 30 } }));
};
function board(t, t0, B, mood) {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55);
  reset(); X.scoreCard(540, 760, 1, B[0], B[1], { pops: [1, popIn(t, t0, .2), popIn(t, t0 + .1, .2)] });
  malek(Mk(t, { x: 760, y: 2150, s: 1.6, face: -1, noLegs: true, look: [-.4, -.2], brow: mood === 'shrug' ? .6 : .2, raise: .8, mouth: { o: talkWho('MALEK', t).o, sm: mood === 'shrug' ? -.2 : .5, skew: .4 },
    armL: mood === 'shrug' ? { h: [120, -40], bend: -40, kind: 'open' } : { h: [60, 110], bend: -50 }, armR: mood === 'shrug' ? { h: [-120, -40], bend: 40, kind: 'open' } : { h: [40, -150], bend: -40, kind: 'fist' } }));
}
SH.aBoard = (t) => board(t, T.boardA, TXT.boardA, 'shrug');
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .5;
  if (t < r1) {
    const ts = (T.rewind[0] - .01) - (t - r0) * 11, tt = Math.max(T.aChart + .2, ts), [, , nm] = shotAt(tt);
    SH[nm](tt); REG.length = 0;
    reset(); for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    reset(); translate(0, (hash(Math.floor(t * 24)) - .5) * 10); push(); translate(130, 470); scale(1.2);
    shape([[0, -40], [0, 40], [-60, 0]], { fill: '#ffffff', lw: 6 }); shape([[64, -40], [64, 40], [4, 0]], { fill: '#ffffff', lw: 6 }); pop();
  } else {
    const u = ei(seg(t, r1, T.rewind[1]));
    forkFrame(T.rushA[0] - .01); REG.length = 0;
    cam(lerp(540, 795, u), lerp(960, 900, u), lerp(1, 7, u)); Wd.portal(795, 900, 140, t, { open: 1, spin: -1 });
  }
};
SH.bBuy = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.35);
  if (t < T.labB - .05) { reset(); Z5.buyTicket(t, T.ticket, TXT, popIn); }
  else {
    reset(); Z5.chart(90, 360, 900, 640, .5 + .5 * clamp((t - T.riseB[0]) / (T.riseB[1] - T.riseB[0]), 0, 1), t);
    reset(); Z5.label('lab2', TXT.lab2, 440, 1160, popIn(t, T.labB, .2), '#1f9a55');
  }
  ines(I(t, { x: 880, y: 2120, s: 1.2, face: -1, noLegs: true, look: [.4, -.4], brow: -.3, mouth: { o: talkWho('INÈS', t).o, sm: .7 }, armR: { h: [60, 60], bend: 30 } }));
};
SH.bBoard = (t) => board(t, T.boardB, TXT.boardB, 'grin');
SH.lesson = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.lesson, T.lessonCard)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, teaX: 880 });
};
SH.lessonCard = (t) => { cam(540, 960, 1); V.deskTunis(Wk, t); dim(.55); V.bubble(t, T.card, 'card', TXT.card, 900, Wk, popIn, { h: 520, size: 62, lh: 78, tail: 'none' }); };
SH.rules = (t) => { cam(540, 960, 1); Z5.rulesScene(Wk, t, T, TXT, popIn); };
SH.verdict = (t) => { cam(540, 960, 1); Z5.verdict(Wk, t, T, TXT, popIn); };
SH.question = (t) => {
  cam(540, 960, 1); V.deskTunis(Wk, t); dim(.78);
  for (let k = 0; k < 3; k++) { const s = popIn(t, T.qTxt + .4 + k * .2, .2); if (s <= 0) continue; reset(); push(); translate(300 + k * 240, 1000); scale(s); shape(rr(-90, -110, 180, 220, 30), { fill: '#fff8e8', lw: 8 }); stroke([[-50, 60], [50, 60]], 10); pop(); }
  const s = popIn(t, T.qTxt);
  if (s > 0) { reset(); push(); translate(540, 560); scale(s); Wd.sayWrapped('question', eur(TXT.question), 0, 0, 920, 84, { font: '800 70px "Baloo 2"', fill: '#ffffff', outlineW: 13 }); pop(); reset(); Wd.handDownIcon(540, 1320, 2.0); }
};
SH.zohra = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.zohra, T.endCard)))); V.terraceScene(V.WP2.nabeul, t, { sx: 300, y0: 520 });
  const taste = clamp((t - T.zohra - .2) / .5, 0, 1), done = t > T.zohra + 1.4;
  zohra(Zh(t, { closed: t > T.zohra + .7, smile: .9, armR: { h: [lerp(20, -20, taste), lerp(150, -40, taste)], bend: lerp(14, 70, taste), kind: 'fist', prop: (hp) => { push(); translate(hp[0], hp[1]); rotate(-2.2); shape(rr(-5, 0, 10, 90, 5), { fill: '#d6dbe6', lw: 4 }); shape(ell(0, -10, 18, 13, 14), { fill: '#d6dbe6', lw: 4, shade: () => fillOnly(ell(0, -12, 13, 8, 12), C2.harissa, { boil: .3 }) }); pop(); } }, armL: { h: [40, 150], bend: -20, prop: (hp) => jar(hp[0] + 10, hp[1] + 40, .55, { t }) } }));
  reset(); Z5.samiLast(t, T.sami, popIn);
  reset(); Z5.teaserCard(t, T.teaser, TXT, popIn);
};
SH.endCard = (t) => { cam(540, 960, 1); Z5.endCard(Wk, t, T.brand, TXT, popIn); };

// ———————————————————— overlays ————————————————————
function corner(t) {
  const nm = shotAt(t)[2];
  if (['endCard', 'verdict'].includes(nm)) return;
  reset(); jar(126, 330, .55, { t });
  if (['aBoard', 'bBoard', 'zohra'].includes(nm)) return;
  reset(); X.scoreCard(880, 248, .42, 'MISSION 3', [['INÈS', '0'], ['MALEK', '0']], { reg: false });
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
  reset(); push(); translate(540, 1500); scale(s); translate(-540, -1500);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 1500, 940, 70, { font: '800 60px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitle(t) {
  if (t < T.hookTitle || t >= T.thermo) return;
  const s = popIn(t, T.hookTitle, .25), y = 1230;
  reset(); push(); translate(540, y); scale(s); rotate(-.03); translate(-540, -y);
  const L = ['LES CHIFFRES', 'TOMBENT.'];
  L.forEach((str, i) => { text(str, 548, y - 50 + i * 120 + 9, { font: '400 104px Bungee', fill: V.PIM, outlineW: 20, outlineCol: INK }); text(str, 540, y - 50 + i * 120, { font: '400 104px Bungee', fill: '#fff3d6', outlineW: 20, outlineCol: INK }); });
  pop();
  REG.push({ id: 'hookTitle', text: TXT.hookTitle, x0: 60, y0: y - 110, x1: 1020, y1: y + 120 });
}
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], MALEK: ['#5a3424', '#ffffff'], ZOHRA: ['#1f5fae', '#ffffff'] };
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
const SUB_Y = { aBoard: 1100, bBoard: 1100, zohra: 1180 };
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

function render(t) {
  REG.length = 0;
  frame(t, { amp: .85 }); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  corner(t); tag(t); recapText(t); hookTitle(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('pop', T.recapText[0], { v: .5 }); add('swish', T.hook - .05, { v: .5 }); add('paper', T.calendar, { v: .6 }); add('pop', T.calendar, { v: .5 });
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('slam', T.hookTitle, { v: .7 }); add('swish', T.thermo - .05, { v: .5 });
  add('rise', T.fill[0], { d: T.fill[1] - T.fill[0] }); add('pop', T.label50, { v: .6 }); add('paper', T.comm, { v: .7 }); add('pop', T.comm, { v: .6 }); add('fall', T.drop[0], { d: T.drop[1] - T.drop[0] });
  add('swish', T.react - .05, { v: .4 }); add('portalOpen', T.forkOpen, { v: .7 }); add('whoosh', T.rushA[0], { v: .8 });
  add('fall', T.dipA[0], { d: 1.2, v: .6 }); add('pop', T.lab1, { v: .6 }); add('rise', T.riseA[0], { d: T.riseA[1] - T.riseA[0], v: .6 }); add('pop', T.lab2, { v: .6 });
  add('pop', T.boardA, { v: .7 }); add('blip', T.boardA + .1, { v: .6 });
  add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .5 }); add('whoosh', T.rewind[1] - .5, { v: .7 });
  add('pop', T.ticket, { v: .6 }); add('ding', T.ticket + .3, { v: .5 }); add('rise', T.riseB[0], { d: T.riseB[1] - T.riseB[0], v: .6 }); add('pop', T.labB, { v: .6 });
  add('pop', T.boardB, { v: .7 }); add('blip', T.boardB + .1, { v: .6 });
  add('pop', T.card, { v: .6 });
  T.ruleT.forEach(x => { add('rattle', x - 1, { d: .7 }); add('lidpop', x - .3); add('pop', x, { v: .6 }); });
  add('slam', T.total, { v: .8 }); add('ting', T.total + .2); add('pop', T.table, { v: .6 }); add('pop', T.rowB, { v: .6 }); add('slam', T.winner, { v: .9 });
  add('pop', T.qTxt, { v: .6 }); for (let k = 0; k < 3; k++) add('pop', T.qTxt + .4 + k * .2, { v: .4 });
  add('swish', T.zohra - .05, { v: .5 }); add('gulp', T.zohra + .6, { v: .5 }); add('buzz', T.sami - .15, { d: .4 }); add('pop', T.sami, { v: .5 }); add('pop', T.teaser, { v: .6 });
  add('swish', T.endCard - .05, { v: .6 }); add('pop', T.brand, { v: .8 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
