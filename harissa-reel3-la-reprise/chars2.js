// chars2.js — the new cast of « Harissa Challenge »: Malek (the rival, gold watch), Khalti Zohra (Inès's aunt in Nabeul),
// Léa (the food creator, only in her videos), Sami (only in his stories), and simple busts for the challenge montage.
// Same construction as chars.js (big white eyes, elastic mouths, cartoon hands). Local coordinates, y down, face = 1 looks right.
import { clamp, lerp, hash, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, quad, dot } from './toon.js';
import { eye, mouth, hand } from './chars.js';

export const C2 = {
  // Malek
  mskin: '#c58a62', mskinS: '#a8704c', mhair: '#1b1422', leather: '#5a3424', leatherS: '#43261a', leatherL: '#7a4a32', tee: '#f6f1e6',
  jeans: '#2f3a5c', jeansS: '#232c48', sneaker: '#f6f1e6', gold: '#f2c23a', goldS: '#c9962a', goldL: '#fff3c4',
  // Zohra
  zskin: '#c99068', zskinS: '#a9744f', scarf: '#1f5fae', scarfS: '#174a8a', dress: '#c8643c', dressS: '#a84e2c', redHand: '#d4553f', trim: '#f2b33d',
  // Léa
  lskin: '#f4cdb0', lskinS: '#dcaa8a', lhair: '#e0b35a', lhairS: '#c4953f', stripe: '#1f2f5c', top: '#fbf8f2',
  // Sami
  sskin: '#b97c56', sskinS: '#9c6442', cap: '#2bb673', capS: '#1f9058', hoodie: '#f2b33d', hoodieS: '#d4952a',
  chili: '#d7262e', chiliS: '#a81c24', stem: '#3f8a3a', harissa: '#c4241c', glass: 'rgba(214,236,255,.55)', lid: '#1f5fae', lidS: '#174a8a', label: '#fbf8f2',
};
const C = C2;

// ——— props ———
// a 4-point sparkle (gold glint, the only highlight of the watch)
export function sparkle(x, y, r, a = 1) {
  if (a <= 0) return;
  push(); translate(x, y); scale(a);
  shape([[0, -r], [r * .22, -r * .22], [r, 0], [r * .22, r * .22], [0, r], [-r * .22, r * .22], [-r, 0], [-r * .22, -r * .22]], { fill: '#fff8d6', lw: 5 });
  pop();
}
export function goldWatch(x, y, ang, s = 1, glint = 0) {
  push(); translate(x, y); rotate(ang + Math.PI / 2); scale(s);
  shape(rr(-34, -15, 68, 30, 10), { fill: C.gold, lw: 5, shade: () => fillOnly(rect(-40, 4, 80, 14), C.goldS, { boil: .2 }) });
  shape(ell(0, 0, 31, 31, 26), { fill: C.gold, lw: 6, shade: () => fillOnly(ell(8, 8, 26, 26, 22), C.goldS, { boil: .2 }) });
  shape(ell(0, 0, 21, 21, 22), { fill: C.goldL, lw: 4 });
  stroke([[0, 0], [0, -13]], 3.5); stroke([[0, 0], [9, 5]], 3.5);
  for (let k = 0; k < 4; k++) { const a = k * Math.PI / 2; dot(Math.cos(a) * 16, Math.sin(a) * 16, 2.2); }
  if (glint > 0) sparkle(-14, -16, 30 * glint, 1);
  pop();
}
// the FELFLA jar: glass, red harissa, a blue lid, the white label with the name and a chili.
// o: { lid: 0 shut | 0..1 tremble amount, pop: lid off height, steam: 0..1, t, label: true }
export function jar(x, y, s = 1, o = {}) {
  const t = o.t || 0, tr = o.tremble || 0;
  const jx = tr ? (hash(Math.floor(t * 24) * 1.7) - .5) * 6 * tr : 0;
  push(); translate(x + jx, y); scale(s);
  shape(rr(-70, -150, 140, 160, 28), { fill: C.harissa, lw: 7, shade: () => {
    fillOnly(rect(28, -160, 50, 180), '#a81c14', { boil: .2 });
    fillOnly(rr(-56, -140, 18, 120, 9), 'rgba(255,255,255,.28)', { boil: .2 });
    if (o.label !== false) {
      fillOnly(rect(-72, -112, 144, 76), C.label, { boil: .2 });
      fillOnly(rect(-72, -112, 144, 10), C.lid, { boil: .2 });
    }
  } });
  if (o.label !== false) {
    push(); translate(0, -70);
    shape(spline([[-52, -6], [-40, -16], [-30, -12], [-36, 4]]), { fill: C.chili, lw: 3 });
    pop();
    textLogo(8, -66, 30);
  }
  // lid (lifts when it pops, rattles when it trembles)
  const lh = (o.pop || 0) * -140, la = tr ? (hash(Math.floor(t * 24) * 3.1) - .5) * .16 * tr : (o.pop || 0) * -.5;
  const ly = tr ? -Math.abs(Math.sin(t * 40)) * 5 * tr : 0;
  push(); translate(0, -150 + lh + ly); rotate(la);
  shape(rr(-78, -34, 156, 40, 12), { fill: C.lid, lw: 7, shade: () => { fillOnly(rect(30, -40, 60, 50), C.lidS, { boil: .2 }); for (let k = 0; k < 7; k++) fillOnly(rect(-66 + k * 20, -30, 6, 32), C.lidS, { boil: .2 }); } });
  pop();
  if (tr > 0) for (const sx of [-1, 1]) for (let k = 0; k < 2; k++) stroke([[sx * (96 + k * 16), -170 - k * 18], [sx * (112 + k * 16), -188 - k * 18]], 5);
  if (o.steam > 0) for (let k = 0; k < 3; k++) { const ph = (t * .8 + k / 3) % 1, y0 = -200 - ph * 120, x0 = -40 + k * 40; stroke(spline([[x0, y0], [x0 + 14, y0 - 24], [x0 - 6, y0 - 48]], false), 6, { line: `rgba(255,255,255,${.8 * (1 - ph) * o.steam})` }); }
  pop();
}
import { text } from './toon.js';
function textLogo(x, y, size) { text('FELFLA', x, y, { font: `400 ${size}px Bungee`, fill: C.chili }); }

