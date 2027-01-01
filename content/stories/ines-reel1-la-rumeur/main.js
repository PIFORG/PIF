// La rumeur — Reel 1 · Sci-Fi Sitcom Toon · 1080×1920, 24 fps
import { clamp, lerp, seg, ss, eo, ei, eio, back, hash, TAU } from '/core/lib.js';
import { W, H, INK, init, frame, g, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, rr, rect, spline, dot, text, screenRect, S, reset, noodle } from './toon.js';
import { ines, karim, trader, hand, PAL } from './chars.js';
import * as Wd from './worlds.js';
import { DUR, q, VO, SUB_CUTS, SHOTS, shotAt, worldAt, T, CUES, TXT, eur } from './story.js';

init(document.getElementById('c'));
const qs = new URLSearchParams(location.search);
const TEST = qs.get('test');
const J = async f => { try { const r = await fetch(f); if (r.ok) return await r.json(); } catch (e) { } return null; };
const LINES = await J('lines.json'), DURS = (await J('voices/dur.json')) || {}, LIPS = (await J('voices/lips.json')) || {};
const LINE = Object.fromEntries(LINES.map(l => [l.id, l]));
const vdur = id => DURS[id] ?? LINE[id].text.length * .07;
const WP = Wd.WP, REG = Wd.REG, say = Wd.say;

// —— lip sync (stepped at 12 fps) ——
function talk(id, t) {
  const tq = q(t), t0 = VO[id];
  if (t0 == null || tq < t0 || tq >= t0 + vdur(id)) return { o: 0, w: 1, talking: false };
  const k = Math.floor((tq - t0) * 24), lp = LIPS[id];
  const o = lp ? (lp.o[k] ?? 0) : .5, b = lp ? (lp.b[k] ?? .5) : .5;
  return { o, w: .8 + .45 * b - .2 * o, talking: true };
}
const talkWho = (who, t) => { for (const id of Object.keys(VO)) if (LINE[id].who === who) { const m = talk(id, t); if (m.talking) return m; } return { o: 0, w: 1, talking: false }; };
const blinkAt = (t, list, d = .1) => list.some(b => t >= b && t < b + d);
const autoBlink = (t, seed) => { const k = Math.floor(t * 12); const c = Math.floor(k / 34); return k % 34 === 0 && hash(c * 7.1 + seed) > .3; };
const popOpen = x => x <= 0 ? 0 : back(clamp(x / .32), 1.7);
const popIn = (t, t0, d = .22) => t < t0 ? 0 : back(clamp((q(t) - t0) / d), 2.2);

// —— camera: screen = (p − c)·z + centre ——
function cam(cx, cy, z, shake = 0, t = 0) {
  reset(); translate(W / 2, H / 2);
  if (shake) { const f = Math.floor(t * 24); translate((hash(f) - .5) * shake * 2, (hash(f + 77) - .5) * shake * 2); }
  scale(z); translate(-cx, -cy);
}
const steps = (t, list, d = .16) => list.reduce((a, x) => a + eo(clamp((t - x) / d)), 0);

// —— Inès / Karim defaults ——
function I(t, o = {}) {
  const m = talkWho('INÈS', t), tq = q(t);
  return { t: tq, x: 300, y: 1560, s: 1.2, face: 1, look: [.5, 0], blink: autoBlink(tq, 3), nerv: .15, swing: Math.sin(tq * 2.1) * .04, mouth: { o: m.o, w: m.w, sm: .2 }, headTilt: Math.sin(tq * 1.3) * .02, sq: 1 + .01 * Math.sin(tq * 3), ...o };
}
function K(t, o = {}) {
  const m = talkWho('KARIM', t), tq = q(t);
  return { t: tq, x: 760, y: 1460, s: 1.18, face: -1, lid: .5, look: [.3, 0], blink: autoBlink(tq, 11), mouth: { o: m.o * .85, w: m.w, sm: -.15 }, headTilt: m.talking ? (m.o - .3) * .05 : 0, sq: 1 + .006 * Math.sin(tq * 2.2), ...o };
}

