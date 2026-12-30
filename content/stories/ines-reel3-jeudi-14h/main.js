// Jeudi, 14h — Reel 3 · Sci-Fi Sitcom Toon · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import * as Wd from './worlds.js';
import * as Sc from './screens.js';
import * as S3 from './screens3.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, T, CUES, TXT, eur } from './story.js';

init(document.getElementById('c'));
const qs = new URLSearchParams(location.search);
const J = async f => { try { const r = await fetch(f); if (r.ok) return await r.json(); } catch (e) { } return null; };
const LINES = await J('lines.json'), DURS = (await J('voices/dur.json')) || {}, LIPS = (await J('voices/lips.json')) || {};
const LINE = Object.fromEntries(LINES.map(l => [l.id, l]));
const vdur = id => DURS[id] ?? LINE[id].text.length * .07;
const WP = Wd.WP, REG = Wd.REG, say = Wd.say;

function talk(id, t) {
  const tq = q(t), t0 = VO[id];
  if (t0 == null || tq < t0 || tq >= t0 + vdur(id)) return { o: 0, w: 1, talking: false };
  const k = Math.floor((tq - t0) * 24), lp = LIPS[id], o = lp ? (lp.o[k] ?? 0) : .5, b = lp ? (lp.b[k] ?? .5) : .5;
  return { o, w: .8 + .45 * b - .2 * o, talking: true };
}
const talkWho = (who, t) => { for (const id of Object.keys(VO)) if (LINE[id].who === who && LINE[id].sub !== false) { const m = talk(id, t); if (m.talking) return m; } return { o: 0, w: 1, talking: false }; };
const autoBlink = (t, seed) => { const k = Math.floor(t * 12); return k % 34 === 0 && hash(Math.floor(k / 34) * 7.1 + seed) > .3; };
const popOpen = x => x <= 0 ? 0 : back(clamp(x / .32), 1.7);
const popIn = (t, t0, d = .22) => t < t0 ? 0 : back(clamp((q(t) - t0) / d), 2.2);
function cam(cx, cy, z, shake = 0, t = 0) {
  reset(); translate(W / 2, H / 2);
  if (shake) { const f = Math.floor(t * 24); translate((hash(f) - .5) * shake * 2, (hash(f + 77) - .5) * shake * 2); }
  scale(z); translate(-cx, -cy);
}
function I(t, o = {}) {
  const m = talkWho('INÈS', t), tq = q(t);
  return { t: tq, x: 300, y: 1560, s: 1.2, face: 1, look: [.5, 0], blink: autoBlink(tq, 3), nerv: .12, swing: Math.sin(tq * 2.1) * .04, mouth: { o: m.o, w: m.w, sm: .2 }, headTilt: Math.sin(tq * 1.3) * .02, sq: 1 + .01 * Math.sin(tq * 3), ...o };
}
function K(t, o = {}) {
  const m = talkWho('KARIM', t), tq = q(t);
  return { t: tq, x: 760, y: 1460, s: 1.18, face: -1, lid: .5, look: [.3, 0], blink: autoBlink(tq, 11), mouth: { o: m.o * .85, w: m.w, sm: -.15 }, headTilt: m.talking ? (m.o - .3) * .05 : 0, sq: 1 + .006 * Math.sin(tq * 2.2), ...o };
}
const bg = W_ => fillOnly(rect(-300, -300, 1700, 2600), W_.wall, { boil: 0 });
function swirl(t, a, b, mode) {
  const u = clamp((t - a) / (b - a)); if (u <= 0 || u >= 1) return;
  reset(); Wd.portal(540, 960, mode === 'in' ? lerp(1300, 0, ei(u)) : lerp(0, 1300, ei(u)), t, { open: 1 });
}
function twoShot(t, W_, io = {}, ko = {}, extra) {
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  shape(rr(620, 1000, 280, 420, 60), { fill: '#3d4459', lw: 7 });
  ines(I(t, { look: [.6, .1], brow: .3, armR: { h: [40, 120], bend: 30 }, armL: { h: [-10, 140], bend: -10 }, ...io }));
  karim(K(t, ko));
  Wd.deskFront(W_, t, { on: false });
  if (extra) extra();
}
// a screen above, Inès below (close-up)
function screenAndFace(t, W_, draw, io) {
  cam(540, 960, 1.0); Wd.deskScene(W_, t);
  draw();
  ines(I(t, { x: 520, y: 1480 + 510 * 2.2, s: 2.2, noLegs: true, ...io }));
}
const sub = id => { const l = LINE[id]; return l; };
// Inès tired after the night: droopy lids, a yawn, eye bags drawn over the face
function tiredInes(t, o = {}) { return { lid: .42, brow: .2, pupil: 3.6, ...o }; }