// a single chili (for the strings on Zohra's terrace)
export function chili(x, y, ang, s = 1, dry = 0) {
  push(); translate(x, y); rotate(ang); scale(s);
  shape(spline([[0, 0], [10, 10], [12, 60], [2, 96], [-6, 60], [-10, 12]]), { fill: dry ? '#9c1c1c' : C.chili, lw: 4, shade: () => fillOnly(rect(4, 0, 12, 100), C.chiliS, { boil: .2 }) });
  shape(spline([[-8, 2], [0, -14], [8, 2]]), { fill: C.stem, lw: 3.5 });
  pop();
}

// ═════════════════════════ MALEK ═════════════════════════
// P: {x,y,s,face,t, lean,bob,sq, lid,look,brow,raise,mouth:{o,w,sm,skew},blink, armR:{h,bend,kind},armL, headTilt, glint, legs, noLegs}
export function malek(P) {
  const f = P.face ?? 1;
  push(); translate(P.x, P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1) * (P.sq ?? 1));
  if (!P.noLegs) {
    const lg = P.legs || [[0, 0], [0, 0]];
    for (const [sx, l] of [[-1, lg[0]], [1, lg[1]]]) {
      const hip = [sx * 34, -250], ank = [sx * 36 + l[0], -24 + l[1]];
      shape(noodle(hip, ank, sx * -3, 52, 42), { fill: C.jeans, lw: 7, shade: () => fillOnly(rect(sx > 0 ? 8 : -66, -270, 58, 270), C.jeansS, { boil: .3 }) });
      shape(spline([[ank[0] - 28, ank[1] + 24], [ank[0] - 26, ank[1] + 2], [ank[0] + 14, ank[1]], [ank[0] + 48, ank[1] + 12], [ank[0] + 46, ank[1] + 26]]), { fill: C.sneaker, lw: 6, shade: () => fillOnly(rect(ank[0] - 32, ank[1] + 16, 84, 12), C.chili, { boil: .2 }) });
    }
  }
  push(); rotate(P.lean ?? 0);
  const shB = [-86, -406], shF = [86, -404];
  const armB = P.armL || { h: [-14, 160], bend: -14 }, armF = P.armR || { h: [14, 160], bend: 14 };
  const drawArm = (sh, arm, watch) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]], ang = Math.atan2(hp[1] - sh[1], hp[0] - sh[0]);
    shape(noodle(sh, hp, arm.bend ?? 0, 50, 38), { fill: C.leather, lw: 7 });
    if (arm.prop) arm.prop(hp, ang);
    hand(hp[0], hp[1], ang, 21, C.mskin, { kind: arm.kind || 'open' });
    if (watch) goldWatch(sh[0] + (hp[0] - sh[0]) * .84, sh[1] + (hp[1] - sh[1]) * .84, ang, .9, P.glint ?? 0);
  };
  drawArm(shB, armB, false);
  const body = spline([[-58, -428], [-98, -406], [-106, -320], [-100, -236], [0, -226], [100, -236], [106, -320], [98, -406], [58, -428]]);
  shape(body, { fill: C.leather, lw: 7, shade: () => {
    fillOnly([[-26, -432], [26, -432], [30, -226], [-30, -226]], C.tee, { boil: .3 });
    fillOnly(spline([[46, -440], [112, -400], [120, -300], [112, -220], [66, -220], [80, -320]]), C.leatherS, { boil: .4 });
  } });
  shape([[-28, -430], [-60, -420], [-44, -340], [-28, -372]], { fill: C.leatherL, lw: 5 });
  shape([[28, -430], [60, -420], [44, -340], [28, -372]], { fill: C.leatherL, lw: 5 });
  stroke([[-30, -372], [-32, -232]], 5); stroke([[30, -372], [32, -232]], 5);
  shape(noodle([8, -420], [14, -456], 2, 36, 36), { fill: C.mskin, lw: 6 });
  push(); translate(20, -544); rotate(P.headTilt ?? 0); headMalek(P); pop();
  drawArm(shF, armF, true);
  pop(); pop();
}
export function headMalek(P) {
  shape(ell(-66, 8, 15, 22, 16), { fill: C.mskin, lw: 6, shade: () => fillOnly(ell(-63, 10, 6, 12, 10), C.mskinS, { boil: .3 }) });
  const HD = spline([[-4, -104], [56, -96], [84, -56], [88, 4], [82, 56], [56, 98], [10, 110], [-36, 94], [-68, 48], [-76, -16], [-56, -84]]);
  shape(HD, { fill: C.mskin, lw: 7, shade: () => {
    fillOnly(spline([[-92, -6], [-70, 64], [-28, 118], [-100, 126]]), C.mskinS, { boil: .3 });
    for (let i = 0; i < 16; i++) dot(-18 + (i % 8) * 13 + (i > 7 ? 6 : 0), 84 + (i > 7 ? 12 : 0) + Math.sin(i) * 2, 2.2, C.mskinS);
  } });
  const lid = P.blink ? 1 : clamp(P.lid ?? .38, 0, 1), look = P.look || [0, 0];
  eye(8, -6, 26, 30, { lid, look, pupil: 4.2, skin: C.mskin, squint: .3 });
  eye(56, -8, 21, 26, { lid: P.wink ? 1 : lid, look, pupil: 3.8, skin: C.mskin, squint: .3 });
  const br = P.brow ?? 0, ra = P.raise ?? .6;
  stroke([[-22, -48 + br * 2], [4, -56 - br * 4], [32, -52 - br * 6]], 8);
  stroke([[44, -58 - ra * 10], [64, -66 - ra * 14], [82, -56 - ra * 4]], 8);
  shape(spline([[46, 12], [60, 34], [50, 42], [40, 38]]), { fill: C.mskin, lw: 5 });
  const m = P.mouth || {};
  mouth(42 + (m.skew ?? .5) * 6, 72, 48, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? .35, skew: m.skew ?? .5, lw: 6 });
  shape(spline([[-80, 6], [-88, -50], [-62, -100], [-12, -118], [50, -110], [84, -76], [90, -40], [78, -46], [60, -72], [20, -82], [-30, -72], [-60, -40], [-70, 4]]), { fill: C.mhair, lw: 7 });
  shape(spline([[-34, -108], [-6, -152], [50, -154], [90, -116], [72, -98], [30, -114], [-8, -102]]), { fill: C.mhair, lw: 6, shade: () => stroke(spline([[0, -138], [40, -142], [70, -122]], false), 4, { line: '#3a3040' }) });
}

