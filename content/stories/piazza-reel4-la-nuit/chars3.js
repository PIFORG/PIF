// chars3.js — the new cast of « Piazza Affari »: Lorenzo (the new Milanese colleague: beige suit, sunglasses on his head,
// a tiny espresso, the pinched-fingers gesture) and Giulia (head of the desk: short grey hair, round glasses, green scarf),
// plus the props of Milan: the moka, the espresso cup, the euro coin, the empty velvet chair, the suitcase, the BTP bond.
// Same construction as chars.js (big white eyes, elastic mouths, cartoon hands). Local coordinates, y down, face = 1 looks right.
import { clamp, lerp, hash, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, quad, dot, text } from './toon.js';
import { eye, mouth, hand } from './chars.js';

export const C3 = {
  // Lorenzo
  lskin: '#e0ad86', lskinS: '#c48f68', lhair: '#3b2418', lhairS: '#24150e', suit: '#d8c49c', suitS: '#bba57a', suitL: '#e8d8b6',
  shirt: '#fbf6ee', square: '#3e8a5a', loafer: '#6b3a22', loaferS: '#4f2a18', shade: '#2a1d18', shadeL: 'rgba(255,255,255,.35)',
  // Giulia
  gskin: '#e9c09a', gskinS: '#cfa17c', ghair: '#bdb9b2', ghairS: '#9c978f', blazer: '#4a4743', blazerS: '#36332f', blouse: '#f4ead8',
  scarf: '#3e8a5a', scarfS: '#2f6e47', gold: '#e3b04a', lips: '#a8473a',
  // Milan
  alu: '#c3c6cc', aluS: '#a3a6ad', aluL: '#e1e3e7', coffee: '#3b2419', crema: '#c98e52', cremaL: '#e0b07a', cup: '#fbf6ee', cupS: '#e4dccd',
  brick: '#b4503a', brickS: '#963f2d', green: '#3e8a5a', greenS: '#2f6e47', ochre: '#e3a647', velvet: '#b4503a', velvetS: '#8f3c2b',
  coin: '#e8b84a', coinS: '#c9962f', paper: '#fff6e6', paperS: '#efe2c8',
};
const C = C3;

// ——— hands: the pinched fingers (fingertips joined, pointing up along −y in the hand frame) ———
export function pinchHand(x, y, ang, r = 22, col = C.lskin, { lw = 6 } = {}) {
  push(); translate(x, y); rotate(ang);
  shape(spline([[-r * .75, r * .2], [-r * .6, -r * .9], [-r * .25, -r * 2.1], [0, -r * 2.55], [r * .25, -r * 2.1], [r * .6, -r * .9], [r * .75, r * .2], [r * .4, r * .75], [-r * .4, r * .75]]), { fill: col, lw });
  for (const k of [-.3, 0, .3]) stroke([[r * k * .9, -r * 2.0], [r * k * 1.6, -r * .7]], lw * .55);
  pop();
}

// ——— the moka (Giulia's), octagonal aluminium. state: 0 calm, 1 gurgling, 2 overflowing ———
export function moka(x, y, s = 1, { state = 0, t = 0 } = {}) {
  const jit = state > 0 ? (hash(Math.floor(t * 24) * 1.3) - .5) * 4 * state : 0;
  push(); translate(x + jit, y); scale(s);
  // handle (behind)
  shape(spline([[46, -150], [92, -146], [98, -90], [70, -60], [52, -64], [70, -96], [66, -130], [44, -132]]), { fill: INK, lw: 6 });
  // lower chamber
  shape([[-62, 0], [62, 0], [48, -100], [-48, -100]], { fill: C.alu, lw: 7, shade: () => { fillOnly([[14, 0], [62, 0], [48, -100], [10, -100]], C.aluS, { boil: .2 }); fillOnly([[-40, -8], [-30, -8], [-26, -92], [-34, -92]], C.aluL, { boil: .2 }); } });
  // waist
  shape(rr(-56, -114, 112, 18, 6), { fill: C.aluS, lw: 6 });
  // upper chamber
  shape([[-50, -114], [50, -114], [60, -196], [-60, -196]], { fill: C.alu, lw: 7, shade: () => { fillOnly([[14, -114], [50, -114], [60, -196], [16, -196]], C.aluS, { boil: .2 }); fillOnly([[-38, -122], [-30, -122], [-36, -188], [-44, -188]], C.aluL, { boil: .2 }); } });
  // spout
  shape([[-60, -196], [-86, -214], [-72, -190], [-56, -176]], { fill: C.alu, lw: 6 });
  // lid + knob
  shape(spline([[-62, -196], [-40, -222], [0, -230], [40, -222], [62, -196]]), { fill: C.aluS, lw: 7 });
  shape(rr(-12, -250, 24, 26, 8), { fill: INK, lw: 5 });
  // coffee: gurgle (bubbles at the spout) / overflow (drips)
  if (state >= 1) {
    for (let k = 0; k < 3; k++) { const ph = (t * 1.8 + k / 3) % 1; shape(ell(-92 - ph * 18, -222 - ph * 40, 7 + ph * 6, 6 + ph * 5, 10), { fill: C.coffee, lw: 3 }); }
    for (let k = 0; k < 3; k++) { const ph = (t * .9 + k / 3) % 1, y0 = -258 - ph * 110, x0 = -40 + k * 34; stroke(spline([[x0, y0], [x0 + 12, y0 - 22], [x0 - 6, y0 - 44]], false), 6, { line: `rgba(255,255,255,${.85 * (1 - ph)})` }); }
  }
  if (state >= 2) {
    shape(spline([[-60, -198], [-30, -206], [0, -200], [30, -206], [60, -198], [58, -170], [44, -176], [36, -140], [26, -170], [-10, -168], [-24, -120], [-34, -170], [-56, -178]]), { fill: C.coffee, lw: 5 });
  }
  pop();
}

