// Le budget — Histoire 3 « Piazza Affari », Reel 3 · Sitcom Toon, palette Milano · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, rr, rect, dot, text, screenRect, reset } from './toon.js';
import { ines, hand, PAL } from './chars.js';
import { C3, lorenzo, giulia, tinyCup } from './chars3.js';
import * as Wd from './worlds.js';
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
function L(t, o = {}) {
  const m = talkWho('LORENZO', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1800, s: 1.3, face: -1, lid: .3, look: [.4, 0], blink: autoBlink(tq, 17), mouth: { o: m.o, w: m.w, sm: .5, skew: .4 }, headTilt: Math.sin(tq * 1.2) * .03 - .02, sq: 1 + .008 * Math.sin(tq * 2.6), ...o };
}
function G(t, o = {}) {
  const m = talkWho('GIULIA', t, true), tq = q(t);
  return { t: tq, x: 560, y: 1500, s: 1.4, face: -1, lid: .38, look: [.3, 0], blink: autoBlink(tq, 23), mouth: { o: m.o * .9, w: m.w, sm: .1 }, headTilt: m.talking ? (m.o - .3) * .05 : Math.sin(tq * .9) * .02, ...o };
}
const dim = a => { reset(); fillOnly(rect(-10, -10, W + 20, H + 20), `rgba(42,29,24,${a})`, { boil: 0 }); };
const cupL = { h: [40, 120], bend: -30, kind: 'fist', prop: (hp) => tinyCup(hp[0] + 6, hp[1] - 24, 1.1) };
const desk = (t) => M3.deskMilan(t);
function greenButton(t, x, y, pressed) {
  shape(ell(x, y + 20 + (pressed ? 10 : 0), 120, 44, 30), { fill: MI.greenS, lw: 7 });
  shape(ell(x, y + (pressed ? 10 : 0), 110, 40, 30), { fill: pressed ? '#5fb37d' : MI.green, lw: 7 });
}