// ═════════════════════════ KHALTI ZOHRA ═════════════════════════
// P: {x,y,s,face,t, lid,look,mouth,blink, armR:{h,bend,kind,prop},armL, headTilt, smile}
export function zohra(P) {
  const f = P.face ?? 1;
  push(); translate(P.x, P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1));
  for (const sx of [-1, 1]) shape(spline([[sx * 40 - 34, -6], [sx * 40 - 30, -26], [sx * 40 + 30, -26], [sx * 40 + 40, -6]]), { fill: C.lid, lw: 6 });
  const shB = [-80, -360], shF = [80, -358];
  const armB = P.armL || { h: [-20, 150], bend: -14 }, armF = P.armR || { h: [20, 150], bend: 14 };
  const drawArm = (sh, arm) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]], ang = Math.atan2(hp[1] - sh[1], hp[0] - sh[0]);
    shape(noodle(sh, hp, arm.bend ?? 0, 46, 36), { fill: C.dress, lw: 7 });
    if (arm.prop) arm.prop(hp, ang);
    hand(hp[0], hp[1], ang, 20, C.redHand, { kind: arm.kind || 'open' });
  };
  drawArm(shB, armB);
  const body = spline([[-56, -382], [-96, -350], [-112, -200], [-132, -20], [132, -20], [112, -200], [96, -350], [56, -382]]);
  shape(body, { fill: C.dress, lw: 7, shade: () => {
    fillOnly(spline([[50, -400], [110, -350], [130, -200], [150, 0], [80, 0], [70, -200]]), C.dressS, { boil: .4 });
    fillOnly(rect(-150, -96, 300, 18), C.trim, { boil: .2 });
    for (let i = 0; i < 9; i++) fillOnly(ell(-96 + i * 24, -60, 6, 6, 8), C.trim, { boil: .2 });
    fillOnly([[-20, -386], [20, -386], [0, -300]], C.trim, { boil: .2 });
  } });
  push(); translate(14, -466); rotate(P.headTilt ?? 0); headZohra(P); pop();
  drawArm(shF, armF);
  pop();
}
export function headZohra(P) {
  // the headscarf, behind the face, tied under the chin
  shape(spline([[-96, 10], [-96, -70], [-50, -126], [20, -136], [84, -110], [112, -50], [110, 30], [86, 110], [30, 150], [-30, 144], [-80, 96]]), { fill: C.scarf, lw: 7, shade: () => {
    fillOnly(spline([[-110, 0], [-100, 100], [-40, 160], [-120, 160]]), C.scarfS, { boil: .3 });
    for (let i = 0; i < 12; i++) { const a = i / 12 * TAU; dot(10 + Math.cos(a) * 92, 10 + Math.sin(a) * 110, 5, '#fbf8f2'); }
  } });
  const HD = spline([[-6, -86], [46, -80], [74, -44], [78, 10], [70, 56], [42, 86], [4, 94], [-34, 80], [-60, 40], [-66, -14], [-48, -70]]);
  shape(HD, { fill: C.zskin, lw: 7, shade: () => fillOnly(spline([[-84, -6], [-64, 56], [-26, 100], [-90, 110]]), C.zskinS, { boil: .3 }) });
  // kind eyes, crow's feet, round cheeks
  const sm = P.smile ?? .5, lid = P.blink ? 1 : clamp(P.lid ?? .3, 0, 1), look = P.look || [0, 0];
  if (P.closed) { stroke(arc(6, -2, 18, 10, Math.PI * 1.1, Math.PI * 1.9, 10), 6); stroke(arc(50, -4, 14, 9, Math.PI * 1.1, Math.PI * 1.9, 10), 6); }
  else { eye(6, -4, 20, 24, { lid, look, pupil: 4, skin: C.zskin }); eye(50, -6, 16, 20, { lid, look, pupil: 3.6, skin: C.zskin }); }
  for (const [x, s] of [[-18, -1], [70, 1]]) for (let k = 0; k < 2; k++) stroke([[x, -6 + k * 10], [x + s * 12, -12 + k * 14]], 3.5);
  stroke([[-14, -40], [20, -46]], 6); stroke([[38, -46], [64, -42]], 6);
  fillOnly(ell(-14, 34, 16, 9, 14), 'rgba(215,38,46,.22)', { boil: .3 }); fillOnly(ell(60, 30, 12, 8, 12), 'rgba(215,38,46,.22)', { boil: .3 });
  shape(spline([[38, 4], [54, 26], [44, 36], [32, 32]]), { fill: C.zskin, lw: 5 });
  const m = P.mouth || {};
  mouth(34, 58, 40, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? sm, lw: 6 });
  stroke(arc(34, 82, 16, 5, Math.PI * .2, Math.PI * .8, 8), 3);
  // scarf front edge over the forehead
  shape(spline([[-62, -50], [-30, -92], [30, -100], [80, -70], [88, -40], [60, -66], [10, -74], [-40, -60]]), { fill: C.scarf, lw: 6 });
}

