// chars.js — the cast of « La rumeur »: Inès (nervous new recruit), Karim (deadpan senior trader), the traders of the floor
// Face parts (big white eyes with tiny pupils, elastic mouths, cartoon hands) follow the style's construction.
// Local coordinates, y down, face = 1 looks to screen right (3/4 view), −1 mirrors.
//   Inès: origin at her feet.  Karim: origin at his belt (he is always seated behind his desk).  Trader: origin at the desk edge.
import { clamp, lerp, hash, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, quad, dot } from './toon.js';

export const PAL = {
  white: '#ffffff', mouthIn: '#4a1a2a', tongue: '#e8637a', sweat: '#bfe9ff',
  // Inès
  skin: '#f2c4a2', skinS: '#d9a07c', hair: '#6b3e2a', hairS: '#4d2b1c', blazer: '#2b3f73', blazerS: '#1f2e56',
  top: '#f6f3ea', topS: '#d8d2c4', trou: '#3b3848', trouS: '#2a2834', shoe: '#211d28', lan: '#ff5ab0', badge: '#ffffff', badgeS: '#d9dbe6', stripe: '#2d4bd6',
  // Karim
  kskin: '#cf9a72', kskinS: '#b07e5a', khair: '#2a2430', kgrey: '#8f8b98', shirt: '#f6f4ee', shirtS: '#d6d1c6', frame: '#2a2026', lens: 'rgba(214,236,255,.32)',
  pens: ['#e8392b', '#2d4bd6', '#1b1422', '#2bb673', '#ff9a2a', '#8e5ae8', '#e8392b', '#2d4bd6'],
};