// ——— an espresso cup on its saucer; letter: drawn in the crema (A / B), col: its colour ———
export function espresso(x, y, s = 1, { letter = '', col = C.brick, steam = 1, t = 0, sayFn = null } = {}) {
  push(); translate(x, y); scale(s);
  shape(ell(0, 10, 170, 44, 40), { fill: C.cup, lw: 7, shade: () => fillOnly(ell(0, 22, 150, 30, 36), C.cupS, { boil: .2 }) });
  shape(spline([[104, -86], [168, -96], [176, -40], [128, -6], [112, -22], [146, -46], [142, -74], [104, -66]]), { fill: C.cup, lw: 7 });
  shape(spline([[-118, -110], [118, -110], [102, -10], [60, 14], [-60, 14], [-102, -10]]), { fill: C.cup, lw: 7, shade: () => fillOnly(spline([[40, -120], [130, -110], [110, 0], [70, 20]]), C.cupS, { boil: .2 }) });
  shape(ell(0, -110, 118, 30, 40), { fill: C.coffee, lw: 6, shade: () => { fillOnly(ell(0, -108, 100, 22, 36), C.crema, { boil: .3 }); fillOnly(ell(-24, -112, 46, 9, 20), C.cremaL, { boil: .3 }); } });
  if (letter) {
    push(); translate(0, -110); scale(1, .55);
    (sayFn || ((id, str, xx, yy, o) => text(str, xx, yy, o)))('cup' + letter, letter, 0, 14, { font: '400 230px Bungee', fill: '#fbf6ee', outlineW: 22, outlineCol: col });
    pop();
  }
  if (steam > 0) for (let k = 0; k < 3; k++) { const ph = (t * .7 + k / 3) % 1, y0 = -150 - ph * 150, x0 = -50 + k * 50; stroke(spline([[x0, y0], [x0 + 16, y0 - 30], [x0 - 8, y0 - 60]], false), 7, { line: `rgba(255,255,255,${.85 * (1 - ph) * steam})` }); }
  pop();
}
// a tiny espresso cup held in a hand (Lorenzo's)
export function tinyCup(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(ell(0, 4, 30, 8, 16), { fill: C.cup, lw: 4 });
  shape(spline([[-20, -26], [20, -26], [16, 0], [-16, 0]]), { fill: C.cup, lw: 4 });
  shape(spline([[18, -20], [30, -20], [30, -8], [16, -6]]), { fill: C.cup, lw: 3.5 });
  shape(ell(0, -26, 20, 5, 14), { fill: C.coffee, lw: 3.5 });
  pop();
}