// ———————————————————— shots ————————————————————
const SH = {};
function recapScene(t) {   // the end of Reel 2: the two-shot frozen and dimmed, two portals
  twoShot(t, WP.salle, { look: [.6, .05], brow: -.4, mouth: { o: 0, sm: -.1 } }, { look: [.3, -.05] });
  REG.length = 0;
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.8)', { boil: 0 });
  cam(540, 960, lerp(1, 1.04, ss(seg(t, 0, 10.9))));
  Wd.portal(285, 560, 130, t, { open: 1 }); Wd.portal(795, 560, 130, t, { open: 1, spin: -1 });
}
SH.recap = recapScene; SH.hook = recapScene;
// the common slide (salle); at 43 € the frame freezes and two portals open; rush zoom into the left one
function slideFrame(t) { cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.common, T.fork)))); bg(WP.salle); S3.resultsScreen(WP.salle, 110, 300, 860, 1100, t, T, TXT); }
SH.common = (t) => {
  if (t < T.fork) { slideFrame(t); swirl(t, T.common, T.common + .3, 'in'); return; }
  const u = ei(seg(t, T.rush[0], T.rush[1]));
  slideFrame(T.fork - .01);
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.55)', { boil: 0 });
  const cx = lerp(540, 285, u), cy = lerp(960, 1500, u), z = lerp(1, 7, u);
  cam(cx, cy, z);
  const op = popOpen(t - T.fork);
  Wd.portal(285, 1500, 150, t, { open: op }); Wd.portal(795, 1500, 150, t, { open: op, spin: -1 });
};
SH.aStop = (t) => {
  const W_ = WP.salle; cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.aStart, T.aRes)))); bg(W_);
  S3.stopScreen(W_, 110, 300, 860, 1000, t, T.stopCard);
  if (t >= T.aBubble) {
    const s = popIn(t, T.aBubble);
    reset(); push(); translate(540, 1500); scale(s); translate(-540, -1500);
    shape(rr(50, 1310, 980, 420, 34), { fill: W_.paper, lw: 8 }); shape([[160, 1312], [230, 1312], [180, 1250]], { fill: W_.paper, lw: 8 });
    Wd.sayWrapped('aBubble', TXT.aBubble, 540, 1520, 900, 64, { font: '800 52px "Baloo 2"', fill: INK });
    pop();
  }
  swirl(t, T.aStart, T.aStart + .35, 'in');
};
SH.aRes = (t) => screenAndFace(t, WP.salle, () => S3.priceScreen(WP.salle, 150, 180, 780, 640, '−170 €', { col: S3.RED, id: 'resA', on: popIn(t, T.aRes + .05) }), { look: [.1, -.2], closed: q(t) > T.aRes + 1.0, brow: -.2, mouth: { o: 0, w: .8, sm: .4 } });
const closeShot = (W_, io) => t => screenAndFace(t, W_, () => S3.priceScreen(W_, 150, 180, 780, 640, '39,00 €', { label: 'Clôture :', id: 'close', on: 1 }), io);
SH.aClose = closeShot(WP.salle, { look: [.4, -.3], brow: -.3, mouth: { o: 0, sm: .7 } });
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .6;
  if (t < r1) {
    const ts = (T.aClose + 2.4) - (t - r0) * 10;
    const tt = Math.max(T.fork + .3, ts), [, , nm] = shotAt(tt);
    SH[nm](tt, q(tt)); REG.length = 0;
    reset();
    for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    reset(); translate(0, (hash(Math.floor(t * 24)) - .5) * 10); Sc.rewindIcon(130, 300, 1.2);
  } else {
    // back at the fork: the frozen 43 € and the two portals; the right one takes us in
    const u = ei(seg(t, r1, T.rewind[1]));
    slideFrame(T.fork - .01); REG.length = 0;
    reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.55)', { boil: 0 });
    cam(lerp(540, 795, u), lerp(960, 1500, u), lerp(1, 7, u));
    Wd.portal(285, 1500, 150, t, { open: 1 }); Wd.portal(795, 1500, 150, t, { open: 1, spin: -1 });
  }
};
SH.bWatch = (t) => { screenAndFace(t, WP.nuit, () => S3.priceScreen(WP.nuit, 150, 180, 780, 640, '43,00 €', { col: S3.RED, id: 'b43' }), { look: [.3, -.4], brow: .6, nerv: .3 }); swirl(t, T.bStart, T.bStart + .35, 'in'); };
SH.b41 = (t) => screenAndFace(t, WP.nuit, () => S3.priceScreen(WP.nuit, 150, 180, 780, 640, '41,00 €', { col: S3.RED, id: 'b41' }), { look: [.3, -.4], brow: 1, nerv: .8, sweat: t * .8 });
SH.bClose = closeShot(WP.nuit, tiredInes(0, { look: [.3, -.3], brow: .9, mouth: { o: 0, sm: -.6 } }));
SH.bFri = (t) => screenAndFace(t, WP.nuit, () => S3.priceScreen(WP.nuit, 150, 180, 780, 640, '37,00 €', { label: 'Ouverture :', col: S3.RED, id: 'open' }), tiredInes(0, { look: [.2, -.3], brow: .8, mouth: { o: .05, w: .6, sm: -.5 } }));
SH.bKarim = (t) => twoShot(t, WP.nuit, tiredInes(0, { look: [.6, .1], brow: .6, armR: { h: [60, 60], bend: 30, kind: 'fist' } }), { look: [.3, 0] }, () => { reset(); cam(540, 960, 1); S3.mug(300 + 72 * 1.2 + 76 * 1.2 - 20, 1560 - 384 * 1.2 + 60 * 1.2 - 40, 1.4, t); });
SH.bRes = (t) => screenAndFace(t, WP.nuit, () => S3.priceScreen(WP.nuit, 150, 180, 780, 640, '−450 €', { col: S3.RED, id: 'resB', on: popIn(t, T.bRes + .05) }), tiredInes(0, { look: [0, .1], lid: .5, brow: .3, mouth: { o: Math.max(0, Math.sin(clamp((q(t) - T.bRes - .3) / .9) * Math.PI)) * .9, w: .7, sm: 0 } }));
SH.lesson = (t) => {
  const W_ = WP.salle; cam(540, 960, lerp(1.0, 1.08, ss(seg(t, T.lesson, T.m3)))); Wd.deskScene(W_, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  const s = popIn(t, T.lessonCard);
  if (s > 0) {
    reset(); push(); translate(540, 1350); scale(s); translate(-540, -1350);
    shape(rr(50, 1080, 980, 560, 36), { fill: W_.paper, lw: 8 });
    Wd.sayWrapped('lessonCard', TXT.lessonCard, 540, 1360, 900, 70, { font: '800 56px "Baloo 2"', fill: INK });
    pop();
  }
};
SH.m3 = (t) => {
  const W_ = WP.hype; cam(540, 960, 1.0); bg(W_);
  Sc.counterScreen(W_, 110, 640, 860, 800, '10 000 €', { on: popIn(t, T.m3counter), id: 'reset' });
  const s = popIn(t, T.m3 + .1, .25);
  if (s > 0) { reset(); push(); translate(540, 470); scale(s); translate(-540, -470); text(TXT.mission, 548, 479, { font: '400 120px Bungee', fill: '#ff5a5f', outlineW: 20, outlineCol: INK }); say('mission', TXT.mission, 540, 470, { font: '400 120px Bungee', fill: '#fff3d6', outlineW: 20, outlineCol: INK }); pop(); }
};
SH.sami = (t) => {
  const W_ = WP.hype; cam(540, 960, lerp(1.0, 1.06, ss(seg(t, T.sami + 1, T.aeris))));
  let hop = 0, sqz = 1, jit = [0, 0], buzz = false; const b = T.sami;
  if (t < b + .5) { buzz = true; const f = Math.floor(t * 24); jit = [(hash(f) - .5) * 22, (hash(f + 9) - .5) * 14]; }
  const h = seg(t, b, b + .3); if (h > 0 && h < 1) hop = Math.sin(h * Math.PI) * 80;
  const l = t - (b + .3); if (l > 0 && l < .4) sqz = 1 - .16 * Math.exp(-l * 10) * Math.cos(l * 34);
  S3.phone3(W_, t, { card: (t - b) / .22, msg: TXT.sami, hop, sq: sqz, jit, buzz });
};
SH.aeris = (t) => { const W_ = WP.hype; cam(540, 960, lerp(1, 1.04, ss(seg(t, T.aeris, T.two3)))); bg(W_); S3.aerisScreen(W_, 110, 300, 860, 1000, TXT); };
SH.two3 = (t) => twoShot(t, WP.hype, { look: [.6, -.05], brow: -.2, eyeS: 1.08, armR: { h: [90, 60], bend: 30, kind: 'open' } }, { look: [.3, -.05] }, () => {
  if (t < T.kBubble) return;
  const s = popIn(t, T.kBubble);
  reset(); push(); translate(540, 560); scale(s); translate(-540, -560);
  shape(rr(50, 330, 980, 420, 34), { fill: WP.hype.paper, lw: 8 }); shape([[760, 748], [830, 748], [800, 820]], { fill: WP.hype.paper, lw: 8 });
  Wd.sayWrapped('kBubble', eur(TXT.kBubble), 540, 540, 900, 66, { font: '800 56px "Baloo 2"', fill: INK });
  pop();
});
SH.choice = (t) => {
  twoShot(T.choice - .01, WP.hype, { look: [.6, -.05], brow: -.2, eyeS: 1.08, armR: { h: [90, 60], bend: 30, kind: 'open' } }, { look: [.3, -.05] }); REG.length = 0;
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.8)', { boil: 0 });
  const op = popOpen(t - T.choice);
  Wd.portal(285, 520, 130, t, { open: op, letter: 'A' }); Wd.portal(795, 520, 130, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
function tag(t) {
  for (const [str, a, b] of TXT.clock) {
    if (t < a || t >= b) continue;
    const Wc = WP[shotAt(t)[3]] || WP.salle, n = Math.min(str.length, Math.floor((t - a) / .045) + 1);
    g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 64px VT323'; const w = g.measureText(str).width;
    reset(); shape(rr(64, 236, w + 48, 78, 10), { fill: Wc.tagBg, lw: 6 });
    text(str.slice(0, n), 88, 278, { font: '400 64px VT323', fill: Wc.tagFg, align: 'left' });
    REG.push({ id: 'tag' + str, text: str, x0: 88, y0: 245, x1: Math.round(88 + w), y1: 305 });
  }
}
function recapText(t) {
  const [a, b] = T.recapText; if (t < a || t >= b) return;
  const s = popIn(t, a);
  reset(); push(); translate(540, 1000); scale(s); translate(-540, -1000);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 1000, 940, 66, { font: '800 58px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitles(t) {
  if (t < T.hookWords[0] || t >= T.common) return;
  TXT.hook.forEach((str, i) => {
    const t0 = T.hookWords[i]; if (t < t0) return;
    const s = popIn(t, t0, .25), y = 1100 + i * 150, size = i ? 84 : 130;
    reset(); push(); translate(540, y); scale(s); rotate(-.03); translate(-540, -y);
    text(str.toUpperCase(), 548, y + 9, { font: `400 ${size}px Bungee`, fill: '#ff5a5f', outlineW: 20, outlineCol: INK });
    text(str.toUpperCase(), 540, y, { font: `400 ${size}px Bungee`, fill: '#fff3d6', outlineW: 20, outlineCol: INK });
    pop();
    REG.push({ id: 'hook' + i, text: str, x0: 60, y0: y - 60, x1: 1020, y1: y + 50 });
  });
}
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], TRADER: ['#ffd23f', INK] };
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
// in the « screen above, face below » shots the subtitle sits in the gap between the screen and the face
const SUB_Y = { bWatch: 1010, b41: 1010, aRes: 1010, bRes: 1010, aClose: 1010, bClose: 1010, bFri: 1010 };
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
  for (const [x, t0, str, id, L] of [[60, T.cardA, TXT.cardA, 'cardA', 'A'], [560, T.cardB, TXT.cardB, 'cardB', 'B']]) {
    const s = popIn(t, t0); if (s <= 0) continue;
    reset(); push(); translate(x + 230, 960); scale(s); translate(-230, -250);
    shape(rr(0, 0, 460, 500, 32), { fill: '#fff1d6', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 }); text(L, 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 265, 400, 54, { font: '800 44px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1330); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
  const ts = popIn(t, T.teaser, .25);
  if (ts > 0) { reset(); push(); translate(540, 1470); scale(ts); rotate(-.02); translate(-540, -1470); text(TXT.teaser.toUpperCase(), 546, 1477, { font: '400 58px Bungee', fill: '#ff5a5f', outlineW: 16, outlineCol: INK }); say('teaser', TXT.teaser.toUpperCase(), 540, 1470, { font: '400 58px Bungee', fill: '#fff3d6', outlineW: 16, outlineCol: INK }); pop(); }
}

function render(t) {
  REG.length = 0;
  frame(t); screenRect('#000');
  const [, , name] = shotAt(t);
  SH[name](t, q(t));
  recapText(t); hookTitles(t); tag(t); choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  for (const [a, b, name, world] of SHOTS) add('shot', a, { name, world, d: +(b - a).toFixed(3) });
  T.hookWords.forEach(x => add('slam', x));
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('pop', T.recapText[0], { v: .5 }); add('portalHum', 0, { d: T.common }); add('swirl', T.common - .1);
  add('thump', T.card); T.ticks.forEach(x => { add('fallfx', x, { d: .5 }); add('blip', x, { v: .6 }); });
  add('portalOpen', T.fork); add('whoosh', T.rush[0], { v: .8 }); add('swirl', T.aStart - .1);
  add('ding', T.stopCard); add('pop', T.aBubble, { v: .6 }); add('blip', T.aRes, { v: .8 }); add('blip', T.aClose, { v: .5 });
  add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .6 }); add('whoosh', T.rewind[1] - .6, { v: .7 }); add('swirl', T.rewind[1] - .1);
  add('blip', T.b41, { v: .6 }); add('blip', T.bClose, { v: .5 }); add('blip', T.bFri, { v: .5 }); add('blip', T.bRes, { v: .8 });
  add('pop', T.lessonCard, { v: .6 });
  add('pop', T.m3 + .1, { v: .7 }); add('blip', T.m3counter);
  add('buzz', T.sami, { d: .5 }); add('boing', T.sami + .3); add('ding', T.sami + .02, { v: .6 }); add('pop', T.kBubble, { v: .6 });
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .1 });
  for (const x of [T.cardA, T.cardB]) add('pop', x); add('pop', T.comment, { v: .5 }); add('pop', T.teaser, { v: .7 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