// —— face parts ——
// big white eye + small pupil; lid = fraction covered by the upper eyelid; lower = lower lid; closed = contented arc
export function eye(cx, cy, rx, ry, { lid = 0, look = [0, 0], pupil = 4.5, skin = PAL.skin, closed = false, lw = 6, jitter = [0, 0], lower = 0, squint = 0 } = {}) {
  if (closed) { stroke(arc(cx, cy + ry * .15, rx * .8, ry * .45, Math.PI * .1, Math.PI * .9, 14), lw); return; }
  shape(ell(cx, cy, rx, ry, 36), {
    fill: PAL.white, lw, shade: () => {
      dot(cx + look[0] * rx * .55 + jitter[0], cy + look[1] * ry * .5 + jitter[1], pupil);
      if (lid > 0) {
        const yl = cy - ry + lid * 2 * ry;
        fillOnly([[cx - rx * 1.3, cy - ry * 1.4], [cx + rx * 1.3, cy - ry * 1.4], [cx + rx * 1.3, yl - squint * ry * .3], [cx - rx * 1.3, yl + ry * .08 + squint * ry * .3]], skin, { boil: .5 });
        stroke([[cx - rx * 1.2, yl + ry * .08 + squint * ry * .3], [cx + rx * 1.2, yl - squint * ry * .3]], lw);
      }
      if (lower > 0) { const yb = cy + ry - lower * 2 * ry; fillOnly([[cx - rx * 1.3, yb], [cx + rx * 1.3, yb], [cx + rx * 1.3, cy + ry * 1.4], [cx - rx * 1.3, cy + ry * 1.4]], skin, { boil: .5 }); stroke([[cx - rx * 1.2, yb], [cx + rx * 1.2, yb]], lw * .8); }
    }
  });
}
// mouth: o open 0..1, w width multiplier, sm corners (+ smile, − frown), skew lopsided
export function mouth(cx, cy, mw, { o = 0, w = 1, sm = 0, skew = 0, lw = 6, teeth = true, tongue = true } = {}) {
  const hw = mw * w / 2, k = mw * .22, lc = [cx - hw, cy - sm * k + skew * k], rc = [cx + hw, cy - sm * k - skew * k];
  if (o < .07) {
    stroke(quad(lc, [cx, cy + sm * k * 1.2], rc, 12), lw);
    stroke([[rc[0] - 3, rc[1] - 4 * Math.sign(sm || 1)], [rc[0] + 4, rc[1] + 2]], lw * .7);
    return;
  }
  const h = o * mw * .62;
  const up = quad(lc, [cx, cy - h * .25 + sm * k * .4], rc, 12), dn = quad(rc, [cx, cy + h + sm * k * .6], lc, 14);
  shape([...up, ...dn], {
    fill: PAL.mouthIn, lw, shade: () => {
      if (teeth && o > .22) fillOnly(rect(cx - hw * 1.2, cy - h, hw * 2.4, h * .32 + (cy - Math.min(lc[1], rc[1])) * .2 + 6), PAL.white, { boil: .3 });
      if (tongue) fillOnly(ell(cx + hw * .15, cy + h * .95, hw * .6, h * .45, 20), PAL.tongue, { boil: .3 });
    }
  });
}
// cartoon hand; kind: 'open' | 'fist' | 'point' (index finger along +x)
export function hand(x, y, ang, r = 21, col = PAL.skin, { kind = 'open', lw = 6 } = {}) {
  push(); translate(x, y); rotate(ang);
  let pts;
  if (kind === 'fist') pts = spline([[-r * .6, -r * .8], [r * .7, -r * .9], [r * 1.1, -r * .1], [r * .8, r * .8], [-r * .5, r * .9], [-r * .9, 0]]);
  else if (kind === 'point') pts = spline([[-r * .6, -r * .8], [r * .5, -r * .85], [r * 1.0, -r * .55], [r * 2.3, -r * .5], [r * 2.45, -r * .25], [r * 2.3, -r * .05], [r * 1.0, -r * .05], [r * .9, r * .7], [-r * .5, r * .9], [-r * .9, 0]]);
  else pts = spline([[-r * .5, -r * .85], [r * .5, -r * 1.05], [r * 1.35, -r * .75], [r * 1.05, -r * .3], [r * 1.5, -r * .1], [r * 1.1, r * .3], [r * 1.35, r * .7], [r * .6, r * .95], [-r * .6, r * .8], [-r * .95, 0]]);
  shape(pts, { fill: col, lw });
  if (kind === 'point') stroke([[r * .95, -r * .05], [r * .7, r * .35]], lw * .6);
  else stroke([[r * .2, -r * .15], [r * .75, -r * .45]], lw * .6);
  pop();
}
export const sweat = (x, y, s = 1) => shape(spline([[x, y - 16 * s], [x + 9 * s, y + 4 * s], [x, y + 12 * s], [x - 9 * s, y + 4 * s]]), { fill: PAL.sweat, lw: 5 });
const nerv = (t, amt, k = 1) => amt ? [(hash(Math.floor(t * 12) * 3.3 + k) - .5) * 2 * amt, (hash(Math.floor(t * 12) * 5.7 + k) - .5) * 2 * amt] : [0, 0];