// ———————————————————— shots ————————————————————
const SH = {};
SH.recap = (t) => { cam(540, 960, lerp(1.0, 1.04, ss(seg(t, 0, T.hook)))); M3.thermoScene(t, T, TXT, { level: 225 / 330, marks: false, label: false }); dim(.45); };
function hookFrame(t) {
  cam(540, 960, 1); M3.tableScene(t, { open: 0 });
  ines(I(t, { x: 290, y: 2080, s: 1.1, look: [.7, -.2], brow: -.2, armR: { h: [60, 60], bend: 30, kind: 'fist' } }));
  ines(I(t, { x: 790, y: 2080, s: 1.1, face: -1, look: [.7, -.2], brow: .3, armR: { h: [-30, 140], bend: 20 }, armL: { h: [30, 140], bend: -20 } }));
}
SH.hook = hookFrame;
SH.aBuy = (t) => {
  const z = lerp(1.0, 1.04, ss(seg(t, T.aBuy, T.aDate))); cam(540, 960, z); desk(t);
  const pressed = t >= T.tapA && t < T.tapA + .25;
  ines(I(t, { x: 380, y: 2180, s: 1.85, noLegs: true, look: [.7, .3], brow: -.1, armR: { h: [190, lerp(-30, 40, clamp((t - T.aBuy) / .7, 0, 1)) + (pressed ? 20 : 0)], bend: 30, kind: 'point' } }));
  reset(); cam(540, 960, z); M3.deskFrontMi(t, { top: 1640 }); greenButton(t, 860, 1630, pressed);
};
SH.aDate = (t) => { cam(540, 960, 1); desk(t); dim(.55); cam(540, 960, 1); M3.calendar(t, T.aDate, T.flip, TXT.date); };
SH.aEU = (t) => { cam(540, 960, lerp(1.0, 1.03, ss(seg(t, T.aEU, T.aThermo)))); M3.budgetDoc(t, T.stamp); };
SH.aThermo = (t) => {
  cam(540, 960, 1);
  const lv = lerp(225 / 330, 318 / 330, ss(clamp((t - T.rise[0]) / (T.rise[1] - T.rise[0]), 0, 1)));
  M3.thermoScene(t, T, TXT, { level: lv, marks: false, sweat: t > T.rise[1] ? 1 : 0 });
  const s = popIn(t, T.rateCard, .22);
  if (s > 0) { reset(); push(); translate(660, 560); scale(s); rotate(-.03); shape(rr(-360, -130, 720, 260, 40), { fill: MI.paper, lw: 8 }); Wd.sayWrapped('rate', eur(TXT.rate), 0, 0, 660, 84, { font: '800 70px "Baloo 2"', fill: MI.cloth }); pop(); }
};
SH.aSell = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.aSell, T.aBoard)))); desk(t);
  ines(I(t, { x: 470, y: 2160, s: 1.95, noLegs: true, look: [-.3, .4], brow: .6, lid: .3, mouth: { o: talkWho('INÈS', t, true).o, sm: -.6 }, armR: { h: [60, 90], bend: 20, kind: 'open' }, armL: { h: [-40, 100], bend: -20 } }));
};
function boardShot(t, t0, rows, lo) {
  cam(540, 960, 1); desk(t); dim(.55); cam(540, 960, 1);
  M3.scorePills(540, 800, 1, rows, [popIn(t, t0, .2), popIn(t, t0 + .15, .2)]);
  lorenzo(L(t, { x: 820, y: 2200, s: 1.5, noLegs: true, look: [-.6, -.2], raise: 1, ...lo }));
}
SH.aBoard = (t) => boardShot(t, T.boardA, TXT.boardA, { armL: cupL, armR: { h: [60, 60], bend: 40, kind: 'open' }, brow: .3 });
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .45;
  if (t < r1) {
    const ts = (T.rewind[0] - .01) - (t - r0) * 16, tt = Math.max(T.aBuy + .2, ts), [, , nm] = shotAt(tt);
    SH[nm](tt); REG.length = 0;
    reset(); for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    reset(); translate(0, (hash(Math.floor(t * 24)) - .5) * 10); push(); translate(130, 560); scale(1.2);
    shape([[0, -40], [0, 40], [-60, 0]], { fill: '#ffffff', lw: 6 }); shape([[64, -40], [64, 40], [4, 0]], { fill: '#ffffff', lw: 6 }); pop();
  } else {
    const u = ei(seg(t, r1, T.rewind[1]));
    reset(); translate(W / 2, H / 2); scale(lerp(1, 2.4, u)); translate(-lerp(540, 790, u), -lerp(960, 1500, u));
    hookFrame(T.aBuy - .01); REG.length = 0;
  }
};
SH.bWait = (t) => {
  cam(540, 960, lerp(1.0, 1.03, ss(seg(t, T.bWait, T.bBoard)))); desk(t);
  const tap = Math.floor(t * 4) % 2 ? 10 : 0;
  ines(I(t, { x: 320, y: 1880, s: 1.36, look: [.2, -.3], brow: .1, mouth: { o: talkWho('INÈS', t, true).o, sm: -.1 }, legs: [[0, 0], [8, -tap]], armR: { h: [-60, 40], bend: 40, kind: 'fist' }, armL: { h: [80, 40], bend: -40, kind: 'fist' } }));
  lorenzo(L(t, { x: 790, y: 1880, s: 1.36, look: [-.8, 0], raise: .9, armL: cupL }));
  M3.autumnLeaf(t, T.bWait + .2, 700);
};
SH.bBoard = (t) => {
  const w = t >= T.detto && t < T.detto + 1.3, wag = w ? Math.sin((t - T.detto) * 16) * .35 : 0;
  boardShot(t, T.boardB, TXT.boardB, { armL: cupL, armR: w ? { h: [-40 + wag * 60, -150], bend: -30, kind: 'point' } : { h: [20, 150], bend: 14 }, wink: t > T.detto + 1.0 && t < T.detto + 1.5 });
};
SH.lesson = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.lesson, T.rule)))); desk(t);
  const talking = talkWho('GIULIA', t).talking;
  giulia(G(t, { x: 600, y: 1520, s: 1.5, look: [-.6, .05], armR: talking ? { h: [70, -30 + Math.sin(t * 5) * 14], bend: 30, kind: 'pinch' } : { h: [10, 140], bend: 16 } }));
  M3.deskFrontMi(t, { top: 1450, moka: true, mokaX: 230, mokaS: 1.0 });
};
SH.rule = (t) => {
  cam(540, 960, 1);
  M3.seesawScene(t, T, TXT, .22, { dir: 1, arrows: 1, pop: { t0: 1e9 } });
  const s = popIn(t, T.ruleCard, .22);
  if (s > 0) { reset(); push(); translate(540, 1720); scale(s); shape(rr(-470, -150, 940, 300, 40), { fill: MI.paper, lw: 8 }); Wd.sayWrapped('rule', TXT.rule, 0, 0, 860, 74, { font: '800 60px "Baloo 2"', fill: INK }); pop(); }
};
function juniorsFrame(t) {
  cam(540, 960, 1.0); desk(t);
  ines(I(t, { x: 290, y: 1760, s: 1.42, look: [.9, 0], brow: -.3, mouth: { o: 0, sm: -.1 } }));
  lorenzo(L(t, { x: 790, y: 1780, s: 1.42, look: [.9, 0], raise: 1, armL: cupL }));
}
SH.mission = (t) => { juniorsFrame(t); dim(.55 * (1 - clamp((t - T.shrink[0]) / .4, 0, 1))); };
SH.date3 = (t) => { cam(540, 960, 1); desk(t); dim(.55); cam(540, 960, 1); M3.calendar(t, T.date3, T.flip3, TXT.date3); };
SH.intesa = (t) => {
  cam(540, 960, lerp(1.0, 1.03, ss(seg(t, T.intesa, T.alert)))); desk(t);
  const talking = talkWho('GIULIA', t).talking;
  giulia(G(t, { x: 600, y: 1880, s: 1.35, look: [-.6, -.2], armR: talking ? { h: [70, -30 + Math.sin(t * 5) * 14], bend: 30, kind: 'open' } : { h: [10, 140], bend: 16 } }));
  M3.deskFrontMi(t, { top: 1800, moka: true, mokaX: 200, mokaS: .9 });
  M3.bankCard(t, T.card, TXT.card);
};
SH.alert = (t) => { cam(540, 960, 1); desk(t); dim(.5); cam(540, 960, 1); M3.alertPhone(t, T.notif, TXT.notif); };
SH.night = (t) => { cam(540, 1000, lerp(1.0, 1.05, ss(seg(t, T.night, T.stop)))); M3.piazzaScene(t, { tram: false }); M3.nightOver(t); };
SH.stop = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.stop, T.choice)))); desk(t);
  lorenzo(L(t, { x: 520, y: 2180, s: 1.9, noLegs: true, look: [.5, -.3], raise: 1, lid: .4, armL: cupL,
    armR: { h: [120, -100], bend: 30, kind: 'fist', prop: (hp) => { push(); translate(hp[0] + 10, hp[1] - 40); shape(rr(-30, -56, 60, 112, 12), { fill: '#1e1a18', lw: 5 }); pop(); } } }));
  M3.chuteBubble(t, T.chute, 760, 560);
};
SH.choice = (t) => { cam(540, 960, 1.0); M3.tableScene(t, { open: popOpen(t - T.choice) }); };

