// worlds5.js — Reel 4 (final) scenes: the chili thermometer (expected +50 %, published +35 %), the price chart of 20–22 January,
// Inès's buy ticket, the three rule jars, the verdict (Malek's total, the table of the two paths, the only winning path),
// Khalti Zohra tasting her harissa, Sami's last jar, the teaser and the end card. Every word drawn here is read aloud.
import { clamp, lerp, hash, vnoise, eo, ei, TAU } from '/core/lib.js';
import { INK, push, pop, translate, rotate, scale, shape, fillOnly, stroke, ell, arc, spline, rr, rect, noodle, dot, text, g } from './toon.js';
import { hand, ines, PAL as CP } from './chars.js';
import { C2, jar, chili, sparkle, malek, zohra, jarPile } from './chars2.js';
import { say, sayWrapped, GLOW } from './worlds.js';
import { PIM, PIM_D, CHX, CHX_S, NAB, NAB_L, NAB_D, OCHRE, phone, viralBg, teaGlass } from './worlds2.js';
import { person } from './worlds3.js';
import { eur } from './story.js';

const SKY = '#cfe6f7', GREEN = '#1f9a55';
// the chili thermometer: level in % (0..60), marks at +35 and +50
export function thermo(t, level, T, TXT, popIn) {
  fillOnly(rect(-300, -300, 1700, 2600), SKY, { boil: 0 });
  const x = 330, top = 380, bot = 1500, yOf = p => lerp(bot - 120, top + 80, p / 60);
  // the chili body (outline) with the glass tube inside
  shape(spline([[x - 90, top + 40], [x, top - 20], [x + 90, top + 40], [x + 110, bot - 200], [x + 40, bot + 60], [x - 60, bot + 40], [x - 110, bot - 220]]), { fill: '#ffe1dc', lw: 9 });
  shape(spline([[x - 40, top + 10], [x, top - 60], [x + 40, top + 10]]), { fill: C2.stem, lw: 6 });
  shape(rr(x - 34, top + 60, 68, bot - top - 140, 34), { fill: '#fbf8f2', lw: 6, shade: () => fillOnly(rect(x - 40, yOf(level), 80, bot), PIM, { boil: .2 }) });
  shape(ell(x, bot - 20, 80, 80, 30), { fill: PIM, lw: 7 });
  for (const p of [0, 10, 20, 30, 40, 50, 60]) stroke([[x + 40, yOf(p)], [x + (p % 50 === 0 || p === 30 ? 80 : 64), yOf(p)]], 5);
  // the expected +50 % (what the networks expect)
  const s1 = popIn(t, T.label50, .2);
  if (s1 > 0) { push(); translate(700, yOf(50)); scale(s1); stroke([[-300, 0], [-160, 0]], 6, { line: GREEN }); shape(rr(-150, -60, 460, 120, 30), { fill: GREEN, lw: 6 }); say('expected', eur(TXT.expected), 80, 4, { font: '800 56px "Baloo 2"', fill: '#ffffff' }); pop(); }
  // the press release: +35 %
  const s2 = popIn(t, T.comm, .22);
  if (s2 > 0) {
    push(); translate(690, 1150); rotate(-.03); scale(s2);
    shape(rect(-330, -230, 660, 460), { fill: '#fbf8f2', lw: 8 }); fillOnly(rect(-330, -230, 660, 100), PIM, { boil: .2 });
    jar(-250, -150, .32, { t }); text('FELFLA', 40, -178, { font: '400 64px Bungee', fill: '#ffffff' });
    sayWrapped('comm', eur(TXT.comm), 0, 60, 580, 76, { font: '800 64px "Baloo 2"', fill: INK });
    pop();
    if (level < 49) { stroke([[x + 90, yOf(35)], [360 + 180, yOf(35)]], 6, { line: PIM }); }
  }
}
// a price chart through 20–22 January: 9,000 → opening gap to 8,640 → 8,600 at the close → back to 9,000.
// p: how much of the curve is drawn (0 → .5 the fall of the 20th, .5 → 1 the rebound of the 21st–22nd)
const CURVE = u => u < .2 ? .78 : u < .26 ? lerp(.78, .44, (u - .2) / .06) : u < .5 ? lerp(.44, .38, (u - .26) / .24) : u < .85 ? lerp(.38, .78, eo((u - .5) / .35)) : .78;
export function chart(x, y, w, h, p, t) {
  shape(rr(x, y, w, h, 24), { fill: '#fbf8f2', lw: 7 });
  stroke([[x + 30, y + 30 + (h - 60) * .22], [x + w - 30, y + 30 + (h - 60) * .22]], 3, { line: 'rgba(28,34,56,.25)' });   // the 9,000 line
  const pts = [], n = 40;
  for (let i = 0; i <= n * p; i++) { const u = i / n; pts.push([x + 30 + (w - 60) * u, y + 30 + (h - 60) * (1 - CURVE(u))]); }
  if (pts.length > 1) stroke(pts, 9, { line: p > .5 ? GREEN : PIM });
  const L = pts[pts.length - 1]; if (L) shape(ell(L[0], L[1], 14, 14, 16), { fill: p > .5 ? GREEN : PIM, lw: 5 });
}
export function label(id, lab, x, y, s, col) {
  if (s <= 0) return;
  push(); translate(x, y); scale(s);
  shape(rr(-260, -90, 520, 180, 34), { fill: col, lw: 7 });
  say(id + 'D', lab[0], 0, -38, { font: '800 50px "Baloo 2"', fill: '#ffffff' });
  say(id, eur(lab[1]), 0, 36, { font: '800 72px "Baloo 2"', fill: '#ffffff' });
  pop();
}
// Inès's buy ticket (B)
export function buyTicket(t, t0, TXT, popIn) {
  const s = popIn(t, t0, .2); if (s <= 0) return;
  push(); translate(540, 620); rotate(-.02); scale(s);
  shape(rr(-400, -260, 800, 520, 40), { fill: '#fbf8f2', lw: 8 }); fillOnly(rect(-400, -260, 800, 110), CP.blazer, { boil: .2 });
  say('tkD', TXT.ticket[0], 0, -202, { font: '800 56px "Baloo 2"', fill: '#ffffff' });
  say('tkK', eur(TXT.ticket[1]), 0, -40, { font: '800 64px "Baloo 2"', fill: NAB });
  say('tkP', eur(TXT.ticket[2]), 0, 120, { font: '800 120px "Baloo 2"', fill: INK });
  pop();
}
// small icons recalling the three missions (no text): the factory + PER, the staircase, the thermometer
export function missionIcon(k, x, y, s, t) {
  push(); translate(x, y); scale(s);
  if (k === 0) { shape(rect(-70, -30, 140, 80), { fill: '#fbf8f2', lw: 5 }); for (let i = 0; i < 3; i++) shape([[-70 + i * 47, -30], [-23 + i * 47, -30], [-23 + i * 47, -66]], { fill: NAB, lw: 4 }); shape(rect(40, -100, 22, 70), { fill: '#e6dfcf', lw: 4 }); for (let i = 0; i < 3; i++) fillOnly(rect(-56 + i * 44, 0, 26, 26), OCHRE, { boil: .2 }); }
  if (k === 1) { for (let i = 0; i < 3; i++) { shape(rect(-80 + i * 50, -50 + i * 34, 60, 14), { fill: NAB, lw: 4 }); shape(rect(-80 + i * 50, -36 + i * 34, 60, 30), { fill: '#fbf8f2', lw: 4 }); } jar(-66, -56, .18, { t }); jar(-30, -60, .18, { t }); }
  if (k === 2) { shape(spline([[-22, -80], [0, -96], [22, -80], [28, 40], [0, 70], [-28, 40]]), { fill: '#ffe1dc', lw: 5 }); shape(rr(-9, -70, 18, 110, 9), { fill: '#fbf8f2', lw: 3, shade: () => fillOnly(rect(-12, -10, 24, 60), PIM, { boil: .2 }) }); shape(ell(0, 52, 20, 20, 16), { fill: PIM, lw: 4 }); }
  pop();
}
// the three rules: a jar opens and its rule comes out
export function rulesScene(W, t, T, TXT, popIn) {
  fillOnly(rect(-300, -300, 1700, 2600), W.wall, { boil: 0 });
  T.ruleT.forEach((t0, i) => {
    const u = clamp((t - t0 + .3) / .4, 0, 1);
    jar(220 + i * 320, 1560, 1.0, { t, pop: eo(u) * 2.5, tremble: t < t0 - .3 && t > t0 - 1 ? 1 : 0 });
    const s = popIn(t, t0, .25); if (s <= 0) return;
    const cy = 520 + i * 300;
    push(); translate(540, cy); scale(s); translate(-540, -cy);
    shape(rr(50, cy - 120, 980, 240, 34), { fill: W.paper, lw: 8 });
    missionIcon(i, 160, cy + 10, 1.0, t);
    sayWrapped('rule' + i, TXT.rules[i], 620, cy, 760, 64, { font: '800 58px "Baloo 2"', fill: INK });
    pop();
  });
}
// the verdict: Malek's total, then the table of the two paths, then the only path that beats him
export function verdict(W, t, T, TXT, popIn) {
  fillOnly(rect(-300, -300, 1700, 2600), '#14204a', { boil: 0 });
  push(); translate(540, 900); rotate(t * .2); for (let i = 0; i < 16; i++) { const a = i / 16 * TAU; fillOnly([[0, 0], [Math.cos(a) * 1500, Math.sin(a) * 1500], [Math.cos(a + .12) * 1500, Math.sin(a + .12) * 1500]], 'rgba(255,255,255,.05)', { boil: 0 }); } pop();
  // Malek's total
  const s0 = popIn(t, T.total, .22);
  if (s0 > 0) {
    push(); translate(540, 420); scale(s0);
    shape(rr(-440, -170, 880, 340, 46), { fill: C2.leather, lw: 9 });
    say('vName', TXT.total[0], 0, -118, { font: '400 60px Bungee', fill: '#ffffff' });
    say('vLab', TXT.total[1], 0, -52, { font: '800 48px "Baloo 2"', fill: '#f6e2c8' });
    say('vTot', eur(TXT.total[2]), 0, 70, { font: '800 140px "Baloo 2"', fill: '#ffffff' });
    sparkle(360, -120, 34, 1);
    pop();
  }
  // the table of the two paths, mission by mission
  const s1 = popIn(t, T.table, .22);
  if (s1 > 0) {
    push(); translate(540, 1060); scale(s1);
    shape(rr(-480, -330, 960, 660, 40), { fill: '#fbf8f2', lw: 8 });
    say('tTitle', TXT.table.title, 0, -270, { font: '800 56px "Baloo 2"', fill: INK });
    for (let c = 0; c < 3; c++) missionIcon(c, -170 + c * 230, -150, .9, t);
    const win = t >= T.winner, path = ['B', 'A', 'B'];
    ['A', 'B'].forEach((L, r) => {
      const ry = -10 + r * 170, sr = r === 0 ? 1 : popIn(t, T.rowB, .2); if (sr <= 0) return;
      push(); translate(0, ry); scale(sr);
      shape(ell(-390, 0, 54, 54, 24), { fill: GLOW, lw: 6 }); text(L, -390, 6, { font: '400 56px Bungee', fill: INK });
      TXT.table[L].forEach((v, c) => {
        const hl = win && path[c] === L;
        shape(rr(-170 + c * 230 - 100, -60, 200, 120, 26), { fill: hl ? '#ffd23f' : '#ffffff', lw: hl ? 8 : 5 });
        say('t' + L + c, eur(v), -170 + c * 230, 4, { font: '800 58px "Baloo 2"', fill: v.startsWith('−') ? PIM : v.startsWith('+') ? GREEN : INK });
      });
      pop();
    });
    pop();
  }
  // the winning path
  const s2 = popIn(t, T.winner, .22);
  if (s2 > 0) {
    push(); translate(540, 1560); scale(s2); rotate(-.03);
    shape(rr(-470, -130, 940, 260, 40), { fill: '#ffd23f', lw: 8 });
    say('wLab', TXT.winner[0], 0, -70, { font: '800 52px "Baloo 2"', fill: INK });
    say('wPath', TXT.winner[1], -170, 40, { font: '400 84px Bungee', fill: INK });
    say('wTot', eur(TXT.winner[2]), 200, 40, { font: '800 90px "Baloo 2"', fill: GREEN });
    pop();
  }
}
// the last scene: Khalti Zohra on her terrace tastes her harissa and smiles
export function zohraTaste(W, t, t0, Z) {
  zohra(Z);
}
// Sami's story: one jar left (Khalti Zohra's)
export function samiLast(t, t0, popIn) {
  const s = popIn(t, t0, .22); if (s <= 0) return;
  push(); translate(800, 560); scale(s); translate(-800, -560);
  phone(800, 560, 380, 660, (w, h) => {
    fillOnly(rect(0, 0, w, h), '#5a78b8', { boil: 0 }); fillOnly(rect(0, h * .72, w, h), '#3f5a90', { boil: 0 });
    jar(w / 2, h * .74, .9, { t });
    shape(ell(w / 2 + 80, h * .74 - 150, 26, 26, 16), { fill: '#ff8fa8', lw: 4 });   // a little heart sticker
  }, { story: 3 });
  pop();
}
export function teaserCard(t, t0, TXT, popIn) {
  const s = popIn(t, t0, .22); if (s <= 0) return;
  push(); translate(540, 1460); scale(s);
  shape(rr(-470, -170, 940, 340, 40), { fill: '#1e1c26', lw: 8 });
  // a frozen ticker: a flat line with a pause sign
  stroke([[-420, 110], [-180, 110]], 6, { line: '#7a8aa0' }); shape(rr(-150, 80, 20, 60, 6), { fill: PIM, lw: 3 }); shape(rr(-120, 80, 20, 60, 6), { fill: PIM, lw: 3 });
  sayWrapped('teaser', TXT.teaser, 60, -30, 760, 64, { font: '800 54px "Baloo 2"', fill: '#ffffff' });
  pop();
}
export function endCard(W, t, t0, TXT, popIn) {
  const sky = [PIM, '#e2403a', NAB];
  for (let k = 0; k < 3; k++) fillOnly(rect(-300, -300 + k * 900, 1700, 910), sky[k], { boil: 0 });
  for (let i = 0; i < 12; i++) chili(hash(i * 3.1) * 1080, ((hash(i * 7.7) * 1920 + t * 30) % 2100) - 100, hash(i * 5.3) * TAU + t * .3, .7);
  const s = popIn(t, t0, .25); if (s <= 0) return;
  push(); translate(540, 900); scale(s);
  shape(rr(-460, -260, 920, 520, 46), { fill: '#fff8e8', lw: 9 });
  jar(-300, 160, .6, { t });
  sayWrapped('brand', TXT.brand, 60, -20, 700, 92, { font: '800 80px "Baloo 2"', fill: INK });
  pop();
}
