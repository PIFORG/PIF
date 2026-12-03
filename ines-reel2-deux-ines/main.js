// Deux Inès — Reel 2 · Sci-Fi Sitcom Toon · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, reset, noodle } from './toon.js';
import { ines, karim, hand, PAL } from './chars.js';
import * as Wd from './worlds.js';
import * as Sc from './screens.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, T, COMMON, CUES, TXT, eur } from './story.js';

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
  const k = Math.floor((tq - t0) * 24), lp = LIPS[id];
  return { o: lp ? (lp.o[k] ?? 0) : .5, w: .8 + .45 * (lp ? (lp.b[k] ?? .5) : .5) - .2 * (lp ? (lp.o[k] ?? 0) : .5), talking: true };
}
// lip sync only for dialogue lines (the read-aloud lines are voice-over)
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
// a full-frame portal swirl: closing over the frame (out) or opening the next world (in)
function swirl(t, a, b, mode) {
  const u = clamp((t - a) / (b - a)); if (u <= 0 || u >= 1) return;
  const r = mode === 'in' ? lerp(1300, 0, ei(u)) : lerp(0, 1300, ei(u));
  reset(); Wd.portal(540, 960, r, t, { open: 1 });
}
// the two-shot at Karim's desk
function twoShot(t, W_, io = {}, ko = {}) {
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  shape(rr(620, 1000, 280, 420, 60), { fill: '#3d4459', lw: 7 });
  ines(I(t, { look: [.6, .1], brow: .3, armR: { h: [40, 120], bend: 30 }, armL: { h: [-10, 140], bend: -10 }, ...io }));
  karim(K(t, ko));
  Wd.deskFront(W_, t, { on: false });
}
// close-up of Inès with a screen above (counter results)
function screenAndFace(t, W_, value, col, io) {
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  Sc.counterScreen(W_, 150, 180, 780, 640, value, { col, on: popIn(t, shotAt(t)[0] + .05) });
  ines(I(t, { x: 520, y: 1480 + 510 * 2.2, s: 2.2, noLegs: true, ...io }));
}
function inesCU(t, W_, io) { cam(540, 960, 1.0); Wd.deskScene(W_, t); ines(I(t, { x: 470, y: 2430, s: 3.0, noLegs: true, ...io })); }
function finger(t, tipX, tipY, press = 0) {
  const f = Math.floor(t * 12), jx = (hash(f) - .5) * 6, jy = (hash(f + 5) - .5) * 5;
  const ang = Math.PI / 2 + .42, r = 82, x = tipX + jx, y = tipY + jy + press * 40;
  const px = x - Math.cos(ang) * r * 2.4, py = y - Math.sin(ang) * r * 2.4;
  shape(noodle([1300, -260], [px + 40, py - 70], -40, 170, 130), { fill: PAL.blazer, lw: 8 });
  hand(px, py, ang, r, PAL.skin, { kind: 'point', lw: 7 });
}