// ———————————————————— shots ————————————————————
const SH = {};
SH.open = (t, tq) => {
  const u = ss(seg(t, 0, 6));
  cam(540, lerp(1010, 1080, u), lerp(1.0, 1.1, u));
  Wd.floorScene(WP.salle, t, { door: true });
  const lk = tq < T.inesLook ? [-.6, -.3] : tq < 4.2 ? [.6, -.3] : [0, -.4];
  const gl = seg(tq, T.gulp0, T.gulp0 + .35);
  ines(I(t, { x: 540, y: 2010, s: .5, look: lk, brow: .5, nerv: .3, mouth: { o: 0, w: gl > 0 && gl < 1 ? .5 : .9, sm: -.2 }, sq: 1 - Math.sin(gl * Math.PI) * .04, armR: { h: [-30, 120], bend: 20 }, armL: { h: [30, 120], bend: -20 } }));
};
SH.two = (t, tq) => {
  const W_ = WP.salle;
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  // Karim's office chair
  shape(rr(620, 1000, 280, 420, 60), { fill: '#3d4459', lw: 7 });
  // Inès (standing, behind the desk)
  const nod = T.nods.reduce((a, n) => a + Math.max(0, Math.sin(clamp((tq - n) / .17) * Math.PI)), 0);
  const gestLook = tq >= T.gesture[0] && tq < T.gesture[1] ? [-.5, .7] : [.6, .1];
  const smile = tq > T.nods[2] + .2 && tq < 16 ? .8 : .2;
  ines(I(t, { x: 300, y: 1560, look: gestLook, headTilt: nod * .14, brow: .4, mouth: { o: 0, sm: smile }, armR: { h: [40, 120], bend: 30 }, armL: { h: [-10, 140], bend: -10 } }));
  // Karim: swivels from his monitor to Inès (anticipation lean, one squashed in-between drawing)
  let face = -1, sx = 1, lean = 0;
  if (tq < T.turn) { face = 1; lean = tq > T.turn - .25 ? -.06 : 0; }
  else if (tq < T.turn + 1 / 12) { sx = .55; }
  const up = ss(seg(tq, T.gesture[0] + .1, T.gesture[0] + .4)) * (1 - ss(seg(tq, T.gesture[1] - .3, T.gesture[1])));
  const dip = Math.sin(seg(tq, T.gesture[0] - .05, T.gesture[0] + .12) * Math.PI);
  const kp = K(t, { face, lean, look: face === 1 ? [.6, .2] : [.3, -.05], armR: { h: [lerp(16, 175, up), lerp(150 + dip * 12, 70, up)], bend: lerp(16, -30, up), kind: 'open' } });
  push(); translate(760, 1460); scale(sx, 1); translate(-760, -1460); karim(kp); pop();
  Wd.deskFront(W_, t, { on: t >= 10 });
};
SH.counter = (t, tq) => {
  const W_ = WP.salle;
  cam(540, 960, lerp(1.0, 1.06, ss(seg(t, 10, 13))));
  fillOnly(rect(-200, -200, 1500, 2400), W_.wall, { boil: 0 });
  const on = popIn(t, T.counter ?? 10.15, .2);
  Wd.bigScreen(W_, 110, 300, 860, 1300, 'counter', { on: t >= 10.15 });
};
SH.kcu = (t, tq) => {
  const W_ = WP.salle;
  cam(540, 960, lerp(1.0, 1.08, ss(seg(t, 16, 19.15))));
  Wd.deskScene(W_, t);
  karim(K(t, { x: 600, y: 1950, s: 3.0, lid: .55, look: [.25, 0], blink: false, glare: .5 }));
};
SH.icu = (t, tq) => {
  const W_ = WP.salle;
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  const gl = seg(tq, T.gulp, T.gulp + .3);
  ines(I(t, { x: 470, y: 2430, s: 3.0, noLegs: true, look: [.4, 0], brow: .7, blink: blinkAt(tq, T.blinks, .09), nerv: .1, mouth: { o: 0, w: gl > 0 && gl < 1 ? .45 : .8, sm: -.5 }, sq: 1 - Math.sin(gl * Math.PI) * .03 }));
};
SH.screen = (t, tq) => {
  const W_ = WP.salle;
  cam(540, 960, lerp(1.0, 1.04, ss(seg(t, 20, 21))));
  fillOnly(rect(-200, -200, 1500, 2400), W_.wall, { boil: 0 });
  const n = Math.max(2, Math.min(24, Math.floor((t - 20.6) * 6)));
  const series = Array.from({ length: n }, (_, i) => .32 + .05 * Math.sin(i * 1.7) + .03 * hash(i * 3.1));
  Wd.bigScreen(W_, 110, 380, 860, 860, 'quote', { price: '48,00 €', series, status: 'OUVERT' });
  Wd.explainCard(W_, t, T.bubble, 50, 1300, 980, 430, TXT.bubble);
};
SH.phone = (t, tq) => {
  const W_ = t < T.world ? WP.salle : WP.hype;
  cam(540, 960, lerp(1.0, 1.08, ss(seg(t, 33, 36))));
  let hop = 0, sqz = 1, jit = [0, 0], buzz = false;
  for (const [b, d] of [[T.buzz[0], .7], [T.buzz[1], .4]]) {
    if (t >= b && t < b + d) { buzz = true; const f = Math.floor(t * 24); jit = [(hash(f) - .5) * 22, (hash(f + 9) - .5) * 14]; }
    const h = seg(t, b, b + .3); if (h > 0 && h < 1) hop = Math.max(hop, Math.sin(h * Math.PI) * 90);
    const l = t - (b + .3); if (l > 0 && l < .4) sqz = 1 - .16 * Math.exp(-l * 10) * Math.cos(l * 34);
  }
  Wd.phoneScene(W_, t, { wake: t >= T.world, card: (t - T.world) / .22, msg: TXT.sami, hop, sq: sqz, jit, buzz, glint: t > 32.5 ? (t - 32.5) / 1.5 : null, rot: -.04 });
};
SH.icu2 = (t, tq) => {
  const W_ = WP.hype;
  cam(540, 960, 1.0);
  Wd.deskScene(W_, t);
  const grin = tq >= T.grin;
  ines(I(t, { x: 470, y: 2430, s: 3.0, noLegs: true, look: [.3, .05], brow: grin ? -.3 : .9, pupil: grin ? 4.5 : 2.2, eyeS: grin ? 1.12 : 1.2, blush: grin ? 1 : 0, nerv: .2, mouth: grin ? { o: .62, w: 1.15, sm: 1 } : { o: .12, w: .5, sm: 0 } }));
};
SH.climb = (t, tq) => {
  const W_ = WP.hype, k = steps(t, T.tick);
  cam(600, 900, 1 + .06 * k);
  fillOnly(rect(-300, -300, 1700, 2600), W_.wall, { boil: 0 });
  const ti = T.tick.filter(x => t >= x).length;
  const price = ['49,00 €', '50,00 €', '51,00 €'][Math.max(0, ti - 1)];
  const base = [.3, .32, .31, .34, .33, .36];
  const series = base.concat(Array.from({ length: 4 + ti * 5 }, (_, i) => .38 + i * .028 + .02 * Math.sin(i * 2.1)));
  Wd.bigScreen(W_, 360, 220, 660, 960, 'quote', { price, series, up: true, status: 'OUVERT' });
  const m = talkWho('INÈS', t);
  ines(I(t, { x: 250 + k * 22, y: 1380 + 510 * 2.3, s: 2.3, noLegs: true, lean: .03 * k, look: [.55, -.55], brow: -.2 - .1 * k, eyeS: 1.05 + .05 * k, blush: k / 3, nerv: .15 + .1 * k, mouth: { o: m.talking ? Math.max(.15, m.o * 1.1) : .2 + .1 * k, w: m.talking ? m.w : 1.05, sm: .9 } }));
};
SH.floor = (t, tq) => {
  const W_ = WP.hype;
  cam(lerp(640, 440, ss(seg(t, T.floor, T.gun))), 1000, 1.0);
  Wd.floorScene(W_, t, { big: 'nova', back: true, ring: true });
};
SH.gun = (t, tq) => {
  const W_ = WP.hype, i = T.pops.filter(x => t >= x).length - 1, t0 = T.pops[i];
  cam(540, 960, 1 + .05 * i);
  Wd.deskScene(W_, t, { back: true });
  const ids = ['n1', 'n2', 'n3', 'n4'], m = talk(ids[i], t);
  const up = back(clamp((t - t0) / .12), 2.4);
  trader(540, 1500, 1.7, i, { o: Math.max(m.o, up < 1 ? .3 : 0), face: i % 2 ? -1 : 1, look: [0, 0], pop: up });
  // the desk and two monitors in front (same framing every time)
  for (const x of [60, 700]) { shape(rr(x, 1180, 320, 280, 14), { fill: W_.bezel, lw: 8 }); shape(rr(x + 22, 1202, 276, 200, 8), { fill: W_.screen, lw: 6 }); }
  shape(rect(-200, 1460, 1500, 60), { fill: W_.desk, lw: 8 }); shape(rect(-200, 1520, 1500, 600), { fill: W_.deskF, lw: 8 });
};
SH.panic = (t, tq) => {
  const W_ = WP.hype, sh = t >= T.shake && t < T.shake + .35 ? 12 * (1 - seg(t, T.shake, T.shake + .35)) : 0;
  cam(540, 960, lerp(1.0, 1.06, ss(seg(t, T.panic, T.hush))), sh, t);
  Wd.deskScene(W_, t);
  const nv = lerp(.5, 1.3, seg(t, T.panic, T.hush)), wob = Math.floor(t * 12) % 2;
  ines(I(t, { x: 500, y: 880 + 510 * 3.6, s: 3.6, noLegs: true, look: [.25, .1], brow: 1, nerv: nv, pupil: 3.2, eyeS: 1.1, sweat: t * .9, mouth: { o: wob ? .12 : .05, w: .6, sm: -.7, skew: wob ? .3 : -.2 } }));
};
function buttonShot(t, tq) {
  const W_ = WP.hype;
  cam(540, 960, lerp(1.0, 1.05, ss(seg(t, T.hush, T.choice))));
  fillOnly(rect(-300, -300, 1700, 2600), W_.wall, { boil: 0 });
  Wd.bigScreen(W_, 110, 300, 860, 1000, 'order');
  // the trembling finger above « ACHETER »
  const f = Math.floor(t * 12), jx = (hash(f) - .5) * 10, jy = (hash(f + 5) - .5) * 8 + Math.sin(t * 2.4) * 6;
  const ang = Math.PI / 2 + .42, r = 82, tipX = 600 + jx, tipY = 640 + jy;
  const px = tipX - Math.cos(ang) * r * 2.4, py = tipY - Math.sin(ang) * r * 2.4;
  shape(noodle([1300, -260], [px + 40, py - 70], -40, 170, 130), { fill: PAL.blazer, lw: 8 });
  hand(px, py, ang, r, PAL.skin, { kind: 'point', lw: 7 });
}
SH.button = buttonShot;
SH.choice = (t, tq) => {
  buttonShot(T.choice - .01, q(T.choice - .01));
  reset(); fillOnly(rect(-10, -10, W + 20, H + 20), 'rgba(22,12,44,.8)', { boil: 0 });
  const op = popOpen(t - T.choice);
  Wd.portal(285, 690, 150, t, { open: op, letter: 'A' });
  Wd.portal(795, 690, 150, t, { open: op, letter: 'B', spin: -1 });
};