// ———————————————————— overlays ————————————————————
function corner(t) {
  const nm = shotAt(t)[2];
  const st = (t >= T.rise[0] && t < T.aBoard) ? 2 : (t >= T.alert && t < T.stop) ? 1 : 0;
  reset(); M3.cornerMoka(t, st);
  if (nm === 'aBoard' || nm === 'bBoard' || nm === 'rewind') return;
  if (t >= T.slam[0]) { reset(); M3.missionSlam(t, T, TXT, popIn); return; }
  reset(); M3.duelBoard(880, 248, .9, { mission: TXT.mission2, score: TXT.score });
}
function tag(t) {
  for (const [str, a, b] of TXT.clock) {
    if (t < a || t >= b) continue;
    const n = Math.min(str.length, Math.floor((t - a) / .03) + 1);
    g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 50px VT323'; const w = g.measureText(str).width;
    reset(); shape(rr(50, 440, w + 48, 68, 10), { fill: MI.green, lw: 6 });
    text(str.slice(0, n), 74, 476, { font: '400 50px VT323', fill: '#ffffff', align: 'left' });
    REG.push({ id: 'tag' + str, text: str, x0: 74, y0: 450, x1: Math.round(74 + w), y1: 500 });
  }
}
function recapText(t) {
  if (t < T.recap || t >= T.hook) return;
  const s = popIn(t, T.recap);
  reset(); push(); translate(540, 640); scale(s); translate(-540, -640);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 640, 940, 76, { font: '800 64px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitle(t) {
  if (t < T.hookTitle || t >= T.aBuy) return;
  const s = popIn(t, T.hookTitle, .25);
  reset(); push(); translate(540, 620); scale(s); rotate(-.03);
  Wd.sayWrapped('hook', TXT.hook, 0, 0, 940, 110, { font: '400 84px Bungee', fill: '#fff3d6', outlineW: 18, outlineCol: INK });
  pop();
}
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], LORENZO: [C3.suit, INK], GIULIA: [C3.scarf, '#ffffff'], };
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
const SUB_Y = { aEU: 1760, aThermo: 1820, aSell: 1440, aBoard: 1320, bBoard: 1320, intesa: 1500, night: 1700, stop: 1440 };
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
  if (qa > 0) { reset(); push(); translate(540, 560); scale(qa); say('question', eur(TXT.question), 0, 0, { font: '800 80px "Baloo 2"', fill: '#ffd23f', outlineW: 14 }); pop(); }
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
  corner(t); tag(t); recapText(t); hookTitle(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('pop', T.recap, { v: .5 }); add('swish', T.hook - .05, { v: .5 }); add('pop', T.hookTitle, { v: .6 });
  add('swish', T.aBuy - .05, { v: .5 }); for (let i = 0; i < TXT.clock[0][0].length; i++) add('type', TXT.clock[0][1] + i * .03, { v: .4 }); add('click', T.tapA);
  for (let k = 0; k < 6; k++) add('flip', T.flip[0] + k * (T.flip[1] - T.flip[0]) / 6, { v: .6 }); add('pop', T.flip[1], { v: .5 });
  add('swish', T.aEU - .05, { v: .5 }); add('slam', T.stamp, { v: .8 });
  add('swish', T.aThermo - .05, { v: .5 }); add('rise', T.rise[0], { d: T.rise[1] - T.rise[0] }); add('pop', T.rateCard, { v: .6 }); add('gurgle', T.rise[0], { d: T.aBoard - T.rise[0] });
  add('swish', T.aSell - .05, { v: .4 });
  add('swish', T.aBoard - .05, { v: .5 }); add('pop', T.boardA, { v: .7 }); add('pop', T.boardA + .15, { v: .7 });
  add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .4 }); add('whoosh', T.rewind[1] - .45, { v: .7 });
  add('swish', T.bBoard - .05, { v: .5 }); add('pop', T.boardB, { v: .7 }); add('pop', T.boardB + .15, { v: .7 }); add('ting', T.detto + 1.05);
  add('swish', T.lesson - .05, { v: .4 }); add('swish', T.rule - .05, { v: .4 }); add('pop', T.ruleCard, { v: .6 });
  add('slam', T.slam[0]); add('pop', T.slam[1], { v: .7 }); add('pop', T.slam[2], { v: .7 }); add('whoosh', T.shrink[0], { v: .6 });
  for (let k = 0; k < 6; k++) add('flip', T.flip3[0] + k * (T.flip3[1] - T.flip3[0]) / 6, { v: .6 }); add('pop', T.flip3[1], { v: .5 });
  add('swish', T.intesa - .05, { v: .4 }); add('pop', T.card, { v: .6 });
  add('swish', T.alert - .05, { v: .4 }); add('ping', T.notif); add('buzz', T.notif, { d: .6 }); add('gurgle', T.alert, { d: T.stop - T.alert });
  add('swish', T.night - .05, { v: .4 }); add('swish', T.stop - .05, { v: .4 }); add('pop', T.chute, { v: .5 });
  add('clink', T.choice + .05, { v: .7 }); add('clink', T.choice + .2, { v: .6 });
  for (const x of [T.q0, T.question, T.cardA, T.cardB]) add('pop', x); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
