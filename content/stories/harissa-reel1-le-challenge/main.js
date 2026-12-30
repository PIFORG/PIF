// Le challenge — Histoire 2, Reel 1 · Sitcom Toon Tunis · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import { C2, malek, zohra, jar, sparkle } from './chars2.js';
import * as Wd from './worlds.js';
import * as V from './worlds2.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, T, CUES, TXT, eur } from './story.js';

init(document.getElementById('c'));
const qs = new URLSearchParams(location.search);
const J = async f => { try { const r = await fetch(f); if (r.ok) return await r.json(); } catch (e) { } return null; };
const LINES = await J('lines.json'), DURS = (await J('voices/dur.json')) || {}, LIPS = (await J('voices/lips.json')) || {};
const LINE = Object.fromEntries(LINES.map(l => [l.id, l]));
const vdur = id => DURS[id] ?? LINE[id].text.length * .07;
const WP = V.WP2, REG = Wd.REG, say = Wd.say;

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
  return { t: tq, x: 300, y: 1560, s: 1.2, face: 1, look: [.5, 0], blink: autoBlink(tq, 3), nerv: .08, swing: Math.sin(tq * 2.1) * .04, mouth: { o: m.o, w: m.w, sm: .2 }, headTilt: Math.sin(tq * 1.3) * .02, sq: 1 + .01 * Math.sin(tq * 3), ...o };
}
function K(t, o = {}) {
  const m = talkWho('KARIM', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1460, s: 1.18, face: -1, lid: .5, look: [.3, 0], blink: autoBlink(tq, 11), mouth: { o: m.o * .85, w: m.w, sm: -.15 }, headTilt: m.talking ? (m.o - .3) * .05 : 0, sq: 1 + .006 * Math.sin(tq * 2.2), ...o };
}
function Mk(t, o = {}) {
  const m = talkWho('MALEK', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1700, s: 1.0, face: -1, lid: .38, look: [.4, 0], blink: autoBlink(tq, 17), mouth: { o: m.o, w: m.w, sm: .35, skew: .5 }, headTilt: Math.sin(tq * 1.1) * .02 - .03, sq: 1 + .008 * Math.sin(tq * 2.6), ...o };
}
function Z(t, o = {}) {
  const m = talkWho('ZOHRA', t, true), tq = q(t);
  return { t: tq, x: 760, y: 1700, s: 1.25, face: -1, lid: .3, look: [.3, 0], blink: autoBlink(tq, 23), mouth: { o: m.o * .9, w: m.w, sm: .45 }, headTilt: Math.sin(tq * 1.0) * .03, ...o };
}
const dim = a => { reset(); fillOnly(rect(-10, -10, W + 20, H + 20), `rgba(18,24,48,${a})`, { boil: 0 }); };
const phoneClip = (t, inner, o = {}) => { V.viralBg(t); reset(); const z = 1 + .03 * ss(clamp((t - (o.t0 ?? 0)) / 1.2)); push(); translate(540, 960); scale(z); translate(-540, -960); V.phone(540, 960, 820, 1560, inner, o); pop(); };