// ———————————————————— overlays ————————————————————
// terminal tag (typed), top-left, coloured per world
function tag(t) {
  for (const [str, a, b] of TXT.clock) {
    if (t < a || t >= b) continue;
    const Wc = WP[worldAt(t)], n = Math.min(str.length, Math.floor((t - a) / .045) + 1), sub = str.slice(0, n) + (n < str.length || Math.floor(t * 3) % 2 ? '' : '_');
    reset(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = '400 64px VT323'; const w = g.measureText(str).width;
    shape(rr(64, 236, w + 48, 78, 10), { fill: Wc.tagBg, lw: 6 });
    text(sub, 88, 278, { font: '400 64px VT323', fill: Wc.tagFg, align: 'left' });
    REG.push({ id: 'tag' + str, text: str, x0: 88, y0: 245, x1: Math.round(88 + w), y1: 305 });
  }
}
// title: chunky block letters, popped in on 12 fps steps, hard offset shadow, thick ink outline
function titleCard(t) {
  if (t >= T.titleOff + .2) return;
  const out = 1 - seg(q(t), T.titleOff, T.titleOff + .2);
  const lines = [[TXT.title[0], T.title[0], [['Premier jour en', 360], ['salle de marché.', 450]], 78, '#fff3d6', '#5d6b8a'],
                 [TXT.title[1], T.title[1], [[eur('10 000 €.'), 600]], 150, '#fff3d6', '#5d6b8a'],
                 [TXT.title[2], T.title[2], [['1 rumeur.', 760]], 130, '#ff5a5f', '#1b1422']];
  for (const [full, t0, rows, size, fill, shadow] of lines) {
    if (t < t0) continue;
    const s = popIn(t, t0, .25) * out;
    reset(); translate(540, rows[0][1]); scale(s); rotate(-.03); translate(-540, -rows[0][1]);
    for (const [str, y] of rows) {
      text(str, 548, y + 10, { font: `400 ${size}px Bungee`, fill: shadow, outlineW: 20, outlineCol: INK });
      text(str, 540, y, { font: `400 ${size}px Bungee`, fill, outlineW: 20, outlineCol: INK });
    }
    reset(); g.setTransform(1, 0, 0, 1, 0, 0); g.font = `400 ${size}px Bungee`;
    const w = Math.max(...rows.map(r => g.measureText(r[0]).width));
    REG.push({ id: 'title' + t0, text: full, x0: Math.round(540 - w / 2), y0: Math.round(rows[0][1] - size * .6), x1: Math.round(540 + w / 2), y1: Math.round(rows[rows.length - 1][1] + size * .5) });
  }
}
// subtitles: rounded bold white type, thick black outline, a speaker pill (boiling) in the character's colour
const WHO = { KARIM: ['#e8e2cc', INK], 'INÈS': ['#2b3f73', '#ffffff'], TRADER: ['#ffd23f', INK] };
export const SUBS = Object.entries(VO).filter(([id]) => LINE[id].sub !== false).map(([id, t0]) => {
  const L = LINE[id], txt = eur(L.text.replace(/'/g, '’')), d = vdur(id);
  let t1 = L.who === 'TRADER' ? t0 + Math.max(d + .35, .9 + txt.length / 17) : t0 + Math.max(1.8, d + .6);
  const cut = SUB_CUTS.find(c => c > t0 + .1); if (cut && t1 > cut) t1 = Math.max(cut - .02, t0 + d + .2);
  return { id, t0, t1: +t1.toFixed(3), who: L.who, text: txt };
});
function wrapSub(str, maxW) {
  g.setTransform(1, 0, 0, 1, 0, 0); g.font = '800 52px "Baloo 2"';
  if (g.measureText(str).width < maxW) return [str];
  const mid = str.length / 2; let best = -1;
  for (let i = 0; i < str.length; i++) if (str[i] === ' ' && (best < 0 || Math.abs(i - mid) < Math.abs(best - mid))) best = i;
  return [str.slice(0, best), str.slice(best + 1)];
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
    shape(rr(0, -22, nw, 44, 14), { fill: WHO[s.who][0], lw: 5 });
    text(s.who, nw / 2, 2, { font: '800 26px "Baloo 2"', fill: WHO[s.who][1] });
    pop();
    lines.forEach((l, k) => text(l, x0 + nw + 20, y0 + k * 64, { font: '800 52px "Baloo 2"', fill: '#fff', align: 'left', outlineW: 11 }));
    g.globalAlpha = 1;
    y = y0 - 84;
  }
}
// the choice: question, two identical cards, « Commente A ou B », the legal line
function choiceOverlay(t) {
  if (t < T.choice) return;
  reset();
  const qa = popIn(t, T.question);
  if (qa > 0) { push(); translate(540, 410); scale(qa); say('question', eur(TXT.question), 0, 0, { font: '800 74px "Baloo 2"', fill: '#ffffff', outlineW: 14 }); pop(); }
  for (const [x, t0, str, id] of [[60, T.cardA, TXT.cardA, 'cardA'], [560, T.cardB, TXT.cardB, 'cardB']]) {
    const s = popIn(t, t0); if (s <= 0) continue;
    reset(); push(); translate(x + 230, 1070); scale(s); translate(-230, -180);
    shape(rr(0, 0, 460, 360, 32), { fill: '#fff1d6', lw: 8 });
    shape(ell(56, 0, 40, 40, 24), { fill: Wd.GLOW, lw: 6 });
    text(id === 'cardA' ? 'A' : 'B', 56, 4, { font: '400 48px Bungee', fill: INK });
    Wd.sayWrapped(id, eur(str), 230, 196, 390, 56, { font: '800 46px "Baloo 2"', fill: INK });
    pop();
  }
  const cs = popIn(t, T.comment);
  if (cs > 0) { reset(); push(); translate(500, 1360); scale(cs); say('comment', TXT.comment, 0, 0, { font: '800 72px "Baloo 2"', fill: '#ffd23f', outlineW: 13 }); Wd.handDownIcon(330, -16, 1.4); pop(); }
}

function render(t) {
  REG.length = 0;
  frame(t);
  screenRect('#000');
  const [, , name] = shotAt(t), tq = q(t);
  SH[name](t, tq);
  titleCard(t);
  tag(t);
  choiceOverlay(t);
  if (!qs.get('nosub')) subs(t);
}

// —— sound events (for score.py and mix.py) ——
function events() {
  const ev = [], add = (type, t, o = {}) => ev.push({ type, t: +t.toFixed(3), ...o });
  for (const [id, t0] of Object.entries(VO)) add('vo', t0, { id, who: LINE[id].who, d: vdur(id) });
  for (const c of CUES) add('cue', c.t0, c);
  T.title.forEach((x, i) => add('slam', x, { v: i === 2 ? 1.1 : .8 })); add('pop', T.titleOff, { v: .5 });
  for (const [str, a] of TXT.clock) for (let i = 0; i < str.length; i++) add('type', a + i * .045, { v: .5 });
  add('chair', T.turn - .12); add('whoosh', T.gesture[0] + .1, { v: .4 });
  add('beep', 10.15); T.nods.forEach(x => add('blip', x, { v: .4 }));
  T.blinks.forEach(x => add('blip', x, { v: .7 })); add('gulp', T.gulp);
  add('bell', T.bell);
  add('pop', T.bubble, { v: .7 }); add('slide', T.bubble + .6); add('whoosh', T.bubble + 3.2, { v: .3 }); add('pop', T.bubble + 4.2, { v: .4 });
  add('buzz', T.buzz[0], { d: .7 }); add('buzz', T.buzz[1], { d: .5 }); add('boing', T.buzz[0] + .3); add('boing', T.buzz[1] + .3, { v: .7 }); add('ding', T.world + .02);
  add('blip', 36.0, { v: .6 }); add('squeak', T.grin);
  T.tick.forEach(x => add('tick', x));
  add('rings', T.floor, { d: T.gun - T.floor });
  T.pops.forEach((x, i) => add('pop', x, { v: .9 - i * .1 }));
  [0.2, .85, 1.45, 2.0, 2.5].forEach(x => add('heart', T.panic + x, { v: .8 })); add('shake', T.shake);
  [1.2, 2.1, 3.0, 3.9].forEach(x => add('heart', T.hush + x, { v: .35 }));
  add('portalOpen', T.choice); add('portalHum', T.choice + .1, { d: DUR - T.choice - .1 });
  add('pop', T.question, { v: .6 }); add('pop', T.cardA); add('pop', T.cardB); add('pop', T.comment, { v: .5 });
  return ev.sort((a, b) => a.t - b.t);
}

window.render = TEST ? (t => import('./test.js').then(m => m.test(t, TEST))) : render;
window.DUR = DUR; window.EV = events(); window.SUBS = SUBS;
window.TEXTS = t => { render(t); return REG.map(r => ({ ...r })); };
for (const f of ['800 50px "Baloo 2"', '700 32px "Baloo 2"', '400 60px Bungee', '400 40px VT323']) await document.fonts.load(f);
if (TEST) (await import('./test.js')).test(parseFloat(qs.get('t') ?? '0'), TEST);
else render(parseFloat(qs.get('t') ?? '0'));
window.READY = true;