// ═════════════════════════ LÉA (in her video) ═════════════════════════
// bust, origin at the bottom centre of the chest. P: {x,y,s,t, burn 0..1, spoon 0..1 (spoon up to the mouth), mouth, blink}
export function lea(P) {
  const t = P.t || 0, bu = P.burn || 0, jit = bu > 0 ? [(hash(Math.floor(t * 12) * 2.1) - .5) * 10 * bu, (hash(Math.floor(t * 12) * 4.3) - .5) * 6 * bu] : [0, 0];
  push(); translate(P.x + jit[0], P.y + jit[1]); scale(P.s ?? 1);
  shape(spline([[-200, 0], [-190, -150], [-110, -210], [110, -210], [190, -150], [200, 0]]), { fill: C.top, lw: 7, shade: () => {
    for (let k = 0; k < 6; k++) fillOnly(rect(-220, -190 + k * 34, 440, 14), C.stripe, { boil: .2 });
  } });
  shape(noodle([0, -200], [0, -250], 0, 56, 56), { fill: C.lskin, lw: 6 });
  push(); translate(0, -360);
  // bob haircut (behind)
  shape(spline([[-118, 60], [-124, -40], [-90, -120], [0, -146], [90, -120], [124, -40], [118, 60], [80, 70], [-80, 70]]), { fill: C.lhair, lw: 7, shade: () => fillOnly(spline([[60, -140], [140, -40], [130, 80], [90, 80]]), C.lhairS, { boil: .3 }) });
  const red = clamp(bu * 1.4, 0, 1);
  shape(spline([[-84, -60], [-40, -100], [40, -100], [84, -60], [92, 20], [60, 90], [0, 112], [-60, 90], [-92, 20]]), { fill: C.lskin, lw: 7, shade: () => {
    fillOnly(spline([[30, -110], [100, -60], [100, 40], [60, 110], [40, 30]]), C.lskinS, { boil: .3 });
    if (red > 0) fillOnly(rect(-120, -120, 240, 260), `rgba(215,38,46,${.55 * red})`, { boil: .2 });
  } });
  if (bu > .15) { stroke(arc(-34, -4, 22, 12, Math.PI * 1.1, Math.PI * 1.9, 10), 7); stroke(arc(34, -4, 22, 12, Math.PI * 1.1, Math.PI * 1.9, 10), 7); }
  else { eye(-34, -6, 26, 32, { look: [0, .1], pupil: 4.5, skin: C.lskin, blink: P.blink }); eye(34, -6, 26, 32, { look: [0, .1], pupil: 4.5, skin: C.lskin }); }
  stroke([[-58, -52 - bu * 10], [-14, -44 + bu * 6]], 6); stroke([[14, -44 + bu * 6], [58, -52 - bu * 10]], 6);
  shape(spline([[-6, 14], [6, 34], [-6, 40]]), { fill: C.lskin, lw: 5 });
  const m = P.mouth || {};
  mouth(0, 68, 54, { o: bu > .15 ? .55 + .25 * Math.abs(Math.sin(t * 9)) : (m.o || 0), w: m.w ?? 1, sm: bu > .15 ? -.4 : (m.sm ?? .4), lw: 6 });
  // fringe
  shape(spline([[-100, -40], [-90, -110], [0, -134], [90, -110], [100, -40], [60, -70], [10, -60], [-40, -74]]), { fill: C.lhair, lw: 6 });
  // tears: two blue streams, smoke from the ears
  if (bu > .2) for (const sx of [-1, 1]) {
    const L = 60 + 120 * clamp((bu - .2) / .4, 0, 1);
    shape([[sx * 30 - 8, 4], [sx * 30 + 8, 4], [sx * (40 + L * .1) + 10, 4 + L], [sx * (40 + L * .1) - 10, 4 + L]], { fill: '#8fd6ff', lw: 4 });
  }
  if (bu > .3) for (const sx of [-1, 1]) for (let k = 0; k < 3; k++) {
    const ph = (t * 1.6 + k / 3) % 1, x0 = sx * (118 + ph * 70), y0 = -10 - ph * 130, r = 18 + ph * 26;
    shape(ell(x0, y0, r, r * .8, 16), { fill: `rgba(235,235,240,${.95 - ph * .6})`, lw: 5, line: `rgba(28,34,56,${.9 - ph * .6})` });
  }
  pop();
  // the spoon of harissa going to the mouth
  const sp = P.spoon || 0;
  if (sp > 0 && bu < .1) {
    const hx = lerp(150, 40, sp), hy = lerp(-120, -300, sp);
    push(); translate(hx, hy); rotate(lerp(-.9, -2.4, sp));
    shape(rr(-6, 0, 12, 120, 6), { fill: '#d6dbe6', lw: 5 }); shape(ell(0, -14, 22, 16, 16), { fill: '#d6dbe6', lw: 5, shade: () => fillOnly(ell(0, -16, 16, 10, 12), C.harissa, { boil: .3 }) });
    pop();
    hand(hx + 10, hy + 60, -1.2, 24, C.lskin, { kind: 'fist' });
  }
  pop();
}