// ——— the euro coin (gold, € drawn), the empty velvet chair, the suitcase, the BTP bond ———
export function euroCoin(x, y, r, ang = 0) {
  push(); translate(x, y); rotate(ang);
  shape(ell(0, 0, r, r, 32), { fill: C.coin, lw: 7, shade: () => fillOnly(ell(r * .25, r * .25, r * .9, r * .9, 28), C.coinS, { boil: .2 }) });
  shape(ell(0, 0, r * .74, r * .74, 28), { fill: C.coin, lw: 4 });
  stroke(arc(4, 0, r * .42, r * .46, Math.PI * .3, Math.PI * 1.7, 18), 8);
  stroke([[-r * .42, -r * .1], [r * .12, -r * .1]], 6); stroke([[-r * .42, r * .12], [r * .12, r * .12]], 6);
  pop();
}
export function velvetChair(x, y, s = 1) {
  push(); translate(x, y); scale(s);
  shape(spline([[-150, -420], [-110, -520], [0, -560], [110, -520], [150, -420], [140, -200], [-140, -200]]), { fill: C.coin, lw: 8 });
  shape(spline([[-118, -410], [-86, -490], [0, -520], [86, -490], [118, -410], [112, -220], [-112, -220]]), { fill: C.velvet, lw: 6, shade: () => { fillOnly(spline([[30, -540], [130, -470], [120, -200], [60, -200]]), C.velvetS, { boil: .3 }); for (const [bx, by] of [[-50, -420], [50, -420], [0, -330], [-50, -260], [50, -260]]) dot(bx, by, 6, C.coin); } });
  shape(rr(-190, -230, 380, 80, 30), { fill: C.velvet, lw: 8, shade: () => fillOnly(rect(-200, -180, 400, 40), C.velvetS, { boil: .2 }) });
  for (const sx of [-1, 1]) { shape(spline([[sx * 170, -230], [sx * 220, -300], [sx * 236, -250], [sx * 190, -170]]), { fill: C.coin, lw: 7 }); shape(rr(sx * 150 - 18, -160, 36, 160, 12), { fill: C.coin, lw: 7 }); }
  shape(rr(-150, -170, 300, 40, 12), { fill: C.coin, lw: 6 });
  pop();
}
export function suitcase(x, y, s = 1, ang = 0) {
  push(); translate(x, y); rotate(ang); scale(s);
  stroke([[-10, -250], [-10, -360]], 8); stroke([[30, -250], [30, -360]], 8); stroke([[-14, -360], [34, -360]], 10);
  shape(rr(-70, -250, 180, 240, 26), { fill: C.brick, lw: 7, shade: () => { fillOnly(rect(60, -260, 60, 260), C.brickS, { boil: .2 }); fillOnly(rect(-80, -150, 200, 20), C.ochre, { boil: .2 }); } });
  for (const wx of [-40, 80]) shape(ell(wx, 4, 14, 14, 12), { fill: INK, lw: 4 });
  pop();
}
export function bond(x, y, s = 1, { label = 'BTP', sayFn = null, ang = 0 } = {}) {
  push(); translate(x, y); rotate(ang); scale(s);
  shape(rr(-150, -200, 300, 400, 14), { fill: C.paper, lw: 7, shade: () => { fillOnly(rect(-130, -180, 260, 12), C.green, { boil: .2 }); fillOnly(rect(-130, 168, 260, 12), C.brick, { boil: .2 }); } });
  stroke(rr(-122, -168, 244, 336, 10).concat([[-122 + 10, -168]]), 4, { line: C.coinS });
  if (label) (sayFn || ((id, str, xx, yy, o) => text(str, xx, yy, o)))('btp', label, 0, -60, { font: '400 92px Bungee', fill: C.green, outlineW: 0 });
  for (let k = 0; k < 3; k++) stroke([[-90, 30 + k * 34], [90, 30 + k * 34]], 5, { line: C.paperS });
  shape(ell(70, 130, 30, 30, 20), { fill: C.brick, lw: 5, shade: () => fillOnly(ell(70, 130, 18, 18, 16), C.brickS, { boil: .2 }) });
  pop();
}