// ═════════════════════════ INÈS ═════════════════════════
// P: {x,y,s,face,t, lean,bob,sq, lid,look,brow,mouth:{o,w,sm,skew},blink,pupil,eyeS, nerv, armR:{h,bend,kind},armL, headTilt, sweat, swing, legs:[[dx,dy],[dx,dy]], noLegs}
export function ines(P) {
  const f = P.face ?? 1, t = P.t || 0, nv = P.nerv || 0;
  const jit = nerv(t, nv * 4);
  push(); translate(P.x + jit[0], P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1) * (P.sq ?? 1));
  // legs (dark trousers) + flat shoes
  if (!P.noLegs) {
    const lg = P.legs || [[0, 0], [0, 0]];
    for (const [sx, l] of [[-1, lg[0]], [1, lg[1]]]) {
      const hip = [sx * 30, -236], ank = [sx * 30 + l[0], -22 + l[1]];
      shape(noodle(hip, ank, sx * -4, 46, 34), { fill: PAL.trou, lw: 7, shade: () => fillOnly(rect(sx > 0 ? 6 : -60, -260, 54, 260), PAL.trouS, { boil: .3 }) });
      shape(spline([[ank[0] - 22, ank[1] + 22], [ank[0] - 20, ank[1] + 4], [ank[0] + 12, ank[1] + 2], [ank[0] + 40, ank[1] + 14], [ank[0] + 36, ank[1] + 24]]), { fill: PAL.shoe, lw: 6 });
    }
  }
  push(); rotate(P.lean ?? 0);
  const shB = [-74, -384], shF = [72, -382];
  const armB = P.armL || { h: [-16, 150], bend: -14 }, armF = P.armR || { h: [16, 150], bend: 14 };
  const drawArm = (sh, arm) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]];
    shape(noodle(sh, hp, arm.bend ?? 0, 40, 30), { fill: PAL.blazer, lw: 7 });
    hand(hp[0], hp[1], Math.atan2(hp[1] - sh[1], hp[0] - sh[0]), 19, PAL.skin, { kind: arm.kind || 'open' });
  };
  drawArm(shB, armB);
  // navy blazer over a white top
  const body = spline([[-50, -404], [-84, -386], [-94, -310], [-86, -232], [0, -222], [86, -232], [94, -310], [84, -386], [50, -404]]);
  shape(body, {
    fill: PAL.blazer, lw: 7, shade: () => {
      fillOnly(spline([[40, -420], [100, -390], [110, -300], [100, -210], [60, -210], [70, -310]]), PAL.blazerS, { boil: .4 });
      fillOnly([[-26, -408], [26, -408], [0, -322]], PAL.top, { boil: .4 });
    }
  });
  stroke([[-30, -404], [0, -322], [30, -404]], 5);
  stroke([[0, -322], [4, -232]], 5);
  for (const y of [-300, -262]) dot(10, y, 4.5);
  // the absurd idea: an oversized badge on a magenta lanyard, swinging
  const sw = P.swing ?? 0;
  push(); translate(-6, -398); rotate(sw);
  stroke([[-18, 0], [-8, 86]], 6, { line: PAL.lan }); stroke([[20, 0], [8, 86]], 6, { line: PAL.lan });
  shape(rr(-44, 84, 88, 112, 10), {
    fill: PAL.badge, lw: 6, shade: () => {
      fillOnly(rect(-50, 80, 100, 24), PAL.stripe, { boil: .3 });
      fillOnly(rr(-32, 114, 30, 36, 5), PAL.skinS, { boil: .3 });
      fillOnly(rect(6, 118, 28, 7), PAL.badgeS, { boil: .2 }); fillOnly(rect(6, 134, 22, 7), PAL.badgeS, { boil: .2 }); fillOnly(rect(-32, 162, 64, 8), PAL.badgeS, { boil: .2 });
    }
  });
  pop();
  // neck
  shape(noodle([10, -398], [16, -428], 2, 30, 30), { fill: PAL.skin, lw: 6 });
  // head
  push(); translate(22, -510); rotate(P.headTilt ?? 0);
  head_ines(P, nv);
  pop();
  drawArm(shF, armF);
  pop();
  if (P.sweat != null) { const u = P.sweat % 1; sweat(-56, -610 + u * 40, 1.1); if (nv > .5) sweat(118, -590 + ((u + .5) % 1) * 40, .8); }
  pop();
}
function head_ines(P, nv) {
  const t = P.t || 0, ph = P.ph ?? t;
  // ponytail (behind): swings with a lag, magenta scrunchie
  const sw = Math.sin(ph * 2.2) * 8 + (P.tailSwing || 0);
  shape(spline([[-66, -70], [-40, -84], [-36, -50], [-70 + sw * .5, 40], [-104 + sw, 110], [-124 + sw, 86], [-106 + sw * .6, 10], [-90, -40]]), { fill: PAL.hair, lw: 7, shade: () => fillOnly(spline([[-90, -20], [-70, 30], [-110 + sw, 100], [-130, 60]]), PAL.hairS, { boil: .3 }) });
  shape(ell(-64, -66, 18, 14, 16), { fill: PAL.lan, lw: 5 });
  // ear (back side)
  shape(ell(-64, 10, 14, 20, 16), { fill: PAL.skin, lw: 6, shade: () => fillOnly(ell(-61, 12, 6, 11, 10), PAL.skinS, { boil: .3 }) });
  const HD = spline([[-8, -100], [52, -94], [82, -54], [88, 8], [78, 62], [48, 96], [4, 104], [-40, 88], [-70, 44], [-76, -20], [-56, -82]]);
  shape(HD, { fill: PAL.skin, lw: 7, shade: () => fillOnly(spline([[-90, -10], [-70, 60], [-30, 110], [-100, 120]]), PAL.skinS, { boil: .3 }) });
  // blush (flat)
  if (P.blush) fillOnly(ell(14, 44, 22, 9, 16), `rgba(255,120,140,${.35 * P.blush})`, { boil: .3 });
  // eyes: big, touching in 3/4
  const lid = P.blink ? 1 : clamp(P.lid ?? .08, 0, 1), look = P.look || [0, 0], es = P.eyeS ?? 1;
  const ej = nerv(t, nv * 2.2, 9);
  eye(6, -4, 30 * es, 36 * es, { lid, look, pupil: P.pupil ?? 4.5, jitter: ej, closed: P.closed, skin: PAL.skin });
  eye(56, -6, 24 * es, 31 * es, { lid, look, pupil: (P.pupil ?? 4.5) * .9, jitter: ej, closed: P.closed, skin: PAL.skin });
  // brows: thin arcs, inner ends lift when worried (brow > 0), drop when determined (< 0)
  const br = P.brow ?? 0;
  stroke([[-24, -52 + br * 2], [4, -60 - br * 4], [30, -58 - br * 9]], 6);
  stroke([[44, -60 - br * 9], [66, -62 - br * 4], [80, -54 + br * 2]], 6);
  // nose
  shape(spline([[50, 16], [62, 32], [53, 40], [44, 36]]), { fill: PAL.skin, lw: 5 });
  // mouth
  const m = P.mouth || {};
  mouth(40 + (m.skew || 0) * 6, 66, 46, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? .2, skew: m.skew || 0, lw: 6 });
  // hair cap + side-swept fringe
  shape(spline([[-84, 14], [-90, -46], [-64, -100], [-12, -120], [48, -112], [86, -78], [96, -34], [84, -24], [66, -60], [28, -74], [-12, -64], [-42, -42], [-60, -8], [-66, 30]]), {
    fill: PAL.hair, lw: 7, shade: () => fillOnly(spline([[-100, -20], [-80, -90], [-20, -130], [-60, -60], [-70, 10]]), PAL.hairS, { boil: .3 })
  });
  shape(spline([[-16, -72], [34, -86], [80, -66], [98, -32], [84, -30], [56, -50], [22, -52], [-6, -48]]), { fill: PAL.hair, lw: 6 });
  stroke(spline([[10, -96], [40, -84], [66, -66]], false), 4, { line: PAL.hairS });
}