// ═════════════════════════ SAMI (in his story) ═════════════════════════
export function sami(P) {
  push(); translate(P.x, P.y); scale(P.s ?? 1);
  shape(spline([[-190, 0], [-180, -140], [-100, -200], [100, -200], [180, -140], [190, 0]]), { fill: C.hoodie, lw: 7, shade: () => {
    fillOnly(spline([[60, -210], [190, -140], [200, 10], [120, 10]]), C.hoodieS, { boil: .3 });
    stroke([[-30, -190], [-34, -110]], 5, { line: '#fbf8f2' }); stroke([[30, -190], [34, -110]], 5, { line: '#fbf8f2' });
  } });
  shape(noodle([0, -190], [0, -240], 0, 54, 54), { fill: C.sskin, lw: 6 });
  push(); translate(0, -340);
  shape(ell(0, 0, 90, 102, 40), { fill: C.sskin, lw: 7, shade: () => fillOnly(spline([[40, -110], [110, -20], [90, 90], [30, 110], [60, 0]]), C.sskinS, { boil: .3 }) });
  // cap, backwards
  shape(spline([[-92, -20], [-86, -84], [-30, -116], [40, -114], [90, -76], [94, -24]]), { fill: C.cap, lw: 7, shade: () => fillOnly(rect(30, -130, 80, 120), C.capS, { boil: .3 }) });
  shape(spline([[-96, -40], [-150, -30], [-160, -10], [-96, -16]]), { fill: C.cap, lw: 6 });
  // sunglasses (the 😎 of his story, drawn)
  shape(rr(-74, -24, 66, 40, 14), { fill: '#1c2238', lw: 5 }); shape(rr(6, -24, 66, 40, 14), { fill: '#1c2238', lw: 5 }); stroke([[-8, -10], [6, -10]], 5);
  fillOnly([[-60, -18], [-40, -18], [-54, 8], [-70, 8]], 'rgba(255,255,255,.35)', { boil: .2 });
  mouth(0, 52, 70, { o: (P.mouth && P.mouth.o) || .1, w: 1.1, sm: .8, lw: 6 });
  pop();
  // thumbs up
  hand(170, -220, -1.6, 30, C.sskin, { kind: 'fist' });
  shape(rr(158, -300, 22, 50, 10), { fill: C.sskin, lw: 5 });
  pop();
}
// a pile of jars (pyramid); n = number of jars, grows from the bottom
export function jarPile(x, y, s, n, t = 0) {
  push(); translate(x, y); scale(s);
  let k = 0, row = 0;
  const per = r => Math.max(1, 10 - r);
  while (k < n) {
    const m = Math.min(per(row), n - k);
    for (let i = 0; i < m; i++) { jar((i - (per(row) - 1) / 2) * 150, -row * 176, .9, { t, label: true }); k++; }
    row++;
  }
  pop();
}