// ═════════════════════════ LORENZO ═════════════════════════
// P: {x,y,s,face,t, lean,bob,sq, lid,look,brow,raise,mouth:{o,w,sm,skew},blink,wink, armR:{h,bend,kind,prop},armL, headTilt, legs, noLegs}
// arm kind 'pinch' draws the pinched-fingers hand
export function lorenzo(P) {
  const f = P.face ?? 1;
  push(); translate(P.x, P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1) * (P.sq ?? 1));
  if (!P.noLegs) {
    const lg = P.legs || [[0, 0], [0, 0]];
    for (const [sx, l] of [[-1, lg[0]], [1, lg[1]]]) {
      const hip = [sx * 32, -250], ank = [sx * 34 + l[0], -24 + l[1]];
      shape(noodle(hip, ank, sx * -3, 48, 38), { fill: C.suit, lw: 7, shade: () => fillOnly(rect(sx > 0 ? 8 : -62, -270, 54, 270), C.suitS, { boil: .3 }) });
      shape(spline([[ank[0] - 26, ank[1] + 22], [ank[0] - 24, ank[1] + 2], [ank[0] + 16, ank[1]], [ank[0] + 50, ank[1] + 14], [ank[0] + 46, ank[1] + 24]]), { fill: C.loafer, lw: 6, shade: () => fillOnly(rect(ank[0] - 30, ank[1] + 14, 84, 12), C.loaferS, { boil: .2 }) });
    }
  }
  push(); rotate(P.lean ?? 0);
  const shB = [-84, -404], shF = [84, -402];
  const armB = P.armL || { h: [-14, 160], bend: -14 }, armF = P.armR || { h: [14, 160], bend: 14 };
  const drawArm = (sh, arm) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]], ang = Math.atan2(hp[1] - sh[1], hp[0] - sh[0]);
    shape(noodle(sh, hp, arm.bend ?? 0, 48, 36), { fill: C.suit, lw: 7 });
    shape(ell(hp[0] - Math.cos(ang) * 8, hp[1] - Math.sin(ang) * 8, 17, 17, 14), { fill: C.shirt, lw: 5 });   // the shirt cuff
    if (arm.prop) arm.prop(hp, ang);
    if (arm.kind === 'pinch') pinchHand(hp[0], hp[1], ang + Math.PI / 2, 21, C.lskin);
    else hand(hp[0], hp[1], ang, 21, C.lskin, { kind: arm.kind || 'open' });
  };
  drawArm(shB, armB);
  // the beige jacket over an open-collared white shirt, a green pocket square
  const body = spline([[-56, -426], [-96, -404], [-104, -318], [-100, -230], [0, -220], [100, -230], [104, -318], [96, -404], [56, -426]]);
  shape(body, { fill: C.suit, lw: 7, shade: () => {
    fillOnly([[-26, -430], [26, -430], [10, -300], [-10, -300]], C.shirt, { boil: .3 });
    fillOnly(spline([[46, -440], [110, -400], [118, -300], [110, -216], [66, -216], [78, -320]]), C.suitS, { boil: .4 });
  } });
  shape([[-26, -430], [-58, -416], [-34, -320], [-12, -300]], { fill: C.suitL, lw: 5 });
  shape([[26, -430], [58, -416], [34, -320], [12, -300]], { fill: C.suitL, lw: 5 });
  shape([[-12, -436], [-30, -416], [-4, -404]], { fill: C.shirt, lw: 4 }); shape([[12, -436], [30, -416], [4, -404]], { fill: C.shirt, lw: 4 });
  shape([[-84, -350], [-56, -350], [-58, -334], [-82, -334]], { fill: C.square, lw: 4 });
  dot(14, -272, 5); dot(14, -244, 5);
  shape(noodle([6, -420], [12, -454], 2, 34, 34), { fill: C.lskin, lw: 6 });
  push(); translate(18, -540); rotate(P.headTilt ?? 0); headLorenzo(P); pop();
  drawArm(shF, armF);
  pop(); pop();
}
export function headLorenzo(P) {
  shape(ell(-64, 8, 15, 22, 16), { fill: C.lskin, lw: 6, shade: () => fillOnly(ell(-61, 10, 6, 12, 10), C.lskinS, { boil: .3 }) });
  const HD = spline([[-4, -100], [56, -94], [84, -54], [88, 6], [82, 58], [56, 98], [10, 110], [-36, 94], [-68, 48], [-76, -16], [-56, -82]]);
  shape(HD, { fill: C.lskin, lw: 7, shade: () => {
    fillOnly(spline([[-92, -6], [-70, 64], [-28, 118], [-100, 126]]), C.lskinS, { boil: .3 });
    for (let i = 0; i < 18; i++) dot(-24 + (i % 9) * 13 + (i > 8 ? 6 : 0), 86 + (i > 8 ? 12 : 0) + Math.sin(i) * 2, 2, C.lskinS);   // designer stubble
  } });
  const lid = P.blink ? 1 : clamp(P.lid ?? .34, 0, 1), look = P.look || [0, 0];
  if (P.wink) { eye(8, -6, 25, 29, { lid, look, pupil: 4.2, skin: C.lskin, squint: .3 }); stroke(arc(56, -6, 18, 9, Math.PI * .1, Math.PI * .9, 10), 7); }
  else { eye(8, -6, 25, 29, { lid, look, pupil: 4.2, skin: C.lskin, squint: .3 }); eye(56, -8, 20, 25, { lid, look, pupil: 3.8, skin: C.lskin, squint: .3 }); }
  const br = P.brow ?? 0, ra = P.raise ?? .7;
  stroke([[-22, -46 + br * 2], [4, -54 - br * 4], [32, -50 - br * 6]], 8);
  stroke([[44, -56 - ra * 10], [64, -64 - ra * 14], [82, -54 - ra * 4]], 8);
  shape(spline([[46, 10], [62, 34], [52, 42], [40, 38]]), { fill: C.lskin, lw: 5 });
  const m = P.mouth || {};
  mouth(42 + (m.skew ?? .4) * 6, 72, 50, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? .5, skew: m.skew ?? .4, lw: 6 });
  // slicked-back hair with a proud quiff
  shape(spline([[-80, 4], [-88, -52], [-64, -100], [-14, -118], [48, -112], [84, -80], [92, -44], [80, -50], [58, -76], [18, -86], [-30, -76], [-60, -42], [-70, 2]]), { fill: C.lhair, lw: 7 });
  shape(spline([[-60, -96], [-30, -150], [30, -170], [92, -138], [104, -104], [80, -98], [40, -118], [-8, -112]]), { fill: C.lhair, lw: 6, shade: () => { stroke(spline([[-20, -140], [30, -156], [80, -130]], false), 4, { line: '#5a3a28' }); stroke(spline([[-30, -120], [20, -134], [70, -116]], false), 4, { line: '#5a3a28' }); } });
  // the sunglasses resting on top of the head
  push(); translate(16, -132); rotate(-.08);
  shape(rr(-74, -18, 64, 34, 14), { fill: C.shade, lw: 5, shade: () => fillOnly([[-62, -14], [-46, -14], [-58, 12], [-72, 12]], C.shadeL, { boil: .2 }) });
  shape(rr(4, -18, 64, 34, 14), { fill: C.shade, lw: 5, shade: () => fillOnly([[16, -14], [32, -14], [20, 12], [6, 12]], C.shadeL, { boil: .2 }) });
  stroke([[-10, -4], [4, -4]], 5);
  pop();
}