// ═════════════════════════ KARIM ═════════════════════════
// P: {x,y,s,face,t, lean,bob,sq, lid,look,brow,mouth,blink, armR:{h,bend,kind},armL, headTilt, glare, chairTurn}
export function karim(P) {
  const f = P.face ?? 1;
  push(); translate(P.x, P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1) * (P.sq ?? 1));
  push(); rotate(P.lean ?? 0);
  const shB = [-96, -186], shF = [94, -184];
  const armB = P.armL || { h: [-6, 150], bend: -16 }, armF = P.armR || { h: [16, 150], bend: 16 };
  const drawArm = (sh, arm) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]], el = [sh[0] + arm.h[0] * .48 + (arm.bend || 0) * .4, sh[1] + arm.h[1] * .48];
    shape(noodle(el, hp, 0, 30, 26), { fill: PAL.kskin, lw: 6 });                       // bare forearm
    shape(noodle(sh, el, arm.bend ? arm.bend * .3 : 0, 50, 42), { fill: PAL.shirt, lw: 7 });  // sleeve
    shape(ell(el[0], el[1], 24, 22, 18), { fill: PAL.shirt, lw: 6, shade: () => fillOnly(rect(el[0] - 30, el[1] + 2, 60, 30), PAL.shirtS, { boil: .3 }) });  // the roll
    hand(hp[0], hp[1], Math.atan2(hp[1] - el[1], hp[0] - el[0]), 22, PAL.kskin, { kind: arm.kind || 'open' });
  };
  drawArm(shB, armB);
  const body = spline([[-66, -206], [-104, -186], [-114, -96], [-108, 16], [0, 26], [108, 16], [114, -96], [104, -186], [66, -206]]);
  shape(body, {
    fill: PAL.shirt, lw: 7, shade: () => {
      fillOnly(spline([[50, -230], [120, -190], [130, -90], [120, 40], [70, 40], [84, -100]]), PAL.shirtS, { boil: .4 });
      fillOnly([[-24, -212], [24, -212], [2, -160]], PAL.kskin, { boil: .4 });
    }
  });
  stroke([[2, -160], [6, 20]], 5);
  for (const y of [-120, -70, -20]) dot(14, y, 4);
  // collar points
  shape([[-34, -214], [-6, -196], [-22, -170], [-46, -196]], { fill: PAL.shirt, lw: 5 });
  shape([[36, -214], [10, -196], [24, -170], [48, -196]], { fill: PAL.shirtS, lw: 5 });
  // the absurd idea: a breast pocket stuffed with pens, perfectly lined up
  PAL.pens.forEach((c, i) => shape(rr(-86 + i * 7.5, -164 - (i % 2) * 6, 7, 30, 3), { fill: c, lw: 3 }));
  shape(rr(-92, -146, 66, 46, 5), { fill: PAL.shirt, lw: 5 });
  // neck + head
  shape(noodle([8, -206], [14, -244], 2, 42, 42), { fill: PAL.kskin, lw: 6 });
  push(); translate(18, -330); rotate(P.headTilt ?? 0);
  head_karim(P);
  pop();
  drawArm(shF, armF);
  pop();
  pop();
}
function head_karim(P) {
  shape(ell(-68, 10, 16, 24, 18), { fill: PAL.kskin, lw: 6, shade: () => fillOnly(ell(-65, 12, 7, 13, 12), PAL.kskinS, { boil: .3 }) });
  const HD = spline([[-6, -110], [56, -100], [86, -60], [92, 6], [88, 64], [62, 108], [16, 122], [-34, 106], [-68, 58], [-78, -16], [-56, -84]]);
  shape(HD, { fill: PAL.kskin, lw: 7, shade: () => fillOnly(spline([[-96, -10], [-72, 70], [-30, 126], [-110, 130]]), PAL.kskinS, { boil: .3 }) });
  // eyes: heavy deadpan lids + eye bags
  const lid = P.blink ? 1 : clamp(P.lid ?? .5, 0, 1), look = P.look || [0, 0];
  eye(10, -6, 27, 27, { lid, look, pupil: 4.2, skin: PAL.kskin });
  eye(57, -8, 21, 24, { lid, look, pupil: 3.8, skin: PAL.kskin });
  for (const [ex, rx] of [[10, 22], [57, 17]]) stroke(arc(ex, 26, rx, 8, Math.PI * .15, Math.PI * .85, 10), 4);
  // glasses (rectangular frames, flat lens tint, one glare stripe)
  const gl = P.glare ?? .7;
  for (const [x, y, w, h] of [[-24, -36, 68, 58], [38, -36, 42, 56]]) {
    shape(rr(x, y, w, h, 10), { fill: PAL.lens, lw: 6, line: PAL.frame, shade: () => { if (gl > 0) fillOnly([[x + w * .15, y + h], [x + w * .45, y], [x + w * .62, y], [x + w * .32, y + h]], `rgba(255,255,255,${.55 * gl})`, { boil: .2 }); if (P.lensFx) P.lensFx(x, y, w, h); } });
  }
  stroke([[44, -16], [38, -16]], 6, { line: PAL.frame });
  stroke([[-24, -14], [-66, -8]], 6, { line: PAL.frame });
  // straight thick brows
  const br = P.brow ?? 0;
  stroke([[-22, -50 - br * 3], [36, -54 - br * 6]], 9);
  stroke([[46, -55 - br * 6], [80, -52 - br * 2]], 8);
  // nose
  shape(spline([[40, 2], [58, 38], [74, 50], [64, 64], [42, 60], [34, 48]]), { fill: PAL.kskin, lw: 6, shade: () => fillOnly(ell(64, 58, 12, 7, 12), PAL.kskinS, { boil: .3 }) });
  // mouth
  const m = P.mouth || {};
  mouth(46 + (m.skew || 0) * 6, 88, 56, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? -.15, skew: m.skew || 0, lw: 6 });
  // short hair with a side part, grey temples
  shape(spline([[-80, 2], [-88, -56], [-62, -106], [-6, -124], [58, -116], [90, -82], [94, -54], [76, -60], [42, -80], [2, -84], [-40, -72], [-64, -38], [-70, 2]]), {
    fill: PAL.khair, lw: 7, shade: () => { fillOnly([[-72, 4], [-80, -34], [-72, -38], [-66, -4]], PAL.kgrey, { boil: .3 }); fillOnly([[-60, -6], [-66, -36], [-62, -38], [-56, -8]], PAL.kgrey, { boil: .3 }); stroke(spline([[-10, -120], [10, -100], [40, -90]], false), 3, { line: '#4a4252' }); }
  });
}