// ═════════════════════════ the challenge montage: simple busts ═════════════════════════
// o: { skin, hair, style: 'curly'|'short'|'bun'|'none', glasses, toque, mustache, scarf, top, eyes: 'pop'|'closed'|'normal', o (mouth), red 0..1, fire 0..1, t }
export function bust(x, y, s, o) {
  const t = o.t || 0;
  push(); translate(x, y); scale(s);
  shape(spline([[-170, 0], [-160, -130], [-90, -190], [90, -190], [160, -130], [170, 0]]), { fill: o.top || '#fbf8f2', lw: 7 });
  if (o.scarf) shape(spline([[-100, -190], [100, -190], [80, -140], [-80, -140]]), { fill: o.scarf, lw: 6 });
  shape(noodle([0, -180], [0, -230], 0, 50, 50), { fill: o.skin, lw: 6 });
  push(); translate(0, -320);
  if (o.style === 'bun') shape(ell(0, -110, 40, 32, 20), { fill: o.hair, lw: 6 });
  if (o.style === 'curly') for (let i = 0; i < 9; i++) { const a = Math.PI * (1.05 + i * .1); shape(ell(Math.cos(a) * 86, Math.sin(a) * 92 - 6, 30, 30, 16), { fill: o.hair, lw: 6 }); }
  shape(ell(0, 0, 82, 96, 40), { fill: o.skin, lw: 7, shade: () => { if (o.red) fillOnly(rect(-100, -110, 200, 220), `rgba(215,38,46,${.5 * o.red})`, { boil: .2 }); } });
  if (o.style === 'short' || o.style === 'bun') shape(spline([[-84, -6], [-80, -70], [-30, -100], [40, -98], [84, -60], [86, -6], [60, -50], [-40, -56]]), { fill: o.hair, lw: 6 });
  if (o.eyes === 'closed') { stroke(arc(-30, -6, 20, 10, Math.PI * 1.1, Math.PI * 1.9, 10), 7); stroke(arc(30, -6, 20, 10, Math.PI * 1.1, Math.PI * 1.9, 10), 7); }
  else { const r = o.eyes === 'pop' ? 1.35 : 1; eye(-30, -8, 22 * r, 26 * r, { pupil: 4, skin: o.skin }); eye(30, -8, 22 * r, 26 * r, { pupil: 4, skin: o.skin }); }
  if (o.glasses) for (const sx of [-1, 1]) stroke(ell(sx * 30, -8, 34, 34, 20).concat([ell(sx * 30, -8, 34, 34, 20)[0]]), 5);
  if (o.mustache) shape(spline([[-50, 40], [-20, 30], [0, 38], [20, 30], [50, 40], [30, 52], [0, 46], [-30, 52]]), { fill: o.hair, lw: 5 });
  mouth(0, 60, 50, { o: o.o || 0, sm: o.o > .3 ? -.2 : .3, lw: 6 });
  if (o.toque) shape(spline([[-70, -70], [-96, -140], [-60, -190], [0, -170], [60, -190], [96, -140], [70, -70]]), { fill: '#fbf8f2', lw: 7 });
  if (o.fire > 0) {   // fire breath, three flame tongues
    const L = 260 * o.fire, fl = Math.floor(t * 12) % 3;
    for (let k = 0; k < 3; k++) { const sc = [1, .72, .45][k]; shape(spline([[0, 70], [L * sc * .5, 40 - 40 * sc - fl * 4], [L * sc, 64 + fl * 3], [L * sc * .55, 104 + 30 * sc], [0, 84]]), { fill: ['#d7262e', '#ff9a2a', '#ffd23f'][k], lw: 5 }); }
  }
  pop();
  pop();
}