// ═════════════════════════ GIULIA ═════════════════════════
// Seated behind her desk (origin at her belt, like Karim). P: {x,y,s,face,t, lid,look,brow,mouth,blink, armR:{h,bend,kind,prop},armL, headTilt, glare}
export function giulia(P) {
  const f = P.face ?? 1;
  push(); translate(P.x, P.y + (P.bob || 0)); scale((P.s ?? 1) * f, (P.s ?? 1) * (P.sq ?? 1));
  push(); rotate(P.lean ?? 0);
  const shB = [-88, -186], shF = [86, -184];
  const armB = P.armL || { h: [-6, 150], bend: -16 }, armF = P.armR || { h: [16, 150], bend: 16 };
  const drawArm = (sh, arm) => {
    const hp = [sh[0] + arm.h[0], sh[1] + arm.h[1]], ang = Math.atan2(hp[1] - sh[1], hp[0] - sh[0]);
    shape(noodle(sh, hp, arm.bend ?? 0, 46, 34), { fill: C.blazer, lw: 7 });
    if (arm.prop) arm.prop(hp, ang);
    if (arm.kind === 'pinch') pinchHand(hp[0], hp[1], ang + Math.PI / 2, 19, C.gskin);
    else hand(hp[0], hp[1], ang, 19, C.gskin, { kind: arm.kind || 'open' });
  };
  drawArm(shB, armB);
  const body = spline([[-60, -206], [-98, -186], [-108, -96], [-102, 16], [0, 26], [102, 16], [108, -96], [98, -186], [60, -206]]);
  shape(body, { fill: C.blazer, lw: 7, shade: () => {
    fillOnly([[-30, -212], [30, -212], [12, -90], [-12, -90]], C.blouse, { boil: .3 });
    fillOnly(spline([[50, -230], [116, -190], [126, -90], [116, 40], [70, 40], [82, -100]]), C.blazerS, { boil: .4 });
  } });
  shape([[-30, -212], [-60, -196], [-30, -110], [-12, -90]], { fill: C.blazer, lw: 5 });
  shape([[30, -212], [60, -196], [30, -110], [12, -90]], { fill: C.blazerS, lw: 5 });
  // the green scarf, knotted at the neck, two ends falling
  shape(noodle([-40, -214], [44, -214], 18, 34, 34), { fill: C.scarf, lw: 6 });
  shape(spline([[-6, -206], [16, -206], [26, -140], [8, -118], [-4, -146]]), { fill: C.scarf, lw: 5, shade: () => fillOnly(rect(10, -210, 20, 100), C.scarfS, { boil: .2 }) });
  shape(spline([[10, -204], [34, -196], [52, -136], [36, -126], [22, -160]]), { fill: C.scarfS, lw: 5 });
  shape(ell(4, -208, 16, 14, 14), { fill: C.scarf, lw: 5 });
  shape(noodle([6, -224], [12, -252], 2, 36, 36), { fill: C.gskin, lw: 6 });
  push(); translate(16, -334); rotate(P.headTilt ?? 0); headGiulia(P); pop();
  drawArm(shF, armF);
  pop(); pop();
}
export function headGiulia(P) {
  // short grey hair (behind)
  shape(spline([[-84, 40], [-92, -40], [-62, -100], [0, -122], [62, -110], [94, -70], [100, -10], [92, 40], [70, 30], [74, -30], [40, -70], [-30, -70], [-62, -20], [-64, 40]]), { fill: C.ghair, lw: 7, shade: () => fillOnly(spline([[-100, -10], [-90, 60], [-60, 60], [-70, 0]]), C.ghairS, { boil: .3 }) });
  shape(ell(-62, 10, 14, 20, 16), { fill: C.gskin, lw: 6, shade: () => fillOnly(ell(-59, 12, 6, 11, 10), C.gskinS, { boil: .3 }) });
  dot(-62, 36, 7, C.gold);   // a gold earring
  const HD = spline([[-6, -96], [52, -90], [80, -52], [84, 6], [76, 58], [48, 96], [6, 106], [-36, 90], [-64, 46], [-70, -16], [-52, -78]]);
  shape(HD, { fill: C.gskin, lw: 7, shade: () => fillOnly(spline([[-88, -8], [-66, 60], [-26, 112], [-96, 116]]), C.gskinS, { boil: .3 }) });
  const lid = P.blink ? 1 : clamp(P.lid ?? .36, 0, 1), look = P.look || [0, 0];
  eye(8, -6, 24, 27, { lid, look, pupil: 4, skin: C.gskin });
  eye(54, -8, 19, 23, { lid, look, pupil: 3.6, skin: C.gskin });
  // round glasses with a glare stripe
  const gl = P.glare ?? .6;
  for (const [x, r] of [[8, 34], [56, 28]]) shape(ell(x, -6, r, r, 28), { fill: 'rgba(255,248,236,.25)', lw: 6, shade: () => { if (gl > 0) fillOnly([[x - r * .5, -6 + r], [x - r * .05, -6 - r], [x + r * .25, -6 - r], [x - r * .2, -6 + r]], `rgba(255,255,255,${.5 * gl})`, { boil: .2 }); } });
  stroke([[42, -10], [28, -10]], 6); stroke([[-26, -10], [-60, -4]], 6);
  const br = P.brow ?? 0;
  stroke([[-18, -50 - br * 3], [4, -58 - br * 5], [30, -54 - br * 7]], 6);
  stroke([[42, -56 - br * 7], [62, -60 - br * 4], [78, -52 - br * 2]], 6);
  shape(spline([[40, 6], [56, 30], [46, 40], [34, 34]]), { fill: C.gskin, lw: 5 });
  const m = P.mouth || {};
  mouth(40 + (m.skew || 0) * 6, 70, 44, { o: m.o || 0, w: m.w ?? 1, sm: m.sm ?? .1, skew: m.skew || 0, lw: 6 });
  if (!(m.o > .07)) stroke(quad([18 + (m.skew || 0) * 6, 70], [40, 76], [62 + (m.skew || 0) * 6, 70], 10), 4, { line: C.lips });
  // fringe swept to the side
  shape(spline([[-58, -60], [-40, -104], [10, -118], [66, -100], [94, -62], [88, -44], [60, -70], [20, -74], [-20, -64]]), { fill: C.ghair, lw: 6, shade: () => stroke(spline([[-20, -96], [20, -104], [60, -90]], false), 4, { line: C.ghairS }) });
}