// ———————————————————— shots ————————————————————
const SH = {};
SH.lea = (t) => {
  phoneClip(t, (w, h) => V.leaVideo(w, h, t, T), { t0: 0 });
  const hs = popIn(t, T.hashtag, .2);
  if (hs > 0) { reset(); push(); translate(540, 330); scale(hs); rotate(-.04); text(TXT.hashtag, 6, 6, { font: '400 60px Bungee', fill: V.PIM, outlineW: 14 }); say('hashtag', TXT.hashtag, 0, 0, { font: '400 60px Bungee', fill: '#ffffff', outlineW: 14 }); pop(); }
  let k = -1; T.views.forEach((x, i) => { if (t >= x) k = i; });
  if (k >= 0) {
    const s = popIn(t, T.views[k], .14);
    reset(); push(); translate(540, 640); scale(s);
    shape(rr(-250, -95, 500, 190, 50), { fill: 'rgba(28,34,56,.82)', lw: 7 }); V.eyeIcon(-150, 0, 2.2);
    say('views' + k, TXT.views[k], 50, 4, { font: '800 140px "Baloo 2"', fill: '#ffffff', pass: k < 2 });
    pop();
  }
};
const clip = (i, f) => (t) => {
  phoneClip(t, (w, h) => { f(w, h, t); for (let j = 0; j <= i; j++) cityTagIn(j, w, j === i ? popIn(t, T.cuts[j], .16) : 1, j); }, { t0: T.cuts[i] });
  viewsChip(t);
};
// the « 12 M » of Léa's video stays in the corner while the challenge spreads
function viewsChip(t) {
  reset(); push(); translate(800, 300);
  shape(rr(-150, -50, 300, 100, 30), { fill: 'rgba(28,34,56,.82)', lw: 6 }); V.eyeIcon(-80, 0, 1.3);
  say('views2', TXT.views[2], 40, 3, { font: '800 72px "Baloo 2"', fill: '#ffffff' });
  pop();
}
function cityTagIn(i, w, s = 1, slot = 0) {
  if (s <= 0) return;
  g.save(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 60px "Baloo 2"'; const tw = g.measureText(TXT.cities[i]).width; g.restore();
  push(); translate(30, 80 + slot * 110); scale(s); translate(-30, -80);
  shape(rr(30, 80, tw + 120, 96, 46), { fill: 'rgba(28,34,56,.8)', lw: 5 }); V.pinIcon(84, 128, 1.2);
  say('city' + i, TXT.cities[i], 124, 132, { font: '800 60px "Baloo 2"', fill: '#ffffff', align: 'left' });
  pop();
}
SH.milan = clip(0, V.clipMilan); SH.lyon = clip(1, V.clipLyon); SH.marseille = clip(2, V.clipMarseille);
SH.sousse = clip(3, (w, h, t) => V.clipSousse(w, h, t, clamp((t - T.fire) / .3, 0, 1)));
SH.grid = (t) => { cam(540, 960, 1); V.gridScene(t, T, (i, w) => cityTagIn(i, w)); };
SH.sami = (t) => { cam(540, 960, 1); V.samiStory(t, T, TXT, Math.round(lerp(30, 50, clamp((t - T.sami - .3) / 1.6, 0, 1)))); };

const Wk = WP.desk;
SH.deskWide = (t) => {
  cam(540, 960, lerp(1.0, 1.03, ss(seg(t, T.desk, T.k1)))); V.deskTunis(Wk, t);
  shape(rr(640, 1000, 300, 430, 60), { fill: '#24304f', lw: 7 });
  karim(K(t, { x: 850, y: 1440, s: 1.12, look: [.4, .1] }));
  V.deskFrontT(Wk, t, { top: 1400, x0: 600, teaX: 720 });
  ines(I(t, { x: 170, y: 1930, s: 1.25, look: [.7, -.1], brow: .2 }));
  malek(Mk(t, { x: 450, y: 1960, s: 1.27, face: 1, look: [.6, -.1], armL: { h: [40, 120], bend: -40 }, armR: { h: [-40, 120], bend: 40 } }));
};
SH.karimCU = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.k1, T.juniors)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1720, noMonitor: true, teaX: 900 });
};
function juniorsFrame(t) {
  cam(540, 960, 1.0); V.deskTunis(Wk, t);
  const f = t >= T.face ? 1 : 0;
  ines(I(t, { x: 290, y: 1740, s: 1.42, look: f ? [.9, 0] : [.2, -.1], brow: f ? -.3 : .2, mouth: { o: 0, sm: f ? -.1 : .2 } }));
  malek(Mk(t, { x: 790, y: 1760, s: 1.42, face: -1, look: f ? [.9, 0] : [-.2, -.1], raise: f ? 1 : .5, armL: { h: [60, 110], bend: -50 }, armR: { h: [-50, 120], bend: 50 } }));
}
SH.juniors = juniorsFrame;
SH.mission = (t) => { juniorsFrame(t); dim(.55 * (1 - clamp((t - T.shrink[0]) / .4, 0, 1))); };
SH.watch = (t) => {
  const z = lerp(1.0, 1.06, ss(seg(t, T.watch, T.price)));
  cam(540, 960, z); V.deskTunis(Wk, t);
  const gl = t >= T.glint ? Math.max(0, 1 - (q(t) - T.glint) / .8) + .25 : 0;
  malek(Mk(t, { x: 440, y: 2080, s: 2.15, face: 1, noLegs: true, look: [.4, -.1], raise: .9, glint: gl, armR: { h: [150, -210], bend: -40, kind: 'fist' } }));
};
SH.price = (t) => { cam(540, 960, 1.0); fillOnly(rect(-300, -300, 1700, 2600), Wk.wall, { boil: 0 }); V.quoteScreen(Wk, 110, 440, 860, 960, t, T, TXT, popIn); V.blockedBanner(t, T, TXT, popIn, { y: 1250 }); };
SH.queue = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.queue, T.receipt)))); V.soukScene(WP.souk, t, {});
  // Malek, already served at the opening, walks away from the counter with his jar, the watch glinting
  const wk = q(t) - T.queue;
  malek(Mk(t, { x: 520 - wk * 14, y: 900, s: .42, face: -1, look: [.3, 0], legs: [[Math.sin(wk * 8) * 14, 0], [-Math.sin(wk * 8) * 14, 0]], glint: .7 + .3 * Math.sin(t * 9), armR: { h: [10, 140], bend: 20, prop: (hp) => jar(hp[0], hp[1] + 50, .45, { t }) } }));
  if (t < T.queue + 2.0) V.blockedBanner(t, T, TXT, popIn, { y: 1010 });   // the banner stays a moment over the queue
  V.bubble(t, T.bubbleB, 'bubbleB', TXT.bubbleB, 1390, WP.souk, popIn, { h: 380, size: 54, lh: 66 });
};
SH.receipt = (t) => {
  cam(540, 960, 1.0); V.soukScene(WP.souk, t, {}); dim(.25);
  malek(Mk(t, { x: 300, y: 2060, s: 1.6, face: 1, noLegs: true, look: [.1, 0], raise: .8, armR: { h: [120, -40], bend: 30, kind: 'open' }, armL: { h: [40, 60], bend: -20, prop: (hp) => jar(hp[0] + 10, hp[1] + 40, .6, { t }) } }));
  V.receiptCard(Wk, t, T.receipt, TXT, popIn);
};
SH.call = (t) => {
  cam(540, 960, 1.0); V.deskTunis(Wk, t);
  ines(I(t, { x: 470, y: 2010, s: 1.75, look: [.6, -.1], brow: .4, armL: { h: [20, -110], bend: -50 } }));
  phoneAtEar(470 - 46 * 1.75, 2010 - 500 * 1.75, 1.75, PAL.skin, -.15);
  V.deskFrontT(Wk, t, { top: 1760, noMonitor: true, tea: false });
};
// a phone held at the ear, drawn over the head (the arm behind is hidden by the head)
function phoneAtEar(x, y, s, skin, ang) {
  reset(); push(); translate(x, y); rotate(ang); scale(s);
  shape(rr(-20, -56, 40, 100, 10), { fill: '#1e1c26', lw: 5 });
  pop();
  hand(x - 6 * s, y + 34 * s, -1.75, 20 * s, skin, { kind: 'fist' });
}
SH.terrace = (t) => {
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, T.terrace, T.point))));
  const lift = ss(clamp((t - T.lift[0]) / (T.lift[1] - T.lift[0]), 0, 1)) * (1 - ss(clamp((t - T.point + .6) / .5, 0, 1)));
  V.terraceScene(WP.nabeul, t, { lift, sx: 300, y0: 520 });
  zohra(Z(t, { x: 700, y: 1720, armR: { h: [lerp(20, 128, lift), lerp(150, -300, lift)], bend: 20, kind: lift > .5 ? 'fist' : 'open' }, armL: { h: [10, -100], bend: -50 } }));
  phoneAtEar(700 + 50 * 1.25, 1720 - 456 * 1.25, 1.25, C2.redHand, .15);
};
SH.factory = (t) => {
  const u = ss(clamp((t - T.night[0]) / (T.night[1] - T.night[0]), 0, 1));
  cam(540, lerp(1000, 900, ss(seg(t, T.point, T.split))), lerp(1.0, 1.12, ss(seg(t, T.point, T.split)))); V.factoryScene(WP.nabeul, t, u);
  reset(); shape(noodle([1200, 1500], [860, 1180], 30, 120, 90), { fill: C2.dress, lw: 8 }); hand(840, 1160, -2.45, 60, C2.redHand, { kind: 'point' });
};
SH.split = (t) => {
  reset();
  shape(rect(0, 0, 540, 1920), { fill: WP.nabeul.wall, lw: 0, stroke: false, shade: () => { push(); translate(-120, 280); scale(1.25); V.terraceScene(WP.nabeul, t, { sx: 230 }); pop(); } });
  shape(rect(540, 0, 540, 1920), { fill: V.PIM, stroke: false, shade: () => { V.viralBg(t); } });
  reset(); V.phone(810, 900, 420, 760, (w, h) => {
    fillOnly(rect(0, 0, w, h), '#fbf8f2', { boil: 0 });
    V.eyeIcon(w / 2, h * .32, 3.2);
  }, {});
  const s = popIn(t, T.split + .05, .18);
  reset(); push(); translate(810, 1010); scale(s); say('views12', TXT.views12, 0, 0, { font: '800 150px "Baloo 2"', fill: V.PIM }); pop();
  reset(); stroke([[540, -20], [540, 1940]], 12);
};
function karimWriting(t) {
  cam(540, 960, 1.0); V.deskTunis(Wk, t);
  shape(rr(40, 360, 540, 620, 24), { fill: Wk.bezel, lw: 8 });
  shape(rr(70, 390, 480, 500, 14), { fill: Wk.screen, lw: 6 });
  V.postit(310, 640, t, T, TXT);
  const writing = T.notes.some(x => t >= x - .2 && t < x + 1.2);
  karim(K(t, { x: 800, y: 1720, s: 2.0, face: -1, look: [.7, -.25], armR: { h: writing ? [150 + Math.sin(t * 20) * 8, -330] : [20, 120], bend: -40, kind: 'fist' } }));
  V.deskFrontT(Wk, t, { top: 1780, noMonitor: true, teaX: 180 });
}
SH.postit = karimWriting;
SH.per = (t) => {
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.per, T.choice)))); V.deskTunis(Wk, t);
  karim(K(t, { x: 600, y: 2000, s: 2.7, lid: .5, look: [.2, 0], glare: .5 }));
  V.deskFrontT(Wk, t, { top: 1780, noMonitor: true, teaX: 900 });
  V.bubble(t, T.perBubble, 'per', TXT.per, 640, Wk, popIn, { h: 560, size: 58, lh: 72 });
};
SH.choice = (t) => {
  cam(540, 960, 1.0); V.deskTunis(Wk, T.choice); REG.length = 0; dim(.78);
  const op = popOpen(t - T.choice);
  cam(540, 960, 1);
  Wd.portal(285, 700, 130, t, { open: op, letter: 'A' }); Wd.portal(795, 700, 130, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
function corner(t) {
  if (t < T.desk || t >= T.choice + .01 && false) return;
  reset(); V.cornerJar(t, t >= T.blocked && t < T.call ? 1 : 0);
  if (t >= T.slam[0]) { reset(); V.missionSlam(t, T, TXT, popIn); }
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
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], MALEK: ['#5a3424', '#ffffff'], ZOHRA: ['#1f5fae', '#ffffff'], FAMILLE: ['#d7262e', '#ffffff'] };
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
const SUB_Y = { grid: 1600, postit: 1600 };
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
  if (s0 > 0 && t < T.question) { reset(); push(); translate(540, 430); scale(s0); Wd.sayWrapped('q0', eur(TXT.q0), 0, 0, 920, 76, { font: '800 64px "Baloo 2"', fill: '#ffffff', outlineW: 13 }); pop(); }
  const qa = popIn(t, T.question);
  if (qa > 0) { reset(); push(); translate(540, 430); scale(qa); say('question', eur(TXT.question), 0, 0, { font: '800 80px "Baloo 2"', fill: '#ffffff', outlineW: 14 }); pop(); }
  for (const [x, t0, str, id, L] of [[60, T.cardA, TXT.cardA, 'cardA', 'A'], [560, T.cardB, TXT.cardB, 'cardB', 'B']]) {
    const s = popIn(t, t0); if (s <= 0) continue;
    reset(); push(); translate(x + 230, 1110); scale(s); translate(-230, -250);
    shape(rr(0, 0, 460, 500, 32), { fill: '#fff8e8', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 }); text(L, 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 262, 410, 50, { font: '800 41px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1470); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
}

function render(t) {
  REG.length = 0;
  frame(t, { amp: .85 }); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  corner(t); tag(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  add('pop', T.hashtag, { v: .6 }); add('gulp', T.spoon + .25); add('whistle', T.burn + .15, { d: 2.0 });
  T.views.forEach((x, i) => add('blip', x, { v: .5 + .2 * i }));
  T.cuts.forEach(x => add('swish', x - .05, { v: .7 }));
  add('fire', T.fire, { d: .9 }); add('pop', T.felfla, { v: .7 }); add('swish', T.sami - .05, { v: .7 }); add('pop', T.samiCap, { v: .6 });
  for (let k = 0; k < 6; k++) add('clink', T.sami + .3 + k * .26, { v: .35 });
  add('swish', T.desk - .05, { v: .6 });
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('slam', T.slam[0]); add('pop', T.slam[1], { v: .7 }); add('pop', T.slam[2], { v: .7 }); add('whoosh', T.shrink[0], { v: .6 });
  add('ting', T.glint);
  add('pop', T.priceTxt, { v: .5 }); T.ticks.forEach((x, i) => add('tick', x, { i }));
  add('slam', T.blocked, { v: .9 }); add('rattle', T.blocked + .05, { d: T.queue - T.blocked + 1.2 });
  add('pop', T.bubbleB, { v: .6 }); add('ding', T.receipt + .1); add('pop', T.receipt, { v: .6 });
  add('ring', T.call - .1, { d: .9 }); add('swish', T.terrace - .05, { v: .5 });
  add('whoosh', T.night[0], { v: .6 }); add('pop', T.split + .05, { v: .6 });
  T.notes.forEach(x => add('scribble', x - .15, { d: .9 })); add('pop', T.perBubble, { v: .6 });
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .4 });
  for (const x of [T.q0, T.question, T.cardA, T.cardB]) add('pop', x); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