// ═════════════════════════ traders (the crowd) ═════════════════════════
// A head-and-shoulders trader popping up from behind a monitor. v: variant 0–3. o: shouting mouth 0..1. pop: 0 hidden → 1 up.
const TR = [
  { skin: '#e8b48c', hair: '#c94a2a', shirt: '#7fb2e0', tie: '#e8392b', style: 'spiky' },
  { skin: '#8a5a3c', hair: '#1b1422', shirt: '#f0d070', tie: null, style: 'bun' },
  { skin: '#f2cfb0', hair: '#e8d070', shirt: '#b8e0b0', tie: '#2d4bd6', style: 'flat' },
  { skin: '#c48a64', hair: '#5a4a5a', shirt: '#e0a0c8', tie: '#1b1422', style: 'bald' },
];
export function trader(x, y, s, v, { o = 0, face = 1, look = [0, 0], pop: up = 1, lid = 0, pal = null } = {}) {
  const C = { ...TR[v % 4], ...(pal || {}) };
  push(); translate(x, y + (1 - up) * 260); scale(s * face, s);
  shape(spline([[-110, 40], [-100, -60], [-50, -96], [50, -96], [100, -60], [110, 40]]), { fill: C.shirt, lw: 7 });
  if (C.tie) shape([[-10, -96], [10, -96], [16, 20], [0, 34], [-16, 20]], { fill: C.tie, lw: 5 });
  shape(noodle([0, -90], [0, -130], 0, 40, 40), { fill: C.skin, lw: 6 });
  push(); translate(4, -210);
  shape(ell(0, 0, 78, 86, 40), { fill: C.skin, lw: 7 });
  if (C.style === 'spiky') for (let i = 0; i < 6; i++) shape([[-70 + i * 26, -60], [-58 + i * 26, -118 - (i % 2) * 14], [-44 + i * 26, -64]], { fill: C.hair, lw: 5 });
  if (C.style === 'spiky' || C.style === 'flat') shape(spline([[-80, -20], [-78, -70], [-30, -96], [40, -96], [80, -64], [82, -20], [56, -52], [-50, -54]]), { fill: C.hair, lw: 6 });
  if (C.style === 'bun') { shape(ell(-20, -96, 34, 28, 20), { fill: C.hair, lw: 6 }); shape(spline([[-82, 10], [-80, -60], [-20, -90], [50, -82], [84, -40], [80, 0], [60, -40], [-40, -50], [-64, -10]]), { fill: C.hair, lw: 6 }); }
  if (C.style === 'bald') { stroke(arc(0, -10, 74, 80, Math.PI * 1.15, Math.PI * 1.35, 6), 5, { line: C.hair }); shape(spline([[10, 40], [40, 32], [60, 44], [36, 50]]), { fill: C.hair, lw: 5 }); }
  eye(4, -6, 26, 30, { look, pupil: 4, lid, skin: C.skin });
  eye(48, -8, 21, 26, { look, pupil: 3.6, lid, skin: C.skin });
  shape(spline([[38, 10], [54, 30], [40, 36]]), { fill: C.skin, lw: 5 });
  mouth(30, 54, 50, { o, w: 1 - o * .2, sm: o > .3 ? .2 : -.2, lw: 6 });
  pop();
  pop();
}