// ———————————————————— shots ————————————————————
const SH = {};
// the end of Reel 1 (the finger over ACHETER, two portals, dimmed); u: 0 → 1 rush zoom into portal A
function recapScene(t, u = 0) {
  const cx = lerp(540, 285, u), cy = lerp(960, 690, u), z = lerp(1.0, 7, u) * lerp(1, 1.04, ss(seg(t, 0, 8.5)));
  cam(cx, cy, z);
  bg(WP.hype); Sc.execScreen(WP.hype, 110, 300, 860, 1000, {}); finger(t, 600, 640);
  REG.length = 0;
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.8)', { boil: 0 });
  cam(cx, cy, z);
  Wd.portal(285, 690, 150, t, { open: 1 }); Wd.portal(795, 690, 150, t, { open: 1, spin: -1 });
}
SH.recap = (t) => recapScene(t, 0);
SH.hook = (t) => recapScene(t, ei(seg(t, T.rush[0], T.rush[1])));
SH.aExec = (t) => {
  const W_ = WP.hype;
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.aStart, T.aBubble))));
  bg(W_);
  const press = t >= T.tap && t < T.exec + .1 ? 1 : 0, exec = t >= T.exec ? clamp((t - T.exec) / .22) : 0;
  Sc.execScreen(W_, 110, 300, 860, 1000, { press, exec });
  // the finger: hovers, lifts (anticipation), presses, then leaves the frame
  const lift = Math.sin(clamp((t - T.tapPrep) / (T.tap - T.tapPrep)) * Math.PI) * -50, out = ei(clamp((t - (T.exec + .3)) / .4));
  if (out < 1) finger(t, 600 + out * 500, 640 + (t < T.tap ? lift : 20) - out * 800, press);
  if (t >= T.aBubble) {
    const s = popIn(t, T.aBubble);
    reset(); push(); translate(540, 1500); scale(s); translate(-540, -1500);
    shape(rr(50, 1310, 980, 400, 34), { fill: W_.paper, lw: 8 });
    shape([[160, 1312], [230, 1312], [180, 1250]], { fill: W_.paper, lw: 8 });
    Wd.sayWrapped('aBubble', TXT.aBubble, 540, 1510, 900, 64, { font: '800 52px "Baloo 2"', fill: INK });
    pop();
  }
  swirl(t, T.aStart, T.aStart + .35, 'in');
};
const quoteShot = (W_, price) => t => { cam(540, 960, lerp(1.0, 1.04, ss(seg(t, shotAt(t)[0], shotAt(t)[1])))); bg(W_); Sc.quoteNote(W_, 110, 380, 860, 760, price); };
SH.aUp = quoteShot(WP.hype, '54,00 €');
SH.aGain = (t) => { cam(540, 960, 1.0); bg(WP.hype); Sc.counterScreen(WP.hype, 110, 420, 860, 900, '+325 €', { col: '#1f9a55', on: popIn(t, T.aGain), id: 'gain' }); };
SH.aSmile = (t) => inesCU(t, WP.hype, { look: [.3, -.1], brow: -.3, eyeS: 1.1, blush: 1, mouth: { o: .55, w: 1.1, sm: 1 } });
SH.common = (t) => {
  const W_ = t < T.rewind[0] ? WP.hype : WP.salle, c0 = t < T.rewind[0] ? T.commonA : T.commonB;
  cam(540, 960, 1.0); bg(W_);
  Sc.commScreen(W_, 110, 300, 860, 1100, t, c0, COMMON);
};
SH.aRes = (t) => screenAndFace(t, WP.hype, '−1 203 €', '#d0303a', { look: [.2, -.4], brow: 1, pupil: 2.4, eyeS: 1.2, sweat: t, nerv: .4, mouth: { o: .3, w: .5, sm: -.6 } });
SH.rewind = (t) => {
  const r0 = T.rewind[0], r1 = T.rewind[1] - .6;
  if (t < r1) {
    // branch A plays backwards, fast
    const ts = (T.aRes + 1.9) - (t - r0) * 14;
    const [, , nm] = shotAt(Math.max(T.aStart + .4, ts));
    SH[nm](Math.max(T.aStart + .4, ts), q(ts));
    REG.length = 0;
    reset();
    for (let i = 0; i < 4; i++) { const y = ((t * 900 + i * 520) % 2200) - 140; fillOnly(rect(-10, y, W + 20, 26 + i * 6), 'rgba(255,255,255,.28)', { boil: 0 }); }
    const jy = (hash(Math.floor(t * 24)) - .5) * 10;
    reset(); translate(0, jy); Sc.rewindIcon(130, 300, 1.2);
  } else {
    SH.aRes(T.aRes + 1.9); REG.length = 0;
    swirl(t, r1, T.rewind[1], 'out');
  }
};
SH.bSite = (t) => { const W_ = WP.salle; cam(540, 960, lerp(1.0, 1.04, ss(seg(t, 36, 39.6)))); bg(W_); Sc.siteScreen(W_, 110, 300, 860, 1100, t); swirl(t, T.bStart, T.bStart + .35, 'in'); };
SH.bUp = quoteShot(WP.salle, '54,00 €');
SH.bPhone = (t) => {
  const W_ = WP.salle; cam(540, 960, lerp(1.0, 1.06, ss(seg(t, 43.5, 45.1))));
  let hop = 0, sqz = 1, jit = [0, 0], buzz = false; const b = T.bPhone;
  if (t < b + .5) { buzz = true; const f = Math.floor(t * 24); jit = [(hash(f) - .5) * 22, (hash(f + 9) - .5) * 14]; }
  const h = seg(t, b, b + .3); if (h > 0 && h < 1) hop = Math.sin(h * Math.PI) * 80;
  const l = t - (b + .3); if (l > 0 && l < .4) sqz = 1 - .16 * Math.exp(-l * 10) * Math.cos(l * 34);
  Sc.phone2(W_, t, { card: (t - b) / .22, hop, sq: sqz, jit, buzz });
};
SH.bDoubt = (t) => inesCU(t, WP.salle, { look: [-.3, .3], brow: 1, mouth: { o: 0, w: .6, sm: -.5, skew: .3 }, nerv: .25 });
SH.bKarim = (t) => twoShot(t, WP.salle, { look: [.6, .1], brow: .8, mouth: { o: 0, sm: -.3 } }, { face: 1, look: [.6, .25], lid: .6 });
SH.bRes = (t) => screenAndFace(t, WP.salle, '10 000 €', INK, { look: [0, 0], closed: q(t) < T.bRes + 1.2, brow: -.2, mouth: { o: 0, w: .8, sm: .6 } });
SH.lesson = (t) => {
  const W_ = WP.salle;
  cam(540, 960, lerp(1.0, 1.08, ss(seg(t, T.lesson, T.m2))));
  Wd.deskScene(W_, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], glare: .5 }));
  const s = popIn(t, T.lessonTitle, .25);
  if (s > 0) {
    reset(); push(); translate(540, 420); scale(s); rotate(-.02); translate(-540, -420);
    for (const [str, y] of [['UNE RUMEUR N’EST PAS', 360], ['UNE INFORMATION.', 470]]) { text(str, 548, y + 9, { font: '400 76px Bungee', fill: '#5d6b8a', outlineW: 18, outlineCol: INK }); text(str, 540, y, { font: '400 76px Bungee', fill: '#fff3d6', outlineW: 18, outlineCol: INK }); }
    pop();
    REG.push({ id: 'lesson', text: TXT.lesson, x0: 60, y0: 320, x1: 1020, y1: 510 });
  }
  const st = popIn(t, T.stamp, .18);
  if (st > 0) { reset(); Sc.stamp(540, 1060, 1.2 * (st < 1 ? 1 + (1 - st) * .8 : 1)); }
};
SH.m2 = (t) => {
  const W_ = WP.salle; cam(540, 960, 1.0); bg(W_);
  Sc.counterScreen(W_, 110, 640, 860, 800, '10 000 €', { on: popIn(t, T.m2 + 2.0), id: 'reset' });
  const s = popIn(t, T.m2 + .1, .25);
  if (s > 0) { reset(); push(); translate(540, 470); scale(s); translate(-540, -470); text('MISSION 2', 548, 479, { font: '400 120px Bungee', fill: '#5d6b8a', outlineW: 20, outlineCol: INK }); say('mission', 'MISSION 2', 540, 470, { font: '400 120px Bungee', fill: '#fff3d6', outlineW: 20, outlineCol: INK }); pop(); }
};
SH.m2quote = (t) => { const W_ = WP.salle; cam(540, 960, lerp(1, 1.04, ss(seg(t, 73, 77.8)))); bg(W_); Sc.quoteNote(W_, 110, 300, 860, 1000, '46,00 €', TXT.note); };
SH.two1 = (t) => twoShot(t, WP.salle, { look: [.6, -.05], brow: .2, armR: { h: [90, 60], bend: 30, kind: 'open' } }, { look: [.3, -.05] });
SH.order = (t) => { const W_ = WP.salle; cam(540, 960, 1.0); bg(W_); Sc.order2Screen(W_, 110, 380, 860, 900, t, T.order); };
SH.two2 = (t) => {
  const tq = q(t), k1end = VO.w6 + vdur('w6');
  const gest = ss(seg(tq, VO.w8 + .2, VO.w8 + .5));
  const io = { look: [.6, .05], brow: tq > k1end ? -.4 : .4 };
  if (!(tq >= VO.w7 && tq < VO.w7 + vdur('w7'))) io.mouth = { o: 0, sm: tq > k1end ? -.1 : .1 };
  twoShot(t, WP.salle, io,
    { look: [.3, -.05], armR: { h: [lerp(16, 160, gest), lerp(150, 60, gest)], bend: lerp(16, -30, gest), kind: 'open' } });
};
SH.choice = (t) => {
  SH.two2(T.choice - .01); REG.length = 0;
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.8)', { boil: 0 });
  const op = popOpen(t - T.choice);
  Wd.portal(285, 560, 130, t, { open: op, letter: 'A' });
  Wd.portal(795, 560, 130, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
function tag(t) {
  for (const [str, a, b] of TXT.clock) {
    if (t < a || t >= b || shotAt(t)[2] === 'rewind') continue;
    const Wc = t < T.rewind[0] ? WP.hype : WP.salle, n = Math.min(str.length, Math.floor((t - a) / .045) + 1);
    g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 64px VT323'; const w = g.measureText(str).width;
    reset(); shape(rr(64, 236, w + 48, 78, 10), { fill: Wc.tagBg, lw: 6 });
    text(str.slice(0, n), 88, 278, { font: '400 64px VT323', fill: Wc.tagFg, align: 'left' });
    REG.push({ id: 'tag' + str + a, text: str, x0: 88, y0: 245, x1: Math.round(88 + w), y1: 305 });
  }
}
function recapText(t) {
  const [a, b] = T.recapText; if (t < a || t >= b) return;
  const s = popIn(t, a);
  reset(); push(); translate(540, 330); scale(s); translate(-540, -330);
  Wd.sayWrapped('recap', eur(TXT.recap), 540, 330, 940, 66, { font: '800 58px "Baloo 2"', fill: '#ffffff', outlineW: 12 });
  pop();
}
function hookTitles(t) {
  if (t < T.hookWords[0] || t >= T.aStart) return;
  TXT.hook.forEach((str, i) => {
    const t0 = T.hookWords[i]; if (t < t0) return;
    const s = popIn(t, t0, .25), y = 1000 + i * 135;
    reset(); push(); translate(540, y); scale(s); rotate(-.03); translate(-540, -y);
    text(str.toUpperCase(), 548, y + 9, { font: '400 104px Bungee', fill: '#ff5a5f', outlineW: 20, outlineCol: INK });
    text(str.toUpperCase(), 540, y, { font: '400 104px Bungee', fill: '#fff3d6', outlineW: 20, outlineCol: INK });
    pop();
    REG.push({ id: 'hook' + i, text: str, x0: 100, y0: y - 60, x1: 980, y1: y + 50 });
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
function subs(t) {
  const act = SUBS.filter(s => t >= s.t0 && t < s.t1).slice(-2);
  let y = 1440;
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
    reset(); push(); translate(x + 230, 990); scale(s); translate(-230, -230);
    shape(rr(0, 0, 460, 460, 32), { fill: '#fff1d6', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 }); text(L, 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 245, 400, 52, { font: '800 42px "Baloo 2"', fill: INK });
    pop();
  }
  const bs = popIn(t, T.bubble);
  if (bs > 0) { reset(); push(); translate(290, 1335); scale(bs); translate(-290, -1335); shape(rr(40, 1260, 1000, 150, 30), { fill: '#ffffff', lw: 7 }); shape([[200, 1262], [260, 1262], [240, 1222]], { fill: '#ffffff', lw: 7 }); Wd.sayWrapped('bubble', eur(TXT.bubble), 540, 1335, 940, 50, { font: '800 44px "Baloo 2"', fill: INK }); pop(); }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1500); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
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
  add('pop', T.recapText[0], { v: .5 }); add('portalHum', 0, { d: T.rush[1] }); add('whoosh', T.rush[0], { v: .8 }); add('swirl', T.aStart - .1);
  add('click', T.tap); add('ding', T.exec); add('pop', T.aBubble, { v: .6 }); add('blip', T.aGain); add('squeak', T.aSmile);
  for (const c0 of [T.commonA, T.commonB]) { add('thump', c0 + COMMON.card); add('fallfx', c0 + COMMON.fall0, { d: COMMON.fall1 - COMMON.fall0 }); add('thud', c0 + COMMON.fall1); }
  add('blip', T.aRes, { v: .8 }); add('tape', T.rewind[0], { d: T.rewind[1] - T.rewind[0] - .6 }); add('swirl', T.rewind[1] - .55);
  add('buzz', T.bPhone, { d: .5 }); add('boing', T.bPhone + .3); add('ding', T.bPhone + .02, { v: .6 }); add('blip', T.bDoubt, { v: .5 }); add('blip', T.bRes, { v: .8 });
  add('pop', T.lessonTitle, { v: .7 }); add('stamp', T.stamp);
  add('pop', T.m2 + .1, { v: .7 }); add('blip', T.m2 + 2.0); add('pop', T.order + 1.0);
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .1 });
  for (const x of [T.cardA, T.bubble, T.cardB]) add('pop', x); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = render; window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
